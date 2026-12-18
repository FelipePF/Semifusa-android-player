package io.github.felipepf.semifusa.data

import android.os.Environment
import androidx.compose.runtime.Immutable
import io.github.felipepf.semifusa.AppContextHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.nio.file.Path

@Immutable
data class UserPlaylist(
    val name: String,
    val file: Path,
    val songFilePaths: List<String>,
    val songPathSet: Set<String> = songFilePaths.toHashSet(),
)

object PlaylistManager {

    private val UNSAFE_FILENAME_REGEX = Regex("""[\\/:*?"<>|]""")

    @OptIn(ExperimentalCoroutinesApi::class)
    private val ioDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val ioScope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val stateLock = Any()

    @Volatile
    private var cachedDir: File? = null

    private val _playlists = MutableStateFlow<List<UserPlaylist>>(emptyList())
    val playlists: StateFlow<List<UserPlaylist>> = _playlists.asStateFlow()

    private fun getPlaylistsDir(): File {
        cachedDir?.let { if (it.exists()) return it }
        val context = AppContextHolder.appContext
        val dir = if (context != null) {
            File(context.filesDir, "playlists")
        } else {
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Playlists")
        }
        if (!dir.exists()) {
            dir.mkdirs()
        }
        cachedDir = dir
        return dir
    }

    fun loadPlaylists() {
        try {
            val dir = getPlaylistsDir()
            val m3uFiles = dir.listFiles { _, name ->
                name.endsWith(".m3u", ignoreCase = true) || name.endsWith(".m3u8", ignoreCase = true)
            } ?: emptyArray()

            val list = m3uFiles.map { file ->
                val songPaths = file.useLines { lines ->
                    lines.filter { it.isNotBlank() && !it.startsWith('#') }.toList()
                }
                UserPlaylist(
                    name = file.nameWithoutExtension,
                    file = file.toPath(),
                    songFilePaths = songPaths,
                    songPathSet = songPaths.toHashSet(),
                )
            }.sortedBy { it.name.lowercase() }

            synchronized(stateLock) {
                _playlists.value = list
            }
        } catch (_: Exception) {
        }
    }

    fun createPlaylist(name: String): UserPlaylist? {
        return createPlaylistInternal(name, initialSong = null)
    }

    /**
     * Atomically creates a playlist and adds an initial song in a single state update
     * and single asynchronous disk write (0 Main-Thread disk I/O, 0 library rescans).
     */
    fun createPlaylistWithSong(name: String, song: Song): UserPlaylist? {
        return createPlaylistInternal(name, initialSong = song)
    }

    private fun createPlaylistInternal(name: String, initialSong: Song?): UserPlaylist? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        return try {
            val dir = getPlaylistsDir()
            val safeName = trimmed.replace(UNSAFE_FILENAME_REGEX, "_")
            val file = File(dir, "$safeName.m3u")
            val filePath = file.toPath()
            val initialSongPath = initialSong?.file?.toString()

            var result: UserPlaylist
            var writeFullContent: String? = null
            var appendLine: String? = null

            synchronized(stateLock) {
                val current = _playlists.value
                val existingIndex = current.indexOfFirst { it.file == filePath }
                if (existingIndex >= 0) {
                    val existing = current[existingIndex]
                    if (initialSongPath != null && initialSongPath !in existing.songPathSet) {
                        val updatedPaths = existing.songFilePaths + initialSongPath
                        val updatedSet = HashSet<String>(existing.songPathSet.size + 1).apply {
                            addAll(existing.songPathSet)
                            add(initialSongPath)
                        }
                        result = existing.copy(songFilePaths = updatedPaths, songPathSet = updatedSet)
                        val updatedList = current.toMutableList()
                        updatedList[existingIndex] = result
                        _playlists.value = updatedList
                        appendLine = "$initialSongPath\n"
                    } else {
                        result = existing
                    }
                } else {
                    val paths = if (initialSongPath != null) listOf(initialSongPath) else emptyList()
                    result = UserPlaylist(
                        name = file.nameWithoutExtension,
                        file = filePath,
                        songFilePaths = paths,
                        songPathSet = paths.toHashSet(),
                    )
                    _playlists.value = (current + result).sortedBy { it.name.lowercase() }
                    writeFullContent = if (initialSongPath != null) {
                        "#EXTM3U\n$initialSongPath\n"
                    } else {
                        "#EXTM3U\n"
                    }
                }
            }

            if (writeFullContent != null || appendLine != null) {
                val full = writeFullContent
                val append = appendLine
                ioScope.launch {
                    try {
                        if (full != null) {
                            if (!file.exists()) {
                                file.writeText(full)
                            } else if (initialSongPath != null) {
                                file.appendText("$initialSongPath\n")
                            }
                        } else if (append != null) {
                            file.appendText(append)
                        }
                    } catch (_: Exception) {
                    }
                }
            }

            result
        } catch (_: Exception) {
            null
        }
    }

    fun addSongToPlaylist(playlist: UserPlaylist, song: Song): Boolean {
        return try {
            val songPath = song.file.toString()
            var shouldAppend = false

            synchronized(stateLock) {
                val current = _playlists.value
                val index = current.indexOfFirst { it.file == playlist.file }
                val target = if (index >= 0) current[index] else playlist
                if (songPath in target.songPathSet) {
                    return true
                }
                val updatedPaths = target.songFilePaths + songPath
                val updatedSet = HashSet<String>(target.songPathSet.size + 1).apply {
                    addAll(target.songPathSet)
                    add(songPath)
                }
                val updated = target.copy(songFilePaths = updatedPaths, songPathSet = updatedSet)
                if (index >= 0) {
                    val updatedList = current.toMutableList()
                    updatedList[index] = updated
                    _playlists.value = updatedList
                }
                shouldAppend = true
            }

            if (shouldAppend) {
                val file = playlist.file.toFile()
                ioScope.launch {
                    try {
                        if (!file.exists()) {
                            file.writeText("#EXTM3U\n$songPath\n")
                        } else {
                            file.appendText("$songPath\n")
                        }
                    } catch (_: Exception) {
                    }
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun deletePlaylist(playlist: UserPlaylist): Boolean {
        return try {
            synchronized(stateLock) {
                _playlists.value = _playlists.value.filterNot { it.file == playlist.file }
            }
            val file = playlist.file.toFile()
            ioScope.launch {
                try {
                    if (file.exists()) {
                        file.delete()
                    }
                } catch (_: Exception) {
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }
}

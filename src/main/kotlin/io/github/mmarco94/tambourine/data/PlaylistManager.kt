package io.github.mmarco94.tambourine.data

import android.content.Context
import android.os.Environment
import io.github.mmarco94.tambourine.AppContextHolder
import io.github.mmarco94.tambourine.utils.Preferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.nio.file.Path
import java.nio.file.Paths

data class UserPlaylist(
    val name: String,
    val file: Path,
    val songFilePaths: List<String>,
)

object PlaylistManager {

    private val _playlists = MutableStateFlow<List<UserPlaylist>>(emptyList())
    val playlists: StateFlow<List<UserPlaylist>> = _playlists.asStateFlow()

    private fun getPlaylistsDir(): File {
        val context = AppContextHolder.appContext
        val dir = if (context != null) {
            File(context.filesDir, "playlists")
        } else {
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Playlists")
        }
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun loadPlaylists() {
        try {
            val dir = getPlaylistsDir()
            val m3uFiles = dir.listFiles { _, name ->
                name.endsWith(".m3u", ignoreCase = true) || name.endsWith(".m3u8", ignoreCase = true)
            } ?: emptyArray()

            val list = m3uFiles.map { file ->
                val lines = file.readLines()
                val songPaths = lines.filter { it.isNotBlank() && !it.startsWith("#") }
                UserPlaylist(
                    name = file.nameWithoutExtension,
                    file = file.toPath(),
                    songFilePaths = songPaths
                )
            }.sortedBy { it.name.lowercase() }

            _playlists.value = list
        } catch (_: Exception) {}
    }

    fun createPlaylist(name: String): UserPlaylist? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        return try {
            val dir = getPlaylistsDir()
            val safeName = trimmed.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            val file = File(dir, "$safeName.m3u")
            if (!file.exists()) {
                file.writeText("#EXTM3U\n")
            }
            loadPlaylists()
            Preferences.requestLibraryRescan()
            _playlists.value.firstOrNull { it.file == file.toPath() }
        } catch (_: Exception) {
            null
        }
    }

    fun addSongToPlaylist(playlist: UserPlaylist, song: Song): Boolean {
        return try {
            val file = playlist.file.toFile()
            val songPath = song.file.toString()
            val existing = if (file.exists()) file.readLines() else listOf("#EXTM3U")
            val existingSongs = existing.filter { it.isNotBlank() && !it.startsWith("#") }
            if (existingSongs.contains(songPath)) {
                return true // already in playlist
            }
            file.appendText("$songPath\n")
            loadPlaylists()
            Preferences.requestLibraryRescan()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun deletePlaylist(playlist: UserPlaylist): Boolean {
        return try {
            val file = playlist.file.toFile()
            if (file.exists()) {
                file.delete()
            }
            loadPlaylists()
            Preferences.requestLibraryRescan()
            true
        } catch (_: Exception) {
            false
        }
    }
}

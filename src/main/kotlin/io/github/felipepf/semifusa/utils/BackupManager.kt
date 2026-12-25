package io.github.felipepf.semifusa.utils

import android.content.Context
import android.net.Uri
import io.github.felipepf.semifusa.AppState
import io.github.felipepf.semifusa.audio.AutoEqRepository
import io.github.felipepf.semifusa.audio.ParametricEqManager
import io.github.felipepf.semifusa.data.ListeningStatsManager
import io.github.felipepf.semifusa.widget.CompactPlayerWidgetProvider
import io.github.felipepf.semifusa.widget.DailyQuoteWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BackupPreview(
    val exportedAtMs: Long,
    val settingsCount: Int,
    val statsEventCount: Int,
)

class InvalidBackupException : Exception("Invalid Semifusa backup file")

object BackupManager {

    private const val APP_ID = "Semifusa"
    private const val FORMAT_VERSION = 1
    private const val PREFS_NAME = "semifusa_prefs"

    fun defaultBackupFileName(): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        return "semifusa_backup_$stamp.json"
    }

    suspend fun exportBackupToUri(context: Context, uri: Uri): Result<BackupPreview> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val allPrefs = prefs.all
            val settingsJson = JSONObject()
            var settingsCount = 0

            for ((key, value) in allPrefs) {
                if (value == null) continue
                val entry = JSONObject()
                when (value) {
                    is Boolean -> {
                        entry.put("t", "b")
                        entry.put("v", value)
                    }
                    is Int -> {
                        entry.put("t", "i")
                        entry.put("v", value)
                    }
                    is Long -> {
                        entry.put("t", "l")
                        entry.put("v", value)
                    }
                    is Float -> {
                        entry.put("t", "f")
                        entry.put("v", value.toDouble())
                    }
                    is String -> {
                        entry.put("t", "s")
                        entry.put("v", value)
                    }
                    is Set<*> -> {
                        val arr = JSONArray()
                        value.forEach { item ->
                            if (item is String) arr.put(item)
                        }
                        entry.put("t", "ss")
                        entry.put("v", arr)
                    }
                    else -> continue
                }
                settingsJson.put(key, entry)
                settingsCount++
            }

            val statsTsv = ListeningStatsManager.exportRawTsv()
            val statsCount = ListeningStatsManager.countEventsInRawTsv(statsTsv)
            val autoEqProfilesJson = AutoEqRepository.exportRawProfilesJson()
            val autoEqBindingsJson = AutoEqRepository.exportRawBindingsJson()
            val nowMs = System.currentTimeMillis()

            val root = JSONObject().apply {
                put("app", APP_ID)
                put("formatVersion", FORMAT_VERSION)
                put("exportedAtMs", nowMs)
                put("settings", settingsJson)
                put("listeningStatsTsv", statsTsv)
                if (autoEqProfilesJson.isNotBlank()) put("autoEqProfilesJson", autoEqProfilesJson)
                if (autoEqBindingsJson.isNotBlank()) put("autoEqBindingsJson", autoEqBindingsJson)
            }

            val outputStream = context.contentResolver.openOutputStream(uri, "wt")
                ?: context.contentResolver.openOutputStream(uri)
                ?: throw IllegalStateException("Unable to open output stream")

            outputStream.bufferedWriter(StandardCharsets.UTF_8).use { writer ->
                writer.write(root.toString(2))
                writer.flush()
            }

            BackupPreview(
                exportedAtMs = nowMs,
                settingsCount = settingsCount,
                statsEventCount = statsCount,
            )
        }
    }

    suspend fun inspectBackupUri(context: Context, uri: Uri): Result<BackupPreview> = withContext(Dispatchers.IO) {
        runCatching {
            val root = readAndValidateRoot(context, uri)
            val settingsJson = root.optJSONObject("settings")
            val statsTsv = root.optString("listeningStatsTsv", "")
            BackupPreview(
                exportedAtMs = root.optLong("exportedAtMs", 0L),
                settingsCount = settingsJson?.length() ?: 0,
                statsEventCount = ListeningStatsManager.countEventsInRawTsv(statsTsv),
            )
        }
    }

    suspend fun importBackupFromUri(
        context: Context,
        uri: Uri,
        mergeStats: Boolean,
    ): Result<BackupPreview> = withContext(Dispatchers.IO) {
        runCatching {
            val root = readAndValidateRoot(context, uri)
            val settingsJson = root.optJSONObject("settings")
            val statsTsv = root.optString("listeningStatsTsv", "")

            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val editor = prefs.edit()
            editor.clear()

            var restoredSettings = 0
            var customBgMissing = false

            if (settingsJson != null) {
                val keys = settingsJson.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val entry = settingsJson.optJSONObject(key) ?: continue
                    val type = entry.optString("t", "")
                    when (type) {
                        "b" -> {
                            editor.putBoolean(key, entry.optBoolean("v"))
                            restoredSettings++
                        }
                        "i" -> {
                            editor.putInt(key, entry.optInt("v"))
                            restoredSettings++
                        }
                        "l" -> {
                            editor.putLong(key, entry.optLong("v"))
                            restoredSettings++
                        }
                        "f" -> {
                            editor.putFloat(key, entry.optDouble("v", 0.0).toFloat())
                            restoredSettings++
                        }
                        "s" -> {
                            val strVal = entry.optString("v", "")
                            if (key == "custom_background_image_path" && strVal.isNotBlank() && !File(strVal).exists()) {
                                customBgMissing = true
                                editor.putString(key, "")
                            } else {
                                editor.putString(key, strVal)
                            }
                            restoredSettings++
                        }
                        "ss" -> {
                            val arr = entry.optJSONArray("v")
                            val set = LinkedHashSet<String>()
                            if (arr != null) {
                                for (i in 0 until arr.length()) {
                                    arr.optString(i, null)?.let { set.add(it) }
                                }
                            }
                            editor.putStringSet(key, set)
                            restoredSettings++
                        }
                    }
                }
            }

            if (customBgMissing && settingsJson?.optJSONObject("theme")?.optString("v") == "CUSTOM_IMAGE") {
                editor.putString("theme", "AUTO")
            }

            editor.commit()

            val importedStatsCount = ListeningStatsManager.importRawTsv(statsTsv, merge = mergeStats)
            val autoEqProfilesJson = root.optString("autoEqProfilesJson", "")
            val autoEqBindingsJson = root.optString("autoEqBindingsJson", "")
            if (autoEqProfilesJson.isNotBlank() || autoEqBindingsJson.isNotBlank()) {
                AutoEqRepository.importRawDataBlocking(autoEqProfilesJson, autoEqBindingsJson)
            }

            withContext(Dispatchers.Main) {
                Preferences.reloadAllFromDisk()
                ParametricEqManager.reloadFromPreferences()
                try {
                    val player = AppState.player
                    CompactPlayerWidgetProvider.updateAllWidgets(
                        context = context,
                        song = player.queue?.currentSong,
                        isPlaying = !player.pause,
                    )
                    DailyQuoteWidgetProvider.updateAllWidgets(context)
                } catch (_: Throwable) {
                }
            }

            BackupPreview(
                exportedAtMs = root.optLong("exportedAtMs", System.currentTimeMillis()),
                settingsCount = restoredSettings,
                statsEventCount = importedStatsCount,
            )
        }
    }

    private fun readAndValidateRoot(context: Context, uri: Uri): JSONObject {
        val rawText = context.contentResolver.openInputStream(uri)?.use { input ->
            input.readBytes().toString(StandardCharsets.UTF_8)
        } ?: throw IllegalStateException("Unable to open input stream")

        val root = try {
            JSONObject(rawText)
        } catch (_: Throwable) {
            throw InvalidBackupException()
        }

        val app = root.optString("app", "")
        val version = root.optInt("formatVersion", -1)
        if (app != APP_ID || version !in 1..FORMAT_VERSION) {
            throw InvalidBackupException()
        }
        return root
    }
}

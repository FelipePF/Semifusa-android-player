package io.github.felipepf.semifusa.audio

import android.util.Log
import io.github.felipepf.semifusa.AppContextHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class AutoEqIndexEntry(
    val id: String,
    val name: String,
    val source: String,
    val formFactor: String,
    val relativePath: String,
) {
    val parametricEqUrl: String
        get() {
            val cleanPath = relativePath.replace(" ", "%20")
            val lastSegment = cleanPath.substringAfterLast('/')
            return "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/$cleanPath/${lastSegment}%20ParametricEQ.txt"
        }
}

data class SavedAutoEqProfile(
    val id: String,
    val name: String,
    val source: String,
    val formFactor: String,
    val preampDb: Float,
    val bands: List<ParametricBand>,
    val savedAt: Long = System.currentTimeMillis(),
)

data class AutoEqDeviceBinding(
    val deviceKey: String,
    val deviceLabel: String,
    val profileId: String,
)

object AutoEqRepository {
    private const val TAG = "AutoEqRepository"
    private const val INDEX_URL = "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/INDEX.md"
    private const val INDEX_CACHE_FILE = "autoeq_index_v1.md"
    private const val PROFILES_FILE = "autoeq_saved_profiles.json"
    private const val BINDINGS_FILE = "autoeq_device_bindings.json"
    private const val INDEX_CACHE_TTL_MS = 24L * 60L * 60L * 1000L // 24 hours

    // Matches lines like:
    // - [1MORE Aero (ANC Off)](./HypetheSonics/GRAS%20RA0045%20in-ear/1MORE%20Aero%20(ANC%20Off)) by HypetheSonics on GRAS RA0045
    private val INDEX_LINE_REGEX = Regex("""^-\s+\[(.+?)\]\(\./(.+)\)\s+by\s+(.+)$""")
    private val PREAMP_REGEX = Regex("""Preamp:\s*([+-]?\d+(?:\.\d+)?)\s*dB""", RegexOption.IGNORE_CASE)
    private val FILTER_REGEX = Regex(
        """Filter\s+\d+:\s*(ON|OFF)\s+([A-Z]+)\s+Fc\s+(\d+(?:\.\d+)?)\s*Hz\s+Gain\s*([+-]?\d+(?:\.\d+)?)\s*dB\s+Q\s+(\d+(?:\.\d+)?)""",
        RegexOption.IGNORE_CASE,
    )

    private val _savedProfiles = MutableStateFlow<List<SavedAutoEqProfile>>(emptyList())
    val savedProfiles: StateFlow<List<SavedAutoEqProfile>> = _savedProfiles.asStateFlow()

    private val _deviceBindings = MutableStateFlow<Map<String, AutoEqDeviceBinding>>(emptyMap())
    val deviceBindings: StateFlow<Map<String, AutoEqDeviceBinding>> = _deviceBindings.asStateFlow()

    @Volatile
    private var cachedIndex: List<AutoEqIndexEntry>? = null

    init {
        _savedProfiles.value = loadSavedProfilesFromDisk()
        _deviceBindings.value = loadDeviceBindingsFromDisk()
    }

    fun reloadSavedProfiles() {
        _savedProfiles.value = loadSavedProfilesFromDisk()
        _deviceBindings.value = loadDeviceBindingsFromDisk()
    }

    fun bindDeviceToProfile(deviceKey: String, deviceLabel: String, profileId: String) {
        if (deviceKey.isBlank() || profileId.isBlank()) return
        val updated = _deviceBindings.value.toMutableMap()
        updated[deviceKey] = AutoEqDeviceBinding(
            deviceKey = deviceKey,
            deviceLabel = deviceLabel.ifBlank { deviceKey },
            profileId = profileId,
        )
        _deviceBindings.value = updated
        persistDeviceBindingsToDisk(updated)
    }

    fun unbindDevice(deviceKey: String) {
        if (deviceKey.isBlank()) return
        if (!_deviceBindings.value.containsKey(deviceKey)) return
        val updated = _deviceBindings.value.toMutableMap()
        updated.remove(deviceKey)
        _deviceBindings.value = updated
        persistDeviceBindingsToDisk(updated)
    }

    fun getProfileIdForDevice(deviceKey: String): String? {
        if (deviceKey.isBlank()) return null
        return _deviceBindings.value[deviceKey]?.profileId
    }

    suspend fun getCatalog(forceRefresh: Boolean = false): Result<List<AutoEqIndexEntry>> = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            cachedIndex?.let { if (it.isNotEmpty()) return@withContext Result.success(it) }
        }

        val cacheFile = AppContextHolder.appContext?.cacheDir?.let { File(it, INDEX_CACHE_FILE) }

        if (!forceRefresh && cacheFile != null && cacheFile.exists()) {
            val ageMs = System.currentTimeMillis() - cacheFile.lastModified()
            if (ageMs in 0..INDEX_CACHE_TTL_MS && cacheFile.length() > 1024L) {
                try {
                    val parsed = parseIndexMarkdown(cacheFile.readText(Charsets.UTF_8))
                    if (parsed.isNotEmpty()) {
                        cachedIndex = parsed
                        return@withContext Result.success(parsed)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to read cached AutoEq index", e)
                }
            }
        }

        try {
            val markdown = httpGetText(INDEX_URL)
            val parsed = parseIndexMarkdown(markdown)
            if (parsed.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Empty AutoEq index"))
            }
            cachedIndex = parsed
            if (cacheFile != null) {
                try {
                    val tmp = File(cacheFile.parentFile, "$INDEX_CACHE_FILE.tmp")
                    tmp.writeText(markdown, Charsets.UTF_8)
                    tmp.renameTo(cacheFile)
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to write AutoEq index cache", e)
                }
            }
            Result.success(parsed)
        } catch (e: Exception) {
            // Fallback to stale cache if offline
            if (cacheFile != null && cacheFile.exists() && cacheFile.length() > 1024L) {
                try {
                    val parsed = parseIndexMarkdown(cacheFile.readText(Charsets.UTF_8))
                    if (parsed.isNotEmpty()) {
                        cachedIndex = parsed
                        return@withContext Result.success(parsed)
                    }
                } catch (_: Exception) {
                }
            }
            Result.failure(e)
        }
    }

    fun searchCatalog(
        catalog: List<AutoEqIndexEntry>,
        query: String,
        limit: Int = 60,
    ): List<AutoEqIndexEntry> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return catalog.take(limit)
        }
        val tokens = trimmed.lowercase().split(Regex("""\s+""")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return catalog.take(limit)

        val lowerFull = trimmed.lowercase()
        val matches = ArrayList<Pair<AutoEqIndexEntry, Int>>(limit * 2)

        for (entry in catalog) {
            val nameLower = entry.name.lowercase()
            val sourceLower = entry.source.lowercase()
            val formLower = entry.formFactor.lowercase()

            var allMatch = true
            for (token in tokens) {
                if (!nameLower.contains(token) && !sourceLower.contains(token) && !formLower.contains(token)) {
                    allMatch = false
                    break
                }
            }
            if (!allMatch) continue

            var score = 0
            if (nameLower == lowerFull) score += 100
            else if (nameLower.startsWith(lowerFull)) score += 60
            else if (nameLower.contains(lowerFull)) score += 35

            // Prefer widely trusted measurement rigs when names tie
            when {
                sourceLower.startsWith("oratory1990") -> score += 15
                sourceLower.startsWith("crinacle") -> score += 12
                sourceLower.startsWith("rtings") -> score += 8
            }

            matches.add(entry to score)
        }

        matches.sortWith(compareByDescending<Pair<AutoEqIndexEntry, Int>> { it.second }.thenBy { it.first.name })
        return matches.take(limit).map { it.first }
    }

    suspend fun downloadAndSaveProfile(entry: AutoEqIndexEntry): Result<SavedAutoEqProfile> = withContext(Dispatchers.IO) {
        try {
            val rawText = httpGetText(entry.parametricEqUrl)
            val profile = parseParametricEqTxt(entry, rawText)
                ?: return@withContext Result.failure(IllegalArgumentException("Could not parse ParametricEQ.txt"))

            saveProfileInternal(profile)
            Result.success(profile)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to download AutoEq profile: ${entry.name}", e)
            Result.failure(e)
        }
    }

    fun deleteSavedProfile(profileId: String) {
        val updated = _savedProfiles.value.filterNot { it.id == profileId }
        _savedProfiles.value = updated
        persistSavedProfilesToDisk(updated)

        val updatedBindings = _deviceBindings.value.filterValues { it.profileId != profileId }
        if (updatedBindings.size != _deviceBindings.value.size) {
            _deviceBindings.value = updatedBindings
            persistDeviceBindingsToDisk(updatedBindings)
        }

        ParametricEqManager.clearActiveAutoEqIfMatches(profileId)
    }

    private fun saveProfileInternal(profile: SavedAutoEqProfile) {
        val current = _savedProfiles.value.filterNot { it.id == profile.id }
        val updated = listOf(profile) + current
        _savedProfiles.value = updated
        persistSavedProfilesToDisk(updated)
    }

    internal fun parseIndexMarkdown(markdown: String): List<AutoEqIndexEntry> {
        val result = ArrayList<AutoEqIndexEntry>(5500)
        markdown.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (!line.startsWith("- [")) return@forEach
            val match = INDEX_LINE_REGEX.matchEntire(line) ?: return@forEach
            val name = match.groupValues[1].trim()
            val relPath = match.groupValues[2].trim()
            val source = match.groupValues[3].trim()
            if (name.isEmpty() || relPath.isEmpty()) return@forEach

            val pathLower = relPath.lowercase()
            val formFactor = when {
                pathLower.contains("in-ear") -> "IEM"
                pathLower.contains("over-ear") -> "Over-ear"
                pathLower.contains("on-ear") -> "On-ear"
                pathLower.contains("earbud") -> "Earbud"
                else -> ""
            }

            result.add(
                AutoEqIndexEntry(
                    id = relPath,
                    name = name,
                    source = source,
                    formFactor = formFactor,
                    relativePath = relPath,
                )
            )
        }
        return result
    }

    internal fun parseParametricEqTxt(entry: AutoEqIndexEntry, rawText: String): SavedAutoEqProfile? {
        var preampDb = 0.0f
        val bands = mutableListOf<ParametricBand>()

        rawText.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach

            val preampMatch = PREAMP_REGEX.find(line)
            if (preampMatch != null) {
                preampDb = (preampMatch.groupValues[1].toFloatOrNull() ?: 0.0f).coerceIn(-15.0f, 15.0f)
                return@forEach
            }

            val filterMatch = FILTER_REGEX.find(line)
            if (filterMatch != null && bands.size < 12) {
                val enabled = filterMatch.groupValues[1].equals("ON", ignoreCase = true)
                val typeToken = filterMatch.groupValues[2].uppercase()
                val freq = (filterMatch.groupValues[3].toFloatOrNull() ?: return@forEach).coerceIn(20f, 20000f)
                val gain = (filterMatch.groupValues[4].toFloatOrNull() ?: return@forEach).coerceIn(-15f, 15f)
                val q = (filterMatch.groupValues[5].toFloatOrNull() ?: 1.0f).coerceIn(0.1f, 15.0f)

                val filterType = when {
                    typeToken.startsWith("LS") -> ParametricEqFilterType.LOW_SHELF
                    typeToken.startsWith("HS") -> ParametricEqFilterType.HIGH_SHELF
                    typeToken.startsWith("LP") -> ParametricEqFilterType.LOW_PASS
                    typeToken.startsWith("HP") -> ParametricEqFilterType.HIGH_PASS
                    else -> ParametricEqFilterType.PEAK
                }

                bands.add(
                    ParametricBand(
                        id = bands.size + 1,
                        enabled = enabled,
                        frequencyHz = freq,
                        gainDb = gain,
                        q = q,
                        filterType = filterType,
                    )
                )
            }
        }

        if (bands.isEmpty()) return null

        return SavedAutoEqProfile(
            id = entry.id,
            name = entry.name,
            source = entry.source,
            formFactor = entry.formFactor,
            preampDb = preampDb,
            bands = bands,
            savedAt = System.currentTimeMillis(),
        )
    }

    private fun httpGetText(urlStr: String): String {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Semifusa-Android")
                setRequestProperty("Accept", "text/plain, text/markdown, */*")
            }
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException("HTTP $code for $urlStr")
            }
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn?.disconnect()
        }
    }

    private fun loadSavedProfilesFromDisk(): List<SavedAutoEqProfile> {
        val file = AppContextHolder.appContext?.filesDir?.let { File(it, PROFILES_FILE) } ?: return emptyList()
        if (!file.exists()) return emptyList()
        return try {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            val list = ArrayList<SavedAutoEqProfile>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val bandsArr = obj.optJSONArray("bands") ?: continue
                val bands = ArrayList<ParametricBand>(bandsArr.length())
                for (j in 0 until bandsArr.length()) {
                    val b = bandsArr.optJSONObject(j) ?: continue
                    bands.add(
                        ParametricBand(
                            id = b.optInt("id", j + 1),
                            enabled = b.optBoolean("enabled", true),
                            frequencyHz = b.optDouble("freq", 1000.0).toFloat(),
                            gainDb = b.optDouble("gain", 0.0).toFloat(),
                            q = b.optDouble("q", 1.0).toFloat(),
                            filterType = ParametricEqFilterType.fromId(b.optInt("type", 0)),
                        )
                    )
                }
                if (bands.isEmpty()) continue
                list.add(
                    SavedAutoEqProfile(
                        id = obj.optString("id"),
                        name = obj.optString("name"),
                        source = obj.optString("source"),
                        formFactor = obj.optString("formFactor"),
                        preampDb = obj.optDouble("preampDb", 0.0).toFloat(),
                        bands = bands,
                        savedAt = obj.optLong("savedAt", 0L),
                    )
                )
            }
            list
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load saved AutoEq profiles", e)
            emptyList()
        }
    }

    private fun persistSavedProfilesToDisk(profiles: List<SavedAutoEqProfile>) {
        val dir = AppContextHolder.appContext?.filesDir ?: return
        try {
            val arr = JSONArray()
            for (p in profiles) {
                val obj = JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("source", p.source)
                    put("formFactor", p.formFactor)
                    put("preampDb", p.preampDb.toDouble())
                    put("savedAt", p.savedAt)
                    val bandsArr = JSONArray()
                    for (b in p.bands) {
                        bandsArr.put(
                            JSONObject().apply {
                                put("id", b.id)
                                put("enabled", b.enabled)
                                put("freq", b.frequencyHz.toDouble())
                                put("gain", b.gainDb.toDouble())
                                put("q", b.q.toDouble())
                                put("type", b.filterType.id)
                            }
                        )
                    }
                    put("bands", bandsArr)
                }
                arr.put(obj)
            }
            val target = File(dir, PROFILES_FILE)
            val tmp = File(dir, "$PROFILES_FILE.tmp")
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            tmp.renameTo(target)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to persist saved AutoEq profiles", e)
        }
    }

    private fun loadDeviceBindingsFromDisk(): Map<String, AutoEqDeviceBinding> {
        val file = AppContextHolder.appContext?.filesDir?.let { File(it, BINDINGS_FILE) } ?: return emptyMap()
        if (!file.exists()) return emptyMap()
        return try {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            val map = LinkedHashMap<String, AutoEqDeviceBinding>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val key = obj.optString("deviceKey")
                val label = obj.optString("deviceLabel")
                val profileId = obj.optString("profileId")
                if (key.isNotBlank() && profileId.isNotBlank()) {
                    map[key] = AutoEqDeviceBinding(key, label.ifBlank { key }, profileId)
                }
            }
            map
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load AutoEq device bindings", e)
            emptyMap()
        }
    }

    private fun persistDeviceBindingsToDisk(bindings: Map<String, AutoEqDeviceBinding>) {
        val dir = AppContextHolder.appContext?.filesDir ?: return
        try {
            val arr = JSONArray()
            for (b in bindings.values) {
                arr.put(
                    JSONObject().apply {
                        put("deviceKey", b.deviceKey)
                        put("deviceLabel", b.deviceLabel)
                        put("profileId", b.profileId)
                    }
                )
            }
            val target = File(dir, BINDINGS_FILE)
            val tmp = File(dir, "$BINDINGS_FILE.tmp")
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            tmp.renameTo(target)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to persist AutoEq device bindings", e)
        }
    }
}

package io.github.felipepf.semifusa.utils

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import io.github.felipepf.semifusa.AppContextHolder
import io.github.felipepf.semifusa.MainActivity
import io.github.felipepf.semifusa.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean

data class AppReleaseInfo(
    val currentVersion: String,
    val latestVersion: String,
    val tagName: String,
    val releaseTitle: String,
    val releaseNotes: String,
    val releaseUrl: String,
    val apkDownloadUrl: String?,
)

sealed class UpdateCheckState {
    data object Idle : UpdateCheckState()
    data object Checking : UpdateCheckState()
    data class UpdateAvailable(val release: AppReleaseInfo) : UpdateCheckState()
    data class UpToDate(
        val currentVersion: String,
        val latestVersion: String?,
        val releaseNotes: String?,
    ) : UpdateCheckState()
    data class Error(val message: String) : UpdateCheckState()
}

object AppUpdateManager {

    private const val REPO_OWNER = "FelipePF"
    private const val REPO_NAME = "Semifusa-android-player"
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    private const val RELEASES_LIST_API = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases?per_page=1"
    private const val RELEASES_WEB_URL = "https://github.com/$REPO_OWNER/$REPO_NAME/releases"

    private const val CONNECT_TIMEOUT_MS = 7000
    private const val READ_TIMEOUT_MS = 10000

    private const val CHANNEL_ID = "semifusa_updates"
    private const val NOTIFICATION_ID = 1002
    private const val JOB_ID = 2001

    const val ACTION_OPEN_UPDATE_DIALOG = "io.github.felipepf.semifusa.action.OPEN_UPDATE_DIALOG"
    private const val EXTRA_CURRENT_VERSION = "extra_current_version"
    private const val EXTRA_LATEST_VERSION = "extra_latest_version"
    private const val EXTRA_TAG_NAME = "extra_tag_name"
    private const val EXTRA_RELEASE_TITLE = "extra_release_title"
    private const val EXTRA_RELEASE_NOTES = "extra_release_notes"
    private const val EXTRA_RELEASE_URL = "extra_release_url"
    private const val EXTRA_APK_DOWNLOAD_URL = "extra_apk_download_url"

    private val isCheckingAtomic = AtomicBoolean(false)

    private val _state = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
    val state: StateFlow<UpdateCheckState> = _state

    private val _dialogRelease = MutableStateFlow<AppReleaseInfo?>(null)
    val dialogRelease: StateFlow<AppReleaseInfo?> = _dialogRelease

    @Volatile
    private var lastKnownUpdate: AppReleaseInfo? = null

    fun dismissDialog() {
        _dialogRelease.value = null
    }

    fun openDialog(release: AppReleaseInfo? = lastKnownUpdate) {
        if (release != null) {
            _dialogRelease.value = release
        }
    }

    fun openDialogFromIntent(intent: Intent?) {
        if (intent?.action != ACTION_OPEN_UPDATE_DIALOG) return
        val fromExtras = intent.getStringExtra(EXTRA_LATEST_VERSION)?.takeIf { it.isNotBlank() }?.let { latest ->
            AppReleaseInfo(
                currentVersion = intent.getStringExtra(EXTRA_CURRENT_VERSION) ?: "1.5.7",
                latestVersion = latest,
                tagName = intent.getStringExtra(EXTRA_TAG_NAME) ?: "v$latest",
                releaseTitle = intent.getStringExtra(EXTRA_RELEASE_TITLE) ?: "v$latest",
                releaseNotes = intent.getStringExtra(EXTRA_RELEASE_NOTES) ?: "",
                releaseUrl = intent.getStringExtra(EXTRA_RELEASE_URL) ?: RELEASES_WEB_URL,
                apkDownloadUrl = intent.getStringExtra(EXTRA_APK_DOWNLOAD_URL),
            )
        }
        val target = fromExtras ?: lastKnownUpdate ?: return
        lastKnownUpdate = target
        _state.value = UpdateCheckState.UpdateAvailable(target)
        _dialogRelease.value = target
    }

    fun getInstalledVersionName(context: Context): String {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            info.versionName?.takeIf { it.isNotBlank() } ?: "1.5.7"
        } catch (_: Exception) {
            "1.5.7"
        }
    }

    fun normalizeVersion(raw: String): String {
        return raw.trim().removePrefix("v").removePrefix("V").trim()
    }

    /**
     * Compares semantic versions numerically (e.g. "v1.6.0" > "1.5.7", "1.10.0" > "1.9.9").
     * Stable releases outrank pre-releases of the same base version ("1.6.0" > "1.6.0-rc1").
     */
    fun isNewerVersion(latestRaw: String, currentRaw: String): Boolean {
        val latestNorm = normalizeVersion(latestRaw)
        val currentNorm = normalizeVersion(currentRaw)
        if (latestNorm.isEmpty() || currentNorm.isEmpty()) return false
        if (latestNorm.equals(currentNorm, ignoreCase = true)) return false

        val (latestBase, latestPre) = splitVersionAndPreRelease(latestNorm)
        val (currentBase, currentPre) = splitVersionAndPreRelease(currentNorm)

        val latestParts = parseNumericSegments(latestBase)
        val currentParts = parseNumericSegments(currentBase)
        val maxLen = maxOf(latestParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val l = latestParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (l != c) return l > c
        }

        // Same numeric version: stable (null pre-release) is newer than pre-release
        return when {
            latestPre == null && currentPre != null -> true
            latestPre != null && currentPre == null -> false
            latestPre != null && currentPre != null -> latestPre.compareTo(currentPre, ignoreCase = true) > 0
            else -> false
        }
    }

    private fun splitVersionAndPreRelease(version: String): Pair<String, String?> {
        val noBuild = version.substringBefore('+')
        val dashIdx = noBuild.indexOf('-')
        return if (dashIdx >= 0) {
            noBuild.substring(0, dashIdx) to noBuild.substring(dashIdx + 1).ifBlank { null }
        } else {
            noBuild to null
        }
    }

    private fun parseNumericSegments(base: String): List<Int> {
        return base.split('.').map { seg ->
            seg.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
        }
    }

    /**
     * Converts GitHub Markdown release notes into clean, readable plain text suitable
     * for Android BigTextStyle notifications and Compose dialogs.
     */
    fun formatReleaseNotes(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val lines = raw.replace("\r\n", "\n").replace('\r', '\n').lines()
        val sb = StringBuilder(raw.length)
        var consecutiveBlanks = 0
        for (line in lines) {
            var cleaned = line.trim()
            if (cleaned.isEmpty()) {
                if (sb.isNotEmpty() && consecutiveBlanks == 0) {
                    sb.append('\n')
                    consecutiveBlanks++
                }
                continue
            }
            consecutiveBlanks = 0

            // Strip markdown headings (#, ##, ###)
            if (cleaned.startsWith('#')) {
                cleaned = cleaned.dropWhile { it == '#' }.trim()
            }
            // Convert markdown bullets to clean bullet character
            if (cleaned.startsWith("- ") || cleaned.startsWith("* ")) {
                cleaned = "• " + cleaned.substring(2).trim()
            }
            // Strip simple inline markdown formatting (**bold**, __bold__, `code`)
            cleaned = cleaned
                .replace("**", "")
                .replace("__", "")
                .replace("`", "")
                .replace(MARKDOWN_LINK_REGEX, "$1")

            if (cleaned.isNotEmpty()) {
                if (sb.isNotEmpty()) sb.append('\n')
                sb.append(cleaned)
            }
        }
        return sb.toString().trim()
    }

    private val MARKDOWN_LINK_REGEX = Regex("""\[([^\]]+)\]\([^)]+\)""")

    fun schedulePeriodicChecks(context: Context) {
        val appCtx = context.applicationContext
        val scheduler = appCtx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        val freq = Preferences.updateCheckFrequency.get()

        if (freq == UpdateCheckFrequency.MANUAL || freq.intervalMs <= 0L) {
            scheduler.cancel(JOB_ID)
            return
        }

        val existing = scheduler.getPendingJob(JOB_ID)
        if (existing != null && existing.intervalMillis == freq.intervalMs) {
            return
        }

        val component = ComponentName(appCtx, UpdateCheckJobService::class.java)
        val jobInfo = JobInfo.Builder(JOB_ID, component)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(freq.intervalMs)
            .setRequiresBatteryNotLow(true)
            .build()
        try {
            scheduler.schedule(jobInfo)
        } catch (_: Exception) {
        }
    }

    suspend fun checkAutomaticallyIfDue(context: Context) {
        val freq = Preferences.updateCheckFrequency.get()
        if (freq == UpdateCheckFrequency.MANUAL || freq.intervalMs <= 0L) return

        val lastCheck = Preferences.lastUpdateCheckMs.get()
        val now = System.currentTimeMillis()
        if (lastCheck > 0L && (now - lastCheck) < freq.intervalMs) return

        checkForUpdates(context, isManual = false)
    }

    suspend fun checkForUpdates(context: Context, isManual: Boolean): UpdateCheckState {
        if (!isCheckingAtomic.compareAndSet(false, true)) {
            return _state.value
        }

        val appCtx = context.applicationContext
        val currentVersion = getInstalledVersionName(appCtx)
        if (isManual) {
            _state.value = UpdateCheckState.Checking
        }

        return try {
            val result = withContext(Dispatchers.IO) {
                fetchLatestRelease(currentVersion)
            }
            val now = System.currentTimeMillis()
            Preferences.lastUpdateCheckMs.set(now)

            when (result) {
                is FetchResult.Found -> {
                    val release = result.release
                    if (isNewerVersion(release.latestVersion, currentVersion)) {
                        lastKnownUpdate = release
                        val newState = UpdateCheckState.UpdateAvailable(release)
                        _state.value = newState
                        postUpdateAvailableNotification(appCtx, release)
                        if (isManual) {
                            _dialogRelease.value = release
                        }
                        newState
                    } else {
                        val upToDate = UpdateCheckState.UpToDate(
                            currentVersion = currentVersion,
                            latestVersion = release.latestVersion,
                            releaseNotes = release.releaseNotes.takeIf { it.isNotBlank() },
                        )
                        _state.value = upToDate
                        if (isManual) {
                            postUpToDateNotification(appCtx, currentVersion, release.releaseNotes)
                        }
                        upToDate
                    }
                }
                FetchResult.NoReleasesYet -> {
                    val upToDate = UpdateCheckState.UpToDate(
                        currentVersion = currentVersion,
                        latestVersion = null,
                        releaseNotes = null,
                    )
                    _state.value = upToDate
                    if (isManual) {
                        postUpToDateNotification(appCtx, currentVersion, null)
                    }
                    upToDate
                }
                is FetchResult.Failure -> {
                    val errState = UpdateCheckState.Error(
                        appCtx.getString(R.string.update_check_error_desc)
                    )
                    if (isManual) {
                        _state.value = errState
                        postCheckFailedNotification(appCtx, currentVersion)
                    }
                    errState
                }
            }
        } catch (_: Exception) {
            val errState = UpdateCheckState.Error(
                appCtx.getString(R.string.update_check_error_desc)
            )
            if (isManual) {
                _state.value = errState
                postCheckFailedNotification(appCtx, currentVersion)
            }
            errState
        } finally {
            isCheckingAtomic.set(false)
        }
    }

    private sealed class FetchResult {
        data class Found(val release: AppReleaseInfo) : FetchResult()
        data object NoReleasesYet : FetchResult()
        data class Failure(val reason: String) : FetchResult()
    }

    private fun fetchLatestRelease(currentVersion: String): FetchResult {
        val latestResp = httpGet(LATEST_RELEASE_API, currentVersion)
        if (latestResp.code == 200 && latestResp.body != null) {
            val parsed = parseReleaseJson(JSONObject(latestResp.body), currentVersion)
            return if (parsed != null) FetchResult.Found(parsed) else FetchResult.NoReleasesYet
        }

        // If /releases/latest returns 404 (e.g., only pre-releases or no releases yet), fallback to /releases?per_page=1
        if (latestResp.code == 404) {
            val listResp = httpGet(RELEASES_LIST_API, currentVersion)
            if (listResp.code == 200 && listResp.body != null) {
                val arr = JSONArray(listResp.body)
                if (arr.length() == 0) return FetchResult.NoReleasesYet
                val parsed = parseReleaseJson(arr.getJSONObject(0), currentVersion)
                return if (parsed != null) FetchResult.Found(parsed) else FetchResult.NoReleasesYet
            }
            if (listResp.code == 404) {
                return FetchResult.NoReleasesYet
            }
            return FetchResult.Failure("HTTP ${listResp.code}")
        }

        return FetchResult.Failure(latestResp.error ?: "HTTP ${latestResp.code}")
    }

    private data class HttpResponse(val code: Int, val body: String?, val error: String? = null)

    private fun httpGet(urlStr: String, currentVersion: String): HttpResponse {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("User-Agent", "Semifusa/$currentVersion (Android Music Player)")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }
            HttpResponse(code, body)
        } catch (e: Exception) {
            HttpResponse(-1, null, e.message ?: "Network error")
        } finally {
            conn?.disconnect()
        }
    }

    private fun parseReleaseJson(json: JSONObject, currentVersion: String): AppReleaseInfo? {
        val tag = json.optString("tag_name", "").trim()
        val normalized = normalizeVersion(tag)
        if (normalized.isEmpty()) return null

        val releaseName = json.optString("name", "").trim().ifEmpty { "v$normalized" }
        val rawBody = json.optString("body", "")
        val notes = formatReleaseNotes(rawBody)
        val htmlUrl = json.optString("html_url", "").trim().ifEmpty { RELEASES_WEB_URL }

        var apkUrl: String? = null
        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                val dl = asset.optString("browser_download_url", "")
                if (name.endsWith(".apk", ignoreCase = true) && dl.isNotBlank()) {
                    apkUrl = dl
                    break
                }
            }
        }

        return AppReleaseInfo(
            currentVersion = currentVersion,
            latestVersion = normalized,
            tagName = tag,
            releaseTitle = releaseName,
            releaseNotes = notes,
            releaseUrl = htmlUrl,
            apkDownloadUrl = apkUrl,
        )
    }

    private fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return true
    }

    private fun ensureChannel(context: Context): NotificationManager? {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.update_notification_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = context.getString(R.string.update_notification_channel_desc)
                }
                nm.createNotificationChannel(channel)
            }
        }
        return nm
    }

    private fun createNotificationBuilder(context: Context): Notification.Builder {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
        builder.setSmallIcon(R.drawable.ic_notification)
        try {
            val logo = BitmapFactory.decodeResource(context.resources, R.drawable.ic_app_logo)
            if (logo != null) builder.setLargeIcon(logo)
        } catch (_: Exception) {
        }
        return builder
    }

    private fun postUpdateAvailableNotification(context: Context, release: AppReleaseInfo) {
        if (!canPostNotifications(context)) return
        val nm = ensureChannel(context) ?: return

        val transition = context.getString(
            R.string.update_version_transition,
            release.currentVersion,
            release.latestVersion
        )
        val title = context.getString(R.string.update_notif_available_title)
        val notesHeader = context.getString(R.string.update_whats_new)
        val notesBody = release.releaseNotes.ifBlank {
            context.getString(R.string.update_no_release_notes)
        }
        val bigText = "$transition\n\n$notesHeader:\n$notesBody"

        val openDialogIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_UPDATE_DIALOG
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_CURRENT_VERSION, release.currentVersion)
            putExtra(EXTRA_LATEST_VERSION, release.latestVersion)
            putExtra(EXTRA_TAG_NAME, release.tagName)
            putExtra(EXTRA_RELEASE_TITLE, release.releaseTitle)
            putExtra(EXTRA_RELEASE_NOTES, release.releaseNotes)
            putExtra(EXTRA_RELEASE_URL, release.releaseUrl)
            if (release.apkDownloadUrl != null) {
                putExtra(EXTRA_APK_DOWNLOAD_URL, release.apkDownloadUrl)
            }
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            2001,
            openDialogIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val downloadIntent = Intent(Intent.ACTION_VIEW, Uri.parse(release.apkDownloadUrl ?: release.releaseUrl))
        val downloadPendingIntent = PendingIntent.getActivity(
            context,
            2002,
            downloadIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val downloadAction = Notification.Action.Builder(
            null,
            context.getString(R.string.update_action_download),
            downloadPendingIntent
        ).build()

        val notification = createNotificationBuilder(context)
            .setContentTitle(title)
            .setContentText(transition)
            .setStyle(
                Notification.BigTextStyle()
                    .setBigContentTitle("$title • $transition")
                    .bigText(bigText)
            )
            .setContentIntent(contentPendingIntent)
            .addAction(downloadAction)
            .setAutoCancel(true)
            .build()

        try {
            nm.notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    private fun postUpToDateNotification(
        context: Context,
        currentVersion: String,
        currentReleaseNotes: String?,
    ) {
        if (!canPostNotifications(context)) return
        val nm = ensureChannel(context) ?: return

        val title = context.getString(R.string.update_notif_up_to_date_title)
        val summary = context.getString(R.string.update_notif_up_to_date_text, currentVersion)
        val bigText = if (!currentReleaseNotes.isNullOrBlank()) {
            val notesHeader = context.getString(R.string.update_whats_new)
            "$summary\n\n$notesHeader (v$currentVersion):\n$currentReleaseNotes"
        } else {
            summary
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            2003,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = createNotificationBuilder(context)
            .setContentTitle(title)
            .setContentText(summary)
            .setStyle(
                Notification.BigTextStyle()
                    .setBigContentTitle(title)
                    .bigText(bigText)
            )
            .setContentIntent(contentPendingIntent)
            .setAutoCancel(true)
            .build()

        try {
            nm.notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    private fun postCheckFailedNotification(context: Context, currentVersion: String) {
        if (!canPostNotifications(context)) return
        val nm = ensureChannel(context) ?: return

        val title = context.getString(R.string.update_check_error_title)
        val desc = context.getString(R.string.update_check_error_notif_text, currentVersion)

        val notification = createNotificationBuilder(context)
            .setContentTitle(title)
            .setContentText(desc)
            .setStyle(Notification.BigTextStyle().bigText(desc))
            .setAutoCancel(true)
            .build()

        try {
            nm.notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }
}

class UpdateCheckJobService : JobService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        AppContextHolder.appContext = applicationContext
        val freq = Preferences.updateCheckFrequency.get()
        if (freq == UpdateCheckFrequency.MANUAL) {
            return false
        }
        activeJob = serviceScope.launch {
            try {
                AppUpdateManager.checkForUpdates(applicationContext, isManual = false)
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        activeJob?.cancel()
        return true
    }
}

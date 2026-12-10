package com.loopvid.tv.updater

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

/** Downloads newer GitHub releases and hands them to Android's package installer. */
internal class AppUpdater(private val activity: Activity) {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var closed = false

    fun checkForUpdate() {
        executor.execute {
            try {
                val installedVersion = installedPackageInfo(0).versionName ?: "0"
                val release = fetchLatestRelease()
                if (!ReleaseVersion.isNewer(release.tagName, installedVersion)) {
                    Log.i(TAG, "Installed version $installedVersion is current (${release.tagName}).")
                    return@execute
                }

                Log.i(TAG, "Downloading update ${release.tagName}; installed version is $installedVersion.")
                val apk = downloadApk(release)
                validateApk(apk, installedVersion)
                mainHandler.post {
                    if (!closed) offerInstallation(apk)
                }
            } catch (error: Exception) {
                if (!closed) Log.w(TAG, "Update check failed; continuing normal playback.", error)
            }
        }
    }

    fun close() {
        closed = true
        executor.shutdownNow()
        mainHandler.removeCallbacksAndMessages(null)
    }

    private fun fetchLatestRelease(): LatestRelease {
        val connection = openConnection(LATEST_RELEASE_URL)
        try {
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            val response = if (connection.responseCode in 200..299) {
                connection.inputStream.bufferedReader().use { it.readText() }
            } else {
                throw IOException("GitHub returned HTTP ${connection.responseCode} for the latest release.")
            }
            val json = JSONObject(response)
            val assets = json.getJSONArray("assets")
            for (index in 0 until assets.length()) {
                val asset = assets.getJSONObject(index)
                if (asset.optString("name") != RELEASE_APK_NAME) continue
                val digest = asset.optString("digest")
                return LatestRelease(
                    tagName = json.getString("tag_name"),
                    downloadUrl = asset.getString("browser_download_url"),
                    sha256 = digest.takeIf { it.startsWith("sha256:") }?.substringAfter("sha256:"),
                )
            }
            throw IOException("Latest release does not contain $RELEASE_APK_NAME.")
        } finally {
            connection.disconnect()
        }
    }

    private fun downloadApk(release: LatestRelease): File {
        require(URL(release.downloadUrl).protocol == "https") { "APK download must use HTTPS." }
        val safeVersion = release.tagName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val directory = File(activity.cacheDir, "updates").apply { mkdirs() }
        val output = File(directory, "loopvid-$safeVersion.apk")
        if (output.isFile && release.sha256 != null && sha256(output).equals(release.sha256, true)) {
            return output
        }

        val temporary = File(directory, "$output.name.download")
        val connection = openConnection(release.downloadUrl)
        try {
            if (connection.responseCode !in 200..299) {
                throw IOException("APK download returned HTTP ${connection.responseCode}.")
            }
            connection.inputStream.use { input ->
                FileOutputStream(temporary, false).use { fileOutput ->
                    input.copyTo(fileOutput)
                }
            }
            if (temporary.length() == 0L) throw IOException("Downloaded APK is empty.")
            if (release.sha256 != null && !sha256(temporary).equals(release.sha256, true)) {
                throw IOException("Downloaded APK failed its SHA-256 integrity check.")
            }
            output.delete()
            if (!temporary.renameTo(output)) throw IOException("Could not store the downloaded APK.")
            return output
        } catch (error: Exception) {
            temporary.delete()
            throw error
        } finally {
            connection.disconnect()
        }
    }

    private fun validateApk(apk: File, installedVersion: String) {
        val archive = archivePackageInfo(apk, signingFlags())
        check(archive.packageName == packageName()) { "Downloaded APK has the wrong application ID." }
        check(ReleaseVersion.isNewer(archive.versionName ?: "", installedVersion)) {
            "Downloaded APK version is not newer than the installed version."
        }
        check(signatures(installedPackageInfo(signingFlags())) == signatures(archive)) {
            "Downloaded APK is not signed by the installed app's signing key."
        }
    }

    private fun offerInstallation(apk: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !activity.packageManager.canRequestPackageInstalls()
        ) {
            Log.i(TAG, "Android requires permission to install unknown apps; opening its settings screen.")
            startSystemActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${activity.packageName}"),
                ),
            )
            return
        }

        val uri = FileProvider.getUriForFile(
            activity,
            "${activity.packageName}.fileprovider",
            apk,
        )
        val install = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        Log.i(TAG, "Opening Android's installer for the downloaded update.")
        startSystemActivity(install)
    }

    private fun startSystemActivity(intent: Intent) {
        try {
            activity.startActivity(intent)
        } catch (error: ActivityNotFoundException) {
            Log.w(TAG, "This TV does not provide the required system installer screen.", error)
        }
    }

    private fun openConnection(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Loopvid-Android/${installedPackageInfo(0).versionName}")
        }

    @Suppress("DEPRECATION")
    private fun signingFlags(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        PackageManager.GET_SIGNING_CERTIFICATES
    } else {
        PackageManager.GET_SIGNATURES
    }

    @Suppress("DEPRECATION")
    private fun installedPackageInfo(flags: Int): PackageInfo =
        activity.packageManager.getPackageInfo(activity.packageName, flags)

    @Suppress("DEPRECATION")
    private fun archivePackageInfo(apk: File, flags: Int): PackageInfo =
        activity.packageManager.getPackageArchiveInfo(apk.absolutePath, flags)
            ?: throw IOException("Android could not read the downloaded APK.")

    @Suppress("DEPRECATION")
    private fun signatures(info: PackageInfo): Set<Signature> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        info.signingInfo?.apkContentsSigners?.toSet().orEmpty()
    } else {
        info.signatures?.toSet().orEmpty()
    }

    private fun packageName(): String = activity.packageName

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private data class LatestRelease(
        val tagName: String,
        val downloadUrl: String,
        val sha256: String?,
    )

    private companion object {
        const val TAG = "LoopvidUpdater"
        const val LATEST_RELEASE_URL = "https://api.github.com/repos/nails808/vidloop/releases/latest"
        const val RELEASE_APK_NAME = "app-release.apk"
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    }
}

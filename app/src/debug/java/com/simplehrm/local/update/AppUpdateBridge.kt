package com.simplehrm.local.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.simplehrm.local.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

private const val UPDATE_INFO_URL =
    "https://github.com/donyjoseph1990/SimpleHRM/releases/latest/download/update-info.json"
private const val ALLOWED_RELEASE_PREFIX =
    "https://github.com/donyjoseph1990/SimpleHRM/releases/"
private const val MAX_APK_BYTES = 150L * 1024L * 1024L
private const val MAX_REDIRECTS = 5
private const val UPDATES_DIR = "updates"
private const val APK_FILE_NAME = "simplehrm-update.apk"

private data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val notes: String
)

private sealed interface UpdateUiState {
    data object Hidden : UpdateUiState
    data class Available(val info: UpdateInfo) : UpdateUiState
    data class Downloading(val info: UpdateInfo, val progress: Float?) : UpdateUiState
    data class ReadyToInstall(val info: UpdateInfo, val apkFile: File, val needsPermission: Boolean) : UpdateUiState
    data class Error(val info: UpdateInfo, val message: String) : UpdateUiState
}

@Composable
fun AppUpdateHost() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<UpdateUiState>(UpdateUiState.Hidden) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            File(context.cacheDir, UPDATES_DIR).deleteRecursively()
        }
        val latest = runCatching { fetchLatestUpdateInfo(UPDATE_INFO_URL) }.getOrNull()
        if (latest != null && latest.versionCode > BuildConfig.VERSION_CODE) {
            state = UpdateUiState.Available(latest)
        }
    }

    fun tryLaunchInstaller(info: UpdateInfo, apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            state = UpdateUiState.ReadyToInstall(info, apkFile, needsPermission = true)
            return
        }
        val installResult = launchApkInstaller(context, apkFile)
        if (installResult.isFailure) {
            state = UpdateUiState.Error(
                info = info,
                message = installResult.exceptionOrNull()?.message ?: "Unable to open installer."
            )
        } else {
            state = UpdateUiState.ReadyToInstall(info, apkFile, needsPermission = false)
        }
    }

    when (val current = state) {
        UpdateUiState.Hidden -> Unit

        is UpdateUiState.Available -> {
            AlertDialog(
                onDismissRequest = { state = UpdateUiState.Hidden },
                title = { Text("Update Available") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "New version ${current.info.versionName} (current: ${BuildConfig.VERSION_NAME})",
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (current.info.notes.isNotBlank()) {
                            Text(
                                text = current.info.notes,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val info = current.info
                            state = UpdateUiState.Downloading(info, progress = null)
                            scope.launch {
                                val result = downloadAndVerifyApk(
                                    context = context.applicationContext,
                                    info = info,
                                    onProgress = { progress ->
                                        state = UpdateUiState.Downloading(info, progress)
                                    }
                                )
                                result.onSuccess { apkFile ->
                                    tryLaunchInstaller(info, apkFile)
                                }.onFailure { err ->
                                    state = UpdateUiState.Error(
                                        info = info,
                                        message = err.message ?: "Download failed."
                                    )
                                }
                            }
                        }
                    ) {
                        Text("Update Now")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { state = UpdateUiState.Hidden }) {
                        Text("Later")
                    }
                }
            )
        }

        is UpdateUiState.Downloading -> {
            val pctText = current.progress?.let { "${(it * 100).toInt()}%" } ?: "Starting..."
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Downloading v${current.info.versionName}") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (current.progress != null) {
                            LinearProgressIndicator(
                                progress = { current.progress },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        Text(
                            text = pctText,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                },
                confirmButton = {}
            )
        }

        is UpdateUiState.ReadyToInstall -> {
            AlertDialog(
                onDismissRequest = { state = UpdateUiState.Hidden },
                title = {
                    Text(
                        if (current.needsPermission) "Allow App Install" else "Ready to Install"
                    )
                },
                text = {
                    Text(
                        if (current.needsPermission) {
                            "Enable \"Install unknown apps\" for Simple HRM in Settings, then return and tap Install."
                        } else {
                            "Version ${current.info.versionName} is downloaded and verified. Tap Install if the installer closed."
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (current.needsPermission) {
                                openUnknownSourcesSettings(context)
                                state = current.copy(needsPermission = false)
                            } else {
                                tryLaunchInstaller(current.info, current.apkFile)
                            }
                        }
                    ) {
                        Text(if (current.needsPermission) "Open Settings" else "Install")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { state = UpdateUiState.Hidden }) {
                        Text("Close")
                    }
                }
            )
        }

        is UpdateUiState.Error -> {
            AlertDialog(
                onDismissRequest = { state = UpdateUiState.Hidden },
                title = { Text("Update Failed") },
                text = {
                    Text(
                        text = current.message,
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    Button(onClick = { state = UpdateUiState.Available(current.info) }) {
                        Text("Retry")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { state = UpdateUiState.Hidden }) {
                        Text("Close")
                    }
                }
            )
        }
    }
}

private suspend fun fetchLatestUpdateInfo(urlString: String): UpdateInfo? =
    withContext(Dispatchers.IO) {
        val conn = openHttpsWithRedirects(urlString) ?: return@withContext null
        try {
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (body.length > 64_000) return@withContext null
            val json = JSONObject(body)
            val versionCode = json.optInt("versionCode", 0)
            val versionName = json.optString("versionName", "").trim()
            val apkUrl = json.optString("apkUrl", "").trim()
            val sha256 = json.optString("sha256", "").trim().lowercase()
            val notes = json.optString("notes", "").trim()

            if (versionCode <= 0 || versionName.isEmpty() || !apkUrl.startsWith(ALLOWED_RELEASE_PREFIX)) {
                return@withContext null
            }
            UpdateInfo(
                versionCode = versionCode,
                versionName = versionName,
                apkUrl = apkUrl,
                sha256 = sha256,
                notes = notes
            )
        } finally {
            conn.disconnect()
        }
    }

private suspend fun downloadAndVerifyApk(
    context: Context,
    info: UpdateInfo,
    onProgress: (Float?) -> Unit
): Result<File> = withContext(Dispatchers.IO) {
    runCatching {
        if (!info.apkUrl.startsWith(ALLOWED_RELEASE_PREFIX)) {
            throw IOException("Blocked untrusted download URL.")
        }
        val updatesDir = File(context.cacheDir, UPDATES_DIR).apply {
            if (!exists() && !mkdirs()) {
                throw IOException("Unable to create update cache folder.")
            }
        }
        val partFile = File(updatesDir, "$APK_FILE_NAME.part")
        val targetFile = File(updatesDir, APK_FILE_NAME)
        partFile.delete()

        val conn = openHttpsWithRedirects(info.apkUrl)
            ?: throw IOException("Could not download APK from GitHub Release.")
        try {
            val totalLength = conn.contentLengthLong
            if (totalLength > MAX_APK_BYTES) {
                throw IOException("APK exceeds maximum allowed size.")
            }
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            var lastPercent = -1

            conn.inputStream.use { input ->
                partFile.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        downloaded += read
                        if (downloaded > MAX_APK_BYTES) {
                            throw IOException("APK exceeds maximum allowed size.")
                        }
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)

                        if (totalLength > 0L) {
                            val percent = ((downloaded * 100L) / totalLength).toInt().coerceIn(0, 100)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                val ratio = percent / 100f
                                withContext(Dispatchers.Main) {
                                    onProgress(ratio)
                                }
                            }
                        }
                    }
                    output.flush()
                }
            }

            if (downloaded == 0L) {
                throw IOException("Downloaded file is empty.")
            }

            if (info.sha256.isNotEmpty()) {
                val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actualHash.equals(info.sha256, ignoreCase = true)) {
                    throw IOException("APK checksum verification failed.")
                }
            }

            targetFile.delete()
            if (!partFile.renameTo(targetFile)) {
                throw IOException("Unable to finalize downloaded APK.")
            }
            targetFile
        } catch (e: Exception) {
            partFile.delete()
            throw e
        } finally {
            conn.disconnect()
        }
    }
}

private fun openHttpsWithRedirects(startUrl: String): HttpURLConnection? {
    var currentUrl = startUrl
    repeat(MAX_REDIRECTS + 1) {
        if (!currentUrl.startsWith("https://")) return null
        val conn = (URL(currentUrl).openConnection() as? HttpURLConnection) ?: return null
        conn.instanceFollowRedirects = false
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.setRequestProperty("Cache-Control", "no-cache")
        conn.setRequestProperty("User-Agent", "SimpleHRM-Updater/${BuildConfig.VERSION_NAME}")
        val code = conn.responseCode
        when (code) {
            HttpURLConnection.HTTP_OK -> return conn
            HttpURLConnection.HTTP_MOVED_PERM,
            HttpURLConnection.HTTP_MOVED_TEMP,
            HttpURLConnection.HTTP_SEE_OTHER,
            307,
            308 -> {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) return null
                currentUrl = URL(URL(currentUrl), location).toString()
            }
            else -> {
                conn.disconnect()
                return null
            }
        }
    }
    return null
}

private fun openUnknownSourcesSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}

private fun launchApkInstaller(context: Context, apkFile: File): Result<Unit> = runCatching {
    val authority = "${context.packageName}.fileprovider"
    val apkUri = FileProvider.getUriForFile(context, authority, apkFile)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(apkUri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}

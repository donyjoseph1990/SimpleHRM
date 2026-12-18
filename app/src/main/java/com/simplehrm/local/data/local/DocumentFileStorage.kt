package com.simplehrm.local.data.local

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID

data class StoredDocumentFile(
    val relativePath: String,
    val originalFileName: String,
    val mimeType: String
)

object DocumentFileStorage {

    private const val ROOT_FOLDER = "documents"
    private const val FILE_PROVIDER_SUFFIX = ".fileprovider"
    private const val MAX_FILE_SIZE_BYTES = 25L * 1024L * 1024L

    fun getDocumentsRootDir(context: Context): File {
        return File(context.filesDir, ROOT_FOLDER).apply {
            if (!exists()) mkdirs()
        }
    }

    fun resolveSafeFile(context: Context, relativePath: String?): File? {
        val rawPath = relativePath?.trim().orEmpty()
        if (rawPath.isEmpty() ||
            rawPath.startsWith("/") ||
            rawPath.contains("\\") ||
            rawPath.contains('\u0000')
        ) {
            return null
        }

        val rootDir = getDocumentsRootDir(context)
        val rootPath = runCatching { rootDir.canonicalPath }.getOrNull() ?: return null
        val targetFile = runCatching { File(rootDir, rawPath).canonicalFile }.getOrNull() ?: return null
        val prefix = if (rootPath.endsWith(File.separator)) rootPath else rootPath + File.separator

        return targetFile.takeIf { it.path.startsWith(prefix) }
    }

    suspend fun importFromUri(
        context: Context,
        sourceUri: Uri,
        ownerType: DocumentOwnerType
    ): StoredDocumentFile = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val resolver = appContext.contentResolver

        val originalName = sanitizeDisplayName(queryDisplayName(appContext, sourceUri))
        val extFromName = originalName
            .substringAfterLast('.', missingDelimiterValue = "")
            .lowercase(Locale.ROOT)
            .filter { it.isLetterOrDigit() }
            .take(10)

        val detectedMime = resolver.getType(sourceUri)?.takeIf { it.isNotBlank() }
            ?: extFromName.takeIf { it.isNotEmpty() }
                ?.let { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }
            ?: "application/octet-stream"

        val extFromMime = MimeTypeMap.getSingleton()
            .getExtensionFromMimeType(detectedMime)
            ?.lowercase(Locale.ROOT)
            ?.filter { it.isLetterOrDigit() }
            ?.take(10)

        val finalExt = extFromMime?.takeIf { it.isNotEmpty() } ?: extFromName
        val extSuffix = if (finalExt.isNotEmpty()) ".$finalExt" else ""

        val subFolder = ownerType.name.lowercase(Locale.ROOT)
        val rootDir = getDocumentsRootDir(appContext)
        val ownerDir = File(rootDir, subFolder)
        if (!ownerDir.exists() && !ownerDir.mkdirs()) {
            throw IOException("Unable to create document storage folder.")
        }

        val storedFileName = "${UUID.randomUUID().toString().replace("-", "")}$extSuffix"
        val relativePath = "$subFolder/$storedFileName"
        val targetFile = resolveSafeFile(appContext, relativePath)
            ?: throw IOException("Invalid document storage path.")

        try {
            resolver.openInputStream(sourceUri)?.use { input ->
                targetFile.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var totalBytes = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        totalBytes += read
                        if (totalBytes > MAX_FILE_SIZE_BYTES) {
                            throw IOException("File exceeds the 25 MB limit.")
                        }
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            } ?: throw IOException("Unable to open the selected file.")
        } catch (e: Exception) {
            targetFile.delete()
            throw e
        }

        StoredDocumentFile(
            relativePath = relativePath,
            originalFileName = originalName,
            mimeType = detectedMime
        )
    }

    fun deleteFile(context: Context, relativePath: String?): Boolean {
        val file = resolveSafeFile(context, relativePath) ?: return false
        return if (file.exists()) file.delete() else false
    }

    fun buildViewIntent(
        context: Context,
        relativePath: String,
        mimeType: String?
    ): Intent? {
        val file = resolveSafeFile(context, relativePath) ?: return null
        if (!file.exists() || !file.isFile) return null

        val authority = "${context.packageName}$FILE_PROVIDER_SUFFIX"
        val contentUri = FileProvider.getUriForFile(context, authority, file)
        val resolvedMime = mimeType?.takeIf { it.isNotBlank() } ?: "*/*"

        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, resolvedMime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun openDocument(
        context: Context,
        relativePath: String,
        mimeType: String?
    ): Result<Unit> {
        val intent = buildViewIntent(context, relativePath, mimeType)
            ?: return Result.failure(IOException("Document file not found."))
        return runCatching {
            context.startActivity(intent)
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
            }
        }.getOrNull()
    }

    private fun sanitizeDisplayName(rawName: String?): String {
        val cleaned = rawName
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.replace(Regex("[\\p{Cntrl}]"), "")
            ?.trim()
            .orEmpty()
        return cleaned.take(120).ifEmpty { "document" }
    }
}

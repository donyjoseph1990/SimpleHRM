package com.simplehrm.local.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.FileProvider
import com.simplehrm.local.cloud.ApiResult
import com.simplehrm.local.cloud.CloudDocument
import com.simplehrm.local.cloud.CloudPdfApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale

internal object DocPdfHelper {
    const val MAX_PDF_BYTES = 5L * 1024L * 1024L
    private const val PREFS = "simplehrm_doc_uris"
    data class PickedPdf(val uri: Uri, val name: String, val sizeBytes: Long)

    fun validatePdf(context: Context, uri: Uri): Result<PickedPdf> = runCatching {
        val r = context.contentResolver
        try { r.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
        var name = "document.pdf"; var repSize = -1L
        r.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val si = c.getColumnIndex(OpenableColumns.SIZE)
                if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni).trim().ifBlank { name }
                if (si >= 0 && !c.isNull(si)) repSize = c.getLong(si)
            }
        }
        val mime = r.getType(uri).orEmpty().lowercase(Locale.US)
        if (mime != "application/pdf" && !name.lowercase(Locale.US).endsWith(".pdf")) error("Only PDF files are allowed.")
        if (repSize > MAX_PDF_BYTES) error("PDF size must not exceed 5 MB.")
        val hdr = ByteArray(5); var total = 0L; var hr = 0; val buf = ByteArray(16 * 1024)
        r.openInputStream(uri)?.use { inp ->
            while (true) {
                val n = inp.read(buf); if (n < 0) break
                if (hr < 5) { val k = minOf(n, 5 - hr); System.arraycopy(buf, 0, hdr, hr, k); hr += k }
                total += n; if (total > MAX_PDF_BYTES) error("PDF size must not exceed 5 MB.")
            }
        } ?: error("Could not open selected file.")
        if (total == 0L) error("Selected PDF file is empty.")
        if (hr < 5 || String(hdr, Charsets.US_ASCII) != "%PDF-") error("Selected file is not a valid PDF.")
        PickedPdf(uri, if (name.lowercase(Locale.US).endsWith(".pdf")) name else "$name.pdf", total)
    }

    suspend fun readPdfBytes(context: Context, uri: Uri): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            val out = ByteArrayOutputStream(); val buf = ByteArray(32 * 1024); var total = 0L
            context.contentResolver.openInputStream(uri)?.use { inp ->
                while (true) {
                    val n = inp.read(buf); if (n < 0) break
                    total += n; if (total > MAX_PDF_BYTES) error("PDF size must not exceed 5 MB.")
                    out.write(buf, 0, n)
                }
            } ?: error("Could not read selected PDF.")
            val bytes = out.toByteArray()
            if (bytes.size < 5 || String(bytes, 0, 5, Charsets.US_ASCII) != "%PDF-") error("Selected file is not a valid PDF.")
            bytes
        }
    }

    fun formatSize(bytes: Long): String =
        if (bytes >= 1024L * 1024L) String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
        else String.format(Locale.US, "%d KB", maxOf(1L, bytes / 1024L))

    private fun cacheDir(context: Context): File = File(context.cacheDir, "cloud_docs").apply { mkdirs() }
    fun cachedFile(context: Context, doc: CloudDocument): File = File(cacheDir(context), "doc_${doc.id}_${doc.updatedAtMillis}.pdf")
    fun removeCache(context: Context, docId: Long) { cacheDir(context).listFiles()?.filter { it.name.startsWith("doc_${docId}_") }?.forEach { it.delete() } }
    fun saveBytesToCache(context: Context, doc: CloudDocument, bytes: ByteArray): File { removeCache(context, doc.id); return cachedFile(context, doc).apply { writeBytes(bytes) } }
    fun openPdfFile(context: Context, file: File): Result<Unit> = runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(Intent(Intent.ACTION_VIEW).apply { setDataAndType(uri, "application/pdf"); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) })
    }
    fun saveUri(context: Context, docId: Long, uri: Uri) { context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("doc_$docId", uri.toString()).apply() }
    fun loadUri(context: Context, docId: Long): Uri? = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("doc_$docId", null)?.let { runCatching { Uri.parse(it) }.getOrNull() }
    fun removeUri(context: Context, docId: Long) { context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("doc_$docId").apply() }
}

@Composable
internal fun PdfAttachRow(doc: CloudDocument, token: String) {
    val fileName = doc.originalFileName ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember(doc.id) { mutableStateOf(false) }
    val localUri = remember(doc.id, doc.updatedAtMillis) { DocPdfHelper.loadUri(context, doc.id) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text("PDF: $fileName", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        TextButton(enabled = !loading, onClick = {
            val cached = DocPdfHelper.cachedFile(context, doc)
            if (cached.exists() && cached.length() > 0L) {
                DocPdfHelper.openPdfFile(context, cached).onFailure { Toast.makeText(context, "No PDF viewer app found.", Toast.LENGTH_SHORT).show() }
                return@TextButton
            }
            loading = true
            scope.launch {
                DocPdfHelper.removeCache(context, doc.id)
                when (val r = CloudPdfApi.downloadPdf(token, doc.id, cached)) {
                    is ApiResult.Ok -> DocPdfHelper.openPdfFile(context, r.data).onFailure { Toast.makeText(context, "No PDF viewer app found.", Toast.LENGTH_SHORT).show() }
                    is ApiResult.Err -> {
                        val openedLocal = localUri != null && runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW).apply { setDataAndType(localUri, "application/pdf"); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) })
                        }.isSuccess
                        if (!openedLocal) Toast.makeText(context, r.message, Toast.LENGTH_SHORT).show()
                    }
                }
                loading = false
            }
        }) { Text(if (loading) "Loading..." else "Open PDF") }
    }
}

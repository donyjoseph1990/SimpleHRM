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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import com.simplehrm.local.cloud.CloudDocument
import java.util.Locale

internal object DocPdfHelper {
    const val MAX_PDF_BYTES = 5L * 1024L * 1024L
    private const val PREFS = "simplehrm_doc_uris"

    data class PickedPdf(val uri: Uri, val name: String, val sizeBytes: Long)

    fun validatePdf(context: Context, uri: Uri): Result<PickedPdf> = runCatching {
        val resolver = context.contentResolver
        try { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
        var displayName = "document.pdf"
        var reportedSize = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val si = c.getColumnIndex(OpenableColumns.SIZE)
                if (ni >= 0 && !c.isNull(ni)) displayName = c.getString(ni).trim().ifBlank { displayName }
                if (si >= 0 && !c.isNull(si)) reportedSize = c.getLong(si)
            }
        }
        val mime = resolver.getType(uri).orEmpty().lowercase(Locale.US)
        if (mime != "application/pdf" && !displayName.lowercase(Locale.US).endsWith(".pdf")) {
            error("Only PDF files are allowed.")
        }
        if (reportedSize > MAX_PDF_BYTES) error("PDF size must not exceed 5 MB.")
        val hdr = ByteArray(5)
        var total = 0L
        var hdrRead = 0
        val buf = ByteArray(16 * 1024)
        resolver.openInputStream(uri)?.use { inp ->
            while (true) {
                val n = inp.read(buf)
                if (n < 0) break
                if (hdrRead < 5) {
                    val copy = minOf(n, 5 - hdrRead)
                    System.arraycopy(buf, 0, hdr, hdrRead, copy)
                    hdrRead += copy
                }
                total += n
                if (total > MAX_PDF_BYTES) error("PDF size must not exceed 5 MB.")
            }
        } ?: error("Could not open selected file.")
        if (total == 0L) error("Selected PDF file is empty.")
        if (hdrRead < 5 || String(hdr, Charsets.US_ASCII) != "%PDF-") error("Selected file is not a valid PDF.")
        val safeName = if (displayName.lowercase(Locale.US).endsWith(".pdf")) displayName else "$displayName.pdf"
        PickedPdf(uri, safeName, total)
    }

    fun formatSize(bytes: Long): String =
        if (bytes >= 1024L * 1024L) String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
        else String.format(Locale.US, "%d KB", maxOf(1L, bytes / 1024L))

    fun saveUri(context: Context, docId: Long, uri: Uri) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString("doc_$docId", uri.toString()).apply()
    }

    fun loadUri(context: Context, docId: Long): Uri? =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("doc_$docId", null)?.let { runCatching { Uri.parse(it) }.getOrNull() }

    fun removeUri(context: Context, docId: Long) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove("doc_$docId").apply()
    }
}

@Composable
internal fun PdfAttachRow(doc: CloudDocument) {
    val fileName = doc.originalFileName ?: return
    val context = LocalContext.current
    val localUri = remember(doc.id, doc.updatedAtMillis) { DocPdfHelper.loadUri(context, doc.id) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text("PDF: $fileName", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (localUri != null) {
            TextButton(onClick = {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(localUri, "application/pdf")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    })
                } catch (_: Exception) {
                    Toast.makeText(context, "Could not open PDF on this device.", Toast.LENGTH_SHORT).show()
                }
            }) { Text("Open PDF") }
        }
    }
}

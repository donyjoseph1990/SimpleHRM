package com.simplehrm.local.cloud

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder

object CloudPdfApi {
    private const val MAX_BYTES = 5L * 1024L * 1024L

    suspend fun uploadPdf(
        token: String, docId: Long, fileName: String, bytes: ByteArray
    ): ApiResult<CloudDocument> = withContext(Dispatchers.IO) {
        if (bytes.size < 5 || bytes.size.toLong() > MAX_BYTES) {
            return@withContext ApiResult.Err("PDF size must be between 5 bytes and 5 MB.")
        }
        val t0 = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        try {
            val enc = URLEncoder.encode(fileName, "UTF-8")
            conn = (URL("${CloudApi.BASE_URL}/api/documents/$docId/file?name=$enc").openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                connectTimeout = 15000
                readTimeout = 45000
                doOutput = true
                setFixedLengthStreamingMode(bytes.size)
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/pdf")
                outputStream.use { it.write(bytes) }
            }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val json = if (text.isNotBlank()) JSONObject(text) else JSONObject()
            if (code in 200..299 && json.optBoolean("ok", true)) {
                ApiResult.Ok(CloudParsers.document(json.getJSONObject("document")))
            } else {
                ApiResult.Err(errText(json, code), code)
            }
        } catch (_: SocketTimeoutException) {
            ApiResult.Err("PDF upload timed out. Check internet & retry.")
        } catch (e: Exception) {
            ApiResult.Err(e.message ?: "PDF upload failed.")
        } finally {
            CloudApi.lastLatencyMs = System.currentTimeMillis() - t0
            conn?.disconnect()
        }
    }

    suspend fun deletePdf(token: String, docId: Long): ApiResult<Unit> = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        try {
            conn = (URL("${CloudApi.BASE_URL}/api/documents/$docId/file").openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
                connectTimeout = 15000
                readTimeout = 20000
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val json = if (text.isNotBlank()) JSONObject(text) else JSONObject()
            if (code in 200..299 && json.optBoolean("ok", true)) ApiResult.Ok(Unit)
            else ApiResult.Err(errText(json, code), code)
        } catch (e: Exception) {
            ApiResult.Err(e.message ?: "Failed to remove PDF.")
        } finally {
            CloudApi.lastLatencyMs = System.currentTimeMillis() - t0
            conn?.disconnect()
        }
    }

    suspend fun downloadPdf(
        token: String, docId: Long, targetFile: File
    ): ApiResult<File> = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        val tmp = File(targetFile.parentFile, "${targetFile.name}.tmp")
        try {
            targetFile.parentFile?.mkdirs()
            if (tmp.exists()) tmp.delete()
            conn = (URL("${CloudApi.BASE_URL}/api/documents/$docId/file").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15000
                readTimeout = 45000
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/pdf, application/json")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                val text = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val json = try { if (text.isNotBlank()) JSONObject(text) else JSONObject() } catch (_: Exception) { JSONObject() }
                return@withContext ApiResult.Err(errText(json, code), code)
            }
            val hdr = ByteArray(5)
            var hdrRead = 0
            var total = 0L
            val buf = ByteArray(32 * 1024)
            BufferedInputStream(conn.inputStream, 32 * 1024).use { inp ->
                BufferedOutputStream(FileOutputStream(tmp), 32 * 1024).use { out ->
                    while (true) {
                        val n = inp.read(buf)
                        if (n < 0) break
                        if (hdrRead < 5) {
                            val c = minOf(n, 5 - hdrRead)
                            System.arraycopy(buf, 0, hdr, hdrRead, c)
                            hdrRead += c
                        }
                        total += n
                        if (total > MAX_BYTES) throw IllegalStateException("PDF exceeds 5 MB limit.")
                        out.write(buf, 0, n)
                    }
                }
            }
            if (hdrRead < 5 || String(hdr, Charsets.US_ASCII) != "%PDF-") {
                tmp.delete()
                return@withContext ApiResult.Err("Downloaded file is not a valid PDF.")
            }
            if (targetFile.exists()) targetFile.delete()
            if (!tmp.renameTo(targetFile)) { tmp.copyTo(targetFile, overwrite = true); tmp.delete() }
            ApiResult.Ok(targetFile)
        } catch (_: SocketTimeoutException) {
            tmp.delete()
            ApiResult.Err("PDF download timed out. Retry.")
        } catch (e: Exception) {
            tmp.delete()
            ApiResult.Err(e.message ?: "PDF download failed.")
        } finally {
            CloudApi.lastLatencyMs = System.currentTimeMillis() - t0
            conn?.disconnect()
        }
    }

    private fun errText(j: JSONObject, code: Int): String =
        if (j.has("error") && !j.isNull("error")) j.optString("error") else "HTTP $code"
}

package com.simplehrm.local.update

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

internal object FastApkDownloader {
    private const val STREAMS = 4
    private const val BUF_SIZE = 64 * 1024
    private const val MIN_PARALLEL_BYTES = 512L * 1024L

    private data class Probe(val url: String, val total: Long, val rangeOk: Boolean)

    fun downloadAndVerify(
        startUrl: String,
        expectedSha256: String,
        maxBytes: Long,
        maxRedirects: Int,
        userAgent: String,
        partFile: File,
        targetFile: File,
        onProgress: (Float?) -> Unit
    ): File {
        if (partFile.exists()) partFile.delete()
        onProgress(null)
        val probe = probe(startUrl, maxRedirects, userAgent)
        if (probe.total > maxBytes) throw IOException("APK exceeds max allowed size.")
        try {
            if (probe.rangeOk && probe.total >= MIN_PARALLEL_BYTES) {
                try {
                    downloadParallel(probe.url, probe.total, maxRedirects, userAgent, partFile, onProgress)
                } catch (e: Exception) {
                    if (Thread.currentThread().isInterrupted) throw e
                    partFile.delete()
                    downloadSingle(startUrl, maxBytes, maxRedirects, userAgent, partFile, onProgress)
                }
            } else {
                downloadSingle(startUrl, maxBytes, maxRedirects, userAgent, partFile, onProgress)
            }
            val len = partFile.length()
            if (len !in 1L..maxBytes) throw IOException("Invalid downloaded APK size.")
            if (expectedSha256.isNotBlank()) {
                val actual = sha256(partFile)
                if (!actual.equals(expectedSha256, ignoreCase = true)) {
                    throw IOException("SHA-256 verification failed.")
                }
            }
            if (targetFile.exists()) targetFile.delete()
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }
            return targetFile
        } catch (e: Exception) {
            partFile.delete()
            throw e
        }
    }

    private fun openHttps(startUrl: String, maxRedirects: Int, userAgent: String, rangeHeader: String?): Pair<String, HttpURLConnection> {
        var cur = startUrl
        for (i in 0..maxRedirects) {
            if (!cur.startsWith("https://")) throw IOException("Blocked non-HTTPS URL.")
            val conn = (URL(cur).openConnection() as? HttpURLConnection) ?: throw IOException("Invalid HTTP connection.")
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("Cache-Control", "no-cache")
            conn.setRequestProperty("Accept-Encoding", "identity")
            conn.setRequestProperty("User-Agent", userAgent)
            if (rangeHeader != null) conn.setRequestProperty("Range", rangeHeader)
            val code = conn.responseCode
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IOException("Empty redirect location.")
                cur = URL(URL(cur), loc).toString()
                continue
            }
            return cur to conn
        }
        throw IOException("Too many redirects.")
    }

    private fun probe(startUrl: String, maxRedirects: Int, userAgent: String): Probe {
        val (finalUrl, conn) = openHttps(startUrl, maxRedirects, userAgent, "bytes=0-0")
        return try {
            val code = conn.responseCode
            when (code) {
                HttpURLConnection.HTTP_PARTIAL -> {
                    val total = conn.getHeaderField("Content-Range")?.substringAfter('/', "")?.trim()?.toLongOrNull() ?: -1L
                    Probe(finalUrl, total, total > 0L)
                }
                HttpURLConnection.HTTP_OK -> Probe(finalUrl, conn.contentLengthLong, false)
                else -> throw IOException("HTTP $code")
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun downloadParallel(
        url: String, total: Long, maxRedirects: Int, userAgent: String,
        partFile: File, onProgress: (Float?) -> Unit
    ) {
        RandomAccessFile(partFile, "rw").use { it.setLength(total) }
        val done = AtomicLong(0L)
        val failed = AtomicBoolean(false)
        val pool = Executors.newFixedThreadPool(STREAMS)
        val chunk = (total + STREAMS - 1L) / STREAMS
        try {
            val futures = (0 until STREAMS).mapNotNull { i ->
                val start = i * chunk
                if (start >= total) null
                else {
                    val end = minOf(total - 1L, start + chunk - 1L)
                    pool.submit { downloadRange(url, start, end, maxRedirects, userAgent, partFile, done, failed) }
                }
            }
            onProgress(0f)
            var lastPct = -1L
            while (futures.any { !it.isDone } && !failed.get()) {
                val cur = done.get()
                val pct = (cur * 100L) / total
                if (pct != lastPct) {
                    lastPct = pct
                    onProgress((cur.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                }
                Thread.sleep(120L)
            }
            futures.forEach { it.get() }
            if (partFile.length() != total || done.get() != total) throw IOException("Incomplete parallel download.")
            onProgress(1f)
        } catch (e: Exception) {
            failed.set(true)
            throw e
        } finally {
            pool.shutdownNow()
        }
    }

    private fun downloadRange(
        url: String, start: Long, end: Long, maxRedirects: Int, userAgent: String,
        partFile: File, done: AtomicLong, failed: AtomicBoolean
    ) {
        var pos = start
        var lastErr: Exception? = null
        for (attempt in 0..2) {
            if (failed.get()) return
            var conn: HttpURLConnection? = null
            try {
                val pair = openHttps(url, maxRedirects, userAgent, "bytes=$pos-$end")
                conn = pair.second
                if (conn.responseCode != HttpURLConnection.HTTP_PARTIAL) throw IOException("Expected 206, got ${conn.responseCode}")
                val buf = ByteArray(BUF_SIZE)
                RandomAccessFile(partFile, "rw").use { raf ->
                    raf.seek(pos)
                    BufferedInputStream(conn.inputStream, BUF_SIZE).use { inp ->
                        while (!failed.get()) {
                            val n = inp.read(buf)
                            if (n < 0) break
                            if (n == 0) continue
                            val allow = minOf(n.toLong(), end - pos + 1L).toInt()
                            if (allow <= 0) break
                            raf.write(buf, 0, allow)
                            pos += allow
                            done.addAndGet(allow.toLong())
                        }
                    }
                }
                if (pos > end) return
                throw IOException("Range ended early.")
            } catch (e: Exception) {
                lastErr = e
                if (attempt == 2) { failed.set(true); throw e }
            } finally {
                conn?.disconnect()
            }
        }
        failed.set(true)
        throw lastErr ?: IOException("Range failed.")
    }

    private fun downloadSingle(
        startUrl: String, maxBytes: Long, maxRedirects: Int, userAgent: String,
        partFile: File, onProgress: (Float?) -> Unit
    ) {
        val (_, conn) = openHttps(startUrl, maxRedirects, userAgent, null)
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${conn.responseCode}")
            val total = conn.contentLengthLong
            if (total > maxBytes) throw IOException("APK exceeds max size.")
            val buf = ByteArray(BUF_SIZE)
            var readTotal = 0L
            var lastMs = 0L
            BufferedInputStream(conn.inputStream, BUF_SIZE).use { inp ->
                BufferedOutputStream(FileOutputStream(partFile), BUF_SIZE).use { out ->
                    while (true) {
                        val n = inp.read(buf)
                        if (n < 0) break
                        readTotal += n
                        if (readTotal > maxBytes) throw IOException("APK exceeds max size.")
                        out.write(buf, 0, n)
                        val now = System.currentTimeMillis()
                        if (now - lastMs >= 120L) {
                            lastMs = now
                            onProgress(if (total > 0L) (readTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null)
                        }
                    }
                }
            }
            onProgress(1f)
        } finally {
            conn.disconnect()
        }
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(BUF_SIZE)
        BufferedInputStream(FileInputStream(file), BUF_SIZE).use { inp ->
            while (true) {
                val n = inp.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}

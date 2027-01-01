package com.nuvio.tv.myfiles

import android.util.Base64
import java.io.BufferedReader
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors

/**
 * Hands My Files' videos to whichever player is used, as links on 127.0.0.1.
 *
 * Every player can open those, whether the video is on a drive or a shared folder. Only this device can
 * reach them, and only with the random word in the link, so other apps can't read the files either.
 */
internal object MyFilesServer {
    private const val CHUNK = 256 * 1024
    private const val PART = "/my-files/"
    private val workers = Executors.newCachedThreadPool()
    private var server: ServerSocket? = null
    /** Opens the file a link stands for. */
    @Volatile var opener: ((key: String) -> FileBytes)? = null

    private val word: String by lazy {
        ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    }

    /** The link for [key]; the name at the end only tells a player what kind of file it is. */
    fun urlFor(key: String): String {
        val code = Base64.encodeToString(key.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        return "http://127.0.0.1:${port()}$PART$word/$code/video.${FileNames.extension(key)}"
    }

    /** One of these links. They stop working when the app is closed, so they are never kept. */
    fun isOurs(url: String?): Boolean = url != null && url.startsWith("http://127.0.0.1:") && PART in url

    internal fun keyOf(target: String): String? {
        val parts = target.substringBefore('?').removePrefix("$PART$word/").takeIf { it != target.substringBefore('?') }?.split('/') ?: return null
        return runCatching { String(Base64.decode(parts[0], Base64.URL_SAFE)) }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    @Synchronized
    private fun port(): Int {
        server?.takeIf { !it.isClosed }?.let { return it.localPort }
        val socket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        server = socket
        workers.execute {
            while (!socket.isClosed) {
                val client = try { socket.accept() } catch (_: IOException) { break }
                workers.execute { runCatching { client.use(::serve) } }
            }
        }
        return socket.localPort
    }

    private fun serve(client: Socket) {
        val input: BufferedReader = client.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val request = input.readLine()?.split(' ') ?: return
        if (request.size < 2) return
        var range: String? = null
        while (true) {
            val line = input.readLine() ?: break
            if (line.isEmpty()) break
            if (line.startsWith("Range:", ignoreCase = true)) range = line.substringAfter(':').trim()
        }
        val out = client.getOutputStream()
        val key = keyOf(request[1])
        val file = key?.let { k -> runCatching { opener?.invoke(k) }.getOrNull() } ?: return out.answer("404 Not Found")
        file.use {
            val total = file.length
            val asked = span(range, total)
            if (total > 0 && asked == null) return out.answer("416 Range Not Satisfiable", "Content-Range: bytes */$total")
            val from = asked?.first ?: 0L
            val count = if (asked == null) 0L else asked.last - asked.first + 1
            out.write(buildString {
                append(if (range != null) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
                append("Content-Type: ${mime(key)}\r\nAccept-Ranges: bytes\r\nContent-Length: $count\r\n")
                if (range != null) append("Content-Range: bytes $from-${from + count - 1}/$total\r\n")
                append("Connection: close\r\n\r\n")
            }.toByteArray())
            if (request[0].equals("HEAD", ignoreCase = true)) return
            file.seek(from)
            val buffer = ByteArray(CHUNK)
            var left = count
            while (left > 0) {
                val n = file.read(buffer, minOf(buffer.size.toLong(), left).toInt())
                if (n <= 0) break
                out.write(buffer, 0, n)
                left -= n
            }
            out.flush()
        }
    }

    /** The bytes a Range header asks for; all of them without one, and null when it asks past the end. */
    internal fun span(header: String?, total: Long): LongRange? {
        if (total <= 0) return null
        val spec = header?.takeIf { it.startsWith("bytes=", ignoreCase = true) }?.substringAfter('=')?.substringBefore(',')?.trim()
            ?: return 0L until total
        val from = spec.substringBefore('-').toLongOrNull()
        val to = spec.substringAfter('-', "").toLongOrNull()
        val start = from ?: (total - (to ?: return null)).coerceAtLeast(0L)
        val end = if (from == null || to == null) total - 1 else minOf(to, total - 1)
        return if (start >= total || end < start) null else start..end
    }

    private fun OutputStream.answer(status: String, extra: String? = null) =
        write("HTTP/1.1 $status\r\n${extra?.plus("\r\n").orEmpty()}Content-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())

    private fun mime(key: String): String = when (FileNames.extension(key)) {
        "mkv" -> "video/x-matroska"
        "mp4", "m4v", "mov" -> "video/mp4"
        "webm" -> "video/webm"
        "avi", "divx" -> "video/x-msvideo"
        "ts", "mts", "m2ts" -> "video/mp2t"
        "srt" -> "application/x-subrip"
        "vtt" -> "text/vtt"
        "ass", "ssa" -> "text/x-ssa"
        else -> "application/octet-stream"
    }
}

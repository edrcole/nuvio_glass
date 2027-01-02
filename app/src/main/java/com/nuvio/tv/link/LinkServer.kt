package com.nuvio.tv.link

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A small web server for remotes on the home network: one page saying which TV this is, and a WebSocket.
 * Everything a stranger can send has a limit, since it listens before anyone has shown who they are.
 */
internal class LinkServer(
    private val port: Int,
    private val helloPath: String,
    private val socketPath: String,
    private val hello: () -> String,
    /** A file of the remote's page for a browser, null when there is none by that name. */
    private val page: (String) -> Page? = { null },
    private val opened: (Line) -> Listener
) {
    class Page(val type: String, val data: ByteArray)

    interface Listener {
        /** One text message, on the line's own thread. */
        fun message(text: String)
        fun closed()
    }

    private val lines = CopyOnWriteArraySet<Socket>()
    @Volatile private var server: ServerSocket? = null
    val address: Int get() = server?.localPort ?: 0

    /** False when another app already uses the port. */
    @Synchronized
    fun start(): Boolean {
        if (server != null) return true
        val s = ServerSocket()
        val ready = runCatching {
            s.reuseAddress = true
            s.bind(InetSocketAddress(port), 8)
        }.isSuccess
        if (!ready) {
            runCatching { s.close() }
            return false
        }
        server = s
        thread("watch-link") {
            while (!s.isClosed) {
                val c = runCatching { s.accept() }.getOrNull() ?: continue
                val near = isHome(c.inetAddress) || throughTailnet(c)
                if (lines.size >= MAX_LINES || !near) {
                    LinkLog.note(if (near) "turned away, too many connections" else "turned away, not on the home network", c.inetAddress)
                    runCatching { c.close() }
                    continue
                }
                lines += c
                thread("watch-line") {
                    try { serve(c) } catch (_: Exception) { } finally {
                        lines -= c
                        runCatching { c.close() }
                    }
                }
            }
        }
        return true
    }

    @Synchronized
    fun stop() {
        server?.let { runCatching { it.close() } }
        server = null
        lines.forEach { runCatching { it.close() } }
    }

    private fun serve(c: Socket) {
        c.soTimeout = HEAD_MS
        c.tcpNoDelay = true
        val input = BufferedInputStream(c.getInputStream())
        val head = readHead(input) ?: return
        val request = head.first().split(' ')
        val path = request.getOrNull(1).orEmpty().substringBefore('?')
        val headers = head.drop(1).associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':', "").trim() }
        val out = c.getOutputStream()
        when {
            // Only browsers send this. Of all web pages, only this TV's own has any business here.
            request.firstOrNull() != "GET" || headers["origin"]?.let { it != "http://${headers["host"]}" || !isOurs(headers["host"]) } == true -> {
                LinkLog.note("turned away, asked from another web page", c.inetAddress)
                answer(out, "403 Forbidden", "")
            }
            path == helloPath -> {
                LinkLog.note("found this TV", c.inetAddress)
                answer(out, "200 OK", hello())
            }
            path == socketPath && headers["upgrade"].equals("websocket", true) && headers["sec-websocket-key"] != null -> {
                out.write(
                    ("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                        "Sec-WebSocket-Accept: ${accept(headers.getValue("sec-websocket-key"))}\r\n\r\n").toByteArray()
                )
                out.flush()
                c.soTimeout = QUIET_MS
                talk(c, DataInputStream(input), out, headers["user-agent"].orEmpty())
            }
            else -> {
                val found = path.takeIf { isOurs(headers["host"]) }?.let { page(it.removePrefix("/").ifEmpty { "index.html" }) }
                if (path == "/") LinkLog.note(if (found == null) "asked for the page with a name for an address" else "opened the page", c.inetAddress)
                if (found == null) answer(out, "404 Not Found", "") else answer(out, "200 OK", found.data, found.type, PAGE_RULES)
            }
        }
    }

    private fun talk(c: Socket, input: DataInputStream, out: OutputStream, agent: String) {
        val line = Line(c, out, agent)
        val listener = opened(line)
        try {
            var text = ByteArray(0)
            var inText = false
            while (true) {
                val first = input.readUnsignedByte()
                val second = input.readUnsignedByte()
                val code = first and 0x0f
                val size = when (val n = second and 0x7f) {
                    126 -> input.readUnsignedShort().toLong()
                    127 -> input.readLong()
                    else -> n.toLong()
                }
                // A remote always masks what it sends.
                if (second and 0x80 == 0 || size < 0 || size + text.size > MAX_MESSAGE) return
                val mask = ByteArray(4).also(input::readFully)
                val data = ByteArray(size.toInt()).also(input::readFully)
                for (i in data.indices) data[i] = (data[i].toInt() xor mask[i and 3].toInt()).toByte()
                when (code) {
                    TEXT, MORE -> {
                        if ((code == MORE) != inText) return
                        text += data
                        inText = first and 0x80 == 0
                        if (!inText) {
                            val whole = text.toString(Charsets.UTF_8)
                            text = ByteArray(0)
                            listener.message(whole)
                        }
                    }
                    CLOSE -> return line.close()
                    PING -> if (size <= 125) line.put(PONG, data)
                    PONG -> Unit
                    else -> return
                }
            }
        } catch (_: EOFException) {
        } finally {
            line.end()
            listener.closed()
        }
    }

    /** One connected remote. Sending never waits for it: what a slow one can't take closes its line. */
    class Line internal constructor(
        private val socket: Socket, out: OutputStream,
        /** What a browser calls itself. */ val agent: String = ""
    ) {
        private val waiting = ArrayBlockingQueue<ByteArray>(64)
        private val over = AtomicBoolean()

        init {
            thread("watch-send") {
                try {
                    while (true) {
                        val next = waiting.take()
                        if (next.isEmpty()) break
                        out.write(next)
                        out.flush()
                        if (next[0].toInt() and 0x0f == CLOSE) break
                    }
                } catch (_: Exception) {
                } finally {
                    runCatching { socket.close() }
                }
            }
        }

        internal val from: InetAddress? = socket.inetAddress

        fun send(text: String) = put(TEXT, text.toByteArray())

        /** Closed once everything before it has gone out. */
        fun close() = put(CLOSE, byteArrayOf(0x03, 0xE8.toByte()))

        internal fun put(code: Int, data: ByteArray) {
            if (over.get()) return
            val head = when {
                data.size < 126 -> byteArrayOf((0x80 or code).toByte(), data.size.toByte())
                data.size < 65_536 -> byteArrayOf((0x80 or code).toByte(), 126, (data.size shr 8).toByte(), data.size.toByte())
                else -> byteArrayOf((0x80 or code).toByte(), 127, 0, 0, 0, 0) +
                    byteArrayOf((data.size shr 24).toByte(), (data.size shr 16).toByte(), (data.size shr 8).toByte(), data.size.toByte())
            }
            if (!waiting.offer(head + data)) end()
        }

        internal fun end() {
            if (!over.compareAndSet(false, true)) return
            runCatching { socket.close() }
            if (!waiting.offer(ByteArray(0))) {
                waiting.clear()
                waiting.offer(ByteArray(0))
            }
        }
    }

    private fun answer(out: OutputStream, status: String, body: String) =
        answer(out, status, body.toByteArray(), "application/json; charset=utf-8", "")

    private fun answer(out: OutputStream, status: String, bytes: ByteArray, type: String, more: String) {
        out.write(
            ("HTTP/1.1 $status\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\n" +
                "Cache-Control: no-store\r\n${more}Connection: close\r\n\r\n").toByteArray()
        )
        out.write(bytes)
        out.flush()
    }

    private fun readHead(input: InputStream): List<String>? {
        val all = StringBuilder()
        while (all.length < MAX_HEAD) {
            val b = input.read()
            if (b < 0) return null
            all.append(b.toChar())
            if (all.endsWith("\r\n\r\n")) return all.trim().toString().split("\r\n")
        }
        return null
    }

    companion object {
        /** A browser opens several at once for the page's files. */
        private const val MAX_LINES = 24
        private const val PAGE_RULES = "Content-Security-Policy: default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; " +
            "img-src 'self' data:; font-src 'self'; connect-src 'self' ws:; base-uri 'none'; form-action 'none'; frame-ancestors 'none'\r\n" +
            "X-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\n"
        private const val MAX_HEAD = 8_192
        private const val MAX_MESSAGE = 16_384
        private const val HEAD_MS = 10_000
        /** A watch says something every 10 seconds; one that went away is let go after this. */
        private const val QUIET_MS = 30_000
        private const val MORE = 0
        private const val TEXT = 1
        private const val CLOSE = 8
        private const val PING = 9
        private const val PONG = 10

        internal fun thread(name: String, run: () -> Unit) {
            Thread(run, name).apply { isDaemon = true }.start()
        }

        /** Base64 by hand: java.util.Base64 needs Android 8 and this must run on 7. */
        internal fun accept(key: String): String = LinkBytes.base64(
            MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray())
        )

        /** The address was typed or scanned as numbers. A name could be somebody else's website that leads here. */
        internal fun isOurs(host: String?): Boolean = host.orEmpty().substringBefore(':').split('.').let { p ->
            p.size == 4 && p.all { n -> n.length in 1..3 && n.all(Char::isDigit) && n.toInt() < 256 }
        }

        /** A private VPN's own addresses, 100.64.0.0 to 100.127.255.255. */
        internal fun inTailnet(a: InetAddress): Boolean =
            a.address.let { it.size == 4 && it[0].toInt() == 100 && it[1].toInt() and 0xc0 == 64 }

        /** Providers use the same addresses, so it has to have come in through a VPN on this TV. */
        private fun throughTailnet(c: Socket): Boolean = inTailnet(c.inetAddress) && inTailnet(c.localAddress) &&
            runCatching { java.net.NetworkInterface.getByInetAddress(c.localAddress)?.name?.startsWith("tun") }.getOrNull() == true

        internal fun isHome(a: InetAddress): Boolean =
            a.isLoopbackAddress || a.isSiteLocalAddress || a.isLinkLocalAddress ||
                (a is Inet6Address && a.address[0].toInt() and 0xfe == 0xfc)
    }
}

internal object LinkBytes {
    private const val LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    fun base64(b: ByteArray): String = buildString((b.size + 2) / 3 * 4) {
        for (i in b.indices step 3) {
            val left = b.size - i
            val n = (b[i].toInt() and 255 shl 16) or
                (if (left > 1) b[i + 1].toInt() and 255 shl 8 else 0) or (if (left > 2) b[i + 2].toInt() and 255 else 0)
            append(LETTERS[n shr 18 and 63]).append(LETTERS[n shr 12 and 63])
            append(if (left > 1) LETTERS[n shr 6 and 63] else '=').append(if (left > 2) LETTERS[n and 63] else '=')
        }
    }
}

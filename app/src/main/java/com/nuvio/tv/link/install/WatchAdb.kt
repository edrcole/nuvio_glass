package com.nuvio.tv.link.install

import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPrivateCrtKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.RSAKeyGenParameterSpec
import java.security.spec.RSAPublicKeySpec
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.SSLSocket

/** The part of TLS a watch's Wireless debugging needs and Android keeps to itself. */
internal interface AdbTls {
    /** TLS 1.3 over [socket], showing [identity]. The watch's own certificate is made up by the watch, so it proves nothing. */
    fun over(socket: Socket, identity: AdbIdentity): SSLSocket
    /** Bytes only the two ends of this connection know, for [label]. */
    fun exported(socket: SSLSocket, label: String, size: Int): ByteArray
}

/** The key this TV shows a watch, so it only has to be allowed once. */
internal class AdbIdentity(val key: RSAPrivateCrtKey) {
    val certificate: X509Certificate by lazy {
        val public = KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(key.modulus, key.publicExponent))
        val sha256WithRsa = der(0x30, der(0x06, byteArrayOf(0x2a, 0x86.toByte(), 0x48, 0x86.toByte(), 0xf7.toByte(), 0x0d, 1, 1, 0x0b)), der(0x05))
        val name = der(0x30, der(0x31, der(0x30, der(0x06, byteArrayOf(0x55, 4, 3)), der(0x0c, "Nuvio One".encodeToByteArray()))))
        val from = der(0x17, "240101000000Z".encodeToByteArray())
        val until = der(0x17, "491231235959Z".encodeToByteArray())
        val body = der(
            0x30, der(0xa0, der(0x02, byteArrayOf(2))), der(0x02, byteArrayOf(1)), sha256WithRsa, name,
            der(0x30, from, until), name, public.encoded
        )
        val signed = Signature.getInstance("SHA256withRSA").run { initSign(key); update(body); sign() }
        CertificateFactory.getInstance("X.509")
            .generateCertificate(der(0x30, body, sha256WithRsa, der(0x03, byteArrayOf(0), signed)).inputStream()) as X509Certificate
    }

    /** The public half the way ADB wants it: sizes and numbers for its own arithmetic, lowest byte first. */
    fun public(name: String): ByteArray {
        val word = BigInteger.ONE.shiftLeft(32)
        val b = ByteBuffer.allocate(4 + 4 + BYTES + BYTES + 4).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(BYTES / 4)
        b.putInt(word.subtract(key.modulus.mod(word).modInverse(word)).toInt())
        b.put(key.modulus.lowFirst(BYTES))
        b.put(BigInteger.ONE.shiftLeft(BYTES * 8 * 2).mod(key.modulus).lowFirst(BYTES))
        b.putInt(key.publicExponent.toInt())
        return (java.util.Base64.getEncoder().encodeToString(b.array()) + " " + name + "\u0000").encodeToByteArray()
    }

    companion object {
        private const val BYTES = 256

        fun load(file: File): AdbIdentity {
            val kept = runCatching {
                KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(file.readBytes())) as RSAPrivateCrtKey
            }.getOrNull()
            return kept?.let(::AdbIdentity) ?: make().also { file.writeBytes(it.key.encoded) }
        }

        fun make() = AdbIdentity(
            KeyPairGenerator.getInstance("RSA").apply { initialize(RSAKeyGenParameterSpec(BYTES * 8, RSAKeyGenParameterSpec.F4)) }
                .generateKeyPair().private as RSAPrivateCrtKey
        )

        private fun der(tag: Int, vararg parts: ByteArray): ByteArray {
            val n = parts.sumOf { it.size }
            val size = when {
                n < 0x80 -> byteArrayOf(n.toByte())
                n < 0x100 -> byteArrayOf(0x81.toByte(), n.toByte())
                else -> byteArrayOf(0x82.toByte(), (n shr 8).toByte(), n.toByte())
            }
            return parts.fold(byteArrayOf(tag.toByte()) + size) { a, p -> a + p }
        }
    }
}

private fun BigInteger.lowFirst(size: Int): ByteArray {
    val big = toByteArray()
    return ByteArray(size) { i -> big.getOrElse(big.size - 1 - i) { 0 } }
}

/** The six digits weren't the ones on the watch, or the watch has closed them since. */
internal class WrongWatchCode : IOException("The code didn't match")

/**
 * SPAKE2 over edwards25519, as ADB uses it: both ends turn the same short code into the same long key, and neither
 * learns anything about the code if the other didn't know it. Used once per code, so plain [BigInteger]s do.
 */
internal class Spake2(private val client: Boolean, password: ByteArray, random: ByteArray = ByteArray(64).also(SecureRandom()::nextBytes)) {
    private class Point(val x: BigInteger, val y: BigInteger, val z: BigInteger, val t: BigInteger) {
        operator fun plus(o: Point): Point {
            val a = (y - x) * (o.y - o.x) % P
            val b = (y + x) * (o.y + o.x) % P
            val c = t * D2 % P * o.t % P
            val d = z * o.z * TWO % P
            val e = b - a
            val f = d - c
            val g = d + c
            val h = b + a
            return Point((e * f).mod(P), (g * h).mod(P), (f * g).mod(P), (e * h).mod(P))
        }

        operator fun times(n: BigInteger): Point {
            var r = Point(BigInteger.ZERO, BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO)
            for (i in n.bitLength() - 1 downTo 0) { r += r; if (n.testBit(i)) r += this }
            return r
        }

        fun negated() = Point((P - x).mod(P), y, z, (P - t).mod(P))

        fun bytes(): ByteArray {
            val i = z.modInverse(P)
            val out = (y * i).mod(P).lowFirst(32)
            if ((x * i).mod(P).testBit(0)) out[31] = (out[31].toInt() or 0x80).toByte()
            return out
        }
    }

    private val passwordHash = sha512(password)
    // Eight times a number below the group's order, and the code's number moved to a multiple of eight.
    private val secret = fromLow(random).mod(L).shiftLeft(3)
    private val code = generateSequence(fromLow(passwordHash).mod(L)) { it + L }.first { it.toInt() and 7 == 0 }

    val message: ByteArray = (BASE * secret + (if (client) M else N) * code).bytes()

    /** The 64 shared bytes, from the other end's message. */
    fun key(theirs: ByteArray): ByteArray {
        val point = decode(theirs) ?: throw WrongWatchCode()
        val shared = ((point + ((if (client) N else M) * code).negated()) * secret).bytes()
        val all = if (client) listOf(CLIENT, SERVER, message, theirs) else listOf(CLIENT, SERVER, theirs, message)
        val hash = MessageDigest.getInstance("SHA-512")
        (all + listOf(shared, passwordHash)).forEach {
            hash.update(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(it.size.toLong()).array())
            hash.update(it)
        }
        return hash.digest()
    }

    companion object {
        private val TWO = BigInteger.valueOf(2)
        private val P = BigInteger.ONE.shiftLeft(255) - BigInteger.valueOf(19)
        private val L = BigInteger.ONE.shiftLeft(252) + BigInteger("27742317777372353535851937790883648493")
        private val D = (BigInteger.valueOf(-121665) * BigInteger.valueOf(121666).modInverse(P)).mod(P)
        private val D2 = (D * TWO).mod(P)
        private val ROOT = TWO.modPow((P - BigInteger.ONE).shiftRight(2), P)
        private val CLIENT = "adb pair client\u0000".encodeToByteArray()
        private val SERVER = "adb pair server\u0000".encodeToByteArray()
        private val BASE = decode(ByteArray(32) { 0x66 }.also { it[0] = 0x58 })!!
        private val M = seeded("edwards25519 point generation seed (M)")
        private val N = seeded("edwards25519 point generation seed (N)")

        /** The two fixed points nobody knows a shortcut to: hashed until the hash is a point. */
        private fun seeded(text: String): Point {
            var h = MessageDigest.getInstance("SHA-256").digest(text.encodeToByteArray())
            while (true) { decode(h)?.let { return it }; h = MessageDigest.getInstance("SHA-256").digest(h) }
        }

        private fun decode(b: ByteArray): Point? {
            if (b.size != 32) return null
            val y = fromLow(b).clearBit(255)
            if (y >= P) return null
            val yy = (y * y).mod(P)
            val xx = ((yy - BigInteger.ONE) * (D * yy + BigInteger.ONE).modInverse(P)).mod(P)
            var x = xx.modPow((P + BigInteger.valueOf(3)).shiftRight(3), P)
            if ((x * x - xx).mod(P).signum() != 0) x = (x * ROOT).mod(P)
            if ((x * x - xx).mod(P).signum() != 0) return null
            if (x.testBit(0) != (b[31].toInt() and 0x80 != 0)) x = (P - x).mod(P)
            return Point(x, y, BigInteger.ONE, (x * y).mod(P))
        }

        private fun fromLow(b: ByteArray) = BigInteger(1, b.reversedArray())
        private fun sha512(b: ByteArray) = MessageDigest.getInstance("SHA-512").digest(b)
    }
}

/** "Pair new device": shows the watch the code and leaves this TV's key there. */
internal object WatchPairing {
    private const val VERSION: Byte = 1
    private const val SPAKE: Byte = 0
    private const val PEER: Byte = 1
    private const val PEER_SIZE = 8192
    private const val TIMEOUT_MS = 12_000

    fun pair(raw: Socket, code: String, identity: AdbIdentity, tls: AdbTls, name: String) {
        raw.soTimeout = TIMEOUT_MS
        val socket = tls.over(raw, identity)
        val spake = Spake2(client = true, code.encodeToByteArray() + tls.exported(socket, "adb-label\u0000", 64))
        val input = DataInputStream(socket.inputStream)
        send(socket, SPAKE, spake.message)
        val seal = Seal(spake.key(receive(input, SPAKE)))
        val me = ByteArray(PEER_SIZE)
        identity.public(name).copyInto(me, 1)
        send(socket, PEER, seal.close(me))
        // With another code the watch can't read that, and hangs up.
        val back = try { receive(input, PEER) } catch (e: IOException) { throw WrongWatchCode() }
        seal.open(back)
    }

    fun send(socket: Socket, type: Byte, data: ByteArray) {
        val out = ByteBuffer.allocate(6 + data.size).put(VERSION).put(type).putInt(data.size).put(data)
        socket.getOutputStream().run { write(out.array()); flush() }
    }

    fun receive(input: DataInputStream, type: Byte): ByteArray {
        input.readByte()
        val got = input.readByte()
        val size = input.readInt()
        if (got != type || size !in 1..PEER_SIZE * 2) throw IOException("Not a watch waiting for a code")
        return ByteArray(size).also(input::readFully)
    }

    /** AES-GCM with a key made from the shared bytes, counting messages each way. */
    class Seal(shared: ByteArray) {
        private val key: SecretKeySpec
        private var sent = 0L
        private var got = 0L

        init {
            fun hmac(k: ByteArray, vararg d: ByteArray) = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(k, "HmacSHA256")); d.forEach(::update); doFinal() }
            val mixed = hmac(ByteArray(32), shared)
            key = SecretKeySpec(hmac(mixed, "adb pairing_auth aes-128-gcm key".encodeToByteArray(), byteArrayOf(1)), 0, 16, "AES")
        }

        private fun run(mode: Int, count: Long, data: ByteArray): ByteArray = Cipher.getInstance("AES/GCM/NoPadding").run {
            init(mode, key, GCMParameterSpec(128, ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putLong(count).array()))
            doFinal(data)
        }

        fun close(data: ByteArray) = run(Cipher.ENCRYPT_MODE, sent++, data)
        fun open(data: ByteArray): ByteArray = try { run(Cipher.DECRYPT_MODE, got++, data) } catch (e: java.security.GeneralSecurityException) { throw WrongWatchCode() }
    }
}

/** The watch doesn't know this TV's key (any more). */
internal class WatchNotPaired : IOException("Not paired")

/** A connection to a paired watch's Wireless debugging, for one job. */
internal class WatchAdb private constructor(private val socket: Socket) : AutoCloseable {
    private class Packet(val command: Int, val a: Int, val b: Int, val data: ByteArray)

    private val input = DataInputStream(socket.getInputStream().buffered())
    private var streams = 0
    private var maxData = 4096

    override fun close() { runCatching { socket.close() } }

    fun shell(command: String): String = run("shell:$command", null) {}

    /** Puts [apk] on the watch and gives back what Android said: "Success", or why not. */
    fun install(apk: File, progress: (Float) -> Unit): String = run("exec:cmd package install -r -S ${apk.length()}", apk, progress).trim()

    private fun run(service: String, body: File?, progress: (Float) -> Unit): String {
        socket.soTimeout = if (body == null) ANSWER_MS else INSTALL_MS
        val mine = ++streams
        socket.getOutputStream().write(packet(OPEN, mine, 0, "$service\u0000".encodeToByteArray()))
        val out = java.io.ByteArrayOutputStream()
        val file = body?.inputStream()?.buffered()
        val total = body?.length() ?: 0
        var sent = 0L
        try {
            while (true) {
                val p = read()
                if (p.b != mine) continue
                when (p.command) {
                    // Each piece is sent once the one before was taken.
                    OKAY -> if (file != null && sent < total) {
                        val piece = ByteArray(minOf(maxData.toLong(), total - sent).toInt())
                        DataInputStream(file).readFully(piece)
                        socket.getOutputStream().write(packet(WRTE, mine, p.a, piece))
                        sent += piece.size
                        progress(sent.toFloat() / total)
                    }
                    WRTE -> {
                        if (out.size() + p.data.size > MAX_OUT) throw IOException("Too much")
                        out.write(p.data)
                        socket.getOutputStream().write(packet(OKAY, mine, p.a))
                    }
                    CLSE -> {
                        socket.getOutputStream().write(packet(CLSE, mine, p.a))
                        return out.toByteArray().decodeToString().replace("\r", "")
                    }
                }
            }
        } finally { file?.close() }
    }

    private fun read(): Packet = read(input)

    companion object {
        const val CNXN = 0x4e584e43
        const val STLS = 0x534c5453
        const val OPEN = 0x4e45504f
        const val OKAY = 0x59414b4f
        const val WRTE = 0x45545257
        const val CLSE = 0x45534c43
        private const val VERSION = 0x01000000
        private const val MAX_DATA = 256 * 1024
        private const val MAX_OUT = 1 shl 20
        private const val ANSWER_MS = 15_000
        private const val INSTALL_MS = 120_000

        fun packet(command: Int, a: Int, b: Int, data: ByteArray = byteArrayOf()): ByteArray =
            ByteBuffer.allocate(24 + data.size).order(ByteOrder.LITTLE_ENDIAN).putInt(command).putInt(a).putInt(b)
                .putInt(data.size).putInt(data.sumOf { it.toInt() and 0xff }).putInt(command.inv()).put(data).array()

        private fun read(input: DataInputStream): Packet {
            val head = ByteArray(24).also(input::readFully).let { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN) }
            val command = head.getInt()
            val a = head.getInt()
            val b = head.getInt()
            val size = head.getInt()
            head.getInt()
            if (head.getInt() != command.inv() || size !in 0..MAX_DATA) throw IOException("Not ADB")
            return Packet(command, a, b, ByteArray(size).also(input::readFully))
        }

        private val hello get() = packet(CNXN, VERSION, MAX_DATA, "host::\u0000".encodeToByteArray())

        /** Whether what listens at [host] and [port] is Wireless debugging. */
        fun answers(host: String, port: Int, connectMs: Int): Boolean = runCatching {
            Socket().use { s ->
                s.connect(InetSocketAddress(host, port), connectMs)
                s.soTimeout = 1_500
                s.getOutputStream().write(hello)
                read(DataInputStream(s.getInputStream())).command == STLS
            }
        }.getOrDefault(false)

        fun open(raw: Socket, identity: AdbIdentity, tls: AdbTls): WatchAdb {
            raw.soTimeout = ANSWER_MS
            raw.getOutputStream().write(hello)
            if (read(DataInputStream(raw.getInputStream())).command != STLS) throw IOException("Not wireless debugging")
            raw.getOutputStream().write(packet(STLS, VERSION, 0))
            try {
                val adb = WatchAdb(tls.over(raw, identity))
                val first = adb.read()
                if (first.command != CNXN) throw IOException("Not ADB")
                adb.maxData = first.b.coerceIn(4096, MAX_DATA)
                return adb
            } catch (e: Exception) {
                // The watch turns an unknown key away by ending the connection.
                if (e is EOFException || e is javax.net.ssl.SSLException || e is java.net.SocketException) throw WatchNotPaired()
                throw e
            }
        }
    }
}

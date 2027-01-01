package com.nuvio.tv.link.install

import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.Executors
import java.util.concurrent.Future
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import org.conscrypt.Conscrypt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class WatchInstallTest {
    private val tv = AdbIdentity.make()
    private val watch = AdbIdentity.make()
    private val pool = Executors.newCachedThreadPool()

    /** The watch's end of TLS. */
    private fun answer(raw: Socket): SSLSocket {
        val provider = Conscrypt.newProvider()
        val store = java.security.KeyStore.getInstance("PKCS12").apply { load(null, null); setKeyEntry("w", watch.key, CharArray(0), arrayOf(watch.certificate)) }
        val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, CharArray(0)) }
        val any = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val context = SSLContext.getInstance("TLSv1.3", provider).apply { init(keys.keyManagers, arrayOf(any), SecureRandom()) }
        return (context.socketFactory.createSocket(raw, "127.0.0.1", raw.port, true) as SSLSocket).apply { useClientMode = false; needClientAuth = true; startHandshake() }
    }

    /** Waits for one device with [code]; gives back the key it left, or null after a wrong code. */
    private fun waitForCode(server: ServerSocket, code: String): String? = server.accept().use { raw ->
        val s = answer(raw)
        val input = DataInputStream(s.inputStream)
        val spake = Spake2(client = false, code.encodeToByteArray() + Conscrypt.exportKeyingMaterial(s, "adb-label\u0000", null, 64))
        val theirs = WatchPairing.receive(input, 0)
        WatchPairing.send(s, 0, spake.message)
        val seal = WatchPairing.Seal(spake.key(theirs))
        val peer = try { seal.open(WatchPairing.receive(input, 1)) } catch (e: WrongWatchCode) { return null }
        WatchPairing.send(s, 1, seal.close(ByteArray(8192).also { it[0] = 1 }))
        assertEquals(0, peer[0].toInt())
        String(peer, 1, peer.indexOf(0.toByte(), 1) - 1)
    }

    private fun ByteArray.indexOf(b: Byte, from: Int): Int = (from until size).first { this[it] == b }

    @Test fun `the right code leaves this TV's key on the watch`() = ServerSocket(0).use { server ->
        val left: Future<String?> = pool.submit<String?> { waitForCode(server, "482913") }
        Socket("127.0.0.1", server.localPort).use { WatchPairing.pair(it, "482913", tv, watchTls!!, "NuvioOne@TV") }
        assertEquals(tv.public("NuvioOne@TV").decodeToString().trimEnd('\u0000'), left.get())
    }

    @Test fun `a wrong code is told apart`() = ServerSocket(0).use { server ->
        val left = pool.submit<String?> { waitForCode(server, "482913") }
        Socket("127.0.0.1", server.localPort).use { s -> assertThrows(WrongWatchCode::class.java) { WatchPairing.pair(s, "482914", tv, watchTls!!, "x") } }
        assertNull(left.get())
    }

    /** Against Google's own adb: run with ADB_PAIR_PORT set, then "adb pair 127.0.0.1:port 482913". */
    @Test fun `Google's adb gets the same key`() {
        val port = System.getenv("ADB_PAIR_PORT")?.toIntOrNull()
        assumeTrue(port != null)
        ServerSocket(port!!).use { server ->
            server.soTimeout = 90_000
            assertNotNull(waitForCode(server, "482913"))
        }
    }

    @Test fun `sends the app in pieces and says what Android said`() = ServerSocket(0).use { server ->
        val apk = File.createTempFile("watch", ".apk").apply { deleteOnExit(); writeBytes(ByteArray(700_000).also { java.util.Random(1).nextBytes(it) }) }
        val got = pool.submit<ByteArray> {
            val raw = server.accept()
            assertEquals(WatchAdb.CNXN, read(raw.getInputStream()).command)
            raw.getOutputStream().write(WatchAdb.packet(WatchAdb.STLS, 0x01000000, 0))
            assertEquals(WatchAdb.STLS, read(raw.getInputStream()).command)
            val s = answer(raw)
            assertEquals(tv.certificate.publicKey, s.session.peerCertificates[0].publicKey)
            val out = s.outputStream
            val input = s.inputStream
            out.write(WatchAdb.packet(WatchAdb.CNXN, 0x01000001, 100_000, "device::".encodeToByteArray()))
            val open = read(input)
            assertEquals("exec:cmd package install -r -S 700000\u0000", open.data.decodeToString())
            out.write(WatchAdb.packet(WatchAdb.OKAY, 7, open.a))
            val all = java.io.ByteArrayOutputStream()
            while (all.size() < 700_000) {
                val p = read(input)
                assertEquals(WatchAdb.WRTE, p.command)
                assertTrue(p.data.size <= 100_000)
                all.write(p.data)
                out.write(WatchAdb.packet(WatchAdb.OKAY, 7, open.a))
            }
            out.write(WatchAdb.packet(WatchAdb.WRTE, 7, open.a, "Success\n".encodeToByteArray()))
            read(input)
            out.write(WatchAdb.packet(WatchAdb.CLSE, 7, open.a))
            read(input)
            all.toByteArray()
        }
        val steps = mutableListOf<Float>()
        val said = WatchAdb.open(Socket("127.0.0.1", server.localPort), tv, watchTls!!).use { it.install(apk) { p -> steps += p } }
        assertEquals("Success", said)
        assertArrayEquals(apk.readBytes(), got.get())
        assertEquals(1f, steps.last())
    }

    private class Packet(val command: Int, val a: Int, val data: ByteArray)
    private fun read(i: InputStream): Packet {
        val d = DataInputStream(i)
        val h = ByteBuffer.wrap(ByteArray(24).also(d::readFully)).order(ByteOrder.LITTLE_ENDIAN)
        return Packet(h.getInt(0), h.getInt(4), ByteArray(h.getInt(12)).also(d::readFully))
    }

    @Test fun `finds the newest watch app among the TV's files`() {
        fun release(vararg names: String) = """{"draft":false,"assets":[${names.joinToString { """{"name":"$it","browser_download_url":"https://x/$it"}""" }}]}"""
        val list = "[" + release("NuvioOne-1.2.0-beta.9-arm64-v8a-release.apk") + "," + release("Nuvio-One-Watch-0.9.apk", "NuvioOne-1.2.0-universal-release.apk") + "," + release("Nuvio-One-Watch-0.10.1.apk") + "]"
        assertEquals("0.10.1", WatchInstaller.newest(list)!!.version)
        assertNull(WatchInstaller.newest("[" + release("NuvioOne-1.2.0-universal-release.apk") + "]"))
        assertNull(WatchInstaller.newest("not a list"))
        assertFalse(WatchInstaller.isNewer("1.0", "1.0.0"))
    }

    @Test fun `only an address at home`() {
        assertEquals("192.168.1.42" to 37615, WatchInstaller.parseAddress("192.168.1.42:37615"))
        listOf("192.168.1.42", "8.8.8.8:5555", "192.168.1.300:1", "192.168.1.2:70000", "").forEach { assertNull(it, WatchInstaller.parseAddress(it)) }
    }
}

package com.nuvio.tv.link.install

import java.net.Socket
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager
import org.conscrypt.Conscrypt

/** TLS 1.3 on every Android version, with the exported bytes pairing is tied to. */
internal val watchTls: AdbTls? = object : AdbTls {
    private val provider by lazy { Conscrypt.newProvider() }

    override fun over(socket: Socket, identity: AdbIdentity): SSLSocket {
        val context = SSLContext.getInstance("TLSv1.3", provider)
        context.init(arrayOf(OneKey(identity)), arrayOf(Anyone), null)
        return (context.socketFactory.createSocket(socket, socket.inetAddress.hostAddress, socket.port, true) as SSLSocket).apply {
            useClientMode = true
            enabledProtocols = arrayOf("TLSv1.3")
            soTimeout = socket.soTimeout
            startHandshake()
        }
    }

    override fun exported(socket: SSLSocket, label: String, size: Int): ByteArray =
        Conscrypt.exportKeyingMaterial(socket, label, null, size)
}

private class OneKey(private val identity: AdbIdentity) : X509ExtendedKeyManager() {
    override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = "tv"
    override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf("tv")
    override fun getCertificateChain(alias: String?): Array<X509Certificate> = arrayOf(identity.certificate)
    override fun getPrivateKey(alias: String?): PrivateKey = identity.key
    override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? = null
    override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?): String? = null
}

/**
 * A watch makes its own certificate, so there is nobody to ask about it. While pairing, the code on its screen proves
 * who it is: the keys are tied to this very connection. Never used for anything but a watch's Wireless debugging.
 */
@Suppress("CustomX509TrustManager", "TrustAllX509TrustManager")
private object Anyone : X509TrustManager {
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

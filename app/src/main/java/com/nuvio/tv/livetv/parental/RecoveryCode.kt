package com.nuvio.tv.livetv.parental

import java.security.MessageDigest
import java.security.SecureRandom

/** The code that lets someone who forgot the parental PIN choose a new one. Digits only: quick to enter with a remote. */
object RecoveryCode {
    private const val DIGITS = 12
    private val random = SecureRandom()

    fun create(): String = buildString { repeat(DIGITS) { append(random.nextInt(10)) } }

    /** "1234 5678 9012", as shown on the TV. */
    fun shown(code: String): String = code.chunked(4).joinToString(" ")

    /** What is saved: never the code itself. */
    fun seal(code: String): String {
        val salt = hex(ByteArray(8).also(random::nextBytes))
        return "$salt:${digest(salt, code)}"
    }

    fun matches(entered: String, sealed: String): Boolean {
        val code = entered.filter(Char::isDigit)
        val salt = sealed.substringBefore(':', "")
        if (code.length != DIGITS || salt.isEmpty()) return false
        return MessageDigest.isEqual(digest(salt, code).toByteArray(), sealed.substringAfter(':').toByteArray())
    }

    private fun digest(salt: String, code: String): String =
        hex(MessageDigest.getInstance("SHA-256").digest("$salt$code".toByteArray()))

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
}

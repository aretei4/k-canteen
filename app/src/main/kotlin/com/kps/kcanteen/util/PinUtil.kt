package com.kps.kcanteen.util

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * A 4-digit PIN has only 10,000 values, so a hash alone proves little against
 * someone with the database file. A per-user random salt plus many SHA-256
 * rounds at least makes an offline sweep slow on a phone.
 */
object PinUtil {

    private const val ROUNDS = 12_000
    private const val SEP = "$"

    fun hash(pin: String): String {
        val salt = ByteArray(12).also { SecureRandom().nextBytes(it) }
        return encode(salt) + SEP + encode(derive(pin, salt))
    }

    fun verify(pin: String, stored: String?): Boolean {
        if (stored.isNullOrBlank()) return false
        val parts = stored.split(SEP)
        if (parts.size != 2) return false
        val salt = decode(parts[0]) ?: return false
        return constantTimeEquals(encode(derive(pin, salt)), parts[1])
    }

    fun isValidFormat(pin: String) = pin.length == 4 && pin.all { it.isDigit() }

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        var data = salt + pin.toByteArray(Charsets.UTF_8)
        repeat(ROUNDS) {
            md.reset()
            data = md.digest(data)
        }
        return data
    }

    private fun encode(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    private fun decode(s: String): ByteArray? = try {
        ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    } catch (e: Exception) {
        null
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].code xor b[i].code)
        return diff == 0
    }
}

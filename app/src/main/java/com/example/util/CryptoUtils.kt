package com.example.util

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object CryptoUtils {
  private const val ITERATIONS = 10_000
  private const val KEY_LENGTH_BITS = 256
  private val secureRandom = SecureRandom()

  fun generateSaltHex(): String {
    val bytes = ByteArray(16)
    secureRandom.nextBytes(bytes)
    return bytes.toHex()
  }

  fun hashPassword(password: String, saltHex: String): String {
    val spec = PBEKeySpec(password.toCharArray(), saltHex.fromHex(), ITERATIONS, KEY_LENGTH_BITS)
    val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
    val encoded = factory.generateSecret(spec).encoded
    spec.clearPassword()
    return encoded.toHex()
  }

  fun verifyPassword(password: String, saltHex: String?, expectedHashHex: String?): Boolean {
    if (saltHex.isNullOrBlank() || expectedHashHex.isNullOrBlank()) return false
    val actual = hashPassword(password, saltHex)
    return MessageDigest.isEqual(actual.toByteArray(), expectedHashHex.toByteArray())
  }

  private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

  private fun String.fromHex(): ByteArray {
    val len = length
    val data = ByteArray(len / 2)
    var i = 0
    while (i < len - 1) {
      data[i / 2] = ((Character.digit(this[i], 16) shl 4) + Character.digit(this[i + 1], 16)).toByte()
      i += 2
    }
    return data
  }
}

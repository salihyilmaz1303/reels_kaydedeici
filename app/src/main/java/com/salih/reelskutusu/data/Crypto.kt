package com.salih.reelskutusu.data

import android.util.Base64
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Gizli klasör şifrelemesi: şifreden PBKDF2 ile anahtar türetilir, kayıtlar AES-GCM ile şifrelenir. */
object Crypto {
    const val ITERATIONS = 120_000
    private val rnd = SecureRandom()

    fun newSalt(): ByteArray = ByteArray(16).also { rnd.nextBytes(it) }

    fun deriveKey(password: String, salt: ByteArray, iterations: Int = ITERATIONS): SecretKey {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(bytes, "AES")
    }

    /** iv ve şifreli metni base64 olarak döner. */
    fun encrypt(key: SecretKey, plain: String): Pair<String, String> {
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val ct = c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return b64(iv) to b64(ct)
    }

    /** Yanlış şifrede istisna fırlatır. */
    fun decrypt(key: SecretKey, iv: String, ct: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, unb64(iv)))
        return String(c.doFinal(unb64(ct)), Charsets.UTF_8)
    }

    fun b64(b: ByteArray): String = Base64.encodeToString(b, Base64.NO_WRAP)
    fun unb64(s: String): ByteArray = Base64.decode(s, Base64.NO_WRAP)
}

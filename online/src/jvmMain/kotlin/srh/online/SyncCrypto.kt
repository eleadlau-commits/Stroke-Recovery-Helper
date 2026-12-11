package srh.online

import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class WrongPassphrase : Exception("Wrong passphrase, or the file is damaged.")

/**
 * Passphrase encryption for the sync file kept in Drive or OneDrive. AES-256-GCM, key from PBKDF2-HMAC-SHA256 with a random salt per file.
 * File layout: "SRHE1" | salt 16 | iv 12 | ciphertext+tag. A 4-digit PIN is NOT used as the passphrase: it can be guessed in seconds.
 * Authenticated: a wrong passphrase or a tampered file is rejected before anything is read from it.
 */
object SyncCrypto {
    private val MAGIC = "SRHE1".toByteArray()
    const val MIN_PASSPHRASE = 8
    private const val ITERATIONS = 300_000

    private fun key(pass: String, salt: ByteArray) =
        SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pass.toCharArray(), salt, ITERATIONS, 256)).encoded, "AES")

    fun isEncrypted(head: ByteArray) = head.size >= MAGIC.size && head.copyOf(MAGIC.size).contentEquals(MAGIC)

    fun encrypt(pass: String, plain: ByteArray, out: OutputStream) {
        require(pass.length >= MIN_PASSPHRASE) { "Passphrase too short" }
        val rnd = SecureRandom(); val salt = ByteArray(16).also(rnd::nextBytes); val iv = ByteArray(12).also(rnd::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key(pass, salt), GCMParameterSpec(128, iv)) }
        out.write(MAGIC); out.write(salt); out.write(iv); out.write(c.doFinal(plain))
    }

    /** Returns the plain bytes, or throws [WrongPassphrase]. Throws IllegalArgumentException if the file is not an encrypted sync file. */
    fun decrypt(pass: String, inp: InputStream): ByteArray {
        val all = inp.readBytes()
        require(isEncrypted(all) && all.size > MAGIC.size + 28) { "Not an encrypted sync file" }
        val salt = all.copyOfRange(MAGIC.size, MAGIC.size + 16); val iv = all.copyOfRange(MAGIC.size + 16, MAGIC.size + 28)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(pass, salt), GCMParameterSpec(128, iv)) }
        return try { c.doFinal(all, MAGIC.size + 28, all.size - MAGIC.size - 28) } catch (e: java.security.GeneralSecurityException) { throw WrongPassphrase() }
    }
}

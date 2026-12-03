package dev.josesantosl.scontrino.data.backup

import android.annotation.SuppressLint
import org.json.JSONException
import org.json.JSONObject
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The text of a backup file around its content ([BackupData] as JSON). Always JSON, so "Open
 * with" only needs to offer the app for JSON files:
 * - plain: the content itself;
 * - with a password: a small JSON holding the content encrypted (AES-256-GCM, key from
 *   PBKDF2-HMAC-SHA256) in Base64:
 *   `{"app":"scontrino","format":1,"encrypted":{"iterations":…,"salt":…,"iv":…,"data":…}}`.
 *
 * Framework crypto only, no library. Plain JVM code (no Android), so it is unit tested.
 */
object BackupArchive {

    private const val ENCRYPTED_FORMAT = 1
    private const val ITERATIONS = 600_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128
    private const val KDF = "PBKDF2WithHmacSHA256"
    private const val CIPHER = "AES/GCM/NoPadding"
    private const val ENCRYPTED = "encrypted"

    /** Why a file can't be read as a backup. */
    class InvalidBackupException(val reason: Reason) : Exception(reason.name)

    enum class Reason {
        /** Not a backup of this app, or damaged. */
        NOT_A_BACKUP,
        /** Encrypted and no password was given. */
        PASSWORD_NEEDED,
        /** Encrypted with another password (or damaged). */
        WRONG_PASSWORD,
        /** Encrypted, and this Android version lacks the key derivation (before Android 8). */
        ENCRYPTION_UNSUPPORTED,
        /** Made by a newer version of the app: update the app first. */
        TOO_NEW,
    }

    /**
     * Whether this Android/JVM can derive the key, so a password can be offered. False before
     * Android 8, which is also what keeps java.util.Base64 (Android 8+) from running there.
     */
    fun encryptionSupported(): Boolean =
        try {
            SecretKeyFactory.getInstance(KDF)
            true
        } catch (_: GeneralSecurityException) {
            false
        }

    fun isEncrypted(file: String): Boolean = parse(file).has(ENCRYPTED)

    /** The file holding [content], encrypted when [password] isn't null. */
    fun write(content: String, password: CharArray?): String =
        if (password == null) content else encrypt(content, password)

    /** The content of a backup file. Throws [InvalidBackupException] if it can't be opened. */
    fun read(file: String, password: CharArray?): String {
        val root = parse(file)
        val encrypted = root.optJSONObject(ENCRYPTED) ?: return file
        if (root.optString("app") != BackupData.APP_ID) throw InvalidBackupException(Reason.NOT_A_BACKUP)
        if (root.optInt("format") > ENCRYPTED_FORMAT) throw InvalidBackupException(Reason.TOO_NEW)
        if (password == null) throw InvalidBackupException(Reason.PASSWORD_NEEDED)
        return decrypt(encrypted, password)
    }

    private fun parse(file: String): JSONObject =
        try {
            JSONObject(file)
        } catch (_: JSONException) {
            throw InvalidBackupException(Reason.NOT_A_BACKUP)
        }

    @SuppressLint("NewApi") // Only reached when encryptionSupported(), i.e. Android 8+.
    private fun encrypt(plain: String, password: CharArray): String {
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt, ITERATIONS), GCMParameterSpec(TAG_BITS, iv))
        // The iteration count is authenticated too: changing it breaks the tag.
        cipher.updateAAD(aad(ITERATIONS))
        val data = cipher.doFinal(plain.toByteArray())
        val base64 = Base64.getEncoder()
        return JSONObject()
            .put("app", BackupData.APP_ID)
            .put("format", ENCRYPTED_FORMAT)
            .put(
                ENCRYPTED,
                JSONObject()
                    .put("iterations", ITERATIONS)
                    .put("salt", base64.encodeToString(salt))
                    .put("iv", base64.encodeToString(iv))
                    .put("data", base64.encodeToString(data)),
            )
            .toString()
    }

    @SuppressLint("NewApi") // Only reached when encryptionSupported(), i.e. Android 8+.
    private fun decrypt(encrypted: JSONObject, password: CharArray): String {
        if (!encryptionSupported()) throw InvalidBackupException(Reason.ENCRYPTION_UNSUPPORTED)
        val base64 = Base64.getDecoder()
        fun bytes(name: String): ByteArray =
            try {
                base64.decode(encrypted.getString(name))
            } catch (_: JSONException) {
                throw InvalidBackupException(Reason.NOT_A_BACKUP)
            } catch (_: IllegalArgumentException) {
                throw InvalidBackupException(Reason.NOT_A_BACKUP)
            }
        val iterations = encrypted.optInt("iterations")
        val salt = bytes("salt")
        val iv = bytes("iv")
        val data = bytes("data")
        if (iterations !in 1..10_000_000 || iv.size != IV_BYTES) throw InvalidBackupException(Reason.NOT_A_BACKUP)
        return try {
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.DECRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(aad(iterations))
            cipher.doFinal(data).decodeToString()
        } catch (_: GeneralSecurityException) {
            // GCM can't tell a wrong password from a damaged file; the password is far likelier.
            throw InvalidBackupException(Reason.WRONG_PASSWORD)
        }
    }

    private fun aad(iterations: Int): ByteArray =
        "${BackupData.APP_ID}:$ENCRYPTED_FORMAT:$iterations".toByteArray()

    private fun key(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        try {
            val bytes = SecretKeyFactory.getInstance(KDF).generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}

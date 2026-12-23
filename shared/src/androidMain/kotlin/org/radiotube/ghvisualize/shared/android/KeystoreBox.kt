package org.radiotube.ghvisualize.shared.android

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.IOException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts data with an AES-256-GCM key that lives in the Android Keystore
 * (in secure hardware where the phone has it); the key never leaves it, so
 * a copy of the app's files is useless elsewhere.
 *
 * Blob format: version byte 1, 12-byte IV, ciphertext with the GCM tag.
 */
class KeystoreBox(private val alias: String = "ghvisualize-state") {
    private val keyStore: KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun key(): SecretKey {
        (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    fun encrypt(plaintext: ByteArray): ByteArray {
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.ENCRYPT_MODE, key())
        val iv = c.iv
        check(iv.size == IV_SIZE) { "unexpected IV size" }
        return byteArrayOf(VERSION) + iv + c.doFinal(plaintext)
    }

    fun decrypt(blob: ByteArray): ByteArray {
        if (blob.size < 1 + IV_SIZE + 16 || blob[0] != VERSION) throw IOException("not an encrypted state file")
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, blob, 1, IV_SIZE))
        return c.doFinal(blob, 1 + IV_SIZE, blob.size - 1 - IV_SIZE)
    }

    /** Forget the key (everything encrypted with it becomes unreadable). */
    fun deleteKey() {
        if (keyStore.containsAlias(alias)) keyStore.deleteEntry(alias)
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
        const val VERSION: Byte = 1
    }
}

/**
 * A file whose whole content is encrypted with a [KeystoreBox], replaced
 * atomically (written to a temporary file, then renamed).
 */
class EncryptedFile(private val file: File, private val box: KeystoreBox) {
    /** Null when there is no file yet. */
    fun read(): ByteArray? {
        if (!file.exists()) return null
        return box.decrypt(file.readBytes())
    }

    fun write(plaintext: ByteArray) {
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.outputStream().use { out ->
            out.write(box.encrypt(plaintext))
            out.fd.sync()
        }
        if (!tmp.renameTo(file)) throw IOException("could not replace ${file.name}")
    }

    fun delete() {
        file.delete()
    }
}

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
import org.radiotube.ghvisualize.shared.phone.StateFile

/**
 * Encrypts data with an AES-256-GCM key that lives in the Android Keystore
 * (in secure hardware where the phone has it); the key never leaves it, so
 * a copy of the app's files is useless elsewhere.
 *
 * Blob format: version byte 1, 12-byte IV, ciphertext with the GCM tag.
 */
class KeystoreBox(private val alias: String = "ghvisualize-state") {
    private val keyStore: KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun savedKey(): SecretKey? = keyStore.getKey(alias, null) as? SecretKey

    private fun key(): SecretKey {
        savedKey()?.let { return it }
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
        // Never a new key here: it would take the place of one that is only out of reach now.
        val key = savedKey() ?: throw IOException("the key for the saved data is not in the Keystore")
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, blob, 1, IV_SIZE))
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
class EncryptedFile(private val file: File, private val box: KeystoreBox) : StateFile {
    override fun read(): ByteArray? {
        if (!file.exists()) return null
        return box.decrypt(file.readBytes())
    }

    override fun write(bytes: ByteArray) {
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.outputStream().use { out ->
            out.write(box.encrypt(bytes))
            out.fd.sync()
        }
        if (!tmp.renameTo(file)) throw IOException("could not replace ${file.name}")
    }

    override fun setAside() {
        if (!file.exists()) return
        val aside = File(file.parentFile, "${file.name}.unreadable-${System.currentTimeMillis()}")
        if (!file.renameTo(aside)) throw IOException("could not put ${file.name} aside")
    }

    fun delete() {
        file.delete()
    }
}

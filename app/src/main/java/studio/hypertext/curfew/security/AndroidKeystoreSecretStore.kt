package studio.hypertext.curfew.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.io.encoding.Base64

/**
 * Encrypts local secrets with a device-held Android Keystore key and stores ciphertext in
 * no-backup files. Callers use stable identifiers; plaintext is returned only after successful
 * decryption.
 */
class AndroidKeystoreSecretStore(
    context: Context,
    private val keyAlias: String = "curfew-device-secrets-v1",
) : SecretStore {
    private val directory =
        File(context.noBackupFilesDir, "secure-secrets").also {
            check(it.mkdirs() || it.isDirectory) { "secure secret storage is unavailable" }
        }

    override fun put(
        identifier: String,
        secret: ByteArray,
    ) = synchronized(operationLock) {
        require(identifier.isNotBlank())
        require(secret.isNotEmpty())
        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val ciphertext = cipher.doFinal(secret)
        val payload = ByteArray(1 + cipher.iv.size + ciphertext.size)
        payload[0] = cipher.iv.size.toByte()
        cipher.iv.copyInto(payload, 1)
        ciphertext.copyInto(payload, 1 + cipher.iv.size)
        val destination = fileFor(identifier)
        val temporary = File(directory, "${destination.name}.new")
        temporary.outputStream().use { stream ->
            stream.write(payload)
            stream.fd.sync()
        }
        check(temporary.renameTo(destination)) { "could not persist encrypted secret" }
    }

    override fun get(identifier: String): ByteArray? =
        synchronized(operationLock) {
            val source = fileFor(identifier)
            if (!source.exists()) return@synchronized null
            val payload = source.readBytes()
            require(payload.isNotEmpty()) { "encrypted secret is malformed" }
            val ivSize = payload[0].toInt() and 0xff
            require(ivSize in 12..16 && payload.size > 1 + ivSize) {
                "encrypted secret is malformed"
            }
            val iv = payload.copyOfRange(1, 1 + ivSize)
            val ciphertext = payload.copyOfRange(1 + ivSize, payload.size)
            try {
                decryptPayload(getExistingKey(), iv, ciphertext)
            } catch (_: Exception) {
                cachedKeys.remove(keyAlias)
                decryptPayload(getExistingKey(forceReload = true), iv, ciphertext)
            }
        }

    private fun decryptPayload(
        secretKey: SecretKey,
        iv: ByteArray,
        ciphertext: ByteArray,
    ): ByteArray {
        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext)
    }

    override fun getOrPut(
        identifier: String,
        create: () -> ByteArray,
    ): ByteArray =
        synchronized(operationLock) {
            get(identifier) ?: create().also { put(identifier, it) }
        }

    override fun delete(identifier: String) =
        synchronized(operationLock) {
            val file = fileFor(identifier)
            if (file.exists()) check(file.delete()) { "could not delete encrypted secret" }
        }

    private fun fileFor(identifier: String): File {
        val digest =
            MessageDigest
                .getInstance("SHA-256")
                .digest(identifier.toByteArray(Charsets.UTF_8))
        val name = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(digest)
        return File(directory, "$name.secret")
    }

    private fun getExistingKey(forceReload: Boolean = false): SecretKey {
        if (!forceReload) {
            cachedKeys[keyAlias]?.let { return it }
        }
        val key = requireNotNull(keyStore().getKey(keyAlias, null) as? SecretKey)
        cachedKeys[keyAlias] = key
        return key
    }

    private fun getOrCreateKey(): SecretKey {
        cachedKeys[keyAlias]?.let { return it }
        val existing = keyStore().getKey(keyAlias, null) as? SecretKey
        if (existing != null) {
            cachedKeys[keyAlias] = existing
            return existing
        }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec
                    .Builder(
                        keyAlias,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                    ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build(),
            )
            generateKey().also { cachedKeys[keyAlias] = it }
        }
    }

    private fun keyStore(): KeyStore =
        KeyStore.getInstance("AndroidKeyStore").apply {
            load(null)
        }

    private companion object {
        // Android's alias belongs to the process UID, not an individual store instance.
        val operationLock = Any()
        val cachedKeys = mutableMapOf<String, SecretKey>()
        const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
    }
}


package com.example.appbiometricverification

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import java.nio.ByteBuffer

class FaceTemplateStorage(
    context: Context,
    username: String
) {

    private val appContext = context.applicationContext

    // Identificador anónimo para no utilizar el nombre de usuario
    // directamente como nombre del archivo.
    private val userHash = MessageDigest
        .getInstance("SHA-256")
        .digest(username.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    private val templateFile = File(
        appContext.filesDir,
        "face_template_$userHash.enc"
    )
    private val embeddingsFile = File(
        appContext.filesDir,
        "face_embeddings_$userHash.enc"
    )

    private val keyAlias = "face_template_key_$userHash"

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_SIZE = 12
        private const val TAG_SIZE = 128
    }

    private fun getOrCreateSecretKey(): SecretKey {

        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE)
        keyStore.load(null)

        val existingKey = keyStore.getKey(keyAlias, null)

        if (existingKey is SecretKey) {
            return existingKey
        }

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )

        val keySpec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or
                    KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(
                KeyProperties.ENCRYPTION_PADDING_NONE
            )
            .setRandomizedEncryptionRequired(true)
            .setKeySize(256)
            .build()

        keyGenerator.init(keySpec)

        return keyGenerator.generateKey()
    }

    fun save(bitmap: Bitmap): Boolean {

        return try {

            // Convertir temporalmente la imagen a bytes
            val outputStream = ByteArrayOutputStream()

            val compressed = bitmap.compress(
                Bitmap.CompressFormat.JPEG,
                100,
                outputStream
            )

            if (!compressed) {
                return false
            }

            val imageBytes = outputStream.toByteArray()

            // Cifrar la imagen
            val cipher = Cipher.getInstance(TRANSFORMATION)

            cipher.init(
                Cipher.ENCRYPT_MODE,
                getOrCreateSecretKey()
            )

            val encryptedBytes = cipher.doFinal(imageBytes)

            // Guardar IV + contenido cifrado
            val fileBytes = cipher.iv + encryptedBytes

            templateFile.writeBytes(fileBytes)

            true

        } catch (e: Exception) {

            false

        }
    }

    fun load(): Bitmap? {

        return try {

            if (!templateFile.exists()) {
                return null
            }

            val fileBytes = templateFile.readBytes()

            if (fileBytes.size <= IV_SIZE) {
                return null
            }

            // Recuperar IV y contenido cifrado
            val iv = fileBytes.copyOfRange(0, IV_SIZE)

            val encryptedBytes = fileBytes.copyOfRange(
                IV_SIZE,
                fileBytes.size
            )

            // Descifrar
            val cipher = Cipher.getInstance(TRANSFORMATION)

            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateSecretKey(),
                GCMParameterSpec(TAG_SIZE, iv)
            )

            val imageBytes = cipher.doFinal(encryptedBytes)

            BitmapFactory.decodeByteArray(
                imageBytes,
                0,
                imageBytes.size
            )

        } catch (e: Exception) {

            null

        }
    }

    fun exists(): Boolean {
        return templateFile.exists()
    }

    fun delete(): Boolean {

        return try {

            val fileDeleted = if (templateFile.exists()) {
                templateFile.delete()
            } else {
                true
            }

            if (!fileDeleted) {
                return false
            }

            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE)
            keyStore.load(null)

            if (keyStore.containsAlias(keyAlias)) {
                keyStore.deleteEntry(keyAlias)
            }

            true

        } catch (e: Exception) {

            false

        }
    }

    // Guarda tres embeddings cifrados por usuario.
    fun saveEmbeddings(embeddings: List<FloatArray>): Boolean {
        return try {

            if (embeddings.size != 3) return false

            if (embeddings.any { it.size != 128 }) return false

            if (embeddings.any { vector ->
                    vector.any { !it.isFinite() }
                }) return false

            val buffer = ByteBuffer.allocate(3 * 128 * 4)

            embeddings.forEach { embedding ->
                embedding.forEach { value ->
                    buffer.putFloat(value)
                }
            }

            val cipher = Cipher.getInstance(TRANSFORMATION)

            cipher.init(
                Cipher.ENCRYPT_MODE,
                getOrCreateSecretKey()
            )

            val encryptedBytes = cipher.doFinal(buffer.array())

            val fileBytes = cipher.iv + encryptedBytes

            embeddingsFile.writeBytes(fileBytes)

            true

        } catch (e: Exception) {
            false
        }
    }

    // Recupera y descifra los tres embeddings.
    fun loadEmbeddings(): List<FloatArray>? {
        return try {

            if (!embeddingsFile.exists()) return null

            val fileBytes = embeddingsFile.readBytes()

            if (fileBytes.size <= IV_SIZE) return null

            val iv = fileBytes.copyOfRange(0, IV_SIZE)

            val encryptedBytes = fileBytes.copyOfRange(
                IV_SIZE,
                fileBytes.size
            )

            val cipher = Cipher.getInstance(TRANSFORMATION)

            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateSecretKey(),
                GCMParameterSpec(TAG_SIZE, iv)
            )

            val decryptedBytes = cipher.doFinal(encryptedBytes)

            if (decryptedBytes.size != 3 * 128 * 4) {
                return null
            }

            val buffer = ByteBuffer.wrap(decryptedBytes)

            List(3) {
                FloatArray(128) {
                    buffer.float
                }
            }

        } catch (e: Exception) {
            null
        }
    }

    fun hasEmbeddings(): Boolean {
        return embeddingsFile.exists()
    }

    fun deleteEmbeddings(): Boolean {
        return try {
            if (embeddingsFile.exists()) {
                embeddingsFile.delete()
            } else {
                true
            }
        } catch (e: Exception) {
            false
        }
    }

}

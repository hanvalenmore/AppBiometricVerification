
package com.example.appbiometricverification

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

class LocalAuthManager(context: Context) {

    private val preferences = context.getSharedPreferences(
        "authentication_data",
        Context.MODE_PRIVATE
    )

    companion object {
        private const val KEY_ALIAS = "biometric_auth_key"
        private const val RECORD_KEY = "credential_record"

        private const val MAX_ATTEMPTS = 5
        private const val LOCKOUT_TIME = 60_000L

        private const val HASH_ITERATIONS = 120_000
        private const val HASH_LENGTH = 256
    }

    enum class CreateAccountResult {
        CREATED,
        ALREADY_EXISTS,
        INVALID_INPUT,
        ERROR
    }

    sealed class AuthResult {
        object Success : AuthResult()
        object NoAccount : AuthResult()
        object Error : AuthResult()

        data class Invalid(
            val attemptsRemaining: Int
        ) : AuthResult()

        data class Locked(
            val remainingMillis: Long
        ) : AuthResult()
    }

    // Comprobar si existe al menos una cuenta
    fun isAccountCreated(): Boolean {
        return try {
            readDatabase().getJSONObject("accounts").length() > 0
        } catch (e: Exception) {
            false
        }
    }

    // Crear una cuenta nueva
    fun createAccount(
        username: String,
        password: String
    ): CreateAccountResult {

        val normalizedUsername = username.trim().lowercase()

        if (normalizedUsername.length < 3 || password.length < 8) {
            return CreateAccountResult.INVALID_INPUT
        }

        return try {
            val database = readDatabase()
            val accounts = database.getJSONObject("accounts")

            if (accounts.has(normalizedUsername)) {
                return CreateAccountResult.ALREADY_EXISTS
            }

            val salt = ByteArray(16)
            SecureRandom().nextBytes(salt)

            val passwordHash = hashPassword(password, salt)

            val account = JSONObject().apply {
                put("username", username.trim())
                put("salt", encode(salt))
                put("hash", encode(passwordHash))
                put("failedAttempts", 0)
                put("lockoutUntil", 0L)
            }

            accounts.put(normalizedUsername, account)

            saveEncryptedDatabase(database)

            CreateAccountResult.CREATED

        } catch (e: Exception) {
            CreateAccountResult.ERROR
        }
    }

    // Autenticar una cuenta específica
    fun authenticate(
        username: String,
        password: String
    ): AuthResult {

        val normalizedUsername = username.trim().lowercase()

        return try {
            val database = readDatabase()
            val accounts = database.getJSONObject("accounts")

            if (!accounts.has(normalizedUsername)) {
                return AuthResult.NoAccount
            }

            val account = accounts.getJSONObject(normalizedUsername)

            val lockoutUntil = account.getLong("lockoutUntil")
            val currentTime = System.currentTimeMillis()

            if (currentTime < lockoutUntil) {
                return AuthResult.Locked(
                    lockoutUntil - currentTime
                )
            }

            val salt = decode(account.getString("salt"))
            val savedHash = decode(account.getString("hash"))

            val enteredHash = hashPassword(password, salt)

            val passwordCorrect = MessageDigest.isEqual(
                savedHash,
                enteredHash
            )

            if (passwordCorrect) {

                account.put("failedAttempts", 0)
                account.put("lockoutUntil", 0L)

                saveEncryptedDatabase(database)

                AuthResult.Success

            } else {
                registerFailedAttempt(database, account)
            }

        } catch (e: Exception) {
            AuthResult.Error
        }
    }

    // Registrar intentos fallidos de una cuenta
    private fun registerFailedAttempt(
        database: JSONObject,
        account: JSONObject
    ): AuthResult {

        val attempts = account.getInt("failedAttempts") + 1

        if (attempts >= MAX_ATTEMPTS) {

            account.put("failedAttempts", 0)

            account.put(
                "lockoutUntil",
                System.currentTimeMillis() + LOCKOUT_TIME
            )

            saveEncryptedDatabase(database)

            return AuthResult.Locked(LOCKOUT_TIME)
        }

        account.put("failedAttempts", attempts)

        saveEncryptedDatabase(database)

        return AuthResult.Invalid(
            MAX_ATTEMPTS - attempts
        )
    }

    // Generar hash de contraseña
    private fun hashPassword(
        password: String,
        salt: ByteArray
    ): ByteArray {

        val specification = PBEKeySpec(
            password.toCharArray(),
            salt,
            HASH_ITERATIONS,
            HASH_LENGTH
        )

        return try {
            SecretKeyFactory
                .getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(specification)
                .encoded
        } finally {
            specification.clearPassword()
        }
    }

    // Obtener o generar la clave de cifrado
    private fun getEncryptionKey(): SecretKey {

        val keyStore = KeyStore.getInstance("AndroidKeyStore")
        keyStore.load(null)

        val existingKey = keyStore.getKey(
            KEY_ALIAS,
            null
        ) as? SecretKey

        if (existingKey != null) {
            return existingKey
        }

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )

        val specification = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or
                    KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(
                KeyProperties.ENCRYPTION_PADDING_NONE
            )
            .setKeySize(256)
            .build()

        generator.init(specification)

        return generator.generateKey()
    }

    // Guardar la base de datos cifrada
    private fun saveEncryptedDatabase(database: JSONObject) {

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")

        cipher.init(
            Cipher.ENCRYPT_MODE,
            getEncryptionKey()
        )

        val encryptedData = cipher.doFinal(
            database.toString().toByteArray(Charsets.UTF_8)
        )

        val storedRecord = JSONObject().apply {
            put("iv", encode(cipher.iv))
            put("data", encode(encryptedData))
        }

        preferences.edit()
            .putString(RECORD_KEY, storedRecord.toString())
            .commit()
    }

    // Leer la base de datos y migrar el registro anterior
    private fun readDatabase(): JSONObject {

        val storedText = preferences.getString(
            RECORD_KEY,
            null
        )

        if (storedText == null) {
            return JSONObject().put("accounts", JSONObject())
        }

        val storedRecord = JSONObject(storedText)

        val iv = decode(storedRecord.getString("iv"))
        val encryptedData = decode(storedRecord.getString("data"))

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")

        cipher.init(
            Cipher.DECRYPT_MODE,
            getEncryptionKey(),
            GCMParameterSpec(128, iv)
        )

        val decryptedData = cipher.doFinal(encryptedData)

        val oldDatabase = JSONObject(
            String(decryptedData, Charsets.UTF_8)
        )

        // Si ya tiene el formato multiusuario, devolverlo
        if (oldDatabase.has("accounts")) {
            return oldDatabase
        }

        // Migrar la cuenta del formato anterior
        val accounts = JSONObject()

        if (oldDatabase.has("username")) {

            val username = oldDatabase.getString("username")
            val normalizedUsername = username.trim().lowercase()

            accounts.put(normalizedUsername, oldDatabase)
        }

        val newDatabase = JSONObject().apply {
            put("accounts", accounts)
        }

        saveEncryptedDatabase(newDatabase)

        return newDatabase
    }

    private fun encode(data: ByteArray): String {
        return Base64.encodeToString(data, Base64.NO_WRAP)
    }

    private fun decode(data: String): ByteArray {
        return Base64.decode(data, Base64.NO_WRAP)
    }
}

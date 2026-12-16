
package com.goalradar.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class TokenManager(context: Context) {

    companion object {
        private const val PREFS_NAME = "gol_pusula_secure_session"
        private const val TOKEN_KEY = "encrypted_access_token"
        private const val KEY_ALIAS = "gol_pusula_token_key"

        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_LENGTH = 128
        private const val IV_LENGTH = 12
    }

    private val appContext = context.applicationContext

    private val preferences = appContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val lock = Any()

    /**
     * Kullanıcı token'ını şifreleyerek kaydeder.
     */
    fun saveToken(token: String) {
        synchronized(lock) {
            val cleanToken = token.trim()

            require(cleanToken.isNotEmpty()) {
                "Boş token kaydedilemez."
            }

            val encryptedToken = encrypt(cleanToken)

            preferences.edit()
                .putString(TOKEN_KEY, encryptedToken)
                .apply()
        }
    }

    /**
     * Kaydedilmiş token'ı güvenli şekilde çözer.
     * Token okunamazsa null döndürür.
     */
    fun getToken(): String? {
        synchronized(lock) {
            val encryptedToken = preferences.getString(
                TOKEN_KEY,
                null
            ) ?: return null

            return try {
                decrypt(encryptedToken)
            } catch (e: Exception) {
                preferences.edit()
                    .remove(TOKEN_KEY)
                    .apply()

                null
            }
        }
    }

    /**
     * Kullanıcının geçerli bir token kaydı olup olmadığını kontrol eder.
     */
    fun hasToken(): Boolean {
        return !getToken().isNullOrBlank()
    }

    /**
     * API isteklerinde kullanılacak Authorization başlığını verir.
     */
    fun getAuthorizationHeader(): String? {
        val token = getToken() ?: return null

        return if (token.startsWith("Bearer ", ignoreCase = true)) {
            token
        } else {
            "Bearer $token"
        }
    }

    /**
     * Başarılı giriş yanıtındaki token'ı kaydeder.
     */
    fun saveLoginResult(result: AuthResult): Boolean {
        if (!result.success) return false

        val token = result.token
            ?.takeIf { it.isNotBlank() }
            ?: return false

        saveToken(token)
        return true
    }

    /**
     * Kullanıcı oturumunu kapatır ve token kaydını siler.
     */
    fun clearToken() {
        synchronized(lock) {
            preferences.edit()
                .remove(TOKEN_KEY)
                .apply()
        }
    }

    /**
     * Şifreleme işlemi.
     */
    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)

        cipher.init(
            Cipher.ENCRYPT_MODE,
            getOrCreateSecretKey()
        )

        val encryptedBytes = cipher.doFinal(
            plainText.toByteArray(Charsets.UTF_8)
        )

        val iv = cipher.iv

        val combined = ByteArray(
            iv.size + encryptedBytes.size
        )

        System.arraycopy(
            iv,
            0,
            combined,
            0,
            iv.size
        )

        System.arraycopy(
            encryptedBytes,
            0,
            combined,
            iv.size,
            encryptedBytes.size
        )

        return Base64.encodeToString(
            combined,
            Base64.NO_WRAP
        )
    }

    /**
     * Şifrelenmiş token'ı çözme işlemi.
     */
    private fun decrypt(encryptedText: String): String {
        val combined = Base64.decode(
            encryptedText,
            Base64.NO_WRAP
        )

        require(combined.size > IV_LENGTH) {
            "Şifrelenmiş token verisi geçersiz."
        }

        val iv = combined.copyOfRange(
            0,
            IV_LENGTH
        )

        val encryptedBytes = combined.copyOfRange(
            IV_LENGTH,
            combined.size
        )

        val cipher = Cipher.getInstance(TRANSFORMATION)

        cipher.init(
            Cipher.DECRYPT_MODE,
            getOrCreateSecretKey(),
            GCMParameterSpec(GCM_TAG_LENGTH, iv)
        )

        val decryptedBytes = cipher.doFinal(encryptedBytes)

        return String(
            decryptedBytes,
            Charsets.UTF_8
        )
    }

    /**
     * Android Keystore üzerinde AES anahtarı oluşturur
     * veya mevcut anahtarı getirir.
     */
    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(
            ANDROID_KEYSTORE
        ).apply {
            load(null)
        }

        val existingKey = keyStore.getKey(
            KEY_ALIAS,
            null
        ) as? SecretKey

        if (existingKey != null) {
            return existingKey
        }

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )

        val keySpec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or
                KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(
                KeyProperties.BLOCK_MODE_GCM
            )
            .setEncryptionPaddings(
                KeyProperties.ENCRYPTION_PADDING_NONE
            )
            .setRandomizedEncryptionRequired(true)
            .build()

        keyGenerator.init(keySpec)

        return keyGenerator.generateKey()
    }
}

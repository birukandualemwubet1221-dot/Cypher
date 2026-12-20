package com.cypher.assistant

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

class Vault(context: Context) {

    private val preferences =
        context.getSharedPreferences("cypher_vault", Context.MODE_PRIVATE)

    private val alias = "CypherLocalKeyV1"

    private val key: SecretKey by lazy {
        val store = KeyStore.getInstance("AndroidKeyStore")
        store.load(null)

        if (store.containsAlias(alias)) {
            store.getKey(alias, null) as SecretKey
        } else {
            val generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES,
                "AndroidKeyStore"
            )

            generator.init(
                KeyGenParameterSpec.Builder(
                    alias,
                    KeyProperties.PURPOSE_ENCRYPT or
                        KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(
                        KeyProperties.ENCRYPTION_PADDING_NONE
                    )
                    .setKeySize(256)
                    .build()
            )
            generator.generateKey()
        }
    }

    @Synchronized
    fun put(name: String, value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(name.toByteArray(StandardCharsets.UTF_8))

        val encrypted = cipher.doFinal(
            value.toByteArray(StandardCharsets.UTF_8)
        )

        val bytes = cipher.iv + encrypted

        preferences.edit().putString(
            name,
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        ).apply()
    }

    @Synchronized
    fun get(name: String, fallback: String = ""): String {
        val encoded = preferences.getString(name, null)
            ?: return fallback

        val data = Base64.decode(encoded, Base64.NO_WRAP)
        require(data.size >= 28) {
            "Invalid encrypted record."
        }

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")

        cipher.init(
            Cipher.DECRYPT_MODE,
            key,
            GCMParameterSpec(128, data.copyOfRange(0, 12))
        )

        cipher.updateAAD(name.toByteArray(StandardCharsets.UTF_8))

        return String(
            cipher.doFinal(data.copyOfRange(12, data.size)),
            StandardCharsets.UTF_8
        )
    }

    fun remove(name: String) {
        preferences.edit().remove(name).apply()
    }

    fun clear() {
        preferences.edit().clear().apply()
    }

    fun setPassword(password: String) {
        val salt = ByteArray(16)
        SecureRandom().nextBytes(salt)
        val result = derive(password, salt)

        put(
            "password",
            Base64.encodeToString(salt + result, Base64.NO_WRAP)
        )
    }

    fun verifyPassword(password: String): Boolean {
        val saved = get("password")
        if (saved.isBlank()) return false

        val bytes = Base64.decode(saved, Base64.NO_WRAP)
        if (bytes.size != 48) return false

        val expected = bytes.copyOfRange(16, 48)
        val actual = derive(password, bytes.copyOfRange(0, 16))

        return MessageDigest.isEqual(expected, actual)
    }

    private fun derive(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(
            password.toCharArray(),
            salt,
            210000,
            256
        )

        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}

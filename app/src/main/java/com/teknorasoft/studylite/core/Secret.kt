package com.teknorasoft.studylite.core

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The web-mode password, encrypted with a key that never leaves the Android Keystore (AES-GCM).
 * Android 5 (API 21-22) has no such key: nothing is saved there and the student signs in again when the session ends.
 */
object Secret {
    private const val ALIAS = "studylite-web"

    fun seal(plain: String): String? = runCatching {
        if (Build.VERSION.SDK_INT < 23) return null
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        b64(c.iv) + ":" + b64(c.doFinal(plain.toByteArray()))
    }.getOrNull()

    fun open(sealed: String?): String? = runCatching {
        if (sealed == null || Build.VERSION.SDK_INT < 23) return null
        val (iv, data) = sealed.split(":").map { Base64.decode(it, Base64.NO_WRAP) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }
        String(c.doFinal(data))
    }.getOrNull()

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)

    @Suppress("NewApi") // callers check API 23
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
}

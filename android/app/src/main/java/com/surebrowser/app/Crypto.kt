package com.surebrowser.app

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Şifreler Android Keystore'daki donanım destekli anahtarla (AES-GCM) şifrelenip saklanır. */
object Crypto {
    private const val ALIAS = "surebrowser_store"
    @Volatile private var cached: SecretKey? = null
    // Aynı metni her kayıtta yeniden şifrelemeyelim (Keystore çağrıları yavaş, ekranı kilitliyordu)
    private val encCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    @Synchronized private fun key(): SecretKey {
        cached?.let { return it }
        val k = loadOrCreate(); cached = k; return k
    }

    private fun loadOrCreate(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        return g.generateKey()
    }

    fun enc(plain: String): String {
        if (plain.isEmpty()) return ""
        encCache[plain]?.let { return it }
        return encNow(plain).also { encCache[plain] = it }
    }

    private fun encNow(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val out = c.iv + c.doFinal(plain.toByteArray())
        return "enc:" + Base64.encodeToString(out, Base64.NO_WRAP)
    }

    fun dec(s: String): String {
        if (!s.startsWith("enc:")) return s
        return runCatching {
            val b = Base64.decode(s.substring(4), Base64.NO_WRAP)
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12)) }
            String(c.doFinal(b, 12, b.size - 12)).also { encCache[it] = s }
        }.getOrDefault("")
    }
}

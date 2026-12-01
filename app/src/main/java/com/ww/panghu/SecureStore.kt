package com.ww.panghu

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** 服务器地址、登录令牌只存本机，用 Android Keystore AES-GCM 加密。 */
class SecureStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("secure_store", Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build()
        )
        return gen.generateKey()
    }

    private fun put(name: String, value: String?) {
        if (value.isNullOrEmpty()) { prefs.edit().remove(name).apply(); return }
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.ENCRYPT_MODE, key())
        val enc = c.doFinal(value.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(name, Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(enc, Base64.NO_WRAP)).apply()
    }

    private fun get(name: String): String? {
        val packed = prefs.getString(name, null) ?: return null
        return try {
            val (ivB, dataB) = packed.split(":", limit = 2)
            val c = Cipher.getInstance(TRANSFORM)
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(ivB, Base64.NO_WRAP)))
            String(c.doFinal(Base64.decode(dataB, Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (e: Exception) { null }
    }

    /** 服务器地址（明文存也无妨，但统一加密） */
    var server: String?
        get() = get("server")
        set(v) = put("server", v)

    /** 上次登录的用户名，方便下次填 */
    var username: String?
        get() = prefs.getString("username", null)
        set(v) { prefs.edit().putString("username", v).apply() }

    /** 登录得到的 JWT */
    var jwt: String?
        get() = get("jwt")
        set(v) = put("jwt", v)

    /** 或者使用 Avdb 访问令牌（X-API-Key） */
    var apiKey: String?
        get() = get("api_key")
        set(v) = put("api_key", v)

    var playMode: String
        get() = prefs.getString("play_mode", "auto") ?: "auto"
        set(v) { prefs.edit().putString("play_mode", v).apply() }

    val isLoggedIn: Boolean get() = !server.isNullOrEmpty() && (!jwt.isNullOrEmpty() || !apiKey.isNullOrEmpty())

    fun logout() { put("jwt", null); put("api_key", null) }

    companion object {
        private const val ALIAS = "panghu_store_key"
        private const val TRANSFORM = "AES/GCM/NoPadding"
    }
}

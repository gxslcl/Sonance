package com.sonance.player.data.webdav

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * WebDAV 账号与密码本机加密仓库：
 * - 优先使用 AndroidKeyStore 硬件/系统隔离 AES-256-GCM 密钥加密保存；
 * - 若极少数精简车机/定制 ROM 的 KeyStore 异常，则自动回退到应用私有目录随机盐派生的 AES-256-GCM 密钥；
 * - 绝不以明文形式写入 SharedPreferences 或日志。
 */
object WebDavCredentialStore {

    private const val TAG = "WebDavVault"
    private const val PREF_NAME = "sonance_webdav_vault"
    private const val KEY_PAYLOAD = "servers_enc_v1"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEYSTORE_ALIAS = "sonance_webdav_aes_gcm_v1"
    private const val FALLBACK_SALT_FILE = ".webdav_vault_salt"
    private const val PREFIX_KS = "ks1:"
    private const val PREFIX_FB = "fb1:"
    private const val GCM_TAG_BITS = 128

    private val lock = Any()

    fun loadAll(context: Context): List<WebDavServer> = synchronized(lock) {
        val app = context.applicationContext
        val raw = app.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PAYLOAD, null)
            ?.trim()
            .orEmpty()
        if (raw.isEmpty()) return emptyList()
        val json = decryptPayload(app, raw) ?: return emptyList()
        parseServersJson(json)
    }

    fun saveAll(context: Context, servers: List<WebDavServer>): Boolean = synchronized(lock) {
        val app = context.applicationContext
        val json = encodeServersJson(servers)
        val encrypted = encryptPayload(app, json) ?: return false
        app.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PAYLOAD, encrypted)
            .apply()
        true
    }

    internal fun encodeServersJson(servers: List<WebDavServer>): String {
        val arr = JSONArray()
        for (s in servers) {
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("serverUrl", s.serverUrl)
                    put("rootPath", s.normalizedRootPath)
                    put("username", s.username)
                    put("password", s.password)
                    put("allowInsecureHttp", s.allowInsecureHttp)
                    put("playMode", s.playMode.id)
                }
            )
        }
        return arr.toString()
    }

    internal fun parseServersJson(json: String): List<WebDavServer> = runCatching {
        val arr = JSONArray(json)
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "").trim()
                val url = o.optString("serverUrl", "").trim()
                if (id.isEmpty() || url.isEmpty()) continue
                add(
                    WebDavServer(
                        id = id,
                        name = o.optString("name", "").trim().ifEmpty { url },
                        serverUrl = url,
                        rootPath = normalizeWebDavPath(o.optString("rootPath", "/")),
                        username = o.optString("username", ""),
                        password = o.optString("password", ""),
                        allowInsecureHttp = o.optBoolean("allowInsecureHttp", false),
                        playMode = WebDavPlayMode.fromId(o.optString("playMode", ""))
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun encryptPayload(context: Context, plaintext: String): String? {
        val plainBytes = plaintext.toByteArray(Charsets.UTF_8)
        // 1) 首选 AndroidKeyStore AES-GCM
        runCatching {
            val key = getOrCreateKeystoreKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plainBytes)
            PREFIX_KS +
                Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
                Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
        }.onSuccess { return it }
            .onFailure { Log.w(TAG, "KeyStore 加密回退本地加密方案: ${it.message}") }

        // 2) 回退应用私有盐派生 AES-256-GCM
        return runCatching {
            val key = getOrCreateFallbackKey(context)
            val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            val cipherBytes = cipher.doFinal(plainBytes)
            PREFIX_FB +
                Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
                Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
        }.onFailure {
            Log.e(TAG, "WebDAV 凭证加密失败: ${it.message}")
        }.getOrNull()
    }

    private fun decryptPayload(context: Context, encoded: String): String? {
        val isKs = encoded.startsWith(PREFIX_KS)
        val isFb = encoded.startsWith(PREFIX_FB)
        if (!isKs && !isFb) return null
        val body = encoded.substring(4)
        val sep = body.indexOf(':')
        if (sep <= 0 || sep >= body.lastIndex) return null
        val iv = runCatching { Base64.decode(body.substring(0, sep), Base64.NO_WRAP) }.getOrNull() ?: return null
        val cipherBytes = runCatching { Base64.decode(body.substring(sep + 1), Base64.NO_WRAP) }.getOrNull() ?: return null

        return runCatching {
            val key = if (isKs) getOrCreateKeystoreKey() else getOrCreateFallbackKey(context)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        }.onFailure {
            Log.w(TAG, "WebDAV 凭证解密失败: ${it.message}")
        }.getOrNull()
    }

    private fun getOrCreateKeystoreKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    private fun getOrCreateFallbackKey(context: Context): SecretKey {
        val saltFile = File(context.noBackupFilesDir, FALLBACK_SALT_FILE)
        val salt = if (saltFile.isFile && saltFile.length() == 32L) {
            saltFile.readBytes()
        } else {
            ByteArray(32).also {
                SecureRandom().nextBytes(it)
                runCatching { saltFile.writeBytes(it) }
            }
        }
        val digest = MessageDigest.getInstance("SHA-256").apply {
            update(context.packageName.toByteArray(Charsets.UTF_8))
            update(salt)
        }.digest()
        return SecretKeySpec(digest, "AES")
    }
}

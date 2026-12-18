package com.sonance.player.data.script

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** 解密并通过校验的脚本容器 */
data class DecryptedScript(
    val info: ScriptContainerInfo,
    val plaintext: String
)

/**
 * `sonance-script` v4 加密容器：解析 / 解密 / 校验 / 按次授权扣减后重新打包。
 *
 * 容器结构（JSON）：
 * `{fmt:"sonance-script", v:4, cipher:"aes-256-gcm", id, name, kind, parent, salt, iv, data, sum, exp, uses}`
 * - 密钥：`HMAC-SHA256(keyK, "s/nc-player/scr/kdf-v2" + salt)[0..32]`
 * - 加密：AES-256-GCM，AAD = `sonance-script/4/{id}/{kind}/{parent}/{exp}/{uses}`
 * - `sum`：明文 SHA-256（Base64）
 *
 * 纯 JVM 实现（自带 Base64、只用 javax.crypto），可直接在 JVM 单测里跑。
 */
object ScriptContainer {

    const val FORMAT = "sonance-script"
    const val VERSION = 4

    private const val KDF_INFO = "s/nc-player/scr/kdf-v2"
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val TAG_BITS = 128
    private const val TAG_LEN = TAG_BITS / 8

    private val KEY_TABLE = arrayOf(
        intArrayOf(58, 113, 92, 14, 146, 72, 179, 103),
        intArrayOf(212, 25, 47, 134, 91, 200, 3, 126),
        intArrayOf(97, 237, 56, 165, 12, 151, 66, 251),
        intArrayOf(136, 43, 198, 81, 116, 15, 227, 154)
    )

    private val keyK: ByteArray = run {
        val out = ByteArray(32)
        var p = 0
        for (i in 0 until 4) {
            val b3 = KEY_TABLE[i]
            val b4 = KEY_TABLE[(i + 3) % 4]
            for (j in 0 until 8) {
                out[p++] = ((b3[j] xor b4[j]) xor (i * 29)).toByte()
            }
        }
        out
    }

    /** 文本是否看起来是 sonance-script 容器（用于导入时给出更准确的错误提示） */
    fun looksLikeContainer(raw: String): Boolean {
        val text = raw.removePrefix("\uFEFF").trimStart()
        if (!text.startsWith("{")) return false
        val obj = runCatching { JSONObject(text) }.getOrNull()
        if (obj != null) return obj.optString("fmt", "") == FORMAT
        val head = text.take(256)
        return head.contains("\"sonance-script\"") || head.contains("'sonance-script'")
    }

    /**
     * 解密并做完整校验（格式、版本、AEAD、明文摘要、有效期、次数）。
     *
     * @throws ScriptContainerException 任何一步不通过，message 可直接展示给用户
     */
    fun decrypt(raw: String, nowMs: Long = System.currentTimeMillis()): DecryptedScript {
        val obj = parseObject(raw)
        val fmt = obj.optString("fmt", "")
        if (fmt != FORMAT) throw ScriptContainerException("不是音源脚本容器")
        val v = obj.optInt("v", 0)
        if (v != VERSION) {
            throw ScriptContainerException("容器版本 $v 不受支持（本机只认 v4，请用当前工具重新打包）")
        }
        val salt = Base64Codec.decode(obj.optString("salt", ""))
        if (salt.size != SALT_LEN) throw ScriptContainerException("容器 salt 长度不对")
        val iv = Base64Codec.decode(obj.optString("iv", ""))
        if (iv.size != IV_LEN) throw ScriptContainerException("容器 iv 长度不对")
        val data = Base64Codec.decode(obj.optString("data", ""))
        if (data.size <= TAG_LEN) throw ScriptContainerException("容器密文损坏")

        val id = obj.optString("id", "")
        val name = obj.optString("name", "")
        val kind = obj.optString("kind", "").ifBlank { "master" }
        val parent = obj.optString("parent", "")
        val exp = obj.optLong("exp", 0L)
        val uses = obj.optInt("uses", 0)
        val info = ScriptContainerInfo(
            id = id,
            name = name,
            kind = kind,
            parent = parent,
            expMs = exp,
            uses = uses
        )

        val plainBytes = try {
            val aesKey = deriveAesKey(salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(aesKey, "AES"), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(aadOf(info))
            cipher.doFinal(data)
        } catch (e: javax.crypto.AEADBadTagException) {
            throw ScriptContainerException("这份音源文件校验失败：可能被改动过，或与本版本应用不匹配。请向作者要新的文件")
        } catch (e: Exception) {
            throw ScriptContainerException("这份音源文件校验失败：可能被改动过，或与本版本应用不匹配。请向作者要新的文件")
        }

        val sumRaw = obj.optString("sum", "")
        if (sumRaw.isNotBlank()) {
            val expected = Base64Codec.decode(sumRaw)
            val actual = sha256(plainBytes)
            if (!expected.contentEquals(actual)) {
                throw ScriptContainerException("脚本校验失败（文件损坏或版本不符）")
            }
        }

        val plaintext = String(plainBytes, Charsets.UTF_8)
        if (plaintext.isBlank()) throw ScriptContainerException("解密结果为空")

        if (exp > 0L && nowMs > exp) {
            val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(exp))
            throw ScriptContainerException("这份音源已过期（有效期至 $date）")
        }
        if (kind == "ticket" && uses <= 0) {
            throw ScriptContainerException("这份音源的使用次数已用尽")
        }
        return DecryptedScript(info = info, plaintext = plaintext)
    }

    /**
     * 把一份 ticket 容器扣掉一次使用次数并用全新 salt / iv 重新加密，返回新的容器文本。
     *
     * 主文件（master）没有次数限制，返回 null（调用方直接存原文即可）。
     * 会在扣减前做一次完整校验（含有效期），非法文件不会被打包出去。
     */
    fun consumeTicketUse(
        raw: String,
        nowMs: Long = System.currentTimeMillis(),
        random: SecureRandom = SecureRandom()
    ): String? {
        val dec = decrypt(raw, nowMs)
        if (!dec.info.isTicket) return null
        val remaining = (dec.info.uses - 1).coerceAtLeast(0)
        return repack(
            info = dec.info.copy(uses = remaining),
            plaintext = dec.plaintext,
            random = random
        )
    }

    /**
     * 用新 salt / iv 重新加密明文，按 [info] 的字段拼出 v4 容器 JSON。
     */
    fun repack(
        info: ScriptContainerInfo,
        plaintext: String,
        random: SecureRandom = SecureRandom()
    ): String {
        val salt = ByteArray(SALT_LEN).also { random.nextBytes(it) }
        val iv = ByteArray(IV_LEN).also { random.nextBytes(it) }
        val plainBytes = plaintext.toByteArray(Charsets.UTF_8)
        val aesKey = deriveAesKey(salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(aesKey, "AES"), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(aadOf(info))
        val ctAndTag = cipher.doFinal(plainBytes)
        val sum = Base64Codec.encode(sha256(plainBytes))

        return JSONObject().apply {
            put("fmt", FORMAT)
            put("v", VERSION)
            put("cipher", "aes-256-gcm")
            put("id", info.id)
            put("name", info.name)
            put("kind", info.kind)
            put("parent", info.parent)
            put("salt", Base64Codec.encode(salt))
            put("iv", Base64Codec.encode(iv))
            put("data", Base64Codec.encode(ctAndTag))
            put("sum", sum)
            put("exp", info.expMs)
            put("uses", info.uses)
        }.toString()
    }

    private fun parseObject(raw: String): JSONObject {
        val text = raw.removePrefix("\uFEFF").trim()
        if (text.isEmpty()) throw ScriptContainerException("不是音源脚本容器")
        val obj = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw ScriptContainerException("不是音源脚本容器")
        }
        if (obj.optString("fmt", "") != FORMAT) throw ScriptContainerException("不是音源脚本容器")
        return obj
    }

    private fun aadOf(info: ScriptContainerInfo): ByteArray =
        "sonance-script/4/${info.id}/${info.kind}/${info.parent}/${info.expMs}/${info.uses}"
            .toByteArray(Charsets.UTF_8)

    private fun deriveAesKey(salt: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(keyK, "HmacSHA256"))
        mac.update(KDF_INFO.toByteArray(Charsets.UTF_8))
        mac.update(salt)
        return mac.doFinal().copyOf(32)
    }

    internal fun sha256(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(data)
}

class ScriptContainerException(message: String) : Exception(message)

/**
 * 自带的标准 Base64 编解码（`java.util.Base64` 需 API 26，而项目 minSdk 是 24；
 * `android.util.Base64` 在 JVM 单测里是被桩掉的）。
 */
internal object Base64Codec {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    fun encode(data: ByteArray): String {
        val sb = StringBuilder((data.size + 2) / 3 * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val b1 = if (i + 1 < data.size) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (i + 2 < data.size) data[i + 2].toInt() and 0xFF else 0
            val triple = (b0 shl 16) or (b1 shl 8) or b2
            sb.append(ALPHABET[(triple shr 18) and 0x3F])
            sb.append(ALPHABET[(triple shr 12) and 0x3F])
            sb.append(if (i + 1 < data.size) ALPHABET[(triple shr 6) and 0x3F] else '=')
            sb.append(if (i + 2 < data.size) ALPHABET[triple and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }

    fun decode(text: String): ByteArray {
        val out = ByteArrayOutputStream(text.length * 3 / 4 + 3)
        var buffer = 0
        var bits = 0
        for (c in text) {
            val v = when (c) {
                in 'A'..'Z' -> c - 'A'
                in 'a'..'z' -> c - 'a' + 26
                in '0'..'9' -> c - '0' + 52
                '+', '-' -> 62
                '/', '_' -> 63
                '=' -> break
                else -> continue
            }
            buffer = (buffer shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write((buffer shr bits) and 0xFF)
            }
        }
        return out.toByteArray()
    }
}

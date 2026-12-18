package com.sonance.player.data.script

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * `sonance-script` v4 容器的加解密与授权规则。
 *
 * 测试里所有容器都由 [ScriptContainer.repack] 现场生成，不含任何真实授权文件。
 */
class ScriptContainerTest {

    private val sampleJs = "(function(){sonance.register({id:'demo',name:'示例'},{search:function(){return []}});})();"

    private fun masterInfo(
        id: String = "demo",
        expMs: Long = 0L
    ) = ScriptContainerInfo(
        id = id,
        name = "示例音源",
        kind = "master",
        parent = "",
        expMs = expMs,
        uses = 0
    )

    private fun ticketInfo(
        id: String = "demo",
        uses: Int = 3,
        expMs: Long = 0L,
        parent: String = "demo"
    ) = ScriptContainerInfo(
        id = id,
        name = "示例音源",
        kind = "ticket",
        parent = parent,
        expMs = expMs,
        uses = uses
    )

    private fun expectContainerError(raw: String, nowMs: Long = System.currentTimeMillis()): String {
        try {
            ScriptContainer.decrypt(raw, nowMs)
        } catch (e: ScriptContainerException) {
            return e.message.orEmpty()
        }
        fail("expected ScriptContainerException")
        error("unreachable")
    }

    @Test
    fun `repack 与 decrypt 往返保留元信息与明文`() {
        val info = masterInfo(expMs = System.currentTimeMillis() + 86_400_000L)
        val raw = ScriptContainer.repack(info, sampleJs)
        val dec = ScriptContainer.decrypt(raw)
        assertEquals(info, dec.info)
        assertEquals(sampleJs, dec.plaintext)
        assertTrue(ScriptContainer.looksLikeContainer(raw))
    }

    @Test
    fun `固定向量解密验证密钥派生与作者导出一致`() {
        // 用与作者工具一致的算法（独立 Node 实现）生成的容器；改坏 keyK 派生 / AAD / KDF 任一环节都会失败
        val vector = """{"fmt":"sonance-script","v":4,"cipher":"aes-256-gcm","id":"vec","name":"向量","kind":"master","parent":"","exp":0,"uses":0,"salt":"AAECAwQFBgcICQoLDA0ODw==","iv":"AAECAwQFBgcICQoL","data":"6+CBhfGs+WA0BbmW+Emos1XZn/MlE2yiPTMXdde+jWPSmQ==","sum":"EeOwiMLubqoj66ONaoE8062Qx9QqvYh1ULgBxk46FCY="}"""
        val dec = ScriptContainer.decrypt(vector)
        assertEquals("密钥派生校验", dec.plaintext)
        assertEquals("vec", dec.info.id)
        assertEquals("master", dec.info.kind)
    }

    @Test
    fun `密文被篡改时校验失败`() {
        val raw = ScriptContainer.repack(masterInfo(), sampleJs)
        val obj = JSONObject(raw)
        val data = Base64Codec.decode(obj.getString("data"))
        data[0] = (data[0].toInt() xor 0x01).toByte()
        obj.put("data", Base64Codec.encode(data))
        val msg = expectContainerError(obj.toString())
        assertTrue(msg.contains("校验失败"))
    }

    @Test
    fun `AAD 中的字段被改动时校验失败`() {
        // uses 参与 AAD，直接改 JSON 不重新加密会触发 AEAD 校验失败
        val raw = ScriptContainer.repack(ticketInfo(uses = 3), sampleJs)
        val obj = JSONObject(raw)
        obj.put("uses", 99)
        expectContainerError(obj.toString())
    }

    @Test
    fun `明文摘要不符时报错`() {
        val raw = ScriptContainer.repack(masterInfo(), sampleJs)
        val obj = JSONObject(raw)
        val sum = Base64Codec.decode(obj.getString("sum"))
        sum[0] = (sum[0].toInt() xor 0xFF).toByte()
        obj.put("sum", Base64Codec.encode(sum))
        val msg = expectContainerError(obj.toString())
        assertTrue(msg.contains("校验失败"))
    }

    @Test
    fun `非 v4 或非容器文本被拒绝`() {
        assertFalse(ScriptContainer.looksLikeContainer("console.log('hi')"))
        expectContainerError("{}")
        expectContainerError("not json")

        val raw = ScriptContainer.repack(masterInfo(), sampleJs)
        val obj = JSONObject(raw)
        obj.put("v", 3)
        val msg = expectContainerError(obj.toString())
        assertTrue(msg.contains("版本"))
    }

    @Test
    fun `过期容器在有效期之后被拒绝`() {
        val exp = 1_800_000_000_000L
        val raw = ScriptContainer.repack(masterInfo(expMs = exp), sampleJs)
        // 有效期当刻仍可用，过了 1ms 就过期
        assertEquals(sampleJs, ScriptContainer.decrypt(raw, nowMs = exp).plaintext)
        val msg = expectContainerError(raw, nowMs = exp + 1L)
        assertTrue(msg.contains("过期"))
    }

    @Test
    fun `ticket 扣减一次后重新打包且密文完全不同`() {
        val info = ticketInfo(uses = 3)
        val raw = ScriptContainer.repack(info, sampleJs)

        val repacked = ScriptContainer.consumeTicketUse(raw)!!
        assertNotEquals(raw, repacked)

        val before = JSONObject(raw)
        val after = JSONObject(repacked)
        assertNotEquals(before.getString("salt"), after.getString("salt"))
        assertNotEquals(before.getString("iv"), after.getString("iv"))

        val dec = ScriptContainer.decrypt(repacked)
        assertEquals(2, dec.info.uses)
        assertEquals("ticket", dec.info.kind)
        assertEquals(info.parent, dec.info.parent)
        assertEquals(sampleJs, dec.plaintext)
    }

    @Test
    fun `ticket 次数用尽后无法解密或继续扣减`() {
        val raw = ScriptContainer.repack(ticketInfo(uses = 2), sampleJs)
        val once = ScriptContainer.consumeTicketUse(raw)!!
        assertEquals(1, ScriptContainer.decrypt(once).info.uses)

        val twice = ScriptContainer.consumeTicketUse(once)!!
        assertEquals(0, JSONObject(twice).getInt("uses"))
        val msg = expectContainerError(twice)
        assertTrue(msg.contains("次数"))

        val rawZero = ScriptContainer.repack(ticketInfo(uses = 0), sampleJs)
        assertTrue(expectContainerError(rawZero).contains("次数"))
    }

    @Test
    fun `master 容器不参与 ticket 扣减`() {
        val raw = ScriptContainer.repack(masterInfo(), sampleJs)
        assertNull(ScriptContainer.consumeTicketUse(raw))
    }

    @Test
    fun `自带 Base64 与标准实现结果一致`() {
        val samples = listOf(
            ByteArray(0),
            "a".toByteArray(),
            "ab".toByteArray(),
            "abc".toByteArray(),
            "abcd".toByteArray(),
            ByteArray(256) { it.toByte() }
        )
        for (bytes in samples) {
            val encoded = Base64Codec.encode(bytes)
            assertEquals(java.util.Base64.getEncoder().encodeToString(bytes), encoded)
            assertArrayEquals(bytes, Base64Codec.decode(encoded))
        }
        // 容忍 URL-safe 字符与缺失的 padding
        val raw = ByteArray(17) { (it * 7 + 3).toByte() }
        val urlsafe = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(raw)
        assertArrayEquals(raw, Base64Codec.decode(urlsafe))
    }
}

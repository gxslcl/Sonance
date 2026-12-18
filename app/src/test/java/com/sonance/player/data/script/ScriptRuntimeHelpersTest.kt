package com.sonance.player.data.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 运行时的纯逻辑：域名白名单、evaluateJavascript 返回值解码、脚本 id 清洗。
 */
class ScriptRuntimeHelpersTest {

    @Test
    fun `域名白名单按精确或子域名后缀匹配`() {
        val allowed = listOf(
            "music.163.com",
            "m7.music.126.net",
            "y.qq.com",
            "c.y.qq.com",
            "y.gtimg.cn",
            "www.kuwo.cn",
            "search.kuwo.cn",
            "qt.haitangw.net",
            "musicserver.haitangw.cc",
            "Y.QQ.COM"
        )
        for (host in allowed) assertTrue("$host 应放行", ScriptRuntime.isAllowedScriptHost(host))

        val blocked = listOf(
            null,
            "",
            "  ",
            "evil.com",
            "music.163.com.evil.com",
            "notmusic.163.com",
            "qq.com",
            "gtimg.cn.evil.cn",
            "163.com",
            "kuwo.cn.attacker.net"
        )
        for (host in blocked) assertFalse("$host 应拦截", ScriptRuntime.isAllowedScriptHost(host))
    }

    @Test
    fun `evaluateJavascript 返回值解码`() {
        assertEquals("", ScriptRuntime.decodeEvalString(null))
        assertEquals("", ScriptRuntime.decodeEvalString("null"))
        assertEquals("", ScriptRuntime.decodeEvalString("\"\""))
        assertEquals("hello", ScriptRuntime.decodeEvalString("\"hello\""))
        assertEquals("line1\nline2", ScriptRuntime.decodeEvalString("\"line1\\nline2\""))
        assertEquals("引号\"与\\反斜杠", ScriptRuntime.decodeEvalString("\"引号\\\"与\\\\反斜杠\""))
        assertEquals("中文", ScriptRuntime.decodeEvalString("\"\\u4e2d\\u6587\""))
    }

    @Test
    fun `脚本 id 清洗只保留安全字符`() {
        assertEquals("all", ScriptRepository.sanitizeScriptId(""))
        assertEquals("all", ScriptRepository.sanitizeScriptId("___"))
        assertEquals("demo-1", ScriptRepository.sanitizeScriptId("  Demo-1  "))
        assertEquals("a_b_c", ScriptRepository.sanitizeScriptId("a/b c"))
        // 非 ASCII 字符被替换后裁掉下划线，退化为默认 id
        assertEquals("all", ScriptRepository.sanitizeScriptId("中文"))
    }

    @Test
    fun `脚本 id 长度上限 48`() {
        val long = "a".repeat(100)
        assertEquals(48, ScriptRepository.sanitizeScriptId(long).length)
    }
}

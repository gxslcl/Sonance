package com.sonance.player.data

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsBaselineTest {

    @Test
    fun versionedRevisionOverwritesFreshAndUpgradeOnceWithoutTouchingUserData() {
        val sp = FakeSharedPreferences().apply {
            // 模拟老用户已有旧外观设置 + 宝贵的个人数据
            edit()
                .putString("skin_id", "chinese_red")
                .putString("player_layout_style", "classic")
                .putBoolean("app_keep_screen_on", true)
                .putString("favorites", "101,102,103")
                .putBoolean(SettingsBaseline.FLAG_APPLIED, false)
                .commit()
        }

        val bundle = SettingsBaseline.Bundle(
            revision = 2,
            settings = mapOf(
                "skin_id" to "ink_scroll",
                "player_layout_style" to "ink_scroll",
                "viz_show_controls" to true
            )
        )

        val applied = SettingsBaseline.seedOrUpgrade(sp, bundle)
        assertTrue(applied)
        assertEquals("ink_scroll", sp.getString("skin_id", null))
        assertEquals("ink_scroll", sp.getString("player_layout_style", null))
        assertTrue(sp.getBoolean("viz_show_controls", false))
        // 白名单内但不在参考机导出表里的项被移除，对齐默认状态
        assertFalse(sp.contains("app_keep_screen_on"))
        // 非白名单的用户数据完整保留
        assertEquals("101,102,103", sp.getString("favorites", null))
        assertEquals(2, sp.getInt(SettingsBaseline.FLAG_APPLIED_REV, 0))

        // 更新后用户再次手动修改某项设置，后续启动不应再被同一 revision 覆盖
        sp.edit().putString("skin_id", "midnight_ink").commit()
        SettingsBaseline.seedOrUpgrade(sp, bundle)
        assertEquals("midnight_ink", sp.getString("skin_id", null))
    }

    @Test
    fun legacyRevision1DoesNotOverwriteExistingInstall() {
        val sp = FakeSharedPreferences().apply {
            edit().putString("skin_id", "ink_scroll").commit()
        }
        val legacy = SettingsBaseline.Bundle(
            revision = 1,
            settings = mapOf("skin_id" to "chinese_red")
        )

        val applied = SettingsBaseline.seedOrUpgrade(sp, legacy)
        assertFalse(applied)
        assertEquals("ink_scroll", sp.getString("skin_id", null))
        assertNull(sp.getString("player_layout_style", null))
    }

    @Test
    fun whitelistCoversInkAndVisualizerControlKeys() {
        val keys = SettingsBaseline.specs.associate { it.key to it.type }
        assertEquals(SettingsBaseline.Type.STRING, keys["player_layout_style"])
        assertEquals(SettingsBaseline.Type.STRING, keys["ink_switch_motion"])
        assertEquals(SettingsBaseline.Type.STRING, keys["lyrics_ink_variant"])
        assertEquals(SettingsBaseline.Type.STRING, keys["lyrics_ink_paper"])
        assertEquals(SettingsBaseline.Type.BOOLEAN, keys["ink_player_show_lyrics"])
        assertEquals(SettingsBaseline.Type.STRING, keys["mini_play_btn_shape"])
        assertEquals(SettingsBaseline.Type.BOOLEAN, keys["viz_show_controls"])
        assertEquals(SettingsBaseline.Type.BOOLEAN, keys["hires_badge_enabled"])
        assertEquals(SettingsBaseline.Type.INT, keys["hires_badge_size"])
        assertEquals(SettingsBaseline.Type.BOOLEAN, keys["app_keep_screen_on"])
    }

    private class FakeSharedPreferences : SharedPreferences {
        private val map = LinkedHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = LinkedHashMap(map)
        override fun getString(key: String?, defValue: String?): String? = map[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? {
            @Suppress("UNCHECKED_CAST")
            return (map[key] as? Set<String>)?.toMutableSet() ?: defValues
        }
        override fun getInt(key: String?, defValue: Int): Int = map[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = map[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = map[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = map[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = map.containsKey(key)
        override fun edit(): SharedPreferences.Editor = FakeEditor()
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        private inner class FakeEditor : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private val removals = LinkedHashSet<String>()
            private var clearAll = false

            override fun putString(key: String?, value: String?) = apply { if (key != null) { removals.remove(key); pending[key] = value } }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) { removals.remove(key); pending[key] = values?.toSet() } }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) { removals.remove(key); pending[key] = value } }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) { removals.remove(key); pending[key] = value } }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) { removals.remove(key); pending[key] = value } }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) { removals.remove(key); pending[key] = value } }
            override fun remove(key: String?) = apply { if (key != null) { pending.remove(key); removals.add(key) } }
            override fun clear() = apply { clearAll = true; pending.clear(); removals.clear() }
            override fun commit(): Boolean {
                if (clearAll) map.clear()
                removals.forEach { map.remove(it) }
                pending.forEach { (k, v) -> if (v == null) map.remove(k) else map[k] = v }
                return true
            }
            override fun apply() { commit() }
        }
    }
}

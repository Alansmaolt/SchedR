package com.schedule.rachelding.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 桌面图标规则单测（纯逻辑，不依赖 Android 运行时 / PackageManager）。
 *
 * 覆盖：旧数据迁移（DEFAULT / STAR → AUTO）、AUTO 随深浅解析、MINT 锁定 03、
 * 四条 alias 的映射与默认启用项。
 */
class IconStyleRulesTest {

    // ── 旧数据迁移 ──────────────────────────────────────────────────────

    @Test fun legacyDEFAULTMigratesToAUTO() {
        assertEquals(AppIconStyle.AUTO, IconStyleRules.parseStored("\"DEFAULT\""))
        assertEquals(AppIconStyle.AUTO, IconStyleRules.parseStored("DEFAULT"))
    }

    @Test fun legacySTARMigratesToAUTOAndNeverToMINT() {
        assertEquals(AppIconStyle.AUTO, IconStyleRules.parseStored("\"STAR\""))
        assertEquals(AppIconStyle.AUTO, IconStyleRules.parseStored("STAR"))
        assertFalse(IconStyleRules.parseStored("STAR") == AppIconStyle.MINT)
    }

    @Test fun unknownOrBrokenValuesFallBackToAUTO() {
        assertEquals(AppIconStyle.AUTO, IconStyleRules.parseStored(null))
        assertEquals(AppIconStyle.AUTO, IconStyleRules.parseStored(""))
        assertEquals(AppIconStyle.AUTO, IconStyleRules.parseStored("garbage"))
        assertEquals(AppIconStyle.AUTO, IconStyleRules.parseStored("\"OLD_CLASSIC\""))
        assertEquals(AppIconStyle.AUTO, IconStyleRules.parseStored("123"))
    }

    @Test fun currentValuesParse() {
        assertEquals(AppIconStyle.AUTO, IconStyleRules.parseStored("\"AUTO\""))
        assertEquals(AppIconStyle.MINT, IconStyleRules.parseStored("\"MINT\""))
        assertEquals(AppIconStyle.MINT, IconStyleRules.parseStored(" mint "))
        assertEquals("\"AUTO\"", IconStyleRules.canonicalJson(AppIconStyle.AUTO))
        assertEquals("\"MINT\"", IconStyleRules.canonicalJson(AppIconStyle.MINT))
    }

    // ── AUTO 随 App 外观解析 ────────────────────────────────────────────

    @Test fun autoFollowsLightAndDark() {
        assertEquals(AppIconVariant.BOOKMARK, IconStyleRules.resolve(AppIconStyle.AUTO, dark = false))
        assertEquals(AppIconVariant.OBSIDIAN, IconStyleRules.resolve(AppIconStyle.AUTO, dark = true))
    }

    @Test fun mintStaysFixedInBothThemes() {
        assertEquals(AppIconVariant.MINT, IconStyleRules.resolve(AppIconStyle.MINT, dark = false))
        assertEquals(AppIconVariant.MINT, IconStyleRules.resolve(AppIconStyle.MINT, dark = true))
    }

    // ── alias 映射 ──────────────────────────────────────────────────────

    @Test fun aliasMappingMatchesManifest() {
        assertEquals(IconStyleRules.ALIAS_BOOKMARK, IconStyleRules.aliasFor(AppIconStyle.AUTO, dark = false))
        assertEquals(IconStyleRules.ALIAS_OBSIDIAN, IconStyleRules.aliasFor(AppIconStyle.AUTO, dark = true))
        assertEquals(IconStyleRules.ALIAS_MINT_LIGHT, IconStyleRules.aliasFor(AppIconStyle.MINT, dark = false))
        assertEquals(IconStyleRules.ALIAS_MINT_DARK, IconStyleRules.aliasFor(AppIconStyle.MINT, dark = true))
    }

    @Test fun fourAliasesAreUniqueAndOnlyBookmarkIsDefaultEnabled() {
        val all = IconStyleRules.allAliases()
        assertEquals(4, all.size)
        assertEquals(all.size, all.toSet().size)
        assertTrue(IconStyleRules.defaultEnabled(IconStyleRules.ALIAS_BOOKMARK))
        all.filter { it != IconStyleRules.ALIAS_BOOKMARK }.forEach {
            assertFalse("默认只能启用一条入口：$it", IconStyleRules.defaultEnabled(it))
        }
        assertTrue(all.all { it.startsWith("com.schedule.rachelding.Launcher") })
    }

    @Test fun everyStyleResolvesToAKnownAlias() {
        val aliases = IconStyleRules.allAliases().toSet()
        for (style in AppIconStyle.entries) {
            for (dark in listOf(false, true)) {
                assertTrue(IconStyleRules.aliasFor(style, dark) in aliases)
            }
        }
    }
}

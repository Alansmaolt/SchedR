package com.schedule.rachelding.data.local

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 梧州成绩 / 考试的落盘缓存。
 *
 * ── 为什么必须落盘 ────────────────────────────────────────────────
 * 梧州这套每次抓取都要走一遍完整的 CAS 登录（新建会话、取密钥、取时间戳）。
 * 只在内存里缓存的话，用户切到别的学校再切回来、或者隔几分钟回来，
 * 缓存就没了 —— 表现就是「刚登录过，切一下又要重新登录」。
 *
 * 落盘之后，同一账号 + 同一口径在有效期内直接上屏，一次网络请求都不发。
 * 有效期取 30 分钟：成绩本来就不是秒级变化的数据，
 * 想看最新的点一下刷新即可（刷新会绕过缓存并覆盖这份文件）。
 */
@Serializable
data class WzzyScoreCacheConfig(
    val entries: Map<String, Entry> = emptyMap(),
) {
    @Serializable
    data class Entry(
        /** 写入时间（epoch millis） */
        val at: Long = 0L,
        val headers: List<String> = emptyList(),
        val rows: List<List<String>> = emptyList(),
    )

    companion object {
        /** 30 分钟 */
        const val TTL_MS = 30 * 60_000L
    }
}

class WzzyScoreCacheStore(context: Context) {

    private val file = File(context.applicationContext.filesDir, "wzzy_score_cache.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Synchronized
    private fun load(): WzzyScoreCacheConfig {
        if (!file.exists()) return WzzyScoreCacheConfig()
        return runCatching {
            json.decodeFromString<WzzyScoreCacheConfig>(file.readText())
        }.getOrElse { WzzyScoreCacheConfig() }
    }

    private companion object { val lock = Any() }
    private fun write(config: WzzyScoreCacheConfig) {
        runCatching { file.replaceTextAtomically(json.encodeToString(config)) }
    }

    fun readOrMigrate(key: String, oldKey: String): WzzyScoreCacheConfig.Entry? = synchronized(lock) {
        val cfg = load()
        cfg.entries[key]?.let { return@synchronized it }
        val old = cfg.entries[oldKey] ?: return@synchronized null
        write(WzzyScoreCacheConfig(cfg.entries - oldKey + (key to old)))
        old
    }

    fun get(key: String): WzzyScoreCacheConfig.Entry? = load().entries[key]?.takeIf { it.at > 0L }

    fun put(key: String, headers: List<String>, rows: List<List<String>>, now: Long) = synchronized(lock) {
        val cfg = load()
        if ((cfg.entries[key]?.at ?: 0L) > now) return@synchronized
        // 保留同一账号的另一份报表，避免刷新成绩后丢失考试的上次成功时间。
        val accountPrefix = key.substringBeforeLast('|').substringBeforeLast('|') + "|"
        val kept = cfg.entries.filter { (k, v) -> k.startsWith(accountPrefix) || now - v.at <= WzzyScoreCacheConfig.TTL_MS }
        write(
            WzzyScoreCacheConfig(
                kept + (key to WzzyScoreCacheConfig.Entry(now, headers, rows)),
            ),
        )
    }

    fun drop(key: String) = synchronized(lock) {
        val cfg = load()
        if (key !in cfg.entries) return@synchronized
        write(WzzyScoreCacheConfig(cfg.entries - key))
    }
}

package com.schedule.rachelding.data.local

import android.content.Context
import com.schedule.rachelding.data.PowerApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * 电费查询的本地配置。密码过 Android Keystore 加密，token 明文（只是会话凭证，70 天过期）。
 * 层级 id 全部存服务端返回的 value，不能存房间号文本——见 PowerApi 注释。
 */
object PowerStore {
    private val revision = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val changes: kotlinx.coroutines.flow.StateFlow<Long> = revision

    data class Config(
        val account: String = "",
        val passwordEnc: String = "",
        val campusId: String = "",
        val campusName: String = "",
        val buildingId: String = "",
        val buildingName: String = "",
        val floorId: String = "",
        val floorName: String = "",
        val roomId: String = "",
        val roomName: String = "",
        val token: String = "",
        val tokenAt: Long = 0L,
        /** 空调宿舍标识，形如「东苑_东苑10号楼_501」 */
        val airUser: String = "",
        /** 空调宿舍 id，形如「DY-1000-0501」 */
        val airId: String = "",
        val airMoney: String = "",
        val battery: String = "",
        val deviceName: String = "",
        val deviceCode: String = "",
        val meterAt: Long = 0L,
        val airAt: Long = 0L,
    ) {
        fun historyId(series: String): String {
            val parts = if (series == PowerHistoryStore.AIR) listOf(account, airUser, airId)
                else listOf(account, campusId, buildingId, floorId, roomId)
            return java.util.UUID.nameUUIDFromBytes(parts.joinToString("") { "${it.length}:$it" }.toByteArray()).toString()
        }
        val bound: Boolean get() = campusId.isNotBlank() && buildingId.isNotBlank() &&
            floorId.isNotBlank() && roomId.isNotBlank()

        val ready: Boolean get() = account.isNotBlank() && passwordEnc.isNotBlank() && bound

        val airBound: Boolean get() = airId.isNotBlank() && airUser.isNotBlank()

        val place: String get() = listOf(buildingName, roomName)
            .filter { it.isNotBlank() }
            .joinToString(" ")
    }

    private fun file(context: Context) = File(context.filesDir, "power.json")

    fun load(context: Context): Config {
        val f = file(context)
        if (!f.exists()) return Config()
        return runCatching {
            val o = JSONObject(f.readText())
            Config(
                account = o.optString("account"),
                passwordEnc = o.optString("passwordEnc"),
                campusId = o.optString("campusId"),
                campusName = o.optString("campusName"),
                buildingId = o.optString("buildingId"),
                buildingName = o.optString("buildingName"),
                floorId = o.optString("floorId"),
                floorName = o.optString("floorName"),
                roomId = o.optString("roomId"),
                roomName = o.optString("roomName"),
                token = o.optString("token"),
                tokenAt = o.optLong("tokenAt", 0L),
                airUser = o.optString("airUser"),
                airId = o.optString("airId"),
                airMoney = o.optString("airMoney"),
                battery = o.optString("battery"),
                deviceName = o.optString("deviceName"),
                deviceCode = o.optString("deviceCode"),
                meterAt = o.optLong("meterAt", 0L),
                airAt = o.optLong("airAt", 0L),
            )
        }.getOrDefault(Config())
    }

    fun save(context: Context, config: Config) {
        val o = JSONObject()
            .put("account", config.account)
            .put("passwordEnc", config.passwordEnc)
            .put("campusId", config.campusId)
            .put("campusName", config.campusName)
            .put("buildingId", config.buildingId)
            .put("buildingName", config.buildingName)
            .put("floorId", config.floorId)
            .put("floorName", config.floorName)
            .put("roomId", config.roomId)
            .put("roomName", config.roomName)
            .put("token", config.token)
            .put("tokenAt", config.tokenAt)
            .put("airUser", config.airUser)
            .put("airId", config.airId)
            .put("airMoney", config.airMoney)
            .put("battery", config.battery)
            .put("deviceName", config.deviceName)
            .put("deviceCode", config.deviceCode)
            .put("meterAt", config.meterAt)
            .put("airAt", config.airAt)
        file(context).replaceTextAtomically(o.toString())
        revision.value++
    }

    fun clear(context: Context) {
        runCatching { file(context).delete() }
        revision.value++
    }

    /**
     * 静默联网刷新已绑定的宿舍电费（照明 + 空调）并落盘更新历史采样。
     * 成功后会通过 [save] 递增 [changes]，首页电费卡片自动刷新。
     * 未绑定或拉取失败返回 false，不抛异常。
     */
    suspend fun refreshSilent(context: Context): Boolean = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val cfg = load(appCtx)
        if (!cfg.bound && !cfg.airBound) return@withContext false

        // 仅绑定了空调、未绑定照明时，只刷空调余额
        if (!cfg.bound) {
            return@withContext try {
                val air = PowerApi.airBalance(cfg.airUser, cfg.airId)
                val airVal = air.replace(",", "").trim().toDoubleOrNull()?.takeIf { it.isFinite() }
                    ?: return@withContext false
                val now = System.currentTimeMillis()
                coroutineContext.ensureActive()
                val base = load(appCtx)
                if (base != cfg) return@withContext false
                val next = base.copy(airMoney = air, airAt = now)
                runCatching { PowerHistoryStore(appCtx, PowerHistoryStore.AIR, next).record(airVal, now) }
                save(appCtx, next)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
        }

        try {
            fun resolveToken(current: Config): String {
                if (current.token.isNotBlank()) return current.token
                val pwd = Crypto.decryptOrNull(current.passwordEnc).orEmpty()
                if (current.account.isBlank() || pwd.isBlank()) {
                    throw IllegalStateException("电费凭证不完整")
                }
                val session = PowerApi.login(current.account, pwd)
                save(appCtx, current.copy(token = session.token, tokenAt = System.currentTimeMillis()))
                return session.token
            }

            fun query(tk: String) = PowerApi.meter(
                tk, cfg.campusId, cfg.buildingId, cfg.floorId, cfg.roomId,
            )

            suspend fun attempt(allowRelogin: Boolean): PowerApi.Meter {
                try {
                    return query(resolveToken(load(appCtx)))
                } catch (e: PowerApi.AuthExpired) {
                    if (!allowRelogin) throw e
                    val cur = load(appCtx)
                    val pwd = Crypto.decryptOrNull(cur.passwordEnc).orEmpty()
                    if (cur.account.isBlank() || pwd.isBlank()) throw e
                    val fresh = PowerApi.login(cur.account, pwd)
                    save(appCtx, cur.copy(token = fresh.token, tokenAt = System.currentTimeMillis()))
                    return query(fresh.token)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    delay(700)
                    return query(resolveToken(load(appCtx)))
                }
            }

            val meter = attempt(allowRelogin = true)
            val sampledAt = System.currentTimeMillis()
            val lightValue = meter.battery.replace(",", "").trim().toDoubleOrNull()
                ?.takeIf { it.isFinite() } ?: return@withContext false

            val base = load(appCtx)
            if (base.historyId(PowerHistoryStore.LIGHT) != cfg.historyId(PowerHistoryStore.LIGHT)) {
                return@withContext false
            }
            val air = if (base.airBound) {
                runCatching { PowerApi.airBalance(base.airUser, base.airId) }.getOrNull()
                    ?.takeIf { it.replace(",", "").trim().toDoubleOrNull()?.isFinite() == true }
            } else null

            val next = base.copy(
                battery = meter.battery,
                deviceName = meter.deviceName,
                deviceCode = meter.deviceCode,
                airMoney = air ?: base.airMoney,
                meterAt = sampledAt,
                airAt = if (air != null) System.currentTimeMillis() else base.airAt,
            )
            coroutineContext.ensureActive()
            if (load(appCtx) != base) return@withContext false
            runCatching { PowerHistoryStore(appCtx, PowerHistoryStore.LIGHT, next).record(lightValue, next.meterAt) }
            air?.replace(",", "")?.trim()?.toDoubleOrNull()?.let {
                runCatching { PowerHistoryStore(appCtx, PowerHistoryStore.AIR, next).record(it, next.airAt) }
            }
            save(appCtx, next)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }
}

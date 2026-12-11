package com.schedule.rachelding.cardcode

import android.content.Context
import com.schedule.rachelding.data.local.Crypto
import java.io.File
import org.json.JSONObject

/**
 * 认证码页的登录记忆。
 *
 * 存三样：学号、Keystore 加密后的密码、上次换到的 token。
 * - 有效期内的 token 直接用，不打扰用户；
 * - token 被顶掉（401）时用解密出的密码静默重登一次；
 * - 只有密码也失效（改过密码）才退回登录表单。
 *
 * 落盘位置 filesDir/priv_card_login.json，密码字段是 Crypto 加密后的串，
 * 明文不落盘、不进日志。退出登录会连同文件一起删掉。
 */
object CardCodeStore {

    private fun file(context: Context) = File(context.filesDir, "priv_card_login.json")

    data class Saved(
        val account: String = "",
        val passwordEnc: String = "",
        val token: String = "",
    )

    fun load(context: Context): Saved {
        val f = file(context)
        if (!f.exists()) return Saved()
        return runCatching {
            val o = JSONObject(f.readText())
            Saved(
                account = o.optString("account"),
                passwordEnc = o.optString("passwordEnc"),
                token = o.optString("token"),
            )
        }.getOrDefault(Saved())
    }

    fun save(context: Context, saved: Saved) {
        runCatching {
            file(context).writeText(
                JSONObject()
                    .put("account", saved.account)
                    .put("passwordEnc", saved.passwordEnc)
                    .put("token", saved.token)
                    .toString(),
            )
        }
    }

    fun clear(context: Context) {
        runCatching { file(context).delete() }
    }

    /** 解密出明文密码；没有或解不开返回 null。 */
    fun password(context: Context): String? {
        val s = load(context)
        if (s.passwordEnc.isBlank()) return null
        return Crypto.decryptOrNull(s.passwordEnc)?.takeIf { it.isNotBlank() }
    }
}

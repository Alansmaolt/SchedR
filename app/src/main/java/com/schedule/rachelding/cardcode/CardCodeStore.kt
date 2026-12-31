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
 * 另外缓存上次的卡面信息（卡号/姓名/学工号/卡类型/有效期/挂失），
 * 用于下次进入秒开卡面、并跳过 getCampusCards 这一跳网络。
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
        // 校园卡卡面缓存（秒开用，不涉及敏感）
        val cardAccount: String = "",
        val cardSno: String = "",
        val cardName: String = "",
        val cardHolder: String = "",
        val cardExpdate: String = "",
        val cardLost: Boolean = false,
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
                cardAccount = o.optString("cardAccount"),
                cardSno = o.optString("cardSno"),
                cardName = o.optString("cardName"),
                cardHolder = o.optString("cardHolder"),
                cardExpdate = o.optString("cardExpdate"),
                cardLost = o.optBoolean("cardLost", false),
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
                    .put("cardAccount", saved.cardAccount)
                    .put("cardSno", saved.cardSno)
                    .put("cardName", saved.cardName)
                    .put("cardHolder", saved.cardHolder)
                    .put("cardExpdate", saved.cardExpdate)
                    .put("cardLost", saved.cardLost)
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

    /** 读上次缓存的卡面；没有返回 null。 */
    fun loadCard(context: Context): CardCodeApi.Card? {
        val s = load(context)
        if (s.cardAccount.isBlank()) return null
        return CardCodeApi.Card(
            account = s.cardAccount,
            sno = s.cardSno,
            name = s.cardHolder,
            cardName = s.cardName.ifBlank { "校园卡" },
            expdate = s.cardExpdate,
            lost = s.cardLost,
        )
    }

    /** 缓存卡面，供下次秒开。 */
    fun saveCard(context: Context, c: CardCodeApi.Card) {
        val s = load(context)
        save(
            context,
            s.copy(
                cardAccount = c.account,
                cardSno = c.sno,
                cardName = c.cardName,
                cardHolder = c.name,
                cardExpdate = c.expdate,
                cardLost = c.lost,
            ),
        )
    }
}

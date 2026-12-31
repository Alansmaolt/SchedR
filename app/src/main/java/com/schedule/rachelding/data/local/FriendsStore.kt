package com.schedule.rachelding.data.local

import android.content.Context
import com.schedule.rachelding.data.model.CachedSchedule
import com.schedule.rachelding.data.model.CourseBlock
import com.schedule.rachelding.data.model.PeriodTime
import com.schedule.rachelding.data.model.StudentInfo
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.random.Random

/**
 * 好友。
 *
 * ★ 为什么密码也要存
 *
 *   没有服务器，好友的课表只能靠「用对方的教务账号登录一次」抓回来。
 *   密码用 [Crypto]（AndroidKeyStore AES-GCM）加密后落盘，与「我的」账号同一套。
 *
 * ★ 好友码是本地标识，不携带课表
 *
 *   没有后端可以让两台手机交换数据，所以好友码的作用是**互相认人**
 *   （「我的码是 7K2M9P」），真正拿到课表仍然需要对方的教务账号。
 *   界面上也照实说明，不给出「加个码就能看课表」的错误预期。
 */
@Serializable
data class Friend(
    val id: String,
    /** 对方告诉我的好友码，纯展示用，可空 */
    val code: String = "",
    val nickname: String = "",
    val baseUrl: String = "",
    val account: String = "",
    /** Crypto.encrypt 之后的密文；空表示没记密码 */
    val passwordEnc: String = "",
    val cachedAt: Long = 0L,
    val xnm: Int = 0,
    val term: Int = 1,
    val student: StudentInfo = StudentInfo(),
    val courses: List<CourseBlock> = emptyList(),
    /** 她/他那所学校的作息；空表示还没抓到，渲染时回落到我自己的 */
    val periodTimes: List<PeriodTime> = emptyList(),
) {
    /** 抓过的课表能不能直接用 */
    fun hasSchedule(): Boolean = courses.isNotEmpty()

    fun toSchedule(): CachedSchedule = CachedSchedule(
        xnm = xnm,
        term = term,
        fetchedAt = cachedAt,
        student = student,
        courses = courses,
    )
}

/** 好友列表的本地存储（files/friends.json）与「我的好友码」（files/friend_code.txt）。 */
class FriendsStore(context: Context) {

    private val app = context.applicationContext
    private val file = File(app.filesDir, "friends.json")
    private val codeFile = File(app.filesDir, "friend_code.txt")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private companion object { val lock = Any() }
    private fun readStrict(): List<Friend> = if (file.exists())
        json.decodeFromString<List<Friend>>(file.readText()) else emptyList()

    fun list(): List<Friend> = synchronized(lock) { runCatching { readStrict() }.getOrDefault(emptyList()) }

    private fun update(change: (List<Friend>) -> List<Friend>) = synchronized(lock) {
        runCatching { file.replaceTextAtomically(json.encodeToString(change(readStrict()))) }.isSuccess
    }

    fun upsert(friend: Friend) = update { old ->
        if (old.any { it.id == friend.id }) old.map { if (it.id == friend.id) friend else it } else old + friend
    }
    fun remove(id: String) = update { old -> old.filterNot { it.id == id } }
    fun rename(id: String, nickname: String) = update { old ->
        old.map { if (it.id == id) it.copy(nickname = nickname) else it }
    }

    /**
     * 本机好友码：首次生成后固定下来。
     *
     * 字符表去掉了 0/O/1/I/L 这类容易看错的，报给对方时不会念错。
     */
    @Synchronized
    fun myCode(): String {
        runCatching {
            if (codeFile.exists()) {
                codeFile.readText().trim().takeIf { it.length >= 4 }?.let { return it }
            }
            val alphabet = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
            val code = buildString {
                repeat(6) { append(alphabet[Random.nextInt(alphabet.length)]) }
            }
            codeFile.writeText(code)
            return code
        }
        return "------"
    }
}

package com.schedule.rachelding.data.xuexitong.homework

import android.content.Context
import okhttp3.CookieJar

/**
 * 把「会话 → API → 仓库」串起来的唯一入口。
 *
 * 之所以单独放一个工厂，而不是在 ViewModel 里手搓：
 * `HomeworkRepository.attachSession` 是个闭包注入，顺序错了会 lateinit 崩，
 * 收敛到一处就不会有第二个人写错。
 */
object HomeworkRepositoryFactory {

    fun create(context: Context, jar: CookieJar): HomeworkRepository {
        val session = HomeworkSession(jar)
        val api = HomeworkApi(session)
        val store = HomeworkStore(context)
        return HomeworkRepository(api, store).also { repo ->
            repo.attachSession { session }
        }
    }
}

package com.schedule.rachelding.data

/** 与原版本 保持相同的学校识别规则。 */
internal object SchoolBackend {
    private val markers = listOf("222.217.195.24", "wzzy.edu.cn", "wzzyjw", "14171")

    fun detect(baseUrl: String): String {
        val url = baseUrl.trim().lowercase()
        return if (markers.any { it in url }) "wzzy" else "urp"
    }
}

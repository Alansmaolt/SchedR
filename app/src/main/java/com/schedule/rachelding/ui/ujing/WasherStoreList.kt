package com.schedule.rachelding.ui.ujing

import com.schedule.rachelding.data.ujing.UJingApi
import kotlinx.coroutines.ensureActive

internal fun UJingApi.Result.storePage(): List<WasherStore> {
    check(ok) { message.ifBlank { "门店查询失败" } }
    val stores = obj?.optJSONArray("storeList") ?: error("门店数据不完整")
    return List(stores.length()) { i ->
        val item = stores.getJSONObject(i)
        val tags = item.optJSONArray("storeInfo")?.let { array ->
            List(array.length()) { j ->
                val tag = array.getJSONObject(j)
                WasherStoreTag(tag.optString("name"), tag.optInt("access"), tag.optInt("num"))
            }
        }.orEmpty()
        WasherStore(
            id = item.getString("id").also { check(it.isNotBlank() && it != "null") },
            name = item.getString("name"),
            campus = item.optJSONObject("serviceSubject")?.optString("name").orEmpty(),
            distanceKm = item.optDouble("distance", 0.0), tags = tags,
        )
    }
}

internal fun mergeStores(first: List<WasherStore>, next: List<WasherStore>) =
    (first + next).associateBy { it.id }.values.toList()

internal data class CampusStores(val rows: List<WasherStore>, val failed: List<String>)

/** 每个分区整批成功才替换，部分页、重复页或异常响应不覆盖原有完整缓存。 */
internal suspend fun campusStores(
    previous: List<WasherStore>,
    fetch: (String, Int) -> List<WasherStore>,
): CampusStores {
    val areas = listOf("东苑", "西苑", "北苑", "南苑")
    val failed = mutableListOf<String>()
    val completed = mutableListOf<WasherStore>()
    for (area in areas) {
        val current = linkedMapOf<String, WasherStore>()
        try {
            for (page in 1..6) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                val batch = fetch(area, page)
                val size = current.size
                batch.forEach { current[it.id] = it }
                if (batch.size < 50) break
                check(current.size > size && page < 6)
            }
            check(current.isNotEmpty() || previous.none { area in it.name || area in it.campus })
            completed += current.values
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { failed += area }
    }
    val retained = if (failed.isEmpty()) emptyList() else previous.filter { row ->
        val region = areas.firstOrNull { it in row.name || it in row.campus }
        region == null || region in failed
    }
    return CampusStores(mergeStores(retained, completed).sortedBy { it.name }, failed)
}

package com.aggapp.app.ui

import com.aggapp.core.model.ExpressItem
import com.aggapp.core.model.ExpressStatus

internal val ExpressItem.pickupKey get() = trackingNo?.takeIf { it.isNotBlank() } ?: id

internal fun ExpressItem.pendingPickup(picked: Set<String>) =
    status == ExpressStatus.WAIT_PICKUP && pickupKey !in picked

internal const val EXPRESS_PAGES = 3
internal const val EXPRESS_PAGE_SIZE = 10
internal val EXPRESS_PLATFORMS = listOf(
    com.aggapp.core.model.Platform.SF, com.aggapp.core.model.Platform.TAOBAO,
    com.aggapp.core.model.Platform.PDD, com.aggapp.core.model.Platform.RYLL,
)

internal fun ExpressUiState.pendingCount(): Int = stations.sumOf { it.items.size } +
    smsPickups.count { it.id !in smsPickedIds }

internal object PickupCounts {
    @Synchronized fun publish(
        context: android.content.Context,
        count: Int,
        at: Long,
        partial: Boolean,
        fromPage: Boolean,
        previewCodes: List<String> = emptyList(),
    ) {
        val prefs = context.getSharedPreferences("agg_express_notify", android.content.Context.MODE_PRIVATE)
        if (prefs.getLong("source_at", 0L) > at && prefs.getLong("source_at", 0L) <= System.currentTimeMillis()) return
        val editor = prefs.edit().putBoolean("pending_partial", partial).putLong("source_at", at)
        if (count >= 0) {
            editor.putInt("pending_count", count)
                .putLong("pending_at", System.currentTimeMillis())
                .putBoolean("pending_from_page", fromPage)
            if (fromPage || count == 0) {
                editor.putString("pending_preview_codes", previewCodes.take(3).joinToString("\n"))
            }
        }
        editor.apply()
    }
}

internal fun rememberCodes(recent: List<String>, current: Set<String>, limit: Int = 600): List<String> =
    (current.toList() + recent).distinct().take(limit.coerceAtLeast(current.size))

internal fun dedupeByTrackingNo(items: List<ExpressItem>): List<ExpressItem> {
    val byNo = linkedMapOf<String, ExpressItem>()
    for (item in items) {
        val no = item.trackingNo?.takeIf { it.isNotBlank() } ?: "${item.platform}|${item.id}"
        val exist = byNo[no]
        byNo[no] = if (exist == null) item else mergeDuplicate(exist, item)
    }
    return byNo.values.toList()
}

/** 同单合并：有取件码者优先为主体；站点/地址/码/描述互补，入仓时间取更早者 */
private fun mergeDuplicate(a: ExpressItem, b: ExpressItem): ExpressItem {
    val main = if (a.pickupCode != null) a else b
    val other = if (main === a) b else a
    return main.copy(
        station = main.station.ifBlank { other.station },
        stationAddress = main.stationAddress ?: other.stationAddress,
        pickupCode = main.pickupCode ?: other.pickupCode,
        pickupCodeSource = main.pickupCodeSource ?: other.pickupCodeSource,
        summary = main.summary ?: other.summary,
        arrivedAt = listOfNotNull(main.arrivedAt, other.arrivedAt).minOrNull(),
    )
}

package com.schedule.rachelding

import com.aggapp.app.ui.rememberCodes
import com.schedule.rachelding.data.local.PowerHistoryStore
import com.schedule.rachelding.meal.LockerInput
import com.schedule.rachelding.notify.washerCheckDelay
import com.schedule.rachelding.ui.study.nextCetDate
import com.schedule.rachelding.data.local.backdropFileName
import com.schedule.rachelding.data.local.PowerStore
import com.schedule.rachelding.ui.ujing.WasherStore
import com.schedule.rachelding.ui.ujing.campusStores
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LifeRulesTest {
    @Test fun activePickupsSurviveHistoryLimit() {
        val active = (1..607).map { "parcel-$it" }.toSet()
        assertEquals(active, rememberCodes(listOf("old"), active).toSet())
        assertEquals(listOf("new", "old"), rememberCodes(listOf("old", "new", "older"), setOf("new"), 2))
    }

    @Test fun washerErrorsBackOffAndSuccessfulCheckRestoresInterval() {
        assertEquals(30_000L, washerCheckDelay(15_000L, 1))
        assertEquals(300_000L, washerCheckDelay(75_000L, 100))
        assertEquals(15_000L, washerCheckDelay(15_000L, 0))
    }

    private fun shop(area: String, id: String) = WasherStore(id, "$area 门店", area, 0.1)

    @Test fun failedPageRetainsThatAreaAndDiscardsItsPartialResults() = runBlocking {
        val previous = listOf(shop("东苑", "east-old"), shop("西苑", "west-old"))
        val result = campusStores(previous) { area, page ->
            when {
                area != "东苑" -> listOf(shop(area, "$area-new"))
                page == 1 -> List(50) { shop(area, "partial-$it") }
                else -> error("offline")
            }
        }
        assertEquals(listOf("东苑"), result.failed)
        assertEquals(setOf("east-old", "西苑-new", "北苑-new", "南苑-new"), result.rows.map { it.id }.toSet())
    }

    @Test fun repeatedFullPageCannotBeCountedAsComplete() = runBlocking {
        val old = shop("南苑", "old")
        val result = campusStores(listOf(old)) { area, _ ->
            if (area == "南苑") List(50) { shop(area, it.toString()) } else emptyList()
        }
        assertEquals(listOf("南苑"), result.failed)
        assertEquals(listOf(old), result.rows)
    }

    @Test fun knownBackgroundCanBeMovedButArbitraryPathsAreIgnored() {
        assertEquals("backdrop_custom.img", backdropFileName("/old/files/backdrop_custom.img"))
        assertEquals("backdrop_custom.img", backdropFileName("backdrop_custom.img"))
        assertEquals("", backdropFileName("/old/files/other.img"))
    }

    @Test fun cetFallbackContinuesBeyondKnownYears() {
        val today = LocalDate.of(2035, 12, 31)
        assertEquals(2036, nextCetDate(today).year)
        assertEquals(today, nextCetDate(today, today))
        assertEquals(nextCetDate(today), nextCetDate(today, today.minusDays(1)))
    }

    @Test fun independentPowerHistoriesFollowTheSelectedRoom() {
        val base = PowerStore.Config(account = "demo", roomId = "a", airId = "b")
        val changed = base.copy(roomId = "c")
        assertNotEquals(base.historyId(PowerHistoryStore.LIGHT), changed.historyId(PowerHistoryStore.LIGHT))
        assertEquals(base.historyId(PowerHistoryStore.AIR), changed.historyId(PowerHistoryStore.AIR))
        assertNotEquals(base.historyId(PowerHistoryStore.AIR), base.copy(airId = "d").historyId(PowerHistoryStore.AIR))
    }

    @Test fun powerDayChangesAtLocalMidnightOnly() {
        val zone = ZoneId.of("Asia/Shanghai")
        val day = LocalDate.of(2026, 12, 26)
        val midnight = day.atStartOfDay(zone).toInstant().toEpochMilli()
        fun start(at: Long) = PowerHistoryStore.dayStart(at, zone)
        assertNotEquals(start(midnight - 1), start(midnight))
        assertEquals(midnight, start(midnight + 8 * 3_600_000L - 1))
        assertEquals(midnight, start(midnight + 8 * 3_600_000L))
    }

    @Test fun lockerEditsRespectCursorAndFourDigitLimit() {
        val input = LockerInput("134", 1)
        val full = input.insert('2')
        assertEquals(LockerInput("1234", 2), full)
        assertEquals(full, full.insert('5'))
        assertEquals(input, full.delete())
        assertEquals(input, input.insert('x'))
        assertEquals(LockerInput("1", 0), LockerInput("1", 0).delete())
    }
}

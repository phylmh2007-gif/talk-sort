package com.phylmh.talksort

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

/** v0.4 긴 단톡방 이름 표시용 축약 (DB 원문은 그대로). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class RoomLabelsTest {

    @Before
    fun setUp() {
        resetStore()
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.deleteDatabase(Store.DB_NAME)
        Store.get(ctx).deleteTestData()
    }

    @After
    fun tearDown() {
        resetStore()
    }

    private fun resetStore() {
        try {
            Store::class.java.getDeclaredField("instance").apply { isAccessible = true }.let { it.set(null, null) }
        } catch (_: Throwable) {
        }
    }

    @Test
    fun commaSeparatedGroupRoomShortensToFirstPersonPlusForeign() {
        val room = "주정근 부장님 희망샘, 백건 선생님 희망샘, 김준호 과장님 희망샘, 이서연 선생님 희망샘"
        val short = RoomLabels.short(room)
        assertEquals("주정근 부장님 희망샘 외", short)
        assertTrue(short.length <= RoomLabels.MAX_CHARS)
    }

    @Test
    fun countedFormIsUsedWhenItFits() {
        assertEquals("김민수 외 1", RoomLabels.short("김민수, 이서연"))
        assertEquals("김민수 외 2", RoomLabels.short("김민수,이서연,정하나"))
    }

    @Test
    fun shortSingleRoomIsUntouched() {
        assertEquals("☀️New Age A조", RoomLabels.short("☀️New Age A조"))
        assertEquals("전체 업무", RoomLabels.short("전체 업무"))
        assertEquals("", RoomLabels.short("   "))
    }

    @Test
    fun longSingleRoomIsEllipsizedToMaxChars() {
        val room = "가나다라마바사아자차카타파하가나다라마"
        val short = RoomLabels.short(room)
        assertEquals(RoomLabels.MAX_CHARS, short.length)
        assertTrue(short.endsWith("…"))
        assertFalse(short == room)
    }

    @Test
    fun tooLongFirstPersonIsStillCapped() {
        val room = "아주아주아주아주아주긴이름선생님, 다른사람, 또다른사람"
        val short = RoomLabels.short(room)
        assertTrue(short.length <= RoomLabels.MAX_CHARS)
        assertTrue(short.endsWith("…"))
    }

    @Test
    fun dbKeepsOriginalRoomName() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val store = Store.get(ctx)
        store.deleteTestData()
        val room = "주정근 부장님 희망샘, 백건 선생님 희망샘, 김준호 과장님 희망샘"
        store.insertIncoming(
            Incoming(room, "김준호 과장님 희망샘", "테스트 본문", System.currentTimeMillis(), true, isTest = true)
        )
        val saved = store.unseenRows().firstOrNull { it.message.room == room }
        assertTrue("DB에는 방 이름 원문이 그대로 저장돼야 한다", saved != null)
        assertEquals(room, saved!!.message.room)
        assertEquals("주정근 부장님 희망샘 외", RoomLabels.short(saved.message.room))
        store.deleteTestData()
    }
}

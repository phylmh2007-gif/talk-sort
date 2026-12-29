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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class StoreTest {

    private lateinit var ctx: Context
    private lateinit var store: Store

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        ctx.deleteDatabase("talksort_test.db")
        store = Store(ctx, "talksort_test.db")
    }

    @After
    fun tearDown() {
        store.close()
    }

    private fun add(room: String, sender: String, body: String, ts: Long, isGroup: Boolean, force: String? = null): Boolean {
        return store.insertIncoming(Incoming(room, sender, body, ts, isGroup, null, false, force))
    }

    @Test
    fun personalChatterIsHiddenByDefault() {
        assertTrue(add("박지훈 선생님", "박지훈 선생님", "넵 감사합니다 ㅎㅎ", 1_000L, false))
        assertEquals(0, store.unseenRows().size)
        assertEquals(1, store.hiddenCount())
    }

    @Test
    fun personalAskBecomesCardWithKind() {
        add("박지훈 선생님", "박지훈 선생님", "서류 원본 서명 후 사무실 전달 부탁드려요.", 2_000L, false)
        val rows = store.unseenRows()
        assertEquals(1, rows.size)
        assertEquals(Classifier.KIND_ASK, rows[0].message.kind)
        assertEquals(0, store.hiddenCount())
    }

    @Test
    fun groupChatterIsShownByDefault() {
        add("전체 업무", "김민수", "ㅋㅋㅋㅋ", 3_000L, true)
        assertEquals(1, store.unseenRows().size)
    }

    @Test
    fun duplicateWithinThreeSecondsIsIgnored() {
        assertTrue(add("업무방 A", "김민수", "내일 10시 회의", 10_000L, true))
        assertFalse(add("업무방 A", "김민수", "내일 10시 회의", 11_500L, true))
        assertFalse(add("업무방 A", "김민수", "내일 10시 회의", 10_000L, true))
        assertEquals(1, store.unseenRows().size)
    }

    @Test
    fun junkLearningHidesSamePatternInSameRoom() {
        add("전체 업무", "김민수", "넵 감사합니다 ㅎㅎ", 20_000L, true)
        val rows = store.unseenRows()
        assertEquals(1, rows.size)
        val ruleId = store.markJunk(rows[0].message)
        assertEquals(0, store.unseenRows().size)
        assertEquals(1, store.hiddenCount())

        // 같은 방의 같은 내용은 다음부터 자동 숨김
        add("전체 업무", "김민수", "넵 감사합니다 ㅎㅎ", 30_000L, true)
        assertEquals(0, store.unseenRows().size)
        // 다른 방은 그대로 보임
        add("업무방 A", "이서연", "넵 감사합니다 ㅎㅎ", 31_000L, true)
        assertEquals(1, store.unseenRows().size)

        store.undoJunk(ruleId, rows[0].message.id)
        assertEquals(2, store.unseenRows().size)
    }

    @Test
    fun doneAndRestoreWork() {
        add("박지훈 선생님", "박지훈 선생님", "사진 좀 보내줘", 40_000L, false)
        val m = store.unseenRows()[0].message
        store.setStatus(m.id, Store.STATUS_DONE)
        assertEquals(0, store.unseenRows().size)
        store.setStatus(m.id, Store.STATUS_NEW)
        assertEquals(1, store.unseenRows().size)
    }

    @Test
    fun testDataGivesFourCardsAndContext() {
        store.insertTestData()
        assertEquals(4, store.unseenRows().size)
        assertEquals(1, store.hiddenCount())

        val counts = store.roomCounts().toMap()
        assertEquals(1, counts["전체 업무"])
        assertEquals(1, counts["업무방 A"])
        assertEquals(1, counts["박지훈 선생님"])
        assertEquals(1, counts["한지민 선생님"])

        val rows = store.unseenRows()
        val byRoom = rows.associateBy { it.message.room }
        assertEquals(Classifier.KIND_REPLY, byRoom["한지민 선생님"]!!.message.kind)
        assertEquals(Classifier.KIND_ASK, byRoom["박지훈 선생님"]!!.message.kind)
        assertFalse(byRoom["박지훈 선생님"]!!.message.isGroup)
        assertTrue(byRoom["업무방 A"]!!.message.isGroup)

        // '전체 업무' 카드는 앞뒤 맥락 3줄(최도현 → 이서연 → 정하나)이 붙는다
        val ctxLines = byRoom["전체 업무"]!!.context
        assertEquals(3, ctxLines.size)
        assertEquals("최도현", ctxLines[0].message.sender)
        assertTrue(ctxLines[1].isTarget)
        assertEquals("정하나", ctxLines[2].message.sender)
        assertEquals(0, byRoom["업무방 A"]!!.context.size - 1)

        store.deleteTestData()
        assertEquals(0, store.unseenRows().size)
        assertEquals(0, store.hiddenCount())
        assertFalse(store.hasTest())
    }
}

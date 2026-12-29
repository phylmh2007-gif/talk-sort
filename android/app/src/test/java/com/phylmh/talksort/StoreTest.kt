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

    @Test
    fun doneTodayAndSearchAndTodayCountWork() {
        add("업무방 A", "김민수", "내일 10시 회의 자료 준비 부탁드립니다", 50_000L, true)
        add("박지훈 선생님", "박지훈 선생님", "서류 원본 서명 후 사무실 전달 부탁드려요", 60_000L, false)
        val rows = store.unseenRows()
        assertEquals(2, rows.size)
        assertEquals(2, store.todayCount(0L))

        val target = rows.first { it.message.room == "업무방 A" }.message
        store.setStatus(target.id, Store.STATUS_DONE)
        val done = store.doneToday(0L)
        assertEquals(1, done.size)
        assertEquals(target.id, done[0].id)
        assertTrue(store.doneToday(System.currentTimeMillis() + 60_000L).isEmpty())

        // 되돌리면 오늘 처리 목록에서 빠진다
        store.setStatus(target.id, Store.STATUS_NEW)
        assertEquals(0, store.doneToday(0L).size)

        // 지난 대화 검색: 본문·방 이름·보낸 사람
        assertEquals(1, store.searchMessages("회의").size)
        assertEquals("업무방 A", store.searchMessages("회의")[0].room)
        assertEquals(1, store.searchMessages("박지훈").size)
        assertEquals(2, store.searchMessages("").size)
        assertEquals(0, store.searchMessages("없는단어").size)
        // LIKE 와일드카드 문자는 글자 그대로 찾는다
        add("업무방 A", "김민수", "100% 완료했어요", 70_000L, true)
        assertEquals(1, store.searchMessages("100%").size)
        assertEquals(0, store.searchMessages("1_0").size)
    }

    @Test
    fun upgradingFromV02DatabaseAddsDoneAtColumn() {
        val name = "talksort_upgrade_test.db"
        ctx.deleteDatabase(name)
        // v0.2 스키마(done_at 없음, version 1)를 직접 만든다
        val path = ctx.getDatabasePath(name)
        path.parentFile?.mkdirs()
        val old = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(path, null)
        old.execSQL("CREATE TABLE messages (id INTEGER PRIMARY KEY AUTOINCREMENT, room TEXT NOT NULL, sender TEXT NOT NULL, body TEXT NOT NULL, kind TEXT NOT NULL DEFAULT '', is_group INTEGER NOT NULL DEFAULT 0, posted_at INTEGER NOT NULL, received_at INTEGER NOT NULL, status TEXT NOT NULL DEFAULT 'new', rule_id INTEGER, is_test INTEGER NOT NULL DEFAULT 0, notif_key TEXT)")
        old.execSQL("CREATE TABLE junk_rules (id INTEGER PRIMARY KEY AUTOINCREMENT, room TEXT NOT NULL, word TEXT NOT NULL, created_at INTEGER NOT NULL)")
        old.version = 1
        old.close()

        val upgraded = Store(ctx, name)
        try {
            upgraded.insertIncoming(Incoming("업무방 A", "김민수", "내일 10시 회의", 80_000L, true))
            val m = upgraded.unseenRows()[0].message
            upgraded.setStatus(m.id, Store.STATUS_DONE)
            assertEquals(1, upgraded.doneToday(0L).size)
            assertEquals(m.id, upgraded.doneToday(0L)[0].id)
        } finally {
            upgraded.close()
            ctx.deleteDatabase(name)
        }
    }
}

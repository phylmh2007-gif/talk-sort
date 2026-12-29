package com.phylmh.talksort

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Message(
    val id: Long,
    val room: String,
    val sender: String,
    val body: String,
    val kind: String,
    val isGroup: Boolean,
    val postedAt: Long,
    val receivedAt: Long,
    val status: String,
    val ruleId: Long?,
    val isTest: Boolean,
    val notifKey: String?
)

data class ContextLine(val message: Message, val isTarget: Boolean)
data class Row(val message: Message, val context: List<ContextLine>)

data class Incoming(
    val room: String,
    val sender: String,
    val body: String,
    val postedAt: Long,
    val isGroup: Boolean,
    val notifKey: String? = null,
    val isTest: Boolean = false,
    val forceStatus: String? = null
)

/**
 * 폰 안(SQLite)에만 저장하는 로컬 DB. 서버·인터넷은 쓰지 않는다.
 */
class Store(context: Context, dbName: String = DB_NAME) : SQLiteOpenHelper(context, dbName, null, DB_VERSION) {

    companion object {
        const val DB_NAME = "talksort.db"
        const val DB_VERSION = 2
        const val STATUS_NEW = "new"
        const val STATUS_DONE = "done"
        const val STATUS_HIDDEN = "hidden"
        const val STATUS_CONTEXT = "context"
        private const val DUP_WINDOW_MS = 3000L
        private const val COLS = "id, room, sender, body, kind, is_group, posted_at, received_at, status, rule_id, is_test, notif_key"

        @Volatile
        private var instance: Store? = null

        fun get(context: Context): Store {
            val app = context.applicationContext
            return instance ?: synchronized(this) {
                instance ?: Store(app).also { instance = it }
            }
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                room TEXT NOT NULL,
                sender TEXT NOT NULL,
                body TEXT NOT NULL,
                kind TEXT NOT NULL DEFAULT '',
                is_group INTEGER NOT NULL DEFAULT 0,
                posted_at INTEGER NOT NULL,
                received_at INTEGER NOT NULL,
                status TEXT NOT NULL DEFAULT 'new',
                rule_id INTEGER,
                is_test INTEGER NOT NULL DEFAULT 0,
                notif_key TEXT,
                done_at INTEGER
            )"""
        )
        db.execSQL("CREATE INDEX idx_messages_room_time ON messages(room, posted_at, id)")
        db.execSQL("CREATE INDEX idx_messages_status ON messages(status)")
        db.execSQL(
            """CREATE TABLE junk_rules (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                room TEXT NOT NULL,
                word TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )"""
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // v0.1: 첫 버전 · v0.2→v0.3: 끝 ✓ 누른 시각(done_at) 추가
        if (oldVersion < 2) {
            try {
                db.execSQL("ALTER TABLE messages ADD COLUMN done_at INTEGER")
            } catch (_: Throwable) {
                // 이미 있으면 넘어간다
            }
        }
    }

    private fun readMessage(c: Cursor): Message {
        val ruleIdx = c.getColumnIndexOrThrow("rule_id")
        val keyIdx = c.getColumnIndexOrThrow("notif_key")
        return Message(
            id = c.getLong(c.getColumnIndexOrThrow("id")),
            room = c.getString(c.getColumnIndexOrThrow("room")),
            sender = c.getString(c.getColumnIndexOrThrow("sender")),
            body = c.getString(c.getColumnIndexOrThrow("body")),
            kind = c.getString(c.getColumnIndexOrThrow("kind")),
            isGroup = c.getInt(c.getColumnIndexOrThrow("is_group")) == 1,
            postedAt = c.getLong(c.getColumnIndexOrThrow("posted_at")),
            receivedAt = c.getLong(c.getColumnIndexOrThrow("received_at")),
            status = c.getString(c.getColumnIndexOrThrow("status")),
            ruleId = if (c.isNull(ruleIdx)) null else c.getLong(ruleIdx),
            isTest = c.getInt(c.getColumnIndexOrThrow("is_test")) == 1,
            notifKey = if (c.isNull(keyIdx)) null else c.getString(keyIdx)
        )
    }

    private fun matchJunkRule(db: SQLiteDatabase, room: String, body: String): Long? {
        val norm = Classifier.normalizeBody(body)
        if (norm.isEmpty()) return null
        db.rawQuery("SELECT id, word FROM junk_rules WHERE room=? ORDER BY id ASC", arrayOf(room)).use { c ->
            while (c.moveToNext()) {
                val w = c.getString(1)
                if (w.isNotEmpty() && norm.contains(w)) return c.getLong(0)
            }
        }
        return null
    }

    /** 알림에서 읽은 메시지 1건 저장. 같은 알림이 다시 떠도 3초 안 같은 내용은 중복 저장하지 않는다. */
    @Synchronized
    fun insertIncoming(x: Incoming): Boolean {
        val room = x.room.trim()
        val body = x.body.trim()
        val sender = x.sender.trim()
        if (room.isEmpty() || body.isEmpty()) return false
        if (body == "[not_text]") return false
        val ts = if (x.postedAt > 0) x.postedAt else System.currentTimeMillis()
        val now = System.currentTimeMillis()
        val db = writableDatabase

        db.rawQuery(
            "SELECT 1 FROM messages WHERE room=? AND sender=? AND body=? AND posted_at=? LIMIT 1",
            arrayOf(room, sender, body, ts.toString())
        ).use { if (it.moveToFirst()) return false }

        db.rawQuery(
            "SELECT 1 FROM messages WHERE room=? AND body=? AND ABS(posted_at - ?) <= ? LIMIT 1",
            arrayOf(room, body, ts.toString(), DUP_WINDOW_MS.toString())
        ).use { if (it.moveToFirst()) return false }

        val kind = Classifier.kindFor(body, x.isGroup)
        var status: String
        var ruleId: Long? = null
        if (x.forceStatus != null) {
            status = x.forceStatus
        } else {
            ruleId = matchJunkRule(db, room, body)
            status = when {
                ruleId != null -> STATUS_HIDDEN
                x.isGroup -> STATUS_NEW
                kind.isEmpty() -> STATUS_HIDDEN
                else -> STATUS_NEW
            }
        }
        val cv = ContentValues().apply {
            put("room", room)
            put("sender", sender)
            put("body", body)
            put("kind", kind)
            put("is_group", if (x.isGroup) 1 else 0)
            put("posted_at", ts)
            put("received_at", now)
            put("status", status)
            if (ruleId != null) put("rule_id", ruleId) else putNull("rule_id")
            put("is_test", if (x.isTest) 1 else 0)
            if (x.notifKey != null) put("notif_key", x.notifKey) else putNull("notif_key")
        }
        return db.insert("messages", null, cv) != -1L
    }

    fun unseenRows(): List<Row> {
        val db = readableDatabase
        val out = ArrayList<Row>()
        db.rawQuery("SELECT $COLS FROM messages WHERE status=? ORDER BY posted_at DESC, id DESC", arrayOf(STATUS_NEW)).use { c ->
            while (c.moveToNext()) {
                val m = readMessage(c)
                out.add(Row(m, contextFor(m)))
            }
        }
        return out
    }

    fun roomCounts(): List<Pair<String, Int>> {
        val db = readableDatabase
        val out = ArrayList<Pair<String, Int>>()
        db.rawQuery(
            "SELECT room, COUNT(*) AS c, MAX(posted_at) AS m FROM messages WHERE status=? GROUP BY room ORDER BY c DESC, m DESC",
            arrayOf(STATUS_NEW)
        ).use { c ->
            while (c.moveToNext()) out.add(Pair(c.getString(0), c.getInt(1)))
        }
        return out
    }

    fun contextFor(m: Message): List<ContextLine> {
        val db = readableDatabase
        val out = ArrayList<ContextLine>()
        val before = ArrayList<Message>()
        db.rawQuery(
            "SELECT $COLS FROM messages WHERE room=? AND (posted_at < ? OR (posted_at = ? AND id < ?)) ORDER BY posted_at DESC, id DESC LIMIT 3",
            arrayOf(m.room, m.postedAt.toString(), m.postedAt.toString(), m.id.toString())
        ).use { c -> while (c.moveToNext()) before.add(readMessage(c)) }
        before.reverse()
        for (b in before) out.add(ContextLine(b, false))
        out.add(ContextLine(m, true))
        db.rawQuery(
            "SELECT $COLS FROM messages WHERE room=? AND (posted_at > ? OR (posted_at = ? AND id > ?)) ORDER BY posted_at ASC, id ASC LIMIT 3",
            arrayOf(m.room, m.postedAt.toString(), m.postedAt.toString(), m.id.toString())
        ).use { c -> while (c.moveToNext()) out.add(ContextLine(readMessage(c), false)) }
        return out
    }

    fun setStatus(id: Long, status: String) {
        val cv = ContentValues().apply {
            put("status", status)
            if (status == STATUS_DONE) put("done_at", System.currentTimeMillis()) else putNull("done_at")
        }
        writableDatabase.update("messages", cv, "id=?", arrayOf(id.toString()))
    }

    /** [잡담] 버튼: 이 메시지의 내용을 '방 + 단어' 규칙으로 기억하고, 같은 방의 같은 내용도 함께 숨긴다. */
    @Synchronized
    fun markJunk(m: Message): Long {
        val db = writableDatabase
        val word = Classifier.normalizeBody(m.body)
        var ruleId: Long? = null
        db.rawQuery("SELECT id FROM junk_rules WHERE room=? AND word=? LIMIT 1", arrayOf(m.room, word)).use { c ->
            if (c.moveToFirst()) ruleId = c.getLong(0)
        }
        if (ruleId == null) {
            val cv = ContentValues().apply {
                put("room", m.room)
                put("word", word)
                put("created_at", System.currentTimeMillis())
            }
            ruleId = db.insert("junk_rules", null, cv)
        }
        val rid = ruleId ?: return -1L
        db.beginTransaction()
        try {
            val cv = ContentValues().apply { put("status", STATUS_HIDDEN); put("rule_id", rid) }
            db.update("messages", cv, "id=?", arrayOf(m.id.toString()))
            val others = ArrayList<Long>()
            db.rawQuery(
                "SELECT id, body FROM messages WHERE room=? AND status=? AND id<>?",
                arrayOf(m.room, STATUS_NEW, m.id.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    if (word.isNotEmpty() && Classifier.normalizeBody(c.getString(1)).contains(word)) others.add(c.getLong(0))
                }
            }
            for (oid in others) db.update("messages", cv, "id=?", arrayOf(oid.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return rid
    }

    /** [잡담] 되돌리기: 기억한 규칙을 지우고 그 규칙으로 숨긴 메시지와 원래 메시지를 다시 보이게 한다. */
    @Synchronized
    fun undoJunk(ruleId: Long, messageId: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("junk_rules", "id=?", arrayOf(ruleId.toString()))
            val cv = ContentValues().apply { put("status", STATUS_NEW); putNull("rule_id") }
            db.update("messages", cv, "status=? AND rule_id=?", arrayOf(STATUS_HIDDEN, ruleId.toString()))
            db.update("messages", cv, "id=?", arrayOf(messageId.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun hiddenMessages(): List<Message> {
        val db = readableDatabase
        val out = ArrayList<Message>()
        db.rawQuery("SELECT $COLS FROM messages WHERE status=? ORDER BY posted_at DESC, id DESC LIMIT 100", arrayOf(STATUS_HIDDEN)).use { c ->
            while (c.moveToNext()) out.add(readMessage(c))
        }
        return out
    }

    fun hiddenCount(): Int {
        val db = readableDatabase
        db.rawQuery("SELECT COUNT(*) FROM messages WHERE status=?", arrayOf(STATUS_HIDDEN)).use { c ->
            if (c.moveToFirst()) return c.getInt(0)
        }
        return 0
    }

    fun rules(): List<Pair<Long, String>> {
        val db = readableDatabase
        val out = ArrayList<Pair<Long, String>>()
        db.rawQuery("SELECT id, room, word FROM junk_rules ORDER BY id DESC LIMIT 100", null).use { c ->
            while (c.moveToNext()) out.add(Pair(c.getLong(0), c.getString(1) + " · " + c.getString(2)))
        }
        return out
    }

    fun deleteRule(ruleId: Long) {
        writableDatabase.delete("junk_rules", "id=?", arrayOf(ruleId.toString()))
    }

    /** 숨긴 잡담 1건 되살리기. 그 메시지를 숨긴 규칙이 있으면 규칙도 함께 지운다. */
    @Synchronized
    fun restoreHidden(id: Long) {
        val db = writableDatabase
        db.rawQuery("SELECT rule_id FROM messages WHERE id=?", arrayOf(id.toString())).use { c ->
            if (c.moveToFirst() && !c.isNull(0)) {
                db.delete("junk_rules", "id=?", arrayOf(c.getLong(0).toString()))
            }
        }
        val cv = ContentValues().apply { put("status", STATUS_NEW); putNull("rule_id") }
        db.update("messages", cv, "id=?", arrayOf(id.toString()))
    }

    /** 오늘 처리한(끝 ✓) 메시지 — 0건 화면의 '오늘 처리한 일' 요약 카드에 쓴다. */
    fun doneToday(since: Long): List<Message> {
        val db = readableDatabase
        val out = ArrayList<Message>()
        db.rawQuery(
            "SELECT $COLS FROM messages WHERE status=? AND done_at>=? ORDER BY done_at DESC, id DESC LIMIT 50",
            arrayOf(STATUS_DONE, since.toString())
        ).use { c -> while (c.moveToNext()) out.add(readMessage(c)) }
        return out
    }

    /** 오늘(0시 이후) 저장된 카톡 알림 수(처리·숨김 포함) — 진행률 링 계산용. */
    fun todayCount(since: Long): Int {
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM messages WHERE received_at>=?",
            arrayOf(since.toString())
        ).use { c -> if (c.moveToFirst()) return c.getInt(0) }
        return 0
    }

    /** 지난 대화 검색. 빈 검색어면 최근 메시지 30건. 본문·방 이름·보낸 사람에서 찾는다. */
    fun searchMessages(query: String, limit: Int = 100): List<Message> {
        val db = readableDatabase
        val out = ArrayList<Message>()
        val q = query.trim()
        if (q.isEmpty()) {
            db.rawQuery("SELECT $COLS FROM messages ORDER BY posted_at DESC, id DESC LIMIT 30", null).use { c ->
                while (c.moveToNext()) out.add(readMessage(c))
            }
            return out
        }
        val escaped = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        val like = "%$escaped%"
        db.rawQuery(
            "SELECT $COLS FROM messages WHERE body LIKE ? ESCAPE '\\' OR room LIKE ? ESCAPE '\\' OR sender LIKE ? ESCAPE '\\' " +
                "ORDER BY posted_at DESC, id DESC LIMIT $limit",
            arrayOf(like, like, like)
        ).use { c -> while (c.moveToNext()) out.add(readMessage(c)) }
        return out
    }

    fun hasTest(): Boolean {
        readableDatabase.rawQuery("SELECT 1 FROM messages WHERE is_test=1 LIMIT 1", null).use { c ->
            return c.moveToFirst()
        }
    }

    @Synchronized
    fun deleteTestData() {
        writableDatabase.delete("messages", "is_test=1", null)
    }

    /** 설치 직후 화면·필터·펼침·완료를 미리 체험하는 가상 메시지 4건(+맥락 2줄, 숨김 잡담 1건). */
    @Synchronized
    fun insertTestData() {
        deleteTestData()
        val now = System.currentTimeMillis()
        val min = 60_000L
        val hr = 3_600_000L
        val list = listOf(
            Incoming("전체 업무", "최도현", "내일 차량 배차 시간 변경 있을까요?", now - 43 * min, true, isTest = true, forceStatus = STATUS_CONTEXT),
            Incoming("전체 업무", "이서연 선생님", "내일 오후 2시 외부 일정 인솔 확인 부탁드립니다. 출발 13시 30분입니다.", now - 40 * min, true, isTest = true),
            Incoming("전체 업무", "정하나", "제가 보조로 같이 나갈 수 있어요!", now - 36 * min, true, isTest = true, forceStatus = STATUS_CONTEXT),
            Incoming("업무방 A", "김민수 선생님", "이번 주 업무계획표 오늘 15시까지 제출 부탁드립니다.", now - 25 * min, true, isTest = true),
            Incoming("정하나 선생님", "정하나 선생님", "넵 감사합니다 ㅎㅎ", now - 3 * hr, false, isTest = true),
            Incoming("박지훈 선생님", "박지훈 선생님", "서류 원본 서명 후 사무실 전달 부탁드려요.", now - 26 * hr, false, isTest = true),
            Incoming("한지민 선생님", "한지민 선생님", "자료 초안 다 됐어요? 확인 가능하세요?", now - 27 * hr, false, isTest = true)
        )
        for (x in list) insertIncoming(x)
    }
}

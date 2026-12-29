package com.phylmh.talksort

import android.content.Context
import android.content.SharedPreferences
import android.service.notification.StatusBarNotification
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 진단 카운터 — 알림이 어느 단계에서 버려졌는지 한눈에 보려고 **건수와 짧은 코드만** 이 폰에 저장한다.
 * 메시지 본문·방 이름·보낸사람은 저장하지 않는다. (마지막 원본 형식은 키 이름·형·길이만)
 */
object Diagnostics {
    private const val PREFS = "talksort_diag"
    private const val K_RECEIVED = "received"
    private const val K_PARSED = "parsed"
    private const val K_STORED = "stored"
    private const val K_LAST_RECEIVED_AT = "last_received_at"
    private const val K_LAST_PARSED_AT = "last_parsed_at"
    private const val K_LAST_SKIP_REASON = "last_skip_reason"
    private const val K_LAST_SKIP_AT = "last_skip_at"
    private const val K_LAST_ACTIVE_AT = "last_active_at"
    private const val K_LAST_ACTIVE_TOTAL = "last_active_total"
    private const val K_LAST_ACTIVE_STORED = "last_active_stored"
    private const val K_LAST_FORMAT = "last_format"
    private const val K_SEEN = "seen_sigs"
    private const val MAX_SEEN = 120

    data class Snapshot(
        val received: Int,
        val parsed: Int,
        val stored: Int,
        val lastReceivedAt: Long,
        val lastParsedAt: Long,
        val lastSkipReason: String,
        val lastSkipAt: Long,
        val lastActiveAt: Long,
        val lastActiveTotal: Int,
        val lastActiveStored: Int,
        val lastFormat: String
    )

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun snapshot(ctx: Context): Snapshot {
        val p = prefs(ctx)
        return Snapshot(
            received = p.getInt(K_RECEIVED, 0),
            parsed = p.getInt(K_PARSED, 0),
            stored = p.getInt(K_STORED, 0),
            lastReceivedAt = p.getLong(K_LAST_RECEIVED_AT, 0L),
            lastParsedAt = p.getLong(K_LAST_PARSED_AT, 0L),
            lastSkipReason = p.getString(K_LAST_SKIP_REASON, "").orEmpty(),
            lastSkipAt = p.getLong(K_LAST_SKIP_AT, 0L),
            lastActiveAt = p.getLong(K_LAST_ACTIVE_AT, 0L),
            lastActiveTotal = p.getInt(K_LAST_ACTIVE_TOTAL, 0),
            lastActiveStored = p.getInt(K_LAST_ACTIVE_STORED, 0),
            lastFormat = p.getString(K_LAST_FORMAT, "").orEmpty()
        )
    }

    /** 카톡 알림을 받았지만 파싱에서 건너뛴 경우. */
    @Synchronized
    fun recordSkipped(ctx: Context, sbn: StatusBarNotification, reason: String, shortcutRoom: String?) {
        val p = prefs(ctx)
        val now = System.currentTimeMillis()
        p.edit()
            .putInt(K_RECEIVED, p.getInt(K_RECEIVED, 0) + 1)
            .putLong(K_LAST_RECEIVED_AT, now)
            .putString(K_LAST_SKIP_REASON, reason)
            .putLong(K_LAST_SKIP_AT, now)
            .putString(K_LAST_FORMAT, NotificationParser.describeFormat(sbn, shortcutRoom))
            .apply()
    }

    /** 카톡 알림을 파싱해 저장까지 시도한 경우. */
    @Synchronized
    fun recordParsed(ctx: Context, sbn: StatusBarNotification, stored: Int, shortcutRoom: String?) {
        val p = prefs(ctx)
        val now = System.currentTimeMillis()
        p.edit()
            .putInt(K_RECEIVED, p.getInt(K_RECEIVED, 0) + 1)
            .putInt(K_PARSED, p.getInt(K_PARSED, 0) + 1)
            .putInt(K_STORED, p.getInt(K_STORED, 0) + stored)
            .putLong(K_LAST_RECEIVED_AT, now)
            .putLong(K_LAST_PARSED_AT, now)
            .putString(K_LAST_FORMAT, NotificationParser.describeFormat(sbn, shortcutRoom))
            .apply()
    }

    @Synchronized
    fun addStored(ctx: Context, stored: Int) {
        if (stored <= 0) return
        val p = prefs(ctx)
        p.edit().putInt(K_STORED, p.getInt(K_STORED, 0) + stored).apply()
    }

    @Synchronized
    fun recordActiveSync(ctx: Context, activeTotal: Int, stored: Int, now: Long = System.currentTimeMillis()) {
        prefs(ctx).edit()
            .putLong(K_LAST_ACTIVE_AT, now)
            .putInt(K_LAST_ACTIVE_TOTAL, activeTotal)
            .putInt(K_LAST_ACTIVE_STORED, stored)
            .apply()
    }

    /**
     * 같은 알림(같은 key·시각·내용)을 여러 번 세지 않도록 지문을 기억한다.
     * 처음 보는 지문이면 true.
     */
    @Synchronized
    fun isNewSignature(ctx: Context, sig: String): Boolean {
        val p = prefs(ctx)
        val raw = p.getString(K_SEEN, "").orEmpty()
        val list = if (raw.isEmpty()) ArrayList() else ArrayList(raw.split('\n'))
        if (list.contains(sig)) return false
        list.add(sig)
        while (list.size > MAX_SEEN) list.removeAt(0)
        p.edit().putString(K_SEEN, list.joinToString("\n")).apply()
        return true
    }

    fun clock(ts: Long): String {
        if (ts <= 0L) return "-"
        val now = Calendar.getInstance()
        val then = Calendar.getInstance().apply { timeInMillis = ts }
        val sameDay = now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
        val pattern = if (sameDay) "HH:mm:ss" else "M/d HH:mm"
        return SimpleDateFormat(pattern, Locale.KOREA).format(Date(ts))
    }

    /** 설정 시트의 진단 칸에 들어갈 줄들 (건수·상태 코드만). */
    fun summaryLines(s: Snapshot): List<String> {
        val out = ArrayList<String>()
        out.add("카톡 알림 수신 ${s.received}건 · 파싱 성공 ${s.parsed}건 · 새로 저장 ${s.stored}건")
        out.add("최근 수신 ${clock(s.lastReceivedAt)} · 마지막 건너뜀: ${s.lastSkipReason.ifEmpty { "없음" }}")
        out.add(
            if (s.lastActiveAt > 0L) {
                "떠 있던 알림 불러오기 ${clock(s.lastActiveAt)} · 확인 ${s.lastActiveTotal}건 · 새로 저장 ${s.lastActiveStored}건"
            } else {
                "떠 있던 알림 불러오기: 아직 없음"
            }
        )
        return out
    }
}

package com.phylmh.talksort

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** 방 이름·종류 태그 색 — 톡정리 v6 웹 팔레트 하나만 쓴다(밝은 테마 고정). */
object RoomColors {
    fun badge(ctx: Context, room: String, isGroup: Boolean): Pair<Int, Int> = Design.badgeTone(room, isGroup)

    fun tag(ctx: Context, kind: String): Pair<Int, Int> {
        val (bg, fg, _) = Design.tagTone(kind)
        return Pair(bg, fg)
    }
}

/**
 * 방 이름 **표시용** 짧은 라벨. (DB에 저장된 방 이름 원문은 절대 건드리지 않는다)
 * - 쉼표로 여러 사람이 나열된 단톡방 이름("주정근 부장님 희망샘, 백건 선생님 희망샘, …")은
 *   첫 사람 + `외 N`(너무 길면 `외`)으로 줄인다.
 * - 그래도 [max]자를 넘으면 잘라서 `…`를 붙인다.
 */
object RoomLabels {
    const val MAX_CHARS = 14

    fun short(room: String, max: Int = MAX_CHARS): String {
        val normalized = room.trim().replace(Regex("\\s+"), " ")
        if (normalized.isEmpty()) return ""
        val parts = normalized.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val base = if (parts.size >= 2) {
            val first = parts[0]
            val counted = "$first 외 ${parts.size - 1}"
            if (counted.length <= max) counted else "$first 외"
        } else {
            normalized
        }
        if (base.length <= max) return base
        return ellipsize(base, max)
    }

    private fun ellipsize(s: String, max: Int): String {
        if (max <= 1) return s.take(max)
        var end = max - 1
        // 서로게이트 쌍(이모지 등) 중간에서 자르지 않는다
        if (end > 0 && Character.isHighSurrogate(s[end - 1])) end -= 1
        return s.substring(0, end).trimEnd() + "…"
    }
}

object TimeText {
    fun short(ts: Long): String {
        if (ts <= 0L) return ""
        val now = Calendar.getInstance()
        val then = Calendar.getInstance().apply { timeInMillis = ts }
        val dayDiff = dayStart(now) - dayStart(then)
        return when {
            dayDiff == 0L -> SimpleDateFormat("HH:mm", Locale.KOREA).format(Date(ts))
            dayDiff == 1L -> "어제"
            now.get(Calendar.YEAR) == then.get(Calendar.YEAR) -> SimpleDateFormat("M/d", Locale.KOREA).format(Date(ts))
            else -> SimpleDateFormat("yyyy.M.d", Locale.KOREA).format(Date(ts))
        }
    }

    private fun dayStart(c: Calendar): Long {
        val x = c.clone() as Calendar
        x.set(Calendar.HOUR_OF_DAY, 0)
        x.set(Calendar.MINUTE, 0)
        x.set(Calendar.SECOND, 0)
        x.set(Calendar.MILLISECOND, 0)
        return x.timeInMillis / 86_400_000L
    }

    /** 헤더의 오늘 날짜 "12/29 (화)" */
    fun todayLabel(now: Calendar = Calendar.getInstance()): String {
        val days = arrayOf("일", "월", "화", "수", "목", "금", "토")
        val md = SimpleDateFormat("M/d", Locale.KOREA).format(now.time)
        return "$md (${days[now.get(Calendar.DAY_OF_WEEK) - 1]})"
    }

    /** 오늘 0시(밀리초). 오늘 처리한 일 요약·진행률에 쓴다. */
    fun startOfToday(now: Calendar = Calendar.getInstance()): Long {
        val x = now.clone() as Calendar
        x.set(Calendar.HOUR_OF_DAY, 0)
        x.set(Calendar.MINUTE, 0)
        x.set(Calendar.SECOND, 0)
        x.set(Calendar.MILLISECOND, 0)
        return x.timeInMillis
    }
}

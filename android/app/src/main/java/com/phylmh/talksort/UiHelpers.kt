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

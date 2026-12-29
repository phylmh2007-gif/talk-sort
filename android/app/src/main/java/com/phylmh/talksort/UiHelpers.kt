package com.phylmh.talksort

import android.content.Context
import android.content.res.Configuration
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** 방 이름·종류 태그 색 (밝은 테마 / 어두운 테마 각각). */
object RoomColors {
    private val PALETTE_LIGHT = arrayOf(
        intArrayOf(0xFFEAF1FF.toInt(), 0xFF1F4FB2.toInt()),
        intArrayOf(0xFFEAF6F1.toInt(), 0xFF176650.toInt()),
        intArrayOf(0xFFF3EEF9.toInt(), 0xFF613A94.toInt()),
        intArrayOf(0xFFFFF3DC.toInt(), 0xFF8A5A00.toInt()),
        intArrayOf(0xFFE4F5F7.toInt(), 0xFF0F6470.toInt()),
        intArrayOf(0xFFFDECF1.toInt(), 0xFFA3224A.toInt())
    )
    private val PALETTE_DARK = arrayOf(
        intArrayOf(0xFF1C2A47.toInt(), 0xFFA9C7FF.toInt()),
        intArrayOf(0xFF16302A.toInt(), 0xFF86D3B8.toInt()),
        intArrayOf(0xFF2A2140.toInt(), 0xFFCDB2F5.toInt()),
        intArrayOf(0xFF3A2E14.toInt(), 0xFFFFD08A.toInt()),
        intArrayOf(0xFF122F33.toInt(), 0xFF8BD9E3.toInt()),
        intArrayOf(0xFF3A1D27.toInt(), 0xFFFFB0C4.toInt())
    )

    private fun night(ctx: Context): Boolean =
        (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    /** 방 배지 색: 개인톡은 보라 고정, 단톡방은 방 이름으로 5색 순환. */
    fun badge(ctx: Context, room: String, isGroup: Boolean): Pair<Int, Int> {
        val p = if (night(ctx)) PALETTE_DARK else PALETTE_LIGHT
        val idx = if (!isGroup) {
            2
        } else {
            val picks = intArrayOf(0, 1, 3, 4, 5)
            picks[Math.floorMod(room.hashCode(), picks.size)]
        }
        return Pair(p[idx][0], p[idx][1])
    }

    fun tag(ctx: Context, kind: String): Pair<Int, Int> {
        val n = night(ctx)
        return when (kind) {
            Classifier.KIND_ASK ->
                if (n) Pair(0xFF3A1F20.toInt(), 0xFFFFB4AB.toInt()) else Pair(0xFFFDECEC.toInt(), 0xFFB3261E.toInt())
            Classifier.KIND_SCHEDULE ->
                if (n) Pair(0xFF3A2E14.toInt(), 0xFFFFD08A.toInt()) else Pair(0xFFFFF3DC.toInt(), 0xFF8A5A00.toInt())
            Classifier.KIND_REPLY ->
                if (n) Pair(0xFF1C2A47.toInt(), 0xFFA9C7FF.toInt()) else Pair(0xFFEAF1FF.toInt(), 0xFF1F4FB2.toInt())
            else ->
                if (n) Pair(0xFF232833.toInt(), 0xFFA2A9B4.toInt()) else Pair(0xFFF1F3F6.toInt(), 0xFF5C6470.toInt())
        }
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
}

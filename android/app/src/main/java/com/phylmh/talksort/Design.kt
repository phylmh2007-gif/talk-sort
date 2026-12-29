package com.phylmh.talksort

import android.content.Context
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import androidx.core.content.ContextCompat

/**
 * 톡정리 v6 웹(`index.html`)과 같은 색·모양 토큰을 안드로이드에서 그대로 쓰기 위한 도우미.
 * 밝은 팔레트 하나만 쓴다(다크모드 없음).
 */
object Design {
    // 방 배지 색: blue, green, purple, amber, rose, teal
    private val TONE_BADGE_BG = intArrayOf(0xFFE8F0FF.toInt(), 0xFFE1F6EC.toInt(), 0xFFEFEBFE.toInt(), 0xFFFEF1D6.toInt(), 0xFFFCE7F1.toInt(), 0xFFDFF3FA.toInt())
    private val TONE_BADGE_FG = intArrayOf(0xFF1E56D6.toInt(), 0xFF0B8A5A.toInt(), 0xFF6D28D9.toInt(), 0xFFB45309.toInt(), 0xFFBE185D.toInt(), 0xFF0E7490.toInt())
    val TONE_DOT = intArrayOf(0xFF2563EB.toInt(), 0xFF10B981.toInt(), 0xFF7C3AED.toInt(), 0xFFF59E0B.toInt(), 0xFFEC4899.toInt(), 0xFF06B6D4.toInt())

    // 아바타 그라디언트: blue, green, purple, amber, rose, teal
    private val AVATAR_START = intArrayOf(0xFF8FB2FF.toInt(), 0xFF6EE7B7.toInt(), 0xFFC4B5FD.toInt(), 0xFFFCD34D.toInt(), 0xFFF9A8D4.toInt(), 0xFF67E8F9.toInt())
    private val AVATAR_END = intArrayOf(0xFF4B7BE8.toInt(), 0xFF10A36B.toInt(), 0xFF7C5CE6.toInt(), 0xFFE08A0B.toInt(), 0xFFDE3D8B.toInt(), 0xFF0E8CA8.toInt())

    const val COBALT = 0xFF2563EB.toInt()
    const val COBALT_DARK = 0xFF1D4ED8.toInt()
    const val COBALT_SOFT = 0xFFEAF1FF.toInt()
    const val COBALT_LINE = 0xFFBFD3FF.toInt()
    const val GREEN = 0xFF0FA36B.toInt()
    const val GREEN_SOFT = 0xFFE3F7EE.toInt()
    const val PURPLE = 0xFF6D28D9.toInt()
    const val PURPLE_SOFT = 0xFFEFEBFE.toInt()
    const val AMBER = 0xFFB45309.toInt()
    const val INK = 0xFF15181E.toInt()
    const val INK2 = 0xFF3B4351.toInt()
    const val INK3 = 0xFF6B7280.toInt()
    const val INK4 = 0xFF98A1AE.toInt()
    const val SOFT = 0xFFF1F4F9.toInt()
    const val SOFT_ICON = 0xFF6B7686.toInt()
    const val SOFT_TEXT = 0xFF4B5565.toInt()
    const val CARD_LINE = 0x0F0F172A
    const val ROW_LINE = 0x100F172A
    const val DIVIDER = 0xFFEEF1F6.toInt()

    fun roomToneIndex(room: String): Int = Math.floorMod(room.hashCode(), 6)

    /** 방 배지 색 (bg, fg). 개인톡은 보라 고정, 단톡방은 방 이름으로 6색 순환. */
    fun badgeTone(room: String, isGroup: Boolean): Pair<Int, Int> {
        val idx = if (!isGroup) 2 else roomToneIndex(room)
        return Pair(TONE_BADGE_BG[idx], TONE_BADGE_FG[idx])
    }

    /** 개인톡 종류 태그 색 (bg, fg, stroke). */
    fun tagTone(kind: String): Triple<Int, Int, Int> = when (kind) {
        Classifier.KIND_ASK -> Triple(0xFFF5F1FF.toInt(), 0xFF6D28D9.toInt(), 0xFFE4D9FF.toInt())
        Classifier.KIND_SCHEDULE -> Triple(0xFFEEF4FF.toInt(), 0xFF1E56D6.toInt(), 0xFFD6E3FF.toInt())
        Classifier.KIND_REPLY -> Triple(0xFFFDF0F6.toInt(), 0xFFBE185D.toInt(), 0xFFFAD3E5.toInt())
        else -> Triple(0xFFF1F3F6.toInt(), 0xFF5C6470.toInt(), 0x00000000)
    }

    /** 보낸 사람 아바타 그라디언트 (시작색, 끝색). 개인톡은 보라, 단톡방은 방 색. */
    fun avatarColors(room: String, isGroup: Boolean): Pair<Int, Int> {
        val idx = if (!isGroup) 2 else roomToneIndex(room)
        return Pair(AVATAR_START[idx], AVATAR_END[idx])
    }

    fun px(ctx: Context, dp: Float): Int = (ctx.resources.displayMetrics.density * dp + 0.5f).toInt()

    fun rounded(ctx: Context, fill: Int, radiusDp: Float, strokeColor: Int? = null, strokeDp: Float = 0f): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = ctx.resources.displayMetrics.density * radiusDp
        d.setColor(fill)
        if (strokeColor != null && strokeDp > 0f) d.setStroke(px(ctx, strokeDp), strokeColor)
        return d
    }

    fun gradient(
        ctx: Context,
        colors: IntArray,
        radiusDp: Float,
        orientation: GradientDrawable.Orientation = GradientDrawable.Orientation.TL_BR,
        strokeColor: Int? = null,
        strokeDp: Float = 0f
    ): GradientDrawable {
        val d = GradientDrawable(orientation, colors)
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = ctx.resources.displayMetrics.density * radiusDp
        if (strokeColor != null && strokeDp > 0f) d.setStroke(px(ctx, strokeDp), strokeColor)
        return d
    }

    /** 작은 점(칩 도트·연결 칩 도트). compound drawable 로 쓸 수 있게 크기를 고정한다. */
    fun dot(ctx: Context, sizeDp: Float, color: Int): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.OVAL
        d.setColor(color)
        val s = px(ctx, sizeDp)
        d.setSize(s, s)
        return d
    }

    fun dotGradient(ctx: Context, sizeDp: Float): GradientDrawable {
        val d = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF60A5FA.toInt(), 0xFF2563EB.toInt()))
        d.shape = GradientDrawable.OVAL
        val s = px(ctx, sizeDp)
        d.setSize(s, s)
        return d
    }

    /** 벡터 아이콘을 원하는 크기·색으로. TextView 의 compound drawable 로 쓴다. */
    fun icon(ctx: Context, resId: Int, sizeDp: Float, tint: Int): Drawable {
        val d = ContextCompat.getDrawable(ctx, resId)!!.mutate()
        val s = px(ctx, sizeDp)
        d.setBounds(0, 0, s, s)
        d.setTint(tint)
        return d
    }
}

package com.phylmh.talksort

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View

/**
 * 헤더의 원형 진행률 링 (톡정리 v6 웹의 40px 링과 같은 모양).
 * 오늘 처리한 비율을 0~100% 로 그린다. 100% 면 초록 링.
 */
class ProgressRingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var pct = 0

    private val stroke = 4f * resources.displayMetrics.density

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        color = 0xFFE1E8F4.toInt()
    }

    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        strokeCap = Paint.Cap.ROUND
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF3B4351.toInt()
        textSize = 9.5f * resources.displayMetrics.scaledDensity
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
    }

    private val rect = RectF()
    private var arcShader: LinearGradient? = null

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        arcShader = if (w > 0 && h > 0) {
            LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), 0xFF4B8BF7.toInt(), 0xFF1D4ED8.toInt(), Shader.TileMode.CLAMP)
        } else null
    }

    fun setProgress(value: Int) {
        val v = value.coerceIn(0, 100)
        if (v == pct) return
        pct = v
        contentDescription = "오늘 처리 진행률 ${pct}퍼센트"
        invalidate()
    }

    fun progress(): Int = pct

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = resolveSize((40 * resources.displayMetrics.density).toInt(), widthMeasureSpec)
        val h = resolveSize((40 * resources.displayMetrics.density).toInt(), heightMeasureSpec)
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val inset = stroke / 2f
        rect.set(inset, inset, w - inset, h - inset)

        canvas.drawOval(rect, trackPaint)

        if (pct > 0) {
            if (pct >= 100) {
                arcPaint.shader = null
                arcPaint.color = 0xFF10B981.toInt()
            } else {
                arcPaint.shader = arcShader
            }
            canvas.drawArc(rect, -90f, 360f * pct / 100f, false, arcPaint)
        }

        val label = "$pct%"
        val baseline = h / 2f - (textPaint.ascent() + textPaint.descent()) / 2f
        canvas.drawText(label, w / 2f, baseline, textPaint)
    }
}

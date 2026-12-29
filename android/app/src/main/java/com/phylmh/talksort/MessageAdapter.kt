package com.phylmh.talksort

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView

class MessageAdapter(private val host: MainActivity) : RecyclerView.Adapter<MessageAdapter.VH>() {

    interface Listener {
        fun onDone(row: Row)
        fun onJunk(row: Row)
        fun onReply(row: Row)
        fun onKakao(row: Row)
        fun onCopy(row: Row)
    }

    companion object {
        /**
         * 접힌 카드(2줄)에는 다 담기지 않을 만큼 긴 본문인지.
         * 390dp 폭·17sp 기준 한 줄에 약 19~20자, 두 줄이면 ~40자. 여유를 두고 30자.
         * 맥락이 2줄 이상이면 언제든 펼쳐 앞뒤 맥락을 볼 수 있다.
         */
        const val PREVIEW_MAX_CHARS = 30

        fun canExpand(row: Row): Boolean = row.context.size > 1 || row.message.body.length > PREVIEW_MAX_CHARS
    }

    var listener: Listener? = null
    private var rows: List<Row> = emptyList()
    private val expanded = HashSet<Long>()

    fun setRows(newRows: List<Row>) {
        rows = newRows
        val ids = HashSet<Long>()
        for (r in newRows) ids.add(r.message.id)
        expanded.retainAll(ids)
        @Suppress("NotifyDataSetChanged")
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = rows.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_message, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val row = rows[position]
        val m = row.message
        val ctx = host
        val isDm = !m.isGroup

        val canExpand = canExpand(row)
        val isExpanded = canExpand && expanded.contains(m.id)
        val hasContext = row.context.size > 1

        // 펼친 카드는 코발트 테두리 + 살짝 뜬 그림자 (v6 .card.open)
        holder.card.strokeColor = if (isExpanded) Design.COBALT_LINE else Design.CARD_LINE
        holder.card.strokeWidth = ctx.dp(1)
        holder.card.cardElevation = ctx.dp(if (isExpanded) 4 else 3).toFloat()

        // 방 배지: 개인톡은 '개인 채팅'(보라) + 종류 태그, 단톡방은 방 이름 색 배지(긴 이름은 표시용으로 축약, DB 원문은 그대로)
        holder.badge.text = if (isDm) "개인 채팅" else RoomLabels.short(m.room)
        val (bbg, bfg) = RoomColors.badge(ctx, m.room, m.isGroup)
        holder.badge.background = Design.rounded(ctx, bbg, 7f)
        holder.badge.setTextColor(bfg)
        holder.badge.setCompoundDrawablesRelativeWithIntrinsicBounds(Design.dot(ctx, 5f, bfg), null, null, null)

        if (isDm && m.kind.isNotEmpty()) {
            holder.kindTag.visibility = View.VISIBLE
            holder.kindTag.text = m.kind
            val (tbg, tfg, tline) = Design.tagTone(m.kind)
            holder.kindTag.background = Design.rounded(ctx, tbg, 7f, tline, 1f)
            holder.kindTag.setTextColor(tfg)
        } else {
            holder.kindTag.visibility = View.GONE
        }

        holder.time.text = TimeText.short(m.postedAt)

        holder.body.text = m.body
        if (isExpanded) {
            // 펼친 카드: 본문을 줄 제한·말줄임 없이 원문 전체로 보여 준다
            holder.body.maxLines = Int.MAX_VALUE
            holder.body.ellipsize = null
            holder.btnCopy.visibility = View.VISIBLE
            holder.btnCopy.setOnClickListener { listener?.onCopy(row) }
            if (hasContext) {
                holder.ctxBox.visibility = View.VISIBLE
                bindContext(holder.ctxBox, row.context)
            } else {
                holder.ctxBox.visibility = View.GONE
                holder.ctxBox.removeAllViews()
            }
            holder.ctxHint.visibility = View.VISIBLE
        } else {
            holder.body.maxLines = 2
            holder.body.ellipsize = TextUtils.TruncateAt.END
            holder.btnCopy.visibility = View.GONE
            holder.ctxBox.visibility = View.GONE
            holder.ctxBox.removeAllViews()
            holder.ctxHint.visibility = View.GONE
        }

        // 보낸 사람: 원형 아바타(첫 글자) + 이름
        val senderName = m.sender.trim().ifEmpty { "?" }
        holder.avatar.text = senderName.substring(0, 1)
        val (a0, a1) = Design.avatarColors(m.room, m.isGroup)
        holder.avatar.background = Design.gradient(ctx, intArrayOf(a0, a1), 999f)
        holder.sender.text = senderName

        holder.inner.setOnClickListener {
            if (!canExpand) return@setOnClickListener
            if (expanded.contains(m.id)) expanded.remove(m.id) else expanded.add(m.id)
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) notifyItemChanged(pos)
        }
        holder.ctxHint.setOnClickListener { listener?.onJunk(row) }
        holder.ctxHint.setOnLongClickListener { false }

        // 액션 버튼 — [끝 ✓] 에메랄드 그라디언트 · [잡담] · [답장] · [카톡]
        holder.btnJunk.setCompoundDrawablesRelativeWithIntrinsicBounds(Design.icon(ctx, R.drawable.ic_eye_off, 14f, Design.SOFT_ICON), null, null, null)
        // 답장: 지금 알림이 떠 있으면(바로 보내기 가능) 코발트로, 만료됐으면 복사→카톡 흐름 그대로 누를 수 있다
        val canReplyNow = ActiveNotifications.canReply(m.notifKey)
        holder.btnReply.setCompoundDrawablesRelativeWithIntrinsicBounds(
            Design.icon(ctx, R.drawable.ic_reply, 14f, if (canReplyNow) Design.COBALT else Design.SOFT_ICON), null, null, null
        )
        holder.btnReply.setTextColor(if (canReplyNow) 0xFF1E56D6.toInt() else Design.SOFT_TEXT)
        holder.btnReply.isEnabled = true
        holder.btnReply.alpha = 1f
        holder.btnKakao.setCompoundDrawablesRelativeWithIntrinsicBounds(Design.icon(ctx, R.drawable.ic_chat, 14f, Design.SOFT_ICON), null, null, null)

        holder.btnDone.setOnClickListener { listener?.onDone(row) }
        holder.btnJunk.setOnClickListener { listener?.onJunk(row) }
        holder.btnReply.setOnClickListener { listener?.onReply(row) }
        holder.btnKakao.setOnClickListener { listener?.onKakao(row) }
    }

    /** ctxBox 자식 = [라벨] + [맥락 줄들] (스모크 테스트가 childCount = 라벨 + 3줄을 확인한다) */
    private fun bindContext(box: LinearLayout, lines: List<ContextLine>) {
        box.removeAllViews()

        val label = TextView(host)
        label.text = "앞뒤 3줄 맥락"
        label.textSize = 11.5f
        label.setTypeface(label.typeface, Typeface.BOLD)
        label.setTextColor(Design.COBALT)
        label.setLetterSpacing(-0.01f)
        label.includeFontPadding = false
        label.setCompoundDrawablesRelativeWithIntrinsicBounds(Design.icon(host, R.drawable.ic_quote, 12f, Design.COBALT), null, null, null)
        label.compoundDrawablePadding = host.dp(4)
        label.gravity = android.view.Gravity.CENTER_VERTICAL
        label.setPadding(host.dp(4), 0, host.dp(4), host.dp(6))
        box.addView(label)

        for (line in lines) {
            val ll = LinearLayout(host)
            ll.orientation = LinearLayout.HORIZONTAL
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = host.dp(2)
            ll.layoutParams = lp

            val col = LinearLayout(host)
            col.orientation = LinearLayout.VERTICAL
            col.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

            val who = TextView(host)
            who.text = metaText(line.message.sender.ifEmpty { "?" }, TimeText.short(line.message.postedAt), line.isTarget)
            who.textSize = 11f
            who.includeFontPadding = false

            val txt = TextView(host)
            txt.text = line.message.body
            txt.textSize = 13f
            txt.setLineSpacing(0f, 1.35f)
            txt.setLetterSpacing(-0.012f)
            // 펼침 영역의 메시지 줄도 줄 제한 없이 원문 전체를 보여 준다
            txt.maxLines = Int.MAX_VALUE
            txt.ellipsize = null

            if (line.isTarget) {
                // 대상 메시지: 좌측 코발트 포인트 바 + 연한 블루 배경 + 굵은 본문
                ll.background = ContextCompat.getDrawable(host, R.drawable.bg_ctx_cur)
                ll.setPadding(0, host.dp(6), host.dp(8), host.dp(6))
                val bar = View(host)
                bar.setBackgroundResource(R.drawable.bg_bar_cobalt)
                val blp = LinearLayout.LayoutParams(host.dp(3), ViewGroup.LayoutParams.MATCH_PARENT)
                blp.topMargin = host.dp(1)
                blp.bottomMargin = host.dp(1)
                blp.gravity = android.view.Gravity.CENTER_VERTICAL
                bar.layoutParams = blp
                ll.addView(bar)
                col.setPadding(host.dp(7), 0, 0, 0)
                txt.setTextColor(0xFF0F1B33.toInt())
                txt.setTypeface(txt.typeface, Typeface.BOLD)
            } else {
                ll.setPadding(host.dp(9), host.dp(6), host.dp(8), host.dp(6))
                txt.setTextColor(Design.INK2)
            }
            col.addView(who)
            col.addView(txt)
            ll.addView(col)
            box.addView(ll)
        }
    }

    /** "보낸사람 · 08:40" — 보낸사람만 굵게. 대상 줄이면 보낸사람을 코발트로. */
    private fun metaText(sender: String, time: String, target: Boolean): CharSequence {
        val sb = SpannableStringBuilder()
        val start = sb.length
        sb.append(sender)
        sb.setSpan(StyleSpan(Typeface.BOLD), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val nameColor = if (target) Design.COBALT_DARK else Design.INK3
        sb.setSpan(ForegroundColorSpan(nameColor), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val restStart = sb.length
        sb.append(" · ").append(time)
        sb.setSpan(ForegroundColorSpan(Design.INK4), restStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return sb
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val card: MaterialCardView = view.findViewById(R.id.card)
        val inner: View = view.findViewById(R.id.cardInner)
        val badge: TextView = view.findViewById(R.id.badge)
        val kindTag: TextView = view.findViewById(R.id.kindTag)
        val time: TextView = view.findViewById(R.id.time)
        val body: TextView = view.findViewById(R.id.body)
        val avatar: TextView = view.findViewById(R.id.avatar)
        val sender: TextView = view.findViewById(R.id.sender)
        val ctxBox: LinearLayout = view.findViewById(R.id.ctxBox)
        val btnCopy: TextView = view.findViewById(R.id.btnCopy)
        val ctxHint: TextView = view.findViewById(R.id.ctxHint)
        val btnDone: TextView = view.findViewById(R.id.btnDone)
        val btnJunk: TextView = view.findViewById(R.id.btnJunk)
        val btnReply: TextView = view.findViewById(R.id.btnReply)
        val btnKakao: TextView = view.findViewById(R.id.btnKakao)
    }
}

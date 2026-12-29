package com.phylmh.talksort

import android.graphics.Typeface
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView

class MessageAdapter(private val host: MainActivity) : RecyclerView.Adapter<MessageAdapter.VH>() {

    interface Listener {
        fun onDone(row: Row)
        fun onJunk(row: Row)
        fun onReply(row: Row)
        fun onKakao(row: Row)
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

        holder.badge.text = m.room
        val (bbg, bfg) = RoomColors.badge(ctx, m.room, m.isGroup)
        holder.badge.background = host.rounded(bbg, host.dp(9).toFloat())
        holder.badge.setTextColor(bfg)

        if (!m.isGroup && m.kind.isNotEmpty()) {
            holder.kindTag.visibility = View.VISIBLE
            holder.kindTag.text = m.kind
            val (tbg, tfg) = RoomColors.tag(ctx, m.kind)
            holder.kindTag.background = host.rounded(tbg, host.dp(9).toFloat())
            holder.kindTag.setTextColor(tfg)
        } else {
            holder.kindTag.visibility = View.GONE
        }

        holder.time.text = TimeText.short(m.postedAt)
        holder.body.text = m.body

        val canExpand = row.context.size > 1
        val isExpanded = canExpand && expanded.contains(m.id)
        if (isExpanded) {
            holder.body.maxLines = Int.MAX_VALUE
            holder.body.ellipsize = null
        } else {
            holder.body.maxLines = 2
            holder.body.ellipsize = TextUtils.TruncateAt.END
        }
        if (isExpanded) {
            holder.ctxBox.visibility = View.VISIBLE
            bindContext(holder.ctxBox, row.context)
        } else {
            holder.ctxBox.visibility = View.GONE
            holder.ctxBox.removeAllViews()
        }

        holder.inner.setOnClickListener {
            if (!canExpand) return@setOnClickListener
            if (expanded.contains(m.id)) expanded.remove(m.id) else expanded.add(m.id)
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) notifyItemChanged(pos)
        }

        holder.btnDone.setOnClickListener { listener?.onDone(row) }
        holder.btnJunk.setOnClickListener { listener?.onJunk(row) }
        holder.btnKakao.setOnClickListener { listener?.onKakao(row) }

        val canReply = ActiveNotifications.canReply(m.notifKey)
        holder.btnReply.isEnabled = canReply
        holder.btnReply.alpha = if (canReply) 1f else 0.45f
        holder.btnReply.setOnClickListener {
            if (ActiveNotifications.canReply(m.notifKey)) listener?.onReply(row)
        }
    }

    private fun bindContext(box: LinearLayout, lines: List<ContextLine>) {
        box.removeAllViews()
        val label = TextView(host)
        label.text = "앞뒤 맥락"
        label.textSize = 11f
        label.setTextColor(ContextCompat.getColor(host, R.color.text_faint))
        label.setPadding(0, 0, 0, host.dp(2))
        box.addView(label)

        for (line in lines) {
            val ll = LinearLayout(host)
            ll.orientation = LinearLayout.VERTICAL
            ll.setPadding(host.dp(10), host.dp(6), host.dp(10), host.dp(6))
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = host.dp(3)
            lp.bottomMargin = host.dp(3)
            ll.layoutParams = lp

            val who = TextView(host)
            who.text = "${line.message.sender} · ${TimeText.short(line.message.postedAt)}"
            who.textSize = 11f

            val txt = TextView(host)
            txt.text = line.message.body
            txt.textSize = 14f
            txt.setLineSpacing(0f, 1.15f)

            if (line.isTarget) {
                ll.background = host.rounded(ContextCompat.getColor(host, R.color.accent_tint), host.dp(10).toFloat())
                who.setTextColor(ContextCompat.getColor(host, R.color.accent))
                txt.setTextColor(ContextCompat.getColor(host, R.color.accent))
                txt.setTypeface(txt.typeface, Typeface.BOLD)
            } else {
                ll.background = host.rounded(ContextCompat.getColor(host, R.color.surface_alt), host.dp(10).toFloat())
                who.setTextColor(ContextCompat.getColor(host, R.color.text_faint))
                txt.setTextColor(ContextCompat.getColor(host, R.color.text_sub))
            }
            ll.addView(who)
            ll.addView(txt)
            box.addView(ll)
        }
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val inner: View = view.findViewById(R.id.cardInner)
        val badge: TextView = view.findViewById(R.id.badge)
        val kindTag: TextView = view.findViewById(R.id.kindTag)
        val time: TextView = view.findViewById(R.id.time)
        val body: TextView = view.findViewById(R.id.body)
        val ctxBox: LinearLayout = view.findViewById(R.id.ctxBox)
        val btnDone: TextView = view.findViewById(R.id.btnDone)
        val btnJunk: TextView = view.findViewById(R.id.btnJunk)
        val btnReply: TextView = view.findViewById(R.id.btnReply)
        val btnKakao: TextView = view.findViewById(R.id.btnKakao)
    }
}

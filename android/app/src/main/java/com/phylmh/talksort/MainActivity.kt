package com.phylmh.talksort

import android.animation.ObjectAnimator
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.snackbar.Snackbar
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity(), MessageAdapter.Listener {

    private lateinit var store: Store
    private lateinit var adapter: MessageAdapter
    private lateinit var rootView: View
    private lateinit var subtitle: TextView
    private lateinit var progressRing: ProgressRingView
    private lateinit var brandDate: TextView
    private lateinit var liveChip: TextView
    private lateinit var chipRow: LinearLayout
    private lateinit var chipScroll: View
    private lateinit var banner: View
    private lateinit var emptyView: View
    private lateinit var listView: RecyclerView
    private lateinit var summaryCard: View
    private lateinit var summaryHead: TextView
    private lateinit var summaryRows: LinearLayout
    private lateinit var ctaTitle: TextView
    private lateinit var ctaDesc: TextView
    private lateinit var btnEmptyGrant: TextView
    private lateinit var btnEmptyTest: TextView
    private lateinit var btnRefresh: ImageButton

    private var filterRoom: String? = null
    private var lastHidden = 0
    private var lastHasTest = false
    /** 이 화면이 지금 앞에 떠 있는지 (카톡 열기 감시용: onResume=true / onPause=false) */
    private var resumed = false
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    companion object {
        /** contentIntent 를 보낸 뒤 이만큼 지나도 이 화면이 그대로면 카카오톡 앱 실행으로 한 번 더 시도한다. */
        const val KAKAO_WATCHDOG_MS = 1200L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // 폰이 다크모드여도 항상 톡정리 v6 웹과 같은 밝은 화면으로 고정한다.
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        store = Store.get(this)
        rootView = findViewById(R.id.root)
        subtitle = findViewById(R.id.subtitle)
        progressRing = findViewById(R.id.progressRing)
        brandDate = findViewById(R.id.brandDate)
        liveChip = findViewById(R.id.liveChip)
        chipRow = findViewById(R.id.chipRow)
        chipScroll = findViewById(R.id.chipScroll)
        banner = findViewById(R.id.banner)
        emptyView = findViewById(R.id.emptyView)
        listView = findViewById(R.id.list)
        summaryCard = findViewById(R.id.summaryCard)
        summaryHead = findViewById(R.id.summaryHead)
        summaryRows = findViewById(R.id.summaryRows)
        ctaTitle = findViewById(R.id.ctaTitle)
        ctaDesc = findViewById(R.id.ctaDesc)
        btnEmptyGrant = findViewById(R.id.btnEmptyGrant)
        btnEmptyTest = findViewById(R.id.btnEmptyTest)
        btnRefresh = findViewById(R.id.btnRefresh)

        brandDate.text = TimeText.todayLabel()

        listView.layoutManager = LinearLayoutManager(this)
        adapter = MessageAdapter(this)
        adapter.listener = this
        listView.adapter = adapter

        findViewById<View>(R.id.btnSettings).setOnClickListener { showSettings() }
        findViewById<View>(R.id.btnGrant).setOnClickListener { openListenerSettings() }
        findViewById<View>(R.id.btnSearch).setOnClickListener { showSearch() }
        btnRefresh.setOnClickListener { manualPull() }
        btnEmptyGrant.setOnClickListener { openListenerSettings() }
        btnEmptyTest.setOnClickListener { toggleTest() }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        AppEvents.onUnseenChanged = { main.post { refresh() } }
        updateBanner()
        ensureListenerAndPull()
        refresh()
    }

    /**
     * 알림 접근은 허용돼 있는데 리스너 서비스가 살아 있지 않으면 다시 연결을 요청하고(requestRebind),
     * 살아 있으면 지금 상태바에 떠 있는 카톡 알림을 바로 불러온다.
     */
    private fun ensureListenerAndPull() {
        val enabled = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        if (!enabled) return
        if (KakaoNotificationListener.isConnected()) {
            KakaoNotificationListener.pullActive { result ->
                if (result != null && result.stored > 0) refresh()
            }
        } else {
            KakaoNotificationListener.requestRebind(this)
        }
    }

    /** 헤더의 새로고침(↻): 지금 떠 있는 카톡 알림을 다시 읽어 온다. */
    private fun manualPull() {
        try {
            ObjectAnimator.ofFloat(btnRefresh, "rotation", 0f, 360f).setDuration(650).start()
        } catch (_: Throwable) {
        }
        val enabled = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        if (!enabled) {
            openListenerSettings()
            return
        }
        if (!KakaoNotificationListener.isConnected()) {
            KakaoNotificationListener.requestRebind(this)
            snack("연결을 다시 요청했어요. 2~3초 뒤에 한 번 더 눌러 주세요.").show()
            return
        }
        val started = KakaoNotificationListener.pullActive { result ->
            refresh()
            when {
                result == null -> snack("지금은 알림을 불러오지 못했어요").show()
                result.activeTotal == 0 -> snack("지금 떠 있는 카톡 알림이 없어요").show()
                else -> snack("지금 떠 있는 카톡 알림 ${result.activeTotal}건 · 새로 저장 ${result.stored}건").show()
            }
        }
        if (!started) {
            KakaoNotificationListener.requestRebind(this)
            snack("연결을 다시 요청했어요. 2~3초 뒤에 한 번 더 눌러 주세요.").show()
        }
    }

    override fun onPause() {
        resumed = false
        AppEvents.onUnseenChanged = null
        super.onPause()
    }

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }

    // ---------- 상태 갱신 ----------

    private fun refresh() {
        io.execute {
            val since = TimeText.startOfToday()
            val rows = store.unseenRows()
            val counts = store.roomCounts()
            val hidden = store.hiddenCount()
            val hasTest = store.hasTest()
            val done = store.doneToday(since)
            val todayCount = store.todayCount(since)
            main.post { applyState(rows, counts, hidden, hasTest, done, todayCount) }
        }
    }

    private fun applyState(
        rows: List<Row>,
        counts: List<Pair<String, Int>>,
        hidden: Int,
        hasTest: Boolean,
        done: List<Message>,
        todayCount: Int
    ) {
        lastHidden = hidden
        lastHasTest = hasTest
        val total = rows.size
        val grandTotal = total + done.size
        val pct = when {
            grandTotal > 0 -> Math.round(done.size * 100f / grandTotal)
            todayCount > 0 -> 100
            else -> 0
        }
        val listenerOk = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        val connected = KakaoNotificationListener.isConnected()

        // "안 본 것 N건" — 숫자와 '건'만 코발트
        val sb = SpannableStringBuilder("안 본 것 ")
        val start = sb.length
        sb.append(total.toString()).append("건")
        sb.setSpan(ForegroundColorSpan(Design.COBALT), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        subtitle.text = sb
        progressRing.setProgress(pct)
        updateLiveChip(listenerOk, connected)

        if (filterRoom != null && counts.none { it.first == filterRoom }) filterRoom = null
        val filtered = if (filterRoom == null) rows else rows.filter { it.message.room == filterRoom }
        adapter.setRows(filtered)
        emptyView.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
        if (filtered.isEmpty()) updateEmptyState(done, hidden, hasTest, listenerOk)
        buildChips(total, counts, rows)
    }

    private fun updateLiveChip(listenerOk: Boolean, connected: Boolean) {
        val text: String
        val fg: Int
        val bg: Int
        val dotColor: Int
        when {
            listenerOk && connected -> {
                text = "연결됨"; fg = color(R.color.live_ok_text); bg = Design.GREEN_SOFT; dotColor = 0xFF10B981.toInt()
            }
            listenerOk -> {
                text = "연결 중"; fg = Design.COBALT_DARK; bg = Design.COBALT_SOFT; dotColor = Design.COBALT
            }
            else -> {
                text = "알림 꺼짐"; fg = color(R.color.live_off_text); bg = color(R.color.live_off_bg); dotColor = 0xFFA5AEBC.toInt()
            }
        }
        liveChip.text = text
        liveChip.setTextColor(fg)
        liveChip.background = Design.rounded(this, bg, 999f)
        liveChip.setCompoundDrawablesRelativeWithIntrinsicBounds(Design.dot(this, 5f, dotColor), null, null, null)
    }

    private fun buildChips(total: Int, counts: List<Pair<String, Int>>, rows: List<Row>) {
        chipRow.removeAllViews()
        chipScroll.visibility = if (total == 0) View.GONE else View.VISIBLE
        if (total == 0) return
        val groupByRoom = HashMap<String, Boolean>()
        for (r in rows) if (!groupByRoom.containsKey(r.message.room)) groupByRoom[r.message.room] = r.message.isGroup

        addChip("전체", total, null, filterRoom == null) {
            filterRoom = null
            refresh()
        }
        for ((room, cnt) in counts) {
            val isGroup = groupByRoom[room] ?: true
            val dot = if (isGroup) Design.TONE_DOT[Design.roomToneIndex(room)] else 0xFF7C3AED.toInt()
            addChip(RoomLabels.short(room), cnt, dot, filterRoom == room) {
                filterRoom = room
                refresh()
            }
        }
    }

    private fun addChip(label: String, count: Int, dotColor: Int?, selected: Boolean, onClick: () -> Unit) {
        val tv = TextView(this)
        val sb = SpannableStringBuilder()
        sb.append(label).append(" ")
        val countStart = sb.length
        sb.append(count.toString())
        sb.setSpan(StyleSpan(Typeface.BOLD), countStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(RelativeSizeSpan(0.88f), countStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(
            ForegroundColorSpan(if (selected) 0xFFFFFFFF.toInt() else color(R.color.chip_count)),
            countStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        tv.text = sb
        tv.textSize = 12.5f
        tv.gravity = Gravity.CENTER_VERTICAL
        tv.setLetterSpacing(-0.01f)
        tv.includeFontPadding = false
        tv.isSingleLine = true
        tv.ellipsize = TextUtils.TruncateAt.END
        tv.maxWidth = dp(220)
        tv.minHeight = dp(34)
        tv.setPadding(dp(9), 0, dp(10), 0)
        tv.compoundDrawablePadding = dp(4)
        val dot = if (dotColor == null) Design.dotGradient(this, 6f) else Design.dot(this, 6f, dotColor)
        tv.setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34))
        lp.marginEnd = dp(5)
        tv.layoutParams = lp
        if (selected) {
            tv.setTextColor(0xFFFFFFFF.toInt())
            tv.background = Design.gradient(this, intArrayOf(0xFF4B8BF7.toInt(), 0xFF2563EB.toInt(), 0xFF1D4ED8.toInt()), 999f)
            tv.setTypeface(tv.typeface, Typeface.BOLD)
            tv.elevation = dp(2).toFloat()
        } else {
            tv.setTextColor(color(R.color.chip_text))
            tv.background = Design.rounded(this, 0xDBFFFFFF.toInt(), 999f, 0x120F172A, 1f)
            tv.setTypeface(tv.typeface, Typeface.BOLD)
        }
        tv.isClickable = true
        tv.setOnClickListener { onClick() }
        chipRow.addView(tv)
    }

    // ---------- 0건 화면 (초록 체크 일러스트 + 오늘 처리한 일 + 안내) ----------

    private fun updateEmptyState(done: List<Message>, hidden: Int, hasTest: Boolean, listenerOk: Boolean) {
        summaryRows.removeAllViews()
        if (done.isNotEmpty()) {
            summaryCard.visibility = View.VISIBLE
            summaryHead.setTextColor(Design.GREEN)
            summaryHead.text = "오늘 처리한 일 ${done.size}건"
            summaryHead.setCompoundDrawablesRelativeWithIntrinsicBounds(Design.icon(this, R.drawable.ic_check, 12f, Design.GREEN), null, null, null)
            for ((i, m) in done.take(3).withIndex()) {
                if (i > 0) {
                    val div = View(this)
                    div.setBackgroundColor(Design.DIVIDER)
                    summaryRows.addView(div, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
                }
                summaryRows.addView(summaryRow(m.body))
            }
            if (done.size > 3) {
                val more = textView("외 ${done.size - 3}건", 11.5f, Design.INK4, true)
                more.setPadding(dp(26), dp(6), 0, dp(3))
                summaryRows.addView(more)
            }
        } else if (hidden > 0) {
            summaryCard.visibility = View.VISIBLE
            summaryHead.setTextColor(Design.INK3)
            summaryHead.text = "잡담 ${hidden}건은 조용히 접어 뒀어요"
            summaryHead.setCompoundDrawablesRelativeWithIntrinsicBounds(Design.icon(this, R.drawable.ic_eye_off, 12f, Design.INK4), null, null, null)
        } else {
            summaryCard.visibility = View.GONE
        }

        ctaTitle.setCompoundDrawablesRelativeWithIntrinsicBounds(Design.icon(this, R.drawable.ic_spark, 15f, Design.INK), null, null, null)
        btnEmptyGrant.setCompoundDrawablesRelativeWithIntrinsicBounds(Design.icon(this, R.drawable.ic_link, 15f, Color.WHITE), null, null, null)
        btnEmptyTest.setCompoundDrawablesRelativeWithIntrinsicBounds(Design.icon(this, R.drawable.ic_spark, 15f, 0xFF3B4558.toInt()), null, null, null)
        btnEmptyTest.text = if (hasTest) "테스트 알림 지우기" else "테스트 알림 넣기"
        if (listenerOk) {
            btnEmptyGrant.visibility = View.GONE
            ctaDesc.text = "카톡 알림을 잘 받고 있어요. 새 카톡이 오면 챙길 일만 골라 이 화면에 올려요."
        } else {
            btnEmptyGrant.visibility = View.VISIBLE
            ctaDesc.text = "카톡 알림을 한 번만 허용하면 앱을 열 때마다 새로 온 챙길 일을 이 화면에 올려 줘요."
        }
    }

    private fun summaryRow(title: String): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, dp(7), 0, dp(7))

        val circle = FrameLayout(this)
        circle.background = Design.rounded(this, Design.GREEN_SOFT, 999f)
        val ic = ImageView(this)
        ic.setImageDrawable(Design.icon(this, R.drawable.ic_check, 10f, Design.GREEN))
        ic.layoutParams = FrameLayout.LayoutParams(Design.px(this, 10f), Design.px(this, 10f), Gravity.CENTER)
        circle.addView(ic)
        row.addView(circle, LinearLayout.LayoutParams(dp(17), dp(17)))

        val tx = textView(title, 12.5f, Design.INK2, true)
        tx.setLetterSpacing(-0.01f)
        tx.maxLines = 2
        tx.ellipsize = TextUtils.TruncateAt.END
        tx.setLineSpacing(0f, 1.1f)
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        lp.marginStart = dp(8)
        row.addView(tx, lp)
        return row
    }

    // ---------- 카드 동작 ----------

    override fun onDone(row: Row) {
        io.execute {
            store.setStatus(row.message.id, Store.STATUS_DONE)
            main.post {
                refresh()
                snack("1건 치웠어요").setAction("되돌리기") {
                    io.execute {
                        store.setStatus(row.message.id, Store.STATUS_NEW)
                        main.post { refresh() }
                    }
                }.show()
            }
        }
    }

    override fun onJunk(row: Row) {
        io.execute {
            val ruleId = store.markJunk(row.message)
            main.post {
                refresh()
                snack("잡담으로 기억했어요").setAction("되돌리기") {
                    io.execute {
                        if (ruleId >= 0) store.undoJunk(ruleId, row.message.id)
                        main.post { refresh() }
                    }
                }.show()
            }
        }
    }

    override fun onReply(row: Row) {
        showReplyDialog(row)
    }

    override fun onKakao(row: Row) {
        openKakao(row)
    }

    /** 펼친 카드의 [전체 복사] — 저장된 원문 그대로 클립보드에 넣는다. */
    override fun onCopy(row: Row) {
        val ok = ReplyFallback.copyToClipboard(this, row.message.body)
        toast(if (ok) "원문 전체를 복사했어요" else "복사하지 못했어요")
    }

    /**
     * 답장 입력 시트. 알림이 아직 떠 있으면 RemoteInput 으로 바로 보내고,
     * 이미 사라졌거나 한 번 보내 만료된 카드라도 버튼이 잠기지 않는다:
     * 누르면 입력 → 보내기 할 때 답장을 클립보드에 복사하고 카톡을 열어 준다.
     */
    private fun showReplyDialog(row: Row) {
        val canReplyNow = ActiveNotifications.canReply(row.message.notifKey)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(22), dp(6), dp(22), 0)

        val title = textView(
            if (row.message.isGroup) "${row.message.room}에 답장" else "${row.message.room} 님에게 답장",
            18f, color(R.color.text_title), true
        )
        title.setLetterSpacing(-0.03f)
        box.addView(title)

        val hint = textView(
            if (canReplyNow) "지금 떠 있는 알림으로 바로 보내요."
            else "알림이 이미 사라졌거나 한 번 보낸 답장이에요. 보내기를 누르면 답장을 복사해 카톡을 열어 드려요.",
            12.5f, Design.INK3
        )
        hint.setLineSpacing(0f, 1.25f)
        hint.setPadding(0, dp(5), 0, 0)
        box.addView(hint)

        val input = EditText(this)
        input.hint = "답장 내용"
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        input.minLines = 1
        input.maxLines = 3
        input.textSize = 14f
        input.setTextColor(color(R.color.text))
        input.setHintTextColor(color(R.color.text_faint))
        input.setBackgroundResource(R.drawable.bg_field)
        input.setPadding(dp(13), dp(12), dp(13), dp(12))
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(12)
        input.layoutParams = lp
        box.addView(input)

        AlertDialog.Builder(this)
            .setView(box)
            .setNegativeButton("취소", null)
            .setPositiveButton("보내기") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isEmpty()) {
                    toast("답장 내용을 입력해 주세요")
                    return@setPositiveButton
                }
                sendReply(row, text)
            }
            .show()
    }

    private fun sendReply(row: Row, text: String) {
        val sbn = KakaoNotificationListener.findActive(row.message.notifKey)
        val outcome = NotificationReply.trySend(this, sbn, text)
        if (outcome == NotificationReply.Outcome.SENT) {
            io.execute {
                store.setStatus(row.message.id, Store.STATUS_DONE)
                main.post {
                    refresh()
                    snack("답장을 보냈어요").show()
                }
            }
            return
        }
        // 알림이 만료됐거나(이미 한 번 보냄·사라짐·답장 액션 없음) → 복사 → 안내 → 카톡 열기
        ReplyFallback.copyAndOpen(this, text, sbn)
        io.execute {
            store.setStatus(row.message.id, Store.STATUS_DONE)
            main.post {
                refresh()
                toast(ReplyFallback.MSG_COPIED)
            }
        }
    }

    /**
     * `[카톡]`: ① 알림 contentIntent(그 채팅방으로) → ② 카카오톡 앱 실행 → ③ 안내 토스트.
     * Android 14 는 contentIntent.send() 가 예외 없이 끝나도 화면 전환이 막히는 경우가 있어,
     * 잠시 뒤에도 이 화면이 그대로면 카카오톡 앱 실행으로 한 번 더 시도한다(조용한 먹통 방지).
     */
    private fun openKakao(row: Row) {
        val sbn = KakaoNotificationListener.findActive(row.message.notifKey)
        when (KakaoOpener.open(this, sbn)) {
            KakaoOpener.Route.FAILED -> toast(KakaoOpener.MSG_FAILED)
            KakaoOpener.Route.APP_LAUNCH -> {}
            KakaoOpener.Route.CONTENT_INTENT -> {
                main.postDelayed({
                    if (resumed && !isFinishing && !isDestroyed) {
                        if (KakaoOpener.launchApp(this) == KakaoOpener.Route.FAILED) toast(KakaoOpener.MSG_FAILED)
                    }
                }, KAKAO_WATCHDOG_MS)
            }
        }
    }

    // ---------- 공통 시트 ----------

    private fun showSheet(build: (BottomSheetDialog, LinearLayout) -> Unit): BottomSheetDialog {
        val sheet = BottomSheetDialog(this)
        val scroller = ScrollView(this)
        scroller.setBackgroundResource(R.drawable.bg_sheet)
        scroller.isFillViewport = false
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), dp(28))
        scroller.addView(box)
        build(sheet, box)
        sheet.setContentView(scroller)
        sheet.setOnShowListener {
            try {
                val c = sheet.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
                c?.setBackgroundColor(Color.TRANSPARENT)
            } catch (_: Throwable) {
            }
        }
        sheet.show()
        return sheet
    }

    private fun sheetHeader(sheet: BottomSheetDialog, title: String): View {
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.setPadding(0, 0, 0, dp(9))
        val t = textView(title, 18f, color(R.color.text_title), true)
        t.setLetterSpacing(-0.03f)
        head.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val close = ImageView(this)
        close.setBackground(Design.rounded(this, Design.SOFT, 999f))
        close.setImageDrawable(Design.icon(this, R.drawable.ic_x, 15f, 0xFF5B6577.toInt()))
        close.setPadding(dp(8.5f), dp(8.5f), dp(8.5f), dp(8.5f))
        close.contentDescription = "닫기"
        close.setOnClickListener { sheet.dismiss() }
        head.addView(close, LinearLayout.LayoutParams(dp(32), dp(32)))
        return head
    }

    private fun groupLabel(text: String): TextView {
        val tv = textView(text, 11.5f, Design.INK4, true)
        tv.setLetterSpacing(0.01f)
        tv.setPadding(dp(4), dp(14), 0, dp(7))
        return tv
    }

    // ---------- 설정 시트 ----------

    private fun showSettings() {
        val listenerOk = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        val batteryOk = isBatteryUnrestricted()
        val connected = KakaoNotificationListener.isConnected()

        showSheet { sheet, box ->
            box.addView(handleView())
            box.addView(sheetHeader(sheet, "설정"))

            box.addView(groupLabel("연결"))
            box.addView(settingRow(
                R.drawable.ic_bell, Design.COBALT_SOFT, Design.COBALT,
                "알림 접근 허용",
                if (listenerOk) "허용됨" else "필요해요",
                if (listenerOk) Design.GREEN else Design.AMBER,
                "카톡 알림을 읽으려면 꼭 필요해요"
            ) {
                sheet.dismiss()
                openListenerSettings()
            })
            box.addView(settingRow(
                R.drawable.ic_battery, Design.COBALT_SOFT, Design.COBALT,
                "배터리 제한 없음",
                if (batteryOk) "설정됨" else "필요해요",
                if (batteryOk) Design.GREEN else Design.AMBER,
                "폰이 앱을 잠들지 않게 해요"
            ) {
                sheet.dismiss()
                requestIgnoreBattery()
            })
            box.addView(settingRow(
                R.drawable.ic_pulse, Design.COBALT_SOFT, Design.COBALT,
                "연결 상태",
                if (connected) "연결됨" else "재연결 필요",
                if (connected) Design.GREEN else Design.AMBER,
                "알림을 받는 서비스가 살아 있는지예요 · 눌러서 다시 연결"
            ) {
                KakaoNotificationListener.requestRebind(this)
                toast("연결을 다시 요청했어요")
            })

            box.addView(groupLabel("알림"))
            box.addView(settingRow(
                R.drawable.ic_refresh, Design.COBALT_SOFT, Design.COBALT,
                "지금 알림 다시 불러오기", "", Design.INK4,
                "지금 상태바에 떠 있는 카톡 알림을 모두 읽어요"
            ) {
                sheet.dismiss()
                manualPull()
            })
            box.addView(settingRow(
                R.drawable.ic_code, 0xFFEFF2F7.toInt(), 0xFF4B5565.toInt(),
                "알림 원본 형식 보기", "", Design.INK4,
                "가장 최근 카톡 알림의 extras 키 이름만 (본문 가림)"
            ) {
                sheet.dismiss()
                showFormatDialog()
            })
            box.addView(settingRow(
                R.drawable.ic_flask, 0xFFFEF3DC.toInt(), 0xFFB45309.toInt(),
                if (lastHasTest) "테스트 알림 지우기" else "테스트 알림 넣기", "", Design.INK4,
                if (lastHasTest) "테스트로 넣은 메시지를 모두 지워요" else "가상 메시지 4건으로 화면을 미리 봐요"
            ) {
                sheet.dismiss()
                toggleTest()
            })

            box.addView(groupLabel("대화"))
            box.addView(settingRow(
                R.drawable.ic_eye_off, Design.PURPLE_SOFT, Design.PURPLE,
                "숨긴 잡담 보기 (${lastHidden}건)", "", Design.INK4,
                "숨긴 메시지 되살리기 · 기억한 단어 풀기"
            ) {
                sheet.dismiss()
                showHidden()
            })

            box.addView(diagCard())
        }
    }

    private fun settingRow(
        iconRes: Int,
        toneBg: Int,
        toneFg: Int,
        title: String,
        status: String,
        statusColor: Int,
        sub: String,
        onClick: () -> Unit
    ): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(12), dp(11), dp(12), dp(11))
        row.background = Design.rounded(this, Color.WHITE, 15f, Design.ROW_LINE, 1f)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = dp(8)
        row.layoutParams = lp

        val tile = FrameLayout(this)
        tile.background = Design.rounded(this, toneBg, 11f)
        val icon = ImageView(this)
        icon.setImageDrawable(Design.icon(this, iconRes, 17f, toneFg))
        icon.layoutParams = FrameLayout.LayoutParams(Design.px(this, 17f), Design.px(this, 17f), Gravity.CENTER)
        tile.addView(icon)
        row.addView(tile, LinearLayout.LayoutParams(dp(36), dp(36)))

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        val clp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        clp.marginStart = dp(11)
        col.layoutParams = clp

        val t = textView(title, 14f, color(R.color.text), true)
        t.setLetterSpacing(-0.02f)
        col.addView(t)
        if (sub.isNotEmpty()) {
            val s = textView(sub, 11.5f, Design.INK3)
            s.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
            s.setPadding(0, dp(2), 0, 0)
            s.maxLines = 1
            s.ellipsize = TextUtils.TruncateAt.END
            col.addView(s)
        }
        row.addView(col)

        if (status.isNotEmpty()) {
            val st = textView(status, 12.5f, statusColor, true)
            st.setPadding(dp(6), 0, 0, 0)
            st.isSingleLine = true
            row.addView(st)
        }
        val chev = ImageView(this)
        chev.setImageDrawable(Design.icon(this, R.drawable.ic_chev_r, 15f, 0xFFB3BCCB.toInt()))
        val chlp = LinearLayout.LayoutParams(dp(15), dp(15))
        chlp.marginStart = dp(6)
        row.addView(chev, chlp)

        row.isClickable = true
        row.setOnClickListener { onClick() }
        return row
    }

    private fun diagCard(): View {
        val snap = Diagnostics.snapshot(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(14), dp(12), dp(14), dp(12))
        col.background = Design.rounded(this, Color.WHITE, 15f, Design.ROW_LINE, 1f)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(6)
        col.layoutParams = lp

        val titleRow = LinearLayout(this)
        titleRow.orientation = LinearLayout.HORIZONTAL
        titleRow.gravity = Gravity.CENTER_VERTICAL
        val t = textView("진단", 13f, Design.INK2, true)
        t.setCompoundDrawablesRelativeWithIntrinsicBounds(Design.icon(this, R.drawable.ic_info, 14f, Design.COBALT), null, null, null)
        t.compoundDrawablePadding = dp(5)
        titleRow.addView(t)
        col.addView(titleRow)

        for (line in Diagnostics.summaryLines(snap)) {
            val tv = textView(line, 11.5f, Design.INK3)
            tv.setLineSpacing(0f, 1.25f)
            tv.setPadding(0, dp(4), 0, 0)
            col.addView(tv)
        }
        return col
    }

    private fun showFormatDialog() {
        val text = Diagnostics.snapshot(this).lastFormat
        if (text.isEmpty()) {
            snack("아직 받은 카톡 알림이 없어요").show()
            return
        }
        val tv = TextView(this)
        tv.text = text
        tv.textSize = 12f
        tv.typeface = Typeface.MONOSPACE
        tv.setTextColor(color(R.color.text))
        tv.setTextIsSelectable(true)
        tv.setLineSpacing(0f, 1.2f)
        tv.setPadding(dp(18), dp(12), dp(18), dp(12))
        val scroll = ScrollView(this)
        scroll.addView(tv)
        AlertDialog.Builder(this)
            .setTitle("최근 카톡 알림 원본 형식 (본문 가림)")
            .setView(scroll)
            .setPositiveButton("복사") { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("톡정리 진단", text))
                toast("복사했어요")
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun toggleTest() {
        io.execute {
            val wasTest = store.hasTest()
            if (wasTest) store.deleteTestData() else store.insertTestData()
            main.post {
                filterRoom = null
                refresh()
                snack(if (wasTest) "테스트 알림을 지웠어요" else "테스트 알림 4건을 넣었어요").show()
            }
        }
    }

    // ---------- 숨긴 잡담 시트 ----------

    private fun showHidden() {
        io.execute {
            val hidden = store.hiddenMessages()
            val rules = store.rules()
            main.post { renderHidden(hidden, rules) }
        }
    }

    private fun renderHidden(hidden: List<Message>, rules: List<Pair<Long, String>>) {
        var sheetRef: BottomSheetDialog? = null
        fun reopen() {
            sheetRef?.dismiss()
            showHidden()
        }
        sheetRef = showSheet { sheet, box ->
            sheetRef = sheet
            box.addView(handleView())
            box.addView(sheetHeader(sheet, "숨긴 잡담"))
            val desc = textView("‘잡담’으로 숨긴 메시지와 기억한 단어예요. 되살리면 다시 목록에 올라와요.", 12.5f, Design.INK3)
            desc.setLineSpacing(0f, 1.3f)
            desc.setPadding(0, 0, 0, dp(4))
            box.addView(desc)

            if (rules.isNotEmpty()) {
                box.addView(groupLabel("기억한 단어"))
                for ((rid, label) in rules) {
                    val row = LinearLayout(this)
                    row.orientation = LinearLayout.HORIZONTAL
                    row.gravity = Gravity.CENTER_VERTICAL
                    row.setPadding(dp(12), dp(8), dp(8), dp(8))
                    row.background = Design.rounded(this, Color.WHITE, 13f, Design.ROW_LINE, 1f)
                    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    lp.bottomMargin = dp(6)
                    row.layoutParams = lp
                    val t = textView(label, 13.5f, color(R.color.text), true)
                    t.maxLines = 2
                    t.ellipsize = TextUtils.TruncateAt.END
                    row.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    val btn = smallBtn("풀기", true)
                    btn.setOnClickListener {
                        io.execute {
                            store.deleteRule(rid)
                            main.post {
                                reopen()
                                refresh()
                            }
                        }
                    }
                    row.addView(btn)
                    box.addView(row)
                }
            }

            if (hidden.isNotEmpty()) {
                box.addView(groupLabel("숨긴 메시지 (${hidden.size}건)"))
                for (m in hidden) {
                    val col = LinearLayout(this)
                    col.orientation = LinearLayout.VERTICAL
                    col.setPadding(dp(12), dp(10), dp(12), dp(10))
                    col.background = Design.rounded(this, Color.WHITE, 13f, Design.ROW_LINE, 1f)
                    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    lp.bottomMargin = dp(6)
                    col.layoutParams = lp
                    col.addView(textView("${RoomLabels.short(m.room)} · ${TimeText.short(m.postedAt)}", 11.5f, Design.INK4, true))
                    val bodyView = textView(m.body, 14f, color(R.color.text), true)
                    bodyView.setPadding(0, dp(4), 0, dp(8))
                    bodyView.setLineSpacing(0f, 1.2f)
                    col.addView(bodyView)
                    val btn = smallBtn("되살리기", true)
                    btn.setOnClickListener {
                        io.execute {
                            store.restoreHidden(m.id)
                            main.post {
                                reopen()
                                refresh()
                            }
                        }
                    }
                    col.addView(btn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)))
                    box.addView(col)
                }
            } else {
                val none = textView("숨긴 메시지가 없어요.", 13.5f, Design.INK3)
                none.setPadding(0, dp(16), 0, 0)
                box.addView(none)
            }

            val close = smallBtn("닫기", false)
            close.setOnClickListener { sheet.dismiss() }
            val clp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44))
            clp.topMargin = dp(12)
            box.addView(close, clp)
        }
    }

    // ---------- 지난 대화 검색 시트 ----------

    private var searchSeq = 0

    private fun showSearch() {
        val sheet = showSheet { sheet, box ->
            box.addView(handleView())
            box.addView(sheetHeader(sheet, "지난 대화 검색"))

            val input = EditText(this)
            input.hint = "방 이름 · 보낸 사람 · 내용으로 찾기"
            input.textSize = 14f
            input.setTextColor(color(R.color.text))
            input.setHintTextColor(color(R.color.text_faint))
            input.setBackgroundResource(R.drawable.bg_field)
            input.setPadding(dp(13), dp(12), dp(13), dp(12))
            input.setCompoundDrawablesRelativeWithIntrinsicBounds(Design.icon(this, R.drawable.ic_search, 16f, Design.INK4), null, null, null)
            input.compoundDrawablePadding = dp(8)
            input.isSingleLine = true
            box.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))

            val count = textView("", 12f, Design.INK4, true)
            count.setPadding(dp(4), dp(10), 0, 0)
            box.addView(count)

            val results = LinearLayout(this)
            results.orientation = LinearLayout.VERTICAL
            box.addView(results)

            input.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    loadSearch(s?.toString().orEmpty(), sheet, count, results)
                }
            })
            loadSearch("", sheet, count, results)
        }
    }

    private fun loadSearch(q: String, sheet: BottomSheetDialog, count: TextView, results: LinearLayout) {
        val seq = ++searchSeq
        io.execute {
            val list = store.searchMessages(q, 40)
            main.post {
                if (seq != searchSeq || !sheet.isShowing) return@post
                renderSearch(list, q, count, results)
            }
        }
    }

    private fun renderSearch(list: List<Message>, q: String, count: TextView, results: LinearLayout) {
        results.removeAllViews()
        count.text = when {
            q.isBlank() -> "최근 대화 ${list.size}건"
            list.isEmpty() -> "찾는 대화가 없어요"
            else -> "${list.size}건 찾았어요 · 누르면 복사돼요"
        }
        for (m in list) {
            val card = LinearLayout(this)
            card.orientation = LinearLayout.VERTICAL
            card.setPadding(dp(12), dp(10), dp(12), dp(10))
            card.background = Design.rounded(this, Color.WHITE, 14f, Design.ROW_LINE, 1f)
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(8)
            card.layoutParams = lp

            val meta = textView(
                "${if (m.isGroup) RoomLabels.short(m.room) else "개인 채팅"} · ${m.sender.ifEmpty { m.room }} · ${TimeText.short(m.postedAt)}",
                11f, Design.INK4, true
            )
            meta.maxLines = 1
            meta.ellipsize = TextUtils.TruncateAt.END
            card.addView(meta)
            val bodyView = textView(m.body, 13.5f, color(R.color.text), true)
            bodyView.setLineSpacing(0f, 1.25f)
            bodyView.setPadding(0, dp(4), 0, 0)
            bodyView.maxLines = 3
            bodyView.ellipsize = TextUtils.TruncateAt.END
            card.addView(bodyView)
            card.isClickable = true
            card.setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("톡정리 검색", m.body))
                toast("복사했어요")
            }
            results.addView(card)
        }
    }

    // ---------- 권한 ----------

    private fun isBatteryUnrestricted(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    private fun updateBanner() {
        val ok = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        banner.visibility = if (ok) View.GONE else View.VISIBLE
    }

    private fun openListenerSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val opened = try {
                val cn = ComponentName(this, KakaoNotificationListener::class.java).flattenToString()
                val i = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                i.putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, cn)
                startActivity(i)
                true
            } catch (_: Throwable) {
                false
            }
            if (opened) return
        }
        try {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            toast("휴대폰 설정 → 알림 접근에서 '톡정리'를 켜 주세요.")
        } catch (_: Throwable) {
            toast("휴대폰 설정 → 알림 접근에서 '톡정리'를 켜 주세요.")
        }
    }

    private fun requestIgnoreBattery() {
        if (isBatteryUnrestricted()) {
            toast("이미 배터리 제한 없음으로 설정돼 있어요.")
            return
        }
        val direct = try {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            true
        } catch (_: Throwable) {
            false
        }
        if (direct) return
        try {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (_: Throwable) {
            toast("휴대폰 설정 → 배터리 → 백그라운드 제한에서 '톡정리'를 제한 없음으로 바꿔 주세요.")
        }
    }

    // ---------- 작은 도구 ----------

    fun dp(v: Int): Int = (resources.displayMetrics.density * v + 0.5f).toInt()

    private fun dp(v: Float): Int = (resources.displayMetrics.density * v + 0.5f).toInt()

    fun rounded(bg: Int, radius: Float, strokeColor: Int? = null, strokeWidth: Int = 0): GradientDrawable =
        Design.rounded(this, bg, radius, strokeColor, strokeWidth.toFloat())

    private fun color(id: Int): Int = ContextCompat.getColor(this, id)

    private fun snack(text: String): Snackbar = Snackbar.make(rootView, text, Snackbar.LENGTH_LONG)

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun handleView(): View {
        val v = View(this)
        v.background = Design.rounded(this, 0xFFDDE3ED.toInt(), 999f)
        val lp = LinearLayout.LayoutParams(dp(40), dp(4))
        lp.gravity = Gravity.CENTER_HORIZONTAL
        lp.topMargin = dp(2)
        lp.bottomMargin = dp(13)
        v.layoutParams = lp
        return v
    }

    private fun textView(text: String, size: Float, textColor: Int, bold: Boolean = false): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = size
        tv.setTextColor(textColor)
        if (bold) tv.setTypeface(tv.typeface, Typeface.BOLD)
        return tv
    }

    private fun smallBtn(label: String, primary: Boolean): TextView {
        val tv = TextView(this)
        tv.text = label
        tv.textSize = 12.5f
        tv.setTypeface(tv.typeface, Typeface.BOLD)
        tv.setTextColor(if (primary) Design.COBALT else Design.INK3)
        tv.gravity = Gravity.CENTER
        tv.includeFontPadding = false
        tv.setPadding(dp(12), dp(6), dp(12), dp(6))
        tv.background = if (primary) Design.rounded(this, Design.COBALT_SOFT, 10f)
        else Design.rounded(this, Design.SOFT, 13f, 0x0D0F172A, 1f)
        tv.isClickable = true
        return tv
    }
}

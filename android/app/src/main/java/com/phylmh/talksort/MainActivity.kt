package com.phylmh.talksort

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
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
    private lateinit var chipRow: LinearLayout
    private lateinit var chipScroll: View
    private lateinit var banner: View
    private lateinit var emptyView: View
    private lateinit var listView: RecyclerView

    private var filterRoom: String? = null
    private var lastHidden = 0
    private var lastHasTest = false
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        store = Store.get(this)
        rootView = findViewById(R.id.root)
        subtitle = findViewById(R.id.subtitle)
        chipRow = findViewById(R.id.chipRow)
        chipScroll = findViewById(R.id.chipScroll)
        banner = findViewById(R.id.banner)
        emptyView = findViewById(R.id.emptyView)
        listView = findViewById(R.id.list)

        listView.layoutManager = LinearLayoutManager(this)
        adapter = MessageAdapter(this)
        adapter.listener = this
        listView.adapter = adapter

        findViewById<View>(R.id.btnSettings).setOnClickListener { showSettings() }
        findViewById<View>(R.id.btnGrant).setOnClickListener { openListenerSettings() }
    }

    override fun onResume() {
        super.onResume()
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

    override fun onPause() {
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
            val rows = store.unseenRows()
            val counts = store.roomCounts()
            val hidden = store.hiddenCount()
            val hasTest = store.hasTest()
            main.post { applyState(rows, counts, hidden, hasTest) }
        }
    }

    private fun applyState(rows: List<Row>, counts: List<Pair<String, Int>>, hidden: Int, hasTest: Boolean) {
        lastHidden = hidden
        lastHasTest = hasTest
        val total = rows.size
        subtitle.text = "안 본 것 ${total}건"
        if (filterRoom != null && counts.none { it.first == filterRoom }) filterRoom = null
        val filtered = if (filterRoom == null) rows else rows.filter { it.message.room == filterRoom }
        adapter.setRows(filtered)
        emptyView.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
        buildChips(total, counts)
    }

    private fun buildChips(total: Int, counts: List<Pair<String, Int>>) {
        chipRow.removeAllViews()
        chipScroll.visibility = if (total == 0) View.GONE else View.VISIBLE
        if (total == 0) return
        addChip("전체 $total", filterRoom == null) {
            filterRoom = null
            refresh()
        }
        for ((room, cnt) in counts) {
            addChip("$room $cnt", filterRoom == room) {
                filterRoom = room
                refresh()
            }
        }
    }

    private fun addChip(label: String, selected: Boolean, onClick: () -> Unit) {
        val tv = TextView(this)
        tv.text = label
        tv.textSize = 13f
        tv.gravity = Gravity.CENTER
        tv.isSingleLine = true
        tv.ellipsize = TextUtils.TruncateAt.END
        tv.maxWidth = dp(220)
        tv.setPadding(dp(14), dp(9), dp(14), dp(9))
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.marginEnd = dp(8)
        lp.topMargin = dp(4)
        lp.bottomMargin = dp(4)
        tv.layoutParams = lp
        if (selected) {
            tv.setTextColor(color(R.color.on_ink))
            tv.background = rounded(color(R.color.ink), dp(999).toFloat())
            tv.setTypeface(tv.typeface, Typeface.BOLD)
        } else {
            tv.setTextColor(color(R.color.text_sub))
            tv.background = rounded(color(R.color.surface), dp(999).toFloat(), color(R.color.outline), dp(1))
        }
        tv.isClickable = true
        tv.setOnClickListener { onClick() }
        chipRow.addView(tv)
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

    private fun showReplyDialog(row: Row) {
        val input = EditText(this)
        input.hint = "답장 내용"
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        input.minLines = 1
        input.maxLines = 3
        input.setTextColor(color(R.color.text))
        input.setHintTextColor(color(R.color.text_faint))
        val wrap = FrameLayout(this)
        wrap.setPadding(dp(24), dp(8), dp(24), 0)
        wrap.addView(input, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val title = if (row.message.isGroup) "${row.message.room}에 답장" else "${row.message.room} 님에게 답장"
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(wrap)
            .setNegativeButton("취소", null)
            .setPositiveButton("보내기") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) sendReply(row, text)
            }
            .show()
    }

    private fun sendReply(row: Row, text: String) {
        val sbn = KakaoNotificationListener.findActive(row.message.notifKey)
        if (sbn == null) {
            toast("알림이 이미 사라져서 바로 답장할 수 없어요.\n카톡에서 답장해 주세요.")
            return
        }
        val sent = NotificationReply.send(this, sbn.notification, text)
        if (sent) {
            io.execute {
                store.setStatus(row.message.id, Store.STATUS_DONE)
                main.post {
                    refresh()
                    snack("답장을 보냈어요").show()
                }
            }
        } else {
            toast("답장을 보내지 못했어요. 카톡에서 답장해 주세요.")
        }
    }

    private fun openKakao(row: Row) {
        val sbn = KakaoNotificationListener.findActive(row.message.notifKey)
        val pi = sbn?.notification?.contentIntent
        if (pi != null) {
            try {
                pi.send()
                return
            } catch (_: Throwable) {
                // 아래 카카오톡 실행으로 넘어간다
            }
        }
        val launch = packageManager.getLaunchIntentForPackage(NotificationParser.KAKAO_PACKAGE)
        if (launch != null) {
            try {
                startActivity(launch)
                return
            } catch (_: Throwable) {
                // 아래 안내
            }
        }
        toast("카카오톡을 열 수 없어요.")
    }

    // ---------- 설정 시트 ----------

    private fun showSettings() {
        val listenerOk = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        val batteryOk = isBatteryUnrestricted()

        val sheet = BottomSheetDialog(this)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(10), dp(20), dp(24))
        box.addView(handleView())
        box.addView(textView("설정", 20f, color(R.color.text), true).apply { setPadding(0, dp(6), 0, dp(6)) })

        addSettingRow(
            box, "알림 접근 허용",
            if (listenerOk) "허용됨" else "필요해요",
            if (listenerOk) color(R.color.good) else color(R.color.warn),
            "카톡 알림을 읽으려면 꼭 필요해요"
        ) {
            sheet.dismiss()
            openListenerSettings()
        }

        addSettingRow(
            box, "배터리 제한 없음",
            if (batteryOk) "설정됨" else "필요해요",
            if (batteryOk) color(R.color.good) else color(R.color.warn),
            "폰이 앱을 잠들지 않게 해요"
        ) {
            sheet.dismiss()
            requestIgnoreBattery()
        }

        val connected = KakaoNotificationListener.isConnected()
        addSettingRow(
            box, "연결 상태",
            if (connected) "연결됨" else "재연결 필요",
            if (connected) color(R.color.good) else color(R.color.warn),
            "알림을 받는 서비스가 살아 있는지예요. 눌러서 다시 연결"
        ) {
            KakaoNotificationListener.requestRebind(this)
            toast("연결을 다시 요청했어요")
        }

        box.addView(diagCard())

        addSettingRow(
            box, "지금 알림 다시 불러오기", "", color(R.color.text_faint),
            "지금 상태바에 떠 있는 카톡 알림을 모두 읽어요"
        ) {
            sheet.dismiss()
            pullActiveFromSettings()
        }

        addSettingRow(
            box, "알림 원본 형식 보기", "", color(R.color.text_faint),
            "가장 최근 카톡 알림의 extras 키 이름만 (본문 가림)"
        ) {
            sheet.dismiss()
            showFormatDialog()
        }

        addSettingRow(
            box,
            if (lastHasTest) "테스트 알림 지우기" else "테스트 알림 넣기",
            "", color(R.color.text_faint),
            if (lastHasTest) "테스트로 넣은 메시지를 모두 지워요" else "가상 메시지 4건으로 화면을 미리 봐요"
        ) {
            sheet.dismiss()
            toggleTest()
        }

        addSettingRow(
            box, "숨긴 잡담 보기 (${lastHidden}건)",
            "", color(R.color.text_faint),
            "숨긴 메시지 되살리기 · 기억한 단어 풀기"
        ) {
            sheet.dismiss()
            showHidden()
        }

        val scroller = ScrollView(this)
        scroller.addView(box)
        sheet.setContentView(scroller)
        sheet.show()
    }

    private fun addSettingRow(
        parent: LinearLayout,
        title: String,
        status: String,
        statusColor: Int,
        sub: String,
        onClick: () -> Unit
    ) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(14), dp(12), dp(14), dp(12))
        row.background = rounded(color(R.color.surface_alt), dp(14).toFloat())
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(8)
        row.layoutParams = lp

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        col.addView(textView(title, 16f, color(R.color.text), true))
        if (sub.isNotEmpty()) {
            val s = textView(sub, 13f, color(R.color.text_sub))
            s.setPadding(0, dp(2), 0, 0)
            col.addView(s)
        }
        row.addView(col)
        if (status.isNotEmpty()) {
            val st = textView(status, 14f, statusColor, true)
            st.setPadding(dp(8), 0, 0, 0)
            row.addView(st)
        }
        row.isClickable = true
        row.setOnClickListener { onClick() }
        parent.addView(row)
    }

    private fun diagCard(): View {
        val snap = Diagnostics.snapshot(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(14), dp(12), dp(14), dp(12))
        col.background = rounded(color(R.color.surface_alt), dp(14).toFloat())
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(8)
        col.layoutParams = lp
        col.addView(textView("진단", 16f, color(R.color.text), true))
        for (line in Diagnostics.summaryLines(snap)) {
            val tv = textView(line, 13f, color(R.color.text_sub))
            tv.setPadding(0, dp(3), 0, 0)
            col.addView(tv)
        }
        return col
    }

    private fun pullActiveFromSettings() {
        if (!KakaoNotificationListener.isConnected()) {
            KakaoNotificationListener.requestRebind(this)
            snack("연결을 다시 요청했어요. 2~3초 뒤에 한 번 더 눌러 주세요.").show()
            return
        }
        val started = KakaoNotificationListener.pullActive { result ->
            refresh()
            if (result == null) {
                snack("지금은 알림을 불러오지 못했어요").show()
            } else if (result.activeTotal == 0) {
                snack("지금 떠 있는 카톡 알림이 없어요").show()
            } else {
                snack("지금 떠 있는 카톡 알림 ${result.activeTotal}건 · 새로 저장 ${result.stored}건").show()
            }
        }
        if (!started) {
            KakaoNotificationListener.requestRebind(this)
            snack("연결을 다시 요청했어요. 2~3초 뒤에 한 번 더 눌러 주세요.").show()
        }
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

    private fun showHidden() {
        io.execute {
            val hidden = store.hiddenMessages()
            val rules = store.rules()
            main.post { renderHidden(hidden, rules) }
        }
    }

    private fun renderHidden(hidden: List<Message>, rules: List<Pair<Long, String>>) {
        val sheet = BottomSheetDialog(this)
        val scroller = ScrollView(this)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(10), dp(20), dp(24))
        scroller.addView(box)

        box.addView(handleView())
        box.addView(textView("숨긴 잡담", 20f, color(R.color.text), true).apply { setPadding(0, dp(6), 0, dp(2)) })
        box.addView(
            textView("‘잡담’으로 숨긴 메시지와 기억한 단어예요. 되살리면 다시 목록에 올라와요.", 13f, color(R.color.text_sub))
                .apply { setPadding(0, 0, 0, dp(4)) }
        )

        if (rules.isNotEmpty()) {
            box.addView(textView("기억한 단어", 13f, color(R.color.text_faint), true).apply { setPadding(0, dp(10), 0, dp(4)) })
            for ((rid, label) in rules) {
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.setPadding(dp(12), dp(8), dp(8), dp(8))
                row.background = rounded(color(R.color.surface_alt), dp(12).toFloat())
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                lp.topMargin = dp(4)
                row.layoutParams = lp
                val t = textView(label, 14f, color(R.color.text))
                t.maxLines = 2
                t.ellipsize = TextUtils.TruncateAt.END
                t.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                row.addView(t)
                val btn = smallBtn("풀기")
                btn.setOnClickListener {
                    io.execute {
                        store.deleteRule(rid)
                        main.post {
                            sheet.dismiss()
                            refresh()
                            showHidden()
                        }
                    }
                }
                row.addView(btn)
                box.addView(row)
            }
        }

        if (hidden.isNotEmpty()) {
            box.addView(textView("숨긴 메시지 (${hidden.size}건)", 13f, color(R.color.text_faint), true).apply { setPadding(0, dp(14), 0, dp(4)) })
            for (m in hidden) {
                val col = LinearLayout(this)
                col.orientation = LinearLayout.VERTICAL
                col.setPadding(dp(12), dp(10), dp(12), dp(10))
                col.background = rounded(color(R.color.surface_alt), dp(12).toFloat())
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                lp.topMargin = dp(6)
                col.layoutParams = lp
                col.addView(textView("${m.room} · ${TimeText.short(m.postedAt)}", 12f, color(R.color.text_faint)))
                val bodyView = textView(m.body, 14f, color(R.color.text))
                bodyView.setPadding(0, dp(3), 0, dp(6))
                col.addView(bodyView)
                val btn = smallBtn("되살리기")
                btn.setOnClickListener {
                    io.execute {
                        store.restoreHidden(m.id)
                        main.post {
                            sheet.dismiss()
                            refresh()
                            showHidden()
                        }
                    }
                }
                col.addView(btn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)))
                box.addView(col)
            }
        } else {
            box.addView(textView("숨긴 메시지가 없어요.", 14f, color(R.color.text_sub)).apply { setPadding(0, dp(16), 0, 0) })
        }

        val close = smallBtn("닫기")
        close.setOnClickListener { sheet.dismiss() }
        val clp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44))
        clp.topMargin = dp(16)
        box.addView(close, clp)

        sheet.setContentView(scroller)
        sheet.show()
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

    fun rounded(bg: Int, radius: Float, strokeColor: Int? = null, strokeWidth: Int = 0): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = radius
        d.setColor(bg)
        if (strokeColor != null && strokeWidth > 0) d.setStroke(strokeWidth, strokeColor)
        return d
    }

    private fun color(id: Int): Int = ContextCompat.getColor(this, id)

    private fun snack(text: String): Snackbar = Snackbar.make(rootView, text, Snackbar.LENGTH_LONG)

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun handleView(): View {
        val v = View(this)
        v.background = rounded(color(R.color.outline), dp(999).toFloat())
        val lp = LinearLayout.LayoutParams(dp(40), dp(4))
        lp.gravity = Gravity.CENTER_HORIZONTAL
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

    private fun smallBtn(label: String): TextView {
        val tv = TextView(this)
        tv.text = label
        tv.textSize = 13f
        tv.setTextColor(color(R.color.text))
        tv.gravity = Gravity.CENTER
        tv.setPadding(dp(12), dp(6), dp(12), dp(6))
        tv.background = rounded(color(R.color.surface), dp(10).toFloat(), color(R.color.outline), dp(1))
        tv.isClickable = true
        return tv
    }
}

package com.phylmh.talksort

import android.app.Application
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.TextUtils
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowToast

/**
 * v0.4 실기기 피드백 2건 E2E —
 * ① 맥락이 없는 긴 메시지 1건도 카드를 탭하면 펼쳐져 본문 전체가 보이고 `[전체 복사]` 로 원문 그대로 복사된다.
 * ② 긴 단톡방 이름은 카드 배지·필터 칩에서만 짧게 줄고 DB 원문은 그대로다.
 * ③ `[카톡]` 버튼은 카톡이 없으면 안내 토스트, 있으면 FLAG_ACTIVITY_NEW_TASK 로 카카오톡을 연다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class ExpandAndCopyTest {

    private lateinit var ctx: Context

    private val longRoom = "주정근 부장님 희망샘, 백건 선생님 희망샘, 김준호 과장님 희망샘, 이서연 선생님 희망샘"
    private val longBody =
        "[정읍준법지원센터 대상자 신고] -12월 31일 목요일 9시 10분 출발. -인솔교사 : 김준호T, 김인수T " +
            "-대상자 : 3명 -준비물 : 신분증, 도보 이동 -집합장소 : 희망샘학교 정문"

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        resetStore()
        ctx.deleteDatabase(Store.DB_NAME)
        Store.get(ctx).deleteTestData()
    }

    @After
    fun tearDown() {
        resetStore()
    }

    private fun resetStore() {
        try {
            Store::class.java.getDeclaredField("instance").apply { isAccessible = true }.let { it.set(null, null) }
        } catch (_: Throwable) {
        }
    }

    private fun waitFor(timeoutMs: Long = 6000, cond: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            if (cond()) return
            Thread.sleep(30)
        }
        ShadowLooper.idleMainLooper()
        assertTrue("조건을 기다리다 시간이 다 됐어요", cond())
    }

    private fun layoutList(list: RecyclerView) {
        list.measure(
            View.MeasureSpec.makeMeasureSpec(780, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1688, View.MeasureSpec.EXACTLY)
        )
        list.layout(0, 0, 780, 1688)
        ShadowLooper.idleMainLooper()
    }

    private fun clipboardText(): String? {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return cm.primaryClip?.getItemAt(0)?.text?.toString()
    }

    private fun launchWithLongMessage(): Triple<MainActivity, RecyclerView, TextView> {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val list = activity.findViewById<RecyclerView>(R.id.list)
        val subtitle = activity.findViewById<TextView>(R.id.subtitle)
        waitFor { subtitle.text.toString() == "안 본 것 0건" }
        Store.get(activity).insertIncoming(
            Incoming(longRoom, "김준호 과장님 희망샘", longBody, System.currentTimeMillis() - 60_000, true)
        )
        activity.runOnUiThread { AppEvents.onUnseenChanged?.invoke() }
        waitFor { list.adapter?.itemCount == 1 && subtitle.text.toString() == "안 본 것 1건" }
        layoutList(list)
        return Triple(activity, list, subtitle)
    }

    @Test
    fun singleLongMessageExpandsToFullBodyAndCopiesWholeText() {
        val (activity, list, _) = launchWithLongMessage()
        try {
            val holder = list.findViewHolderForAdapterPosition(0)!!
            val body = holder.itemView.findViewById<TextView>(R.id.body)
            val badge = holder.itemView.findViewById<TextView>(R.id.badge)
            val btnCopy = holder.itemView.findViewById<TextView>(R.id.btnCopy)
            val ctxBox = holder.itemView.findViewById<LinearLayout>(R.id.ctxBox)

            // --- 접힌 카드: 2줄 미리보기 + 표시용 짧은 방 배지 ---
            assertEquals(longBody, body.text.toString()) // 저장된 원문은 이미 전체
            assertEquals(2, body.maxLines)
            assertEquals(TextUtils.TruncateAt.END, body.ellipsize)
            assertEquals(View.GONE, btnCopy.visibility)
            assertEquals(View.GONE, ctxBox.visibility)
            assertEquals("주정근 부장님 희망샘 외", badge.text.toString())
            assertTrue(badge.text.length <= RoomLabels.MAX_CHARS)

            // 필터 칩도 짧은 라벨
            val chips = activity.findViewById<LinearLayout>(R.id.chipRow)
            assertEquals(2, chips.childCount)
            val roomChip = (chips.getChildAt(1) as TextView).text.toString()
            assertTrue("칩 라벨이 축약돼야 한다: $roomChip", roomChip.startsWith("주정근 부장님 희망샘 외"))
            assertTrue(!roomChip.contains("백건"))

            // DB 원문 방 이름은 그대로
            assertEquals(longRoom, Store.get(activity).unseenRows()[0].message.room)

            // --- 카드를 탭해 펼침: 맥락이 없어도 긴 본문은 펼쳐진다 ---
            holder.itemView.findViewById<View>(R.id.cardInner).performClick()
            ShadowLooper.idleMainLooper()
            layoutList(list)

            val openHolder = list.findViewHolderForAdapterPosition(0)!!
            val openBody = openHolder.itemView.findViewById<TextView>(R.id.body)
            val openCopy = openHolder.itemView.findViewById<TextView>(R.id.btnCopy)
            val openCtx = openHolder.itemView.findViewById<LinearLayout>(R.id.ctxBox)
            assertEquals(Int.MAX_VALUE, openBody.maxLines)
            assertEquals(null, openBody.ellipsize)
            assertEquals(longBody, openBody.text.toString())
            assertTrue("펼치면 본문이 2줄을 넘어 전체(여러 줄)로 그려져야 한다", openBody.lineCount > 2)
            assertEquals(View.VISIBLE, openCopy.visibility)
            assertEquals("맥락이 자기 자신뿐이면 맥락 상자는 숨긴다", View.GONE, openCtx.visibility)

            // 액션 버튼 4개 한 줄은 그대로
            for (id in listOf(R.id.btnDone, R.id.btnJunk, R.id.btnReply, R.id.btnKakao)) {
                val b = openHolder.itemView.findViewById<TextView>(id)
                assertEquals(View.VISIBLE, b.visibility)
                assertTrue(b.hasOnClickListeners())
            }

            // [전체 복사] → 원문 전체가 클립보드로
            openCopy.performClick()
            ShadowLooper.idleMainLooper()
            assertEquals(longBody, clipboardText())
            assertEquals("원문 전체를 복사했어요", ShadowToast.getTextOfLatestToast())

            // 다시 탭하면 접힘
            openHolder.itemView.findViewById<View>(R.id.cardInner).performClick()
            ShadowLooper.idleMainLooper()
            layoutList(list)
            val closedBody = list.findViewHolderForAdapterPosition(0)!!.itemView.findViewById<TextView>(R.id.body)
            assertEquals(2, closedBody.maxLines)
        } finally {
            activity.finish()
        }
    }

    @Test
    fun kakaoButtonShowsGuideToastWhenKakaoCannotBeOpened() {
        val (activity, list, _) = launchWithLongMessage()
        try {
            val btnKakao = list.findViewHolderForAdapterPosition(0)!!.itemView.findViewById<TextView>(R.id.btnKakao)
            btnKakao.performClick()
            ShadowLooper.idleMainLooper()
            assertEquals("카카오톡을 열 수 없어요 (앱 설치 확인)", ShadowToast.getTextOfLatestToast())
            assertEquals(KakaoOpener.MSG_FAILED, ShadowToast.getTextOfLatestToast())
        } finally {
            activity.finish()
        }
    }

    @Test
    fun kakaoButtonLaunchesKakaoWithNewTaskFlagWhenInstalled() {
        val pm = shadowOf(ctx.packageManager)
        try {
            pm.addPackage("com.kakao.talk")
        } catch (_: Throwable) {
        }
        val cn = ComponentName("com.kakao.talk", "com.kakao.talk.MainActivity")
        pm.addActivityIfNotPresent(cn)
        pm.addIntentFilterForActivity(cn, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })

        val (activity, list, _) = launchWithLongMessage()
        try {
            val btnKakao = list.findViewHolderForAdapterPosition(0)!!.itemView.findViewById<TextView>(R.id.btnKakao)
            btnKakao.performClick()
            ShadowLooper.idleMainLooper()
            val started = shadowOf(ctx as Application).nextStartedActivity
            assertNotNull("카톡 버튼을 누르면 카카오톡이 열려야 한다", started)
            assertEquals("com.kakao.talk", started!!.component?.packageName)
            assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        } finally {
            activity.finish()
        }
    }
}

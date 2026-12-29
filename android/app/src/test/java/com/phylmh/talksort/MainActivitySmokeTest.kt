package com.phylmh.talksort

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class MainActivitySmokeTest {

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        Store.get(ctx).deleteTestData()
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
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY)
        )
        list.layout(0, 0, 1080, 2400)
    }

    private fun collectTexts(v: View): List<String> {
        val out = ArrayList<String>()
        if (v is TextView) out.add(v.text.toString())
        if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) out.addAll(collectTexts(v.getChildAt(i)))
        }
        return out
    }

    @Test
    fun emptyThenTestCardsThenDoneThenSettings() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        try {
            val subtitle = activity.findViewById<TextView>(R.id.subtitle)
            val list = activity.findViewById<RecyclerView>(R.id.list)
            val empty = activity.findViewById<View>(R.id.emptyView)

            // 1) 빈 화면: 안 본 것 0건 + '오늘 다 챙겼어요'
            waitFor { subtitle.text.toString() == "안 본 것 0건" && empty.visibility == View.VISIBLE }
            assertEquals(0, list.adapter!!.itemCount)

            // 2) 테스트 알림 4건 → 카드 4장, 칩 5개(전체 + 방 4곳)
            Store.get(activity).insertTestData()
            activity.runOnUiThread { AppEvents.onUnseenChanged?.invoke() }
            waitFor { subtitle.text.toString() == "안 본 것 4건" && empty.visibility == View.GONE }
            waitFor { list.adapter!!.itemCount == 4 }
            layoutList(list)
            ShadowLooper.idleMainLooper()
            assertTrue(list.childCount >= 4)
            val chips = activity.findViewById<LinearLayout>(R.id.chipRow)
            assertEquals(5, chips.childCount)
            assertEquals("전체 4", (chips.getChildAt(0) as TextView).text.toString())

            // 개인톡 카드는 종류 태그가 붙고, 단톡 카드는 붙지 않는다
            val rows = Store.get(activity).unseenRows()
            val personalIdx = rows.indexOfFirst { !it.message.isGroup }
            val groupIdx = rows.indexOfFirst { it.message.isGroup }
            assertTrue(personalIdx >= 0 && groupIdx >= 0)
            val personalHolder = list.findViewHolderForAdapterPosition(personalIdx)!!
            assertEquals(View.VISIBLE, personalHolder.itemView.findViewById<TextView>(R.id.kindTag).visibility)
            val groupHolder = list.findViewHolderForAdapterPosition(groupIdx)!!
            assertEquals(View.GONE, groupHolder.itemView.findViewById<TextView>(R.id.kindTag).visibility)
            assertTrue(rows.filter { !it.message.isGroup }.all { it.message.kind.isNotEmpty() })

            // 접힌 카드를 누르면 앞뒤 3줄 맥락이 펼쳐진다 (전체 업무 카드: 최도현 → 이서연 → 정하나)
            val ctxIdx = rows.indexOfFirst { it.message.room == "전체 업무" }
            assertTrue(ctxIdx >= 0)
            list.findViewHolderForAdapterPosition(ctxIdx)!!.itemView.findViewById<View>(R.id.cardInner).performClick()
            layoutList(list)
            ShadowLooper.idleMainLooper()
            val ctxBox = list.findViewHolderForAdapterPosition(ctxIdx)!!.itemView.findViewById<LinearLayout>(R.id.ctxBox)
            assertEquals(View.VISIBLE, ctxBox.visibility)
            assertEquals(4, ctxBox.childCount) // '앞뒤 맥락' 라벨 + 3줄

            // 가로 필터 칩: '업무방 A 1' 누르면 그 방 1장만, '전체' 누르면 다시 4장
            val roomChip = (0 until chips.childCount)
                .map { chips.getChildAt(it) as TextView }
                .first { it.text.toString().startsWith("업무방 A") }
            roomChip.performClick()
            waitFor { list.adapter!!.itemCount == 1 }
            val chips2 = activity.findViewById<LinearLayout>(R.id.chipRow)
            (chips2.getChildAt(0) as TextView).performClick()
            waitFor { list.adapter!!.itemCount == 4 }
            layoutList(list)
            ShadowLooper.idleMainLooper()

            // 3) 첫 카드 [끝 ✓] → 3건
            val holder = list.findViewHolderForAdapterPosition(0)!!
            val done = holder.itemView.findViewById<TextView>(R.id.btnDone)
            done.performClick()
            waitFor { subtitle.text.toString() == "안 본 것 3건" }

            // 4) 톱니(설정) → 바텀시트가 열린다
            activity.findViewById<View>(R.id.btnSettings).performClick()
            ShadowLooper.idleMainLooper()
            assertNotNull(ShadowDialog.getLatestDialog())
            assertTrue(ShadowDialog.getLatestDialog().isShowing)

            // 5) 설정 시트 안에 v0.2 진단 칸·지금 알림 다시 불러오기·알림 원본 형식 보기가 있다
            val dialog = ShadowDialog.getLatestDialog()
            val texts = collectTexts(dialog.window!!.decorView)
            assertTrue(texts.any { it == "연결 상태" })
            assertTrue(texts.any { it == "재연결 필요" })
            assertTrue(texts.any { it == "진단" })
            assertTrue(texts.any { it.contains("카톡 알림 수신") && it.contains("파싱 성공") })
            assertTrue(texts.any { it.contains("마지막 건너뜀") })
            assertTrue(texts.any { it == "지금 알림 다시 불러오기" })
            assertTrue(texts.any { it == "알림 원본 형식 보기" })
        } finally {
            controller.pause().stop().destroy()
        }
    }
}

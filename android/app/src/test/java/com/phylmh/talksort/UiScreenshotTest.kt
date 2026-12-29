package com.phylmh.talksort

import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileOutputStream

/**
 * 화면을 실제로 그려 PNG 로 남겨 디자인(톡정리 v6 웹 통일)을 눈으로 검수하기 위한 테스트.
 * 결과: app/build/screenshots 폴더의 PNG
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class UiScreenshotTest {

    private val outDir: File = File("build/screenshots").apply { mkdirs() }

    private fun render(v: View, w: Int, h: Int, name: String) {
        v.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        v.layout(0, 0, w, h)
        ShadowLooper.idleMainLooper()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFFF4F6FA.toInt())
        v.draw(c)
        FileOutputStream(File(outDir, name)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun waitFor(timeoutMs: Long = 6000, cond: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            if (cond()) return
            Thread.sleep(30)
        }
        ShadowLooper.idleMainLooper()
        assertTrue("조건 대기 시간 초과", cond())
    }

    @Test
    fun dumpScreens() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        try {
            Store::class.java.getDeclaredField("instance").apply { isAccessible = true }.let { it.set(null, null) }
        } catch (_: Throwable) {
        }
        ctx.deleteDatabase(Store.DB_NAME)

        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<View>(R.id.root)
        val subtitle = activity.findViewById<TextView>(R.id.subtitle)
        val list = activity.findViewById<RecyclerView>(R.id.list)
        val w = 780
        val h = 1688

        // 1) 빈 화면 (0건)
        waitFor { subtitle.text.toString() == "안 본 것 0건" }
        render(root, w, h, "01_empty.png")

        // 2) 테스트 카드 4건
        Store.get(activity).insertTestData()
        activity.runOnUiThread { AppEvents.onUnseenChanged?.invoke() }
        waitFor { subtitle.text.toString() == "안 본 것 4건" && list.adapter!!.itemCount == 4 }
        render(root, w, h, "02_main.png")

        // 3) '전체 업무' 카드 펼침
        val rows = Store.get(activity).unseenRows()
        val ctxIdx = rows.indexOfFirst { it.message.room == "전체 업무" }
        list.findViewHolderForAdapterPosition(ctxIdx)!!.itemView.findViewById<View>(R.id.cardInner).performClick()
        ShadowLooper.idleMainLooper()
        render(root, w, h, "03_expanded.png")

        // 4) 설정 시트
        activity.findViewById<View>(R.id.btnSettings).performClick()
        ShadowLooper.idleMainLooper()
        val settings = ShadowDialog.getLatestDialog()
        dumpDialog(settings, "04_settings.png")
        settings.dismiss()
        ShadowLooper.idleMainLooper()

        // 5) 답장 다이얼로그
        activity.findViewById<RecyclerView>(R.id.list).findViewHolderForAdapterPosition(0)!!
            .itemView.findViewById<View>(R.id.btnReply).performClick()
        ShadowLooper.idleMainLooper()
        val reply = ShadowDialog.getLatestDialog()
        dumpDialog(reply, "05_reply.png")
        reply.dismiss()
        ShadowLooper.idleMainLooper()

        // 6) 검색 시트
        activity.findViewById<View>(R.id.btnSearch).performClick()
        ShadowLooper.idleMainLooper()
        Thread.sleep(300)
        ShadowLooper.idleMainLooper()
        val search = ShadowDialog.getLatestDialog()
        dumpDialog(search, "06_search.png")
        search.dismiss()
        ShadowLooper.idleMainLooper()

        // 7) 모두 끝 → 0건 완료 화면
        val store = Store.get(activity)
        for (r in store.unseenRows()) store.setStatus(r.message.id, Store.STATUS_DONE)
        activity.runOnUiThread { AppEvents.onUnseenChanged?.invoke() }
        waitFor { subtitle.text.toString() == "안 본 것 0건" && activity.findViewById<View>(R.id.emptyView).visibility == View.VISIBLE }
        waitFor { activity.findViewById<View>(R.id.summaryCard).visibility == View.VISIBLE }
        render(root, w, h, "07_done_zero.png")

        // 8) v0.4: 맥락 없이 긴 메시지 1건 — 접힌 2줄 미리보기 → 펼치면 원문 전체 + [전체 복사]
        Store.get(activity).deleteTestData()
        val longRoom = "주정근 부장님 희망샘, 백건 선생님 희망샘, 김준호 과장님 희망샘"
        val longBody = "[정읍준법지원센터 대상자 신고] -12월 31일 목요일 9시 10분 출발. " +
            "-인솔교사 : 김준호T, 김인수T -대상자 : 3명 -준비물 : 신분증, 도보 이동 -집합장소 : 희망샘학교 정문"
        Store.get(activity).insertIncoming(
            Incoming(longRoom, "김준호 과장님 희망샘", longBody, System.currentTimeMillis() - 60_000, true)
        )
        activity.runOnUiThread { AppEvents.onUnseenChanged?.invoke() }
        waitFor {
            activity.findViewById<TextView>(R.id.subtitle).text.toString() == "안 본 것 1건" &&
                list.adapter!!.itemCount == 1
        }
        render(root, w, h, "08_long_collapsed.png")
        list.findViewHolderForAdapterPosition(0)!!.itemView.findViewById<View>(R.id.cardInner).performClick()
        ShadowLooper.idleMainLooper()
        render(root, w, h, "expanded_long.png")

        controller.pause().stop().destroy()
    }

    private fun dumpDialog(dialog: Dialog, name: String) {
        assertTrue(dialog.isShowing)
        val decor = dialog.window!!.decorView
        val lp = decor.layoutParams
        val w = if (lp != null && lp.width > 0) lp.width else 780
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(780, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1688, View.MeasureSpec.AT_MOST)
        )
        val mh = decor.measuredHeight.coerceAtMost(1688)
        decor.layout(0, 0, 780, mh)
        ShadowLooper.idleMainLooper()
        val bmp = Bitmap.createBitmap(780, mh, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFFF4F6FA.toInt())
        decor.draw(c)
        FileOutputStream(File(outDir, name)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

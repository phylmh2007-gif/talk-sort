package com.phylmh.talksort

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.ClipboardManager
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.os.Process
import android.service.notification.StatusBarNotification
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import org.robolectric.shadows.ShadowToast

/**
 * v0.3 답장 폴백: 알림이 사라졌거나 이미 한 번 보내 만료돼 RemoteInput 을 다시 쓸 수 없어도
 * 답장 버튼이 잠기지 않고, 입력한 답장을 클립보드에 복사한 뒤 카톡을 여는 흐름을 검사한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class ReplyFallbackTest {

    private lateinit var ctx: Context
    private val ts = 1_700_000_000_000L

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        // 테스트마다 Store 싱글턴을 새로 연다 (Robolectric LEGACY SQLite 연결은 테스트가 끝나면 닫힌다)
        try {
            Store::class.java.getDeclaredField("instance").apply { isAccessible = true }.let { it.set(null, null) }
        } catch (_: Throwable) {
        }
        ctx.deleteDatabase(Store.DB_NAME)
        Store.get(ctx).deleteTestData()
    }

    @org.junit.After
    fun tearDown() {
        try {
            Store::class.java.getDeclaredField("instance").apply { isAccessible = true }.let { it.set(null, null) }
        } catch (_: Throwable) {
        }
    }

    private fun clipboardText(): String? {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return cm.primaryClip?.getItemAt(0)?.text?.toString()
    }

    private fun sbn(n: Notification, key: String = "0|com.kakao.talk|1|null|1000"): StatusBarNotification =
        StatusBarNotification(NotificationParser.KAKAO_PACKAGE, NotificationParser.KAKAO_PACKAGE, 1, null, 1000, 1000, 0, n, Process.myUserHandle(), ts)

    private fun replyNotification(pi: PendingIntent, withContentIntent: Boolean = true): Notification {
        val ri = RemoteInput.Builder("reply_key").build()
        val action = Notification.Action.Builder(null, "답장", pi).addRemoteInput(ri).build()
        val style = Notification.MessagingStyle(Person.Builder().setName("나").build())
            .setGroupConversation(false)
            .addMessage("오늘 출장 어때요?", ts, Person.Builder().setName("최유진").build())
        val b = Notification.Builder(ctx, "chat")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setStyle(style)
            .addAction(action)
        if (withContentIntent) {
            val open = PendingIntent.getActivity(
                ctx, 11, Intent("com.kakao.talk.TEST_OPEN"),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            b.setContentIntent(open)
        }
        return b.build()
    }

    @Test
    fun canceledReplyPendingIntentFallsBackToCopyAndOpenKakao() {
        // 이미 한 번 보내 만료된 알림: Reply PendingIntent 가 취소된 상태
        val pi = PendingIntent.getBroadcast(
            ctx, 0, Intent("com.kakao.talk.TEST_REPLY"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = replyNotification(pi)
        pi.cancel()

        val outcome = NotificationReply.trySend(ctx, sbn(n), "네, 2시에 출장 갑니다")
        assertEquals(NotificationReply.Outcome.EXPIRED, outcome)

        val res = ReplyFallback.copyAndOpen(ctx, "네, 2시에 출장 갑니다", sbn(n))
        assertTrue("답장 문구가 클립보드에 복사돼야 한다", res.copied)
        assertTrue("카톡(알림 contentIntent)을 열어야 한다", res.openedKakao)
        assertEquals("네, 2시에 출장 갑니다", clipboardText())
        val started = org.robolectric.Shadows.shadowOf(ctx as android.app.Application).nextStartedActivity
        assertNotNull(started)
        assertEquals("com.kakao.talk.TEST_OPEN", started!!.action)
    }

    @Test
    fun missingActiveNotificationAlsoCopiesReplyInsteadOfFailingSilently() {
        // 알림이 이미 상태바에서 사라진 경우: sbn = null
        val outcome = NotificationReply.trySend(ctx, null, "확인했습니다")
        assertEquals(NotificationReply.Outcome.NO_ACTIVE, outcome)

        val res = ReplyFallback.copyAndOpen(ctx, "확인했습니다", null)
        assertTrue(res.copied)
        assertEquals("확인했습니다", clipboardText())
        // 카카오톡이 설치돼 있지 않은 테스트 환경에서는 false 가 정상 (조용히 죽지 않고 결과를 돌려준다)
        assertFalse(res.openedKakao)
    }

    @Test
    fun liveReplyActionStillSendsThroughRemoteInput() {
        val pi = PendingIntent.getBroadcast(
            ctx, 1, Intent("com.kakao.talk.TEST_REPLY"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = replyNotification(pi, withContentIntent = false)
        val outcome = NotificationReply.trySend(ctx, sbn(n), "바로 보냅니다")
        assertEquals(NotificationReply.Outcome.SENT, outcome)
    }

    @Test
    fun replyButtonIsNeverLockedAndExpiredReplyCopiesTextThenOpensKakaoFlow() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        try {
            val list = activity.findViewById<RecyclerView>(R.id.list)
            val subtitle = activity.findViewById<TextView>(R.id.subtitle)

            // 테스트 카드 4건을 띄운다 (지금 떠 있는 카톡 알림은 없는 상태 = 모두 만료된 카드)
            val deadline = System.currentTimeMillis() + 6000
            while (System.currentTimeMillis() < deadline) {
                ShadowLooper.idleMainLooper()
                if (subtitle.text.toString() == "안 본 것 0건") break
                Thread.sleep(30)
            }
            Store.get(activity).insertTestData()
            activity.runOnUiThread { AppEvents.onUnseenChanged?.invoke() }
            while (System.currentTimeMillis() < deadline) {
                ShadowLooper.idleMainLooper()
                if (list.adapter?.itemCount == 4) break
                Thread.sleep(30)
            }
            list.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY)
            )
            list.layout(0, 0, 1080, 2400)
            ShadowLooper.idleMainLooper()

            // 알림이 떠 있지 않아도 [답장] 버튼은 잠기지 않는다
            val holder = list.findViewHolderForAdapterPosition(0)!!
            val btnReply = holder.itemView.findViewById<TextView>(R.id.btnReply)
            assertTrue(btnReply.isEnabled)
            assertEquals(1f, btnReply.alpha, 0.001f)

            btnReply.performClick()
            ShadowLooper.idleMainLooper()
            val dialog = ShadowDialog.getLatestDialog()
            assertNotNull(dialog)
            assertTrue(dialog.isShowing)

            // 답장 입력 → 보내기: 알림이 만료됐으니 클립보드 복사 + 안내 토스트
            val input = findEditText(dialog.window!!.decorView)
            input.setText("네, 2시에 갑니다")
            (dialog as AlertDialog).getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            // 복사는 바로, 토스트는 io 스레드 저장 뒤 main.post 로 올라오므로 잠시 기다린다
            val deadline2 = System.currentTimeMillis() + 3000
            while (System.currentTimeMillis() < deadline2 && ShadowToast.getTextOfLatestToast() == null) {
                ShadowLooper.idleMainLooper()
                Thread.sleep(20)
            }

            assertEquals("네, 2시에 갑니다", clipboardText())
            val toast = ShadowToast.getTextOfLatestToast()
            assertEquals(ReplyFallback.MSG_COPIED, toast)
        } finally {
            activity.finish()
        }
    }

    private fun findEditText(v: View): EditText {
        if (v is EditText) return v
        if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) {
                try {
                    return findEditText(v.getChildAt(i))
                } catch (_: IllegalStateException) {
                }
            }
        }
        throw IllegalStateException("EditText 없음")
    }
}

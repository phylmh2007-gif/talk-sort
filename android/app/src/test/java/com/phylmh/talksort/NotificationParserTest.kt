package com.phylmh.talksort

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotificationParserTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val ts = 1_700_000_000_000L

    private fun sbn(n: Notification, pkg: String = NotificationParser.KAKAO_PACKAGE): StatusBarNotification =
        StatusBarNotification(pkg, pkg, 1, null, 1000, 1000, 0, n, Process.myUserHandle(), ts)

    private fun baseBuilder(): Notification.Builder {
        return Notification.Builder(ctx, "chat").setSmallIcon(android.R.drawable.ic_dialog_info)
    }

    private fun replyAction(): Notification.Action {
        val ri = RemoteInput.Builder("reply_key").build()
        val pi = PendingIntent.getBroadcast(
            ctx, 0, Intent("com.kakao.talk.TEST_REPLY"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Action.Builder(null, "답장", pi).addRemoteInput(ri).build()
    }

    @Test
    fun groupMessagingStyleGivesRoomSenderBodyAndReply() {
        val style = Notification.MessagingStyle(Person.Builder().setName("나").build())
            .setConversationTitle("☀️New Age A조")
            .setGroupConversation(true)
            .addMessage("내일 오후 2시 외부 일정 인솔 확인 부탁드립니다.", ts - 60_000, Person.Builder().setName("이서연 선생님").build())
        val n = baseBuilder().setStyle(style).addAction(replyAction()).build()

        val p = NotificationParser.parse(sbn(n))
        assertNotNull(p)
        assertEquals("☀️New Age A조", p!!.room)
        assertTrue(p.isGroup)
        assertTrue(p.hasReply)
        assertEquals(1, p.messages.size)
        assertEquals("이서연 선생님", p.messages[0].sender)
        assertEquals("내일 오후 2시 외부 일정 인솔 확인 부탁드립니다.", p.messages[0].body)
        assertEquals(ts - 60_000, p.messages[0].timestamp)

        val incoming = NotificationParser.toIncoming(p)
        assertEquals("☀️New Age A조", incoming[0].room)
        assertTrue(incoming[0].isGroup)
        assertEquals("이서연 선생님", incoming[0].sender)
    }

    @Test
    fun personalMessagingStyleIsNotGroup() {
        val style = Notification.MessagingStyle(Person.Builder().setName("나").build())
            .setGroupConversation(false)
            .addMessage("서류 원본 서명 후 사무실 전달 부탁드려요.", ts - 30_000, Person.Builder().setName("박지훈 선생님").build())
        val n = baseBuilder().setStyle(style).build()

        val p = NotificationParser.parse(sbn(n))
        assertNotNull(p)
        assertEquals("박지훈 선생님", p!!.room)
        assertFalse(p.isGroup)
        assertFalse(p.hasReply)
        val incoming = NotificationParser.toIncoming(p)
        assertEquals("박지훈 선생님", incoming[0].sender)
    }

    @Test
    fun plainNotificationFallsBackToTitleAndTextSplit() {
        // 단톡방: 제목=방 이름, 본문="보낸사람 : 내용"
        val group = baseBuilder().setContentTitle("전체 업무").setContentText("김민수 : 내일 10시 회의 자료 확인해 주세요").build()
        val gp = NotificationParser.parse(sbn(group))
        assertNotNull(gp)
        assertEquals("전체 업무", gp!!.room)
        assertTrue(gp.isGroup)
        assertEquals("김민수", gp.messages[0].sender)
        assertEquals("내일 10시 회의 자료 확인해 주세요", gp.messages[0].body)

        // 개인톡: 제목=상대 이름, 본문=메시지 (시간 "오후 2:30"은 보낸사람으로 오인하지 않는다)
        val personal = baseBuilder().setContentTitle("박지훈 선생님").setContentText("오후 2:30에 사무실에서 봬요").build()
        val pp = NotificationParser.parse(sbn(personal))
        assertNotNull(pp)
        assertFalse(pp!!.isGroup)
        assertEquals("박지훈 선생님", pp.room)
        assertEquals("오후 2:30에 사무실에서 봬요", pp.messages[0].body)
    }

    @Test
    fun groupSummaryAndOngoingAreIgnored() {
        val summary = baseBuilder().setContentTitle("카카오톡").setContentText("메시지 3개").setGroupSummary(true).build()
        assertNull(NotificationParser.parse(sbn(summary)))
        val ongoing = baseBuilder().setContentTitle("통화 중").setContentText("00:12").setOngoing(true).build()
        assertNull(NotificationParser.parse(sbn(ongoing)))
    }
}

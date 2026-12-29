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

    // ---------- v0.2: 한국 카톡 알림 변형 패턴 ----------

    @Test
    fun legacyGroupFormatUsesSubTextAsRoomAndTitleAsSender() {
        // 예전/흔한 단톡 형식: title=보낸사람, subText=방 이름, text=내용
        val n = baseBuilder()
            .setContentTitle("김민수")
            .setContentText("내일 10시 회의 자료 확인해 주세요")
            .setSubText("전체 업무")
            .build()
        val outcome = NotificationParser.parseWithReason(sbn(n))
        assertNull(outcome.reason)
        val p = outcome.notification!!
        assertEquals("전체 업무", p.room)
        assertTrue(p.isGroup)
        assertEquals("김민수", p.messages[0].sender)
        assertEquals("내일 10시 회의 자료 확인해 주세요", p.messages[0].body)
    }

    @Test
    fun legacyGroupWithSummaryTextAsRoom() {
        val n = baseBuilder()
            .setContentTitle("이서연 선생님")
            .setContentText("자료 올렸습니다")
            .addExtras(android.os.Bundle().apply { putCharSequence(Notification.EXTRA_SUMMARY_TEXT, "☀️New Age A조") })
            .build()
        val p = NotificationParser.parse(sbn(n))!!
        assertEquals("☀️New Age A조", p.room)
        assertTrue(p.isGroup)
        assertEquals("이서연 선생님", p.messages[0].sender)
        assertEquals("자료 올렸습니다", p.messages[0].body)
    }

    @Test
    fun inboxStyleTextLinesAreParsed() {
        val style = Notification.InboxStyle()
            .setBigContentTitle("전체 업무")
            .addLine("김민수 : 내일 10시 회의")
            .addLine("이서연 : 자료 확인 부탁드립니다")
        val n = baseBuilder().setContentTitle("전체 업무").setContentText("2개의 메시지").setStyle(style).build()
        val p = NotificationParser.parse(sbn(n))!!
        assertEquals("전체 업무", p.room)
        assertTrue(p.isGroup)
        assertEquals(2, p.messages.size)
        assertEquals("김민수", p.messages[0].sender)
        assertEquals("내일 10시 회의", p.messages[0].body)
        assertEquals("이서연", p.messages[1].sender)
        assertEquals("자료 확인 부탁드립니다", p.messages[1].body)
    }

    @Test
    fun bigTextMultilineSplitsMessages() {
        val style = Notification.BigTextStyle()
            .bigText("김민수 : 내일 10시 회의\n정하나 : 제가 보조로 같이 나갈 수 있어요!")
        val n = baseBuilder()
            .setContentTitle("업무방 A")
            .setContentText("정하나 : 제가 보조로 같이 나갈 수 있어요!")
            .setStyle(style)
            .build()
        val p = NotificationParser.parse(sbn(n))!!
        assertEquals("업무방 A", p.room)
        assertEquals(2, p.messages.size)
        assertEquals("김민수", p.messages[0].sender)
        assertEquals("내일 10시 회의", p.messages[0].body)
        assertEquals("정하나", p.messages[1].sender)
    }

    @Test
    fun messagingStyleHistoricMessagesAreIncludedInOrder() {
        val style = Notification.MessagingStyle(Person.Builder().setName("나").build())
            .setConversationTitle("업무방 A")
            .setGroupConversation(true)
            .addHistoricMessage(
                Notification.MessagingStyle.Message(
                    "먼저 보낸 메시지", ts - 120_000, Person.Builder().setName("김민수").build()
                )
            )
            .addMessage("나중에 보낸 메시지", ts - 30_000, Person.Builder().setName("이서연").build())
        val n = baseBuilder().setStyle(style).build()
        val p = NotificationParser.parse(sbn(n))!!
        assertEquals("업무방 A", p.room)
        assertTrue(p.isGroup)
        assertEquals(2, p.messages.size)
        assertEquals("먼저 보낸 메시지", p.messages[0].body)
        assertEquals("김민수", p.messages[0].sender)
        assertEquals("나중에 보낸 메시지", p.messages[1].body)
        assertTrue(p.messages[0].timestamp <= p.messages[1].timestamp)
    }

    @Test
    fun modernKakaoWithoutRoomInExtrasUsesShortcutRoomName() {
        // 최신 카톡(9.7+, 안드로이드 11+): title=보낸사람, 방 이름은 extras가 아니라 대화 바로가기에만 있다
        val style = Notification.MessagingStyle(Person.Builder().setName("나").build())
            .setGroupConversation(true)
            .addMessage("병원 진료 일정 확인 부탁드려요", ts - 5_000, Person.Builder().setName("김민수").build())
        val n = baseBuilder().setStyle(style).build()
        val outcome = NotificationParser.parseWithReason(sbn(n), shortcutRoom = "☀️New Age A조")
        assertNull(outcome.reason)
        val p = outcome.notification!!
        assertEquals("☀️New Age A조", p.room)
        assertTrue(p.isGroup)
        assertEquals("김민수", p.messages[0].sender)
        assertEquals("병원 진료 일정 확인 부탁드려요", p.messages[0].body)
    }

    @Test
    fun countLikeSubTextIsNotUsedAsRoom() {
        val n = baseBuilder()
            .setContentTitle("박지훈 선생님")
            .setContentText("서류 원본 서명 후 사무실 전달 부탁드려요.")
            .setSubText("메시지 3개")
            .build()
        val p = NotificationParser.parse(sbn(n))!!
        assertEquals("박지훈 선생님", p.room)
        assertFalse(p.isGroup)
        assertEquals("박지훈 선생님", p.messages[0].sender)
    }

    @Test
    fun summaryWithMessagingContentIsStillParsed() {
        val style = Notification.MessagingStyle(Person.Builder().setName("나").build())
            .setConversationTitle("전체 업무")
            .setGroupConversation(true)
            .addMessage("내일 10시 회의", ts - 1_000, Person.Builder().setName("김민수").build())
        val n = baseBuilder().setStyle(style).setGroupSummary(true).build()
        val p = NotificationParser.parse(sbn(n))!!
        assertEquals("전체 업무", p.room)
        assertEquals("내일 10시 회의", p.messages[0].body)
    }

    @Test
    fun skipReasonsAreReportedPerCase() {
        val summary = baseBuilder().setContentTitle("카카오톡").setContentText("메시지 3개").setGroupSummary(true).build()
        assertEquals(NotificationParser.SKIP_SUMMARY, NotificationParser.parseWithReason(sbn(summary)).reason)

        val ongoing = baseBuilder().setContentTitle("통화 중").setContentText("00:12").setOngoing(true).build()
        assertEquals(NotificationParser.SKIP_ONGOING, NotificationParser.parseWithReason(sbn(ongoing)).reason)

        val empty = baseBuilder().setContentTitle("전체 업무").build()
        assertEquals(NotificationParser.SKIP_EMPTY_TEXT, NotificationParser.parseWithReason(sbn(empty)).reason)

        val same = baseBuilder().setContentTitle("전체 업무").setContentText("전체 업무").build()
        assertEquals(NotificationParser.SKIP_EMPTY_TEXT, NotificationParser.parseWithReason(sbn(same)).reason)
    }

    @Test
    fun describeFormatShowsKeyNamesAndTypesButMasksContent() {
        val style = Notification.MessagingStyle(Person.Builder().setName("나").build())
            .setConversationTitle("비밀방이름")
            .setGroupConversation(true)
            .addMessage("아동 병원 진료 예약 문의입니다", ts - 1_000, Person.Builder().setName("김민수선생님").build())
        val n = baseBuilder().setStyle(style).addAction(replyAction()).build()
        val desc = NotificationParser.describeFormat(sbn(n), "비밀방이름")
        assertTrue(desc.contains("android.messages"))
        assertTrue(desc.contains("android.title"))
        assertTrue(desc.contains("MessagingStyle"))
        assertTrue(desc.contains("shortcut=있음"))
        assertTrue(desc.contains("reply=true"))
        assertFalse(desc.contains("아동 병원 진료"))
        assertFalse(desc.contains("김민수선생님"))
        assertFalse(desc.contains("비밀방이름"))
        assertFalse(desc.contains("병원 진료 예약 문의"))
    }

    @Test
    fun timeLikeColonIsNotTreatedAsSender() {
        val n = baseBuilder().setContentTitle("박지훈 선생님").setContentText("내일 10:30에 병원 앞에서 봬요").build()
        val p = NotificationParser.parse(sbn(n))!!
        assertFalse(p.isGroup)
        assertEquals("박지훈 선생님", p.room)
        assertEquals("내일 10:30에 병원 앞에서 봬요", p.messages[0].body)
    }

    // ---------- v0.4: 긴 본문 원문 보존 (bigText 우선) ----------

    @Test
    fun messagingStyleShortTextIsReplacedByLongerBigText() {
        val short = "[정읍준법지원센터 대상자 신고] -12월 31일 목요일…"
        val full = "[정읍준법지원센터 대상자 신고] -12월 31일 목요일 9시 10분 출발. -인솔교사 : 김준호T, 김인수T -대상자 : 3명 -집합장소 : 희망샘학교 정문"
        val style = Notification.MessagingStyle(Person.Builder().setName("나").build())
            .setConversationTitle("주정근 부장님 희망샘, 백건 선생님 희망샘")
            .setGroupConversation(true)
            .addMessage(short, ts - 5_000, Person.Builder().setName("김준호 과장님 희망샘").build())
        val n = baseBuilder().setStyle(style)
            .addExtras(android.os.Bundle().apply { putCharSequence(Notification.EXTRA_BIG_TEXT, full) })
            .build()
        val p = NotificationParser.parse(sbn(n))!!
        assertEquals(1, p.messages.size)
        assertEquals(full, p.messages[0].body)
        assertEquals("김준호 과장님 희망샘", p.messages[0].sender)
    }

    @Test
    fun messagingStyleBigTextWithSenderPrefixKeepsFullBodyOnly() {
        val short = "회의 자료 확인 부탁"
        val full = "회의 자료 확인 부탁드립니다. 이번 주 금요일 오전 10시까지 취합해서 사무실로 보내 주세요."
        val style = Notification.MessagingStyle(Person.Builder().setName("나").build())
            .setConversationTitle("전체 업무")
            .setGroupConversation(true)
            .addMessage(short, ts - 5_000, Person.Builder().setName("김민수 선생님").build())
        val n = baseBuilder().setStyle(style)
            .addExtras(android.os.Bundle().apply { putCharSequence(Notification.EXTRA_BIG_TEXT, "김민수 선생님 : $full") })
            .build()
        val p = NotificationParser.parse(sbn(n))!!
        assertEquals(full, p.messages[0].body)
        assertEquals("김민수 선생님", p.messages[0].sender)
    }

    @Test
    fun inboxLinesAreReplacedByLongerBigTextLines() {
        val short = "김민수 : 내일 10시 회의…"
        val full = "김민수 : 내일 10시 회의 자료를 오늘 오후 5시까지 사무실 책상에 올려 주세요"
        val style = Notification.InboxStyle()
            .setBigContentTitle("전체 업무")
            .addLine(short)
        val n = baseBuilder()
            .setContentTitle("전체 업무")
            .setContentText(short)
            .setStyle(style)
            .addExtras(android.os.Bundle().apply { putCharSequence(Notification.EXTRA_BIG_TEXT, full) })
            .build()
        val p = NotificationParser.parse(sbn(n))!!
        assertEquals(1, p.messages.size)
        assertEquals("김민수", p.messages[0].sender)
        assertEquals("내일 10시 회의 자료를 오늘 오후 5시까지 사무실 책상에 올려 주세요", p.messages[0].body)
    }

    @Test
    fun shorterBigTextDoesNotReplaceCurrentBody() {
        assertEquals("이미 전체 본문입니다", NotificationParser.fullerBody("이미 전체 본문입니다", "이미 전체", "김민수"))
        assertEquals("본문", NotificationParser.fullerBody("본문", "본문", "김민수"))
    }
}

package com.phylmh.talksort

import android.app.Notification
import android.app.Person
import android.content.Context
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class NotificationIntakeTest {

    private lateinit var ctx: Context
    private lateinit var store: Store
    private val ts = 1_700_000_000_000L

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        ctx.deleteDatabase("talksort_intake_test.db")
        store = Store(ctx, "talksort_intake_test.db")
        ctx.getSharedPreferences("talksort_diag", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun tearDown() {
        store.close()
    }

    private fun sbn(
        n: Notification,
        id: Int = 1,
        postTime: Long = ts,
        pkg: String = NotificationParser.KAKAO_PACKAGE
    ): StatusBarNotification =
        StatusBarNotification(pkg, pkg, id, null, 1000, 1000, 0, n, Process.myUserHandle(), postTime)

    private fun baseBuilder(): Notification.Builder =
        Notification.Builder(ctx, "chat").setSmallIcon(android.R.drawable.ic_dialog_info)

    private fun modernKakao(sender: String, body: String, time: Long, group: Boolean = true): Notification {
        val style = Notification.MessagingStyle(Person.Builder().setName("나").build())
            .setGroupConversation(group)
            .addMessage(body, time, Person.Builder().setName(sender).build())
        return baseBuilder().setStyle(style).build()
    }

    @Test
    fun activeNotificationsArePulledParsedAndStored() {
        // 상태바에 떠 있는 것: 요약 알림(버려야 함) · 최신형 단톡 · 개인톡 · 다른 앱 알림(무시)
        val summary = sbn(
            baseBuilder().setContentTitle("카카오톡").setContentText("메시지 3개").setGroupSummary(true).build(),
            id = 1, postTime = ts
        )
        val groupTime = ts - 10_000
        val group = sbn(modernKakao("김민수", "병원 진료 관련 안내입니다", groupTime, group = true), id = 2, postTime = groupTime)
        val personalTime = ts - 20_000
        val personal = sbn(modernKakao("박지훈 선생님", "서류 원본 전달 부탁드려요", personalTime, group = false), id = 3, postTime = personalTime)
        val other = sbn(
            baseBuilder().setContentTitle("문자").setContentText("안녕").build(),
            id = 9, postTime = ts, pkg = "com.android.mms"
        )

        val result = NotificationIntake.syncActive(
            ctx, arrayOf(summary, other, group, personal), store,
            shortcutLookup = { key -> if (key == group.key) "☀️New Age A조" else null }
        )

        assertEquals(3, result.activeTotal)          // 카톡 알림만 셈
        assertEquals(2, result.parsedCount)
        assertEquals(2, result.stored)
        assertEquals(1, result.skipped[NotificationParser.SKIP_SUMMARY])

        val rows = store.unseenRows()
        assertEquals(2, rows.size)
        val groupRow = rows.first { it.message.isGroup }
        assertEquals("☀️New Age A조", groupRow.message.room)
        assertEquals("김민수", groupRow.message.sender)
        // 규칙 키워드가 없는 단톡 메시지도 기본 표시(isGroup=true 라서 숨김 아님)
        assertEquals(Store.STATUS_NEW, groupRow.message.status)
        assertEquals("", groupRow.message.kind)
        val personalRow = rows.first { !it.message.isGroup }
        assertEquals("박지훈 선생님", personalRow.message.room)

        val snap = Diagnostics.snapshot(ctx)
        assertEquals(3, snap.received)
        assertEquals(2, snap.parsed)
        assertEquals(2, snap.stored)
        assertEquals(NotificationParser.SKIP_SUMMARY, snap.lastSkipReason)
        assertEquals(3, snap.lastActiveTotal)
        assertEquals(2, snap.lastActiveStored)
        assertTrue(snap.lastActiveAt > 0L)
        assertTrue(snap.lastReceivedAt > 0L)
        assertTrue(snap.lastFormat.contains("android.title"))
    }

    @Test
    fun repeatedPullDoesNotDuplicateRowsOrInflateCounters() {
        val groupTime = ts - 10_000
        val group = sbn(modernKakao("김민수", "병원 진료 관련 안내입니다", groupTime), id = 2, postTime = groupTime)
        val summary = sbn(
            baseBuilder().setContentTitle("카카오톡").setContentText("메시지 3개").setGroupSummary(true).build(),
            id = 1, postTime = ts
        )

        val first = NotificationIntake.syncActive(ctx, arrayOf(group, summary), store, shortcutLookup = { "☀️New Age A조" })
        val second = NotificationIntake.syncActive(ctx, arrayOf(group, summary), store, shortcutLookup = { "☀️New Age A조" })

        assertEquals(1, first.stored)
        assertEquals(2, first.activeTotal)   // 카톡 알림 2건(개별 + 요약)
        assertEquals(2, second.activeTotal)
        assertEquals(0, second.stored)
        assertEquals(1, store.unseenRows().size)

        val snap = Diagnostics.snapshot(ctx)
        assertEquals(2, snap.received)   // 같은 알림은 다시 세지 않음
        assertEquals(1, snap.parsed)
        assertEquals(1, snap.stored)
    }

    @Test
    fun duplicateWithinThreeSecondsIsStillIgnoredAcrossEvents() {
        val a = sbn(modernKakao("김민수", "내일 10시 회의", ts), id = 4, postTime = ts)
        val b = sbn(modernKakao("김민수", "내일 10시 회의", ts + 1_500), id = 5, postTime = ts + 1_500)

        val r1 = NotificationIntake.process(ctx, a, store, "전체 업무")
        val r2 = NotificationIntake.process(ctx, b, store, "전체 업무")

        assertTrue(r1.parsed)
        assertEquals(1, r1.stored)
        assertTrue(r2.parsed)
        assertEquals(0, r2.stored)  // 3초 안 같은 방·같은 내용은 중복 저장하지 않음
        assertEquals(1, store.unseenRows().size)

        val snap = Diagnostics.snapshot(ctx)
        assertEquals(2, snap.received)
        assertEquals(2, snap.parsed)
        assertEquals(1, snap.stored)
    }

    @Test
    fun skippedNotificationRecordsReasonAndCounters() {
        val n = baseBuilder().setContentTitle("전체 업무").build() // 본문 없음
        val r = NotificationIntake.process(ctx, sbn(n, id = 6), store, null)
        assertFalse(r.parsed)
        assertEquals(NotificationParser.SKIP_EMPTY_TEXT, r.reason)

        val snap = Diagnostics.snapshot(ctx)
        assertEquals(1, snap.received)
        assertEquals(0, snap.parsed)
        assertEquals(NotificationParser.SKIP_EMPTY_TEXT, snap.lastSkipReason)
    }

    @Test
    fun nonKakaoAndLegacyGroupAreHandled() {
        val other = sbn(baseBuilder().setContentTitle("문자").setContentText("안녕").build(), id = 9, pkg = "com.android.mms")
        val r0 = NotificationIntake.process(ctx, other, store, null)
        assertEquals(NotificationParser.SKIP_NOT_KAKAO, r0.reason)
        assertEquals(0, Diagnostics.snapshot(ctx).received)

        // 예전 단톡 형식: title=보낸사람, subText=방 이름
        val legacy = baseBuilder()
            .setContentTitle("이서연 선생님")
            .setContentText("내일 2시 병원 진료 인솔 확인 부탁드립니다")
            .setSubText("☀️New Age A조")
            .build()
        val r1 = NotificationIntake.process(ctx, sbn(legacy, id = 7), store, null)
        assertTrue(r1.parsed)
        assertEquals(1, r1.stored)
        val row = store.unseenRows()[0].message
        assertEquals("☀️New Age A조", row.room)
        assertEquals("이서연 선생님", row.sender)
        assertTrue(row.isGroup)
    }

    @Test
    fun syncActiveWithNoActiveNotificationsRecordsTimeOnly() {
        val result = NotificationIntake.syncActive(ctx, null, store)
        assertEquals(0, result.activeTotal)
        assertEquals(0, result.stored)
        val snap = Diagnostics.snapshot(ctx)
        assertEquals(0, snap.received)
        assertTrue(snap.lastActiveAt > 0L)
    }

    @Test
    fun summaryLinesShowCountsAndReasonOnly() {
        val n = baseBuilder().setContentTitle("전체 업무").build()
        NotificationIntake.process(ctx, sbn(n, id = 8), store, null)
        val lines = Diagnostics.summaryLines(Diagnostics.snapshot(ctx)).joinToString("\n")
        assertTrue(lines.contains("카톡 알림 수신 1건"))
        assertTrue(lines.contains("파싱 성공 0건"))
        assertTrue(lines.contains("마지막 건너뜀: empty_text"))
        assertFalse(lines.contains("전체 업무"))
    }
}

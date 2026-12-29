package com.phylmh.talksort

import android.app.Application
import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * v0.4 `[카톡]` 버튼·답장 폴백 공용 KakaoOpener:
 * ① 떠 있는 알림 contentIntent(그 채팅방) → ② 카카오톡 앱 실행(FLAG_ACTIVITY_NEW_TASK) → ③ FAILED(+안내 문구).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KakaoOpenerTest {

    private lateinit var ctx: Context
    private val ts = 1_700_000_000_000L

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
    }

    private fun sbn(n: Notification): StatusBarNotification =
        StatusBarNotification(NotificationParser.KAKAO_PACKAGE, NotificationParser.KAKAO_PACKAGE, 1, null, 1000, 1000, 0, n, Process.myUserHandle(), ts)

    private fun notificationWith(pi: PendingIntent?): Notification {
        val style = Notification.MessagingStyle(Person.Builder().setName("나").build())
            .setGroupConversation(false)
            .addMessage("오늘 출장 어때요?", ts, Person.Builder().setName("최유진").build())
        val b = Notification.Builder(ctx, "chat")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setStyle(style)
        if (pi != null) b.setContentIntent(pi)
        return b.build()
    }

    /** 테스트 폰에 카카오톡(런처 액티비티)이 설치된 것처럼 등록한다. */
    private fun installFakeKakao() {
        val pm = shadowOf(ctx.packageManager)
        try {
            pm.addPackage("com.kakao.talk")
        } catch (_: Throwable) {
        }
        val cn = ComponentName("com.kakao.talk", "com.kakao.talk.MainActivity")
        pm.addActivityIfNotPresent(cn)
        val filter = IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        pm.addIntentFilterForActivity(cn, filter)
    }

    private fun nextStarted(): Intent? = shadowOf(ctx as Application).nextStartedActivity

    @Test
    fun aliveNotificationContentIntentOpensThatChatFirst() {
        val pi = PendingIntent.getActivity(
            ctx, 11, Intent("com.kakao.talk.TEST_OPEN"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val route = KakaoOpener.open(ctx, sbn(notificationWith(pi)))
        assertEquals(KakaoOpener.Route.CONTENT_INTENT, route)
        val started = nextStarted()
        assertNotNull(started)
        assertEquals("com.kakao.talk.TEST_OPEN", started!!.action)
    }

    @Test
    fun canceledContentIntentFallsBackToKakaoLaunchIntentWithNewTask() {
        installFakeKakao()
        val pi = PendingIntent.getActivity(
            ctx, 12, Intent("com.kakao.talk.TEST_OPEN"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = notificationWith(pi)
        pi.cancel() // 알림이 사라져 contentIntent 가 취소(만료)된 상태

        val route = KakaoOpener.open(ctx, sbn(n))
        assertEquals(KakaoOpener.Route.APP_LAUNCH, route)
        val started = nextStarted()
        assertNotNull("카카오톡 앱 실행 인텐트가 시작돼야 한다", started)
        assertEquals("com.kakao.talk", started!!.component?.packageName)
        assertTrue("FLAG_ACTIVITY_NEW_TASK 가 붙어야 한다", started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun missingContentIntentAlsoUsesKakaoLaunchIntent() {
        installFakeKakao()
        val route = KakaoOpener.open(ctx, sbn(notificationWith(null)))
        assertEquals(KakaoOpener.Route.APP_LAUNCH, route)
        assertEquals("com.kakao.talk", nextStarted()?.component?.packageName)
    }

    @Test
    fun withoutKakaoInstalledReturnsFailedInsteadOfDoingNothing() {
        // 테스트 환경에는 카카오톡이 설치돼 있지 않다 → 예외 없이 FAILED 를 돌려주고, 화면은 전용 토스트를 띄운다
        val route = KakaoOpener.open(ctx, sbn(notificationWith(null)))
        assertEquals(KakaoOpener.Route.FAILED, route)
        assertEquals(KakaoOpener.MSG_FAILED, "카카오톡을 열 수 없어요 (앱 설치 확인)")
    }

    @Test
    fun replyFallbackReusesSameKakaoOpener() {
        installFakeKakao()
        val pi = PendingIntent.getActivity(
            ctx, 13, Intent("com.kakao.talk.TEST_OPEN"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = notificationWith(pi)
        pi.cancel()
        val opened = ReplyFallback.openKakao(ctx, sbn(n))
        assertTrue("답장 폴백도 같은 헬퍼로 카톡을 열어야 한다", opened)
        assertEquals("com.kakao.talk", nextStarted()?.component?.packageName)
    }
}

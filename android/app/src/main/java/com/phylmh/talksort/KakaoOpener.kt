package com.phylmh.talksort

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.notification.StatusBarNotification

/**
 * `[카톡]` 버튼·답장 폴백에서 함께 쓰는 카카오톡 열기 도우미.
 *
 * 1) 그 알림이 아직 떠 있으면 알림의 `contentIntent` 를 보내 **그 채팅방으로** 바로 간다.
 *    - Android 14(API 34) 부터는 다른 앱 알림의 PendingIntent 로 액티비티를 띄울 때
 *      백그라운드 실행 제한에 걸려 `send()` 가 예외 없이 아무 일도 안 하는 경우가 있어
 *      `ActivityOptions` 로 명시적으로 허용(opt-in)한다.
 * 2) 없거나 보내지 못하면 `getLaunchIntentForPackage("com.kakao.talk")` 로 카카오톡 앱을
 *    `FLAG_ACTIVITY_NEW_TASK` 로 실행한다. (Android 11+ 에서 이 호출이 null 이 아니려면
 *    AndroidManifest.xml 의 `<queries><package android:name="com.kakao.talk" /></queries>` 가 꼭 있어야 한다.)
 * 3) 둘 다 안 되면 [Route.FAILED] — 호출한 화면이 [MSG_FAILED] 토스트를 띄워 조용히 먹통이 되지 않는다.
 */
object KakaoOpener {
    enum class Route { CONTENT_INTENT, APP_LAUNCH, FAILED }

    const val MSG_FAILED = "카카오톡을 열 수 없어요 (앱 설치 확인)"

    fun contentIntentOf(sbn: StatusBarNotification?): PendingIntent? =
        try {
            sbn?.notification?.contentIntent
        } catch (_: Throwable) {
            null
        }

    /** 알림 contentIntent 를 보낸다. 예외 없이 끝나면 true. (성공 여부는 실제 화면 전환으로 확인) */
    fun sendContentIntent(ctx: Context, pi: PendingIntent): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val opts = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    .setPendingIntentCreatorBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    .toBundle()
                pi.send(ctx, 0, null, null, null, null, opts)
            } else {
                pi.send()
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** 카카오톡 앱(런처)을 바로 실행한다. manifest `<queries>` 가 없으면 여기서 FAILED 가 된다. */
    fun launchApp(ctx: Context): Route {
        val launch = try {
            ctx.packageManager.getLaunchIntentForPackage(NotificationParser.KAKAO_PACKAGE)
        } catch (_: Throwable) {
            null
        }
        if (launch != null) {
            try {
                ctx.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return Route.APP_LAUNCH
            } catch (_: Throwable) {
                // 아래 FAILED
            }
        }
        return Route.FAILED
    }

    /** ① 알림 contentIntent(그 채팅방) → ② 카카오톡 앱 실행 → ③ FAILED */
    fun open(ctx: Context, sbn: StatusBarNotification?): Route {
        val pi = contentIntentOf(sbn)
        if (pi != null && sendContentIntent(ctx, pi)) return Route.CONTENT_INTENT
        return launchApp(ctx)
    }
}

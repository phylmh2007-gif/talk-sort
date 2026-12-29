package com.phylmh.talksort

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.concurrent.Executors

/**
 * 카카오톡(com.kakao.talk) 알림만 받아 조용히 로컬 DB에 쌓는다.
 * 화면·소리·진동은 따로 띄우지 않는다.
 *
 * - 새 알림이 올 때(onNotificationPosted)뿐 아니라
 * - 서비스가 연결되는 순간(onListenerConnected)과 앱을 열 때·수동 버튼에서
 *   지금 알림창에 떠 있는 카톡 알림(activeNotifications)을 전부 읽어 저장한다.
 */
class KakaoNotificationListener : NotificationListenerService() {

    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        // 연결되기 전에 이미 떠 있던 카톡 알림도 바로 불러온다
        pullActiveNow()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        if (instance === this) instance = null
        ActiveNotifications.clear()
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        try {
            worker.shutdown()
        } catch (_: Throwable) {
        }
        super.onDestroy()
    }

    /** 지금 상태바에 떠 있는 카톡 알림을 모두 읽어 저장한다. */
    fun pullActiveNow(onDone: ((NotificationIntake.SyncResult?) -> Unit)? = null) {
        val list = try {
            activeNotifications
        } catch (_: Throwable) {
            null
        }
        val ctx = applicationContext
        val task = Runnable {
            val result = try {
                NotificationIntake.syncActive(ctx, list, Store.get(ctx), shortcutLookup = { key -> shortcutRoomFor(key) })
            } catch (_: Throwable) {
                null
            }
            main.post {
                if (result != null && result.stored > 0) AppEvents.onUnseenChanged?.invoke()
                onDone?.invoke(result)
            }
        }
        try {
            worker.execute(task)
        } catch (_: Throwable) {
            onDone?.invoke(null)
        }
    }

    /**
     * 최신 카카오톡(9.7+, 안드로이드 11+)은 방 이름을 extras가 아니라 대화 바로가기
     * (Conversation Shortcut)의 긴 이름(longLabel)에 둔다. 알림 리스너만 읽을 수 있는 공개 API다.
     */
    private fun shortcutRoomFor(key: String?): String? {
        if (key == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return try {
            val map = currentRanking ?: return null
            val ranking = Ranking()
            if (!map.getRanking(key, ranking)) return null
            val info = ranking.conversationShortcutInfo ?: return null
            val long = info.longLabel?.toString()?.trim().orEmpty()
            if (long.isNotEmpty()) long else info.shortLabel?.toString()?.trim().orEmpty().ifEmpty { null }
        } catch (_: Throwable) {
            null
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName != NotificationParser.KAKAO_PACKAGE) return
        if (instance !== this) instance = this
        ActiveNotifications.update(sbn)
        val ctx = applicationContext
        try {
            worker.execute {
                try {
                    val shortcut = shortcutRoomFor(sbn.key)
                    val result = NotificationIntake.process(ctx, sbn, Store.get(ctx), shortcut)
                    if (result.stored > 0) main.post { AppEvents.onUnseenChanged?.invoke() }
                } catch (_: Throwable) {
                    // 저장 실패로 앱이 죽지 않게 한다
                }
            }
        } catch (_: Throwable) {
            // 서비스 종료 중이면 무시
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        ActiveNotifications.remove(sbn.key)
    }

    companion object {
        @Volatile
        var instance: KakaoNotificationListener? = null
            private set

        fun isConnected(): Boolean = instance != null

        /** 아직 알림창에 떠 있는 카톡 알림을 찾는다. 사라졌으면 null. */
        fun findActive(key: String?): StatusBarNotification? {
            if (key == null) return null
            val svc = instance ?: return null
            return try {
                svc.activeNotifications?.firstOrNull { it.key == key && it.packageName == NotificationParser.KAKAO_PACKAGE }
            } catch (_: Throwable) {
                null
            }
        }

        /** 리스너 서비스가 죽었거나 연결이 끊겼을 때 시스템에 다시 연결을 요청한다. */
        fun requestRebind(context: Context) {
            try {
                val cn = ComponentName(context.applicationContext, KakaoNotificationListener::class.java)
                NotificationListenerService.requestRebind(cn)
            } catch (_: Throwable) {
            }
        }

        /**
         * 지금 떠 있는 카톡 알림을 지금 불러온다.
         * 리스너가 연결돼 있지 않으면 false (이때는 [requestRebind] 를 부른 뒤 다시 시도한다).
         */
        fun pullActive(onDone: ((NotificationIntake.SyncResult?) -> Unit)? = null): Boolean {
            val svc = instance ?: return false
            svc.pullActiveNow(onDone)
            return true
        }
    }
}

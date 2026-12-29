package com.phylmh.talksort

import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.concurrent.Executors

/**
 * 카카오톡(com.kakao.talk) 알림만 받아 조용히 로컬 DB에 쌓는다.
 * 화면·소리·진동은 따로 띄우지 않는다.
 */
class KakaoNotificationListener : NotificationListenerService() {

    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        syncActive()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        if (instance === this) instance = null
        ActiveNotifications.clear()
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        worker.shutdown()
        super.onDestroy()
    }

    private fun syncActive() {
        ActiveNotifications.clear()
        val list = try {
            activeNotifications
        } catch (_: Throwable) {
            null
        } ?: return
        for (sbn in list) ActiveNotifications.update(sbn)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName != NotificationParser.KAKAO_PACKAGE) return
        if (instance !== this) instance = this
        ActiveNotifications.update(sbn)
        val parsed = NotificationParser.parse(sbn) ?: return
        val items = NotificationParser.toIncoming(parsed)
        val appContext = applicationContext
        worker.execute {
            try {
                val store = Store.get(appContext)
                var added = 0
                for (item in items) {
                    if (store.insertIncoming(item)) added++
                }
                if (added > 0) {
                    main.post { AppEvents.onUnseenChanged?.invoke() }
                }
            } catch (_: Throwable) {
                // 저장 실패로 앱이 죽지 않게 한다
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        ActiveNotifications.remove(sbn.key)
    }

    companion object {
        @Volatile
        var instance: KakaoNotificationListener? = null
            private set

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
    }
}

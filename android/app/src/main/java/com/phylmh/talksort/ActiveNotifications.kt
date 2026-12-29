package com.phylmh.talksort

import android.service.notification.StatusBarNotification
import java.util.concurrent.ConcurrentHashMap

/**
 * 지금 알림창에 떠 있는 카톡 알림 중 '답장'이 가능한 것만 기억한다.
 * 알림이 사라지면 [답장] 버튼도 저절로 꺼진다.
 */
object ActiveNotifications {
    private val replyKeys = ConcurrentHashMap<String, Boolean>()

    fun update(sbn: StatusBarNotification) {
        if (sbn.packageName != NotificationParser.KAKAO_PACKAGE) return
        val n = sbn.notification ?: return
        replyKeys[sbn.key] = NotificationParser.hasReplyAction(n)
    }

    fun remove(key: String) {
        replyKeys.remove(key)
    }

    fun canReply(key: String?): Boolean = key != null && replyKeys[key] == true

    fun clear() {
        replyKeys.clear()
    }
}

/** 알림이 새로 들어오면 열려 있는 화면에 알려 준다(같은 프로세스 안). */
object AppEvents {
    @Volatile
    var onUnseenChanged: (() -> Unit)? = null
}

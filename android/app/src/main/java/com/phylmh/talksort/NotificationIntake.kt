package com.phylmh.talksort

import android.app.Notification
import android.content.Context
import android.service.notification.StatusBarNotification

/**
 * 카톡 알림 하나(새 알림 이벤트든, 지금 상태바에 떠 있는 알림이든)를 파싱·저장하고 진단 카운터를 남긴다.
 * 알림이 새로 왔을 때(onNotificationPosted)와 지금 떠 있는 알림을 불러올 때(activeNotifications)가
 * 같은 경로를 쓰도록 한 곳에 모았다.
 */
object NotificationIntake {

    data class ItemResult(val parsed: Boolean, val stored: Int, val reason: String?)

    data class SyncResult(
        val activeTotal: Int,
        val parsedCount: Int,
        val stored: Int,
        val skipped: Map<String, Int>
    )

    /** 같은 알림을 이벤트·불러오기에서 여러 번 만나도 한 번만 세도록 지문을 만든다(내용은 해시로만). */
    @Suppress("DEPRECATION")
    private fun signature(sbn: StatusBarNotification): String {
        val ex = sbn.notification?.extras
        val t = ex?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val x = ex?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val b = ex?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val s = ex?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
        val c = ex?.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString().orEmpty()
        return "${sbn.key}|${sbn.postTime}|${(t + "\u0001" + x + "\u0001" + b + "\u0001" + s + "\u0001" + c).hashCode()}"
    }

    fun process(
        ctx: Context,
        sbn: StatusBarNotification,
        store: Store,
        shortcutRoom: String? = null
    ): ItemResult {
        if (sbn.packageName != NotificationParser.KAKAO_PACKAGE) {
            return ItemResult(false, 0, NotificationParser.SKIP_NOT_KAKAO)
        }
        val outcome = NotificationParser.parseWithReason(sbn, shortcutRoom)
        val sig = try {
            signature(sbn)
        } catch (_: Throwable) {
            "${sbn.key}|${sbn.postTime}"
        }
        val firstTime = Diagnostics.isNewSignature(ctx, sig)
        val parsed = outcome.notification
        if (parsed == null) {
            val reason = outcome.reason ?: "unknown"
            if (firstTime) Diagnostics.recordSkipped(ctx, sbn, reason, shortcutRoom)
            return ItemResult(false, 0, reason)
        }
        var stored = 0
        for (item in NotificationParser.toIncoming(parsed)) {
            if (store.insertIncoming(item)) stored++
        }
        if (firstTime) Diagnostics.recordParsed(ctx, sbn, stored, shortcutRoom)
        else Diagnostics.addStored(ctx, stored)
        return ItemResult(true, stored, null)
    }

    /**
     * 지금 알림창에 떠 있는 카톡 알림을 전부 읽어 저장한다.
     * @param shortcutLookup 알림 key → 대화 바로가기(Conversation Shortcut) 방 이름
     */
    fun syncActive(
        ctx: Context,
        active: Array<StatusBarNotification>?,
        store: Store,
        shortcutLookup: (String) -> String? = { null },
        now: Long = System.currentTimeMillis()
    ): SyncResult {
        val list = (active ?: emptyArray())
            .filter { it.packageName == NotificationParser.KAKAO_PACKAGE }
            .sortedBy { it.postTime }
        var parsedCount = 0
        var stored = 0
        val skipped = LinkedHashMap<String, Int>()
        for (sbn in list) {
            val shortcut = try {
                shortcutLookup(sbn.key)
            } catch (_: Throwable) {
                null
            }
            val r = process(ctx, sbn, store, shortcut)
            if (r.parsed) {
                parsedCount++
            } else {
                val reason = r.reason ?: "unknown"
                skipped[reason] = (skipped[reason] ?: 0) + 1
            }
            stored += r.stored
        }
        val result = SyncResult(list.size, parsedCount, stored, skipped)
        Diagnostics.recordActiveSync(ctx, result.activeTotal, result.stored, now)
        return result
    }
}

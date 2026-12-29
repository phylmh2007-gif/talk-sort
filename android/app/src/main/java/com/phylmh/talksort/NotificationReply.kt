package com.phylmh.talksort

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle

/**
 * 카톡 알림의 '답장(RemoteInput)' 액션을 빌려 짧은 글을 보낸다.
 * 알림이 아직 떠 있는 방에서만 되고, 사진·파일·지난 대화방은 보낼 수 없다.
 */
object NotificationReply {
    @Suppress("DEPRECATION")
    fun send(ctx: Context, n: Notification, text: String): Boolean {
        val actions = n.actions ?: return false
        for (action in actions) {
            val inputs = action.remoteInputs ?: continue
            for (ri in inputs) {
                if (!ri.allowFreeFormInput) continue
                val intent = Intent()
                val bundle = Bundle()
                bundle.putCharSequence(ri.resultKey, text)
                RemoteInput.addResultsToIntent(arrayOf(ri), intent, bundle)
                return try {
                    action.actionIntent.send(ctx, 0, intent)
                    true
                } catch (_: PendingIntent.CanceledException) {
                    false
                } catch (_: Throwable) {
                    false
                }
            }
        }
        return false
    }
}

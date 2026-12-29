package com.phylmh.talksort

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.StatusBarNotification

/**
 * 카톡 알림의 '답장(RemoteInput)' 액션을 빌려 짧은 글을 보낸다.
 * 알림이 아직 떠 있는 방에서만 되고, 사진·파일·지난 대화방은 보낼 수 없다.
 *
 * 알림이 이미 사라졌거나 한 번 보낸 뒤 만료되면 PendingIntent 가 취소(CanceledException)돼
 * 다시 보낼 수 없다. 그때는 [ReplyFallback] 으로 답장 문구를 복사해 카톡을 열어 준다.
 */
object NotificationReply {

    enum class Outcome {
        SENT,          // 알림의 RemoteInput 으로 실제 전송됨
        NO_ACTIVE,     // 그 알림이 이미 사라짐(만료)
        NO_REPLY_ACTION, // 알림에 RemoteInput 답장 액션이 없음
        EXPIRED        // PendingIntent 가 취소·실패 (이미 한 번 보냈거나 만료)
    }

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

    /** 지금 떠 있는 알림(sbn)으로 답장을 시도하고, 왜 안 됐는지까지 돌려준다. */
    fun trySend(ctx: Context, sbn: StatusBarNotification?, text: String): Outcome {
        if (sbn == null) return Outcome.NO_ACTIVE
        val n = sbn.notification ?: return Outcome.NO_ACTIVE
        if (!NotificationParser.hasReplyAction(n)) return Outcome.NO_REPLY_ACTION
        return if (send(ctx, n, text)) Outcome.SENT else Outcome.EXPIRED
    }
}

/**
 * 답장을 알림으로 바로 보내지 못했을 때(알림이 사라졌거나 이미 한 번 보내 만료됨)의 폴백.
 * ① 방금 입력한 답장 문구를 클립보드에 자동 복사 → ② 안내 토스트 → ③ 카톡 앱 열기.
 * 사용자가 "답장 버튼이 안 눌린다"고 느끼지 않게 조용히 먹통이 되지 않는다.
 */
object ReplyFallback {
    const val MSG_COPIED = "알림이 만료돼 바로 보낼 수 없어요. 답장을 복사했으니 카톡에서 붙여넣어 주세요"

    data class Result(val copied: Boolean, val openedKakao: Boolean)

    fun copyToClipboard(ctx: Context, text: String): Boolean {
        return try {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
            cm.setPrimaryClip(ClipData.newPlainText("톡정리 답장", text))
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** 알림의 contentIntent → 없으면 카카오톡 실행. 성공하면 true. */
    fun openKakao(ctx: Context, sbn: StatusBarNotification?): Boolean {
        val pi = try {
            sbn?.notification?.contentIntent
        } catch (_: Throwable) {
            null
        }
        if (pi != null) {
            try {
                pi.send()
                return true
            } catch (_: Throwable) {
                // 아래 카카오톡 실행으로 넘어간다
            }
        }
        val launch = try {
            ctx.packageManager.getLaunchIntentForPackage(NotificationParser.KAKAO_PACKAGE)
        } catch (_: Throwable) {
            null
        }
        if (launch != null) {
            try {
                ctx.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (_: Throwable) {
                // 아래 false
            }
        }
        return false
    }

    /** 복사 → 카톡 열기. (토스트는 호출한 화면에서 띄운다) */
    fun copyAndOpen(ctx: Context, text: String, sbn: StatusBarNotification?): Result {
        val copied = copyToClipboard(ctx, text)
        val opened = openKakao(ctx, sbn)
        return Result(copied, opened)
    }
}

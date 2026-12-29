package com.phylmh.talksort

import android.app.Notification
import android.app.Person
import android.os.Build
import android.os.Bundle
import android.service.notification.StatusBarNotification

data class ParsedMessage(val sender: String, val body: String, val timestamp: Long)

data class ParsedNotification(
    val key: String,
    val room: String,
    val isGroup: Boolean,
    val messages: List<ParsedMessage>,
    val hasReply: Boolean
)

/**
 * 카카오톡 알림 하나에서 방 이름·보낸 사람·내용을 최대한 안전하게 꺼낸다.
 * 알림 extras의 MessagingStyle 메시지 배열(android.messages: Bundle[])을 먼저 보고,
 * 없으면 제목/본문으로 읽는다. (숨은 API 없이 공개 extras만 사용)
 */
object NotificationParser {
    const val KAKAO_PACKAGE = "com.kakao.talk"

    // MessagingStyle 메시지 Bundle의 키 (AOSP Notification.MessagingStyle.Message)
    private const val KEY_TEXT = "text"
    private const val KEY_TIME = "time"
    private const val KEY_SENDER = "sender"
    private const val KEY_SENDER_PERSON = "sender_person"

    // 단톡방 알림의 "보낸사람 : 내용" 형태. 숫자가 든 시간 표현("오후 2:30")은 보낸사람으로 보지 않는다.
    private val SENDER_SPLIT = Regex("^([가-힣A-Za-z·.\\s]{1,12}?)\\s*[:：]\\s*(.+)$", RegexOption.DOT_MATCHES_ALL)

    fun hasReplyAction(n: Notification): Boolean {
        val actions = n.actions ?: return false
        for (a in actions) {
            val inputs = a.remoteInputs ?: continue
            for (ri in inputs) {
                if (ri.allowFreeFormInput) return true
            }
        }
        return false
    }

    @Suppress("DEPRECATION")
    fun parse(sbn: StatusBarNotification): ParsedNotification? {
        val n = sbn.notification ?: return null
        val extras = n.extras ?: return null

        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return null

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val convExtra = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim().orEmpty()

        val out = ArrayList<ParsedMessage>()

        // 1) MessagingStyle 메시지 배열
        try {
            val arr = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
            if (arr != null) {
                for (p in arr) {
                    val b = p as? Bundle ?: continue
                    val bodyText = b.getCharSequence(KEY_TEXT)?.toString()?.trim().orEmpty()
                    if (bodyText.isEmpty()) continue
                    var sender = ""
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        val person = b.getParcelable<Person>(KEY_SENDER_PERSON)
                        sender = person?.name?.toString()?.trim().orEmpty()
                    }
                    if (sender.isEmpty()) {
                        sender = b.getCharSequence(KEY_SENDER)?.toString()?.trim().orEmpty()
                    }
                    val ts = b.getLong(KEY_TIME, 0L)
                    out.add(ParsedMessage(sender, bodyText, if (ts > 0L) ts else sbn.postTime))
                }
            }
        } catch (_: Throwable) {
            // extras를 읽지 못하면 아래 제목/본문 경로로 넘어간다
        }

        // 2) 제목·본문만 있는 알림
        if (out.isEmpty()) {
            val source = if (bigText.isNotEmpty()) bigText else text
            if (source.isEmpty() || source == title) return null
            val split = SENDER_SPLIT.find(source)
            if (split != null) {
                val sender = split.groupValues[1].trim()
                val body = split.groupValues[2].trim()
                if (sender.isNotEmpty() && body.isNotEmpty()) {
                    out.add(ParsedMessage(sender, body, sbn.postTime))
                }
            }
            if (out.isEmpty()) {
                // 개인톡: 제목이 상대 이름, 본문이 메시지
                out.add(ParsedMessage(title, source, sbn.postTime))
            }
        }

        val lastSender = out.last().sender
        var room = convExtra.ifEmpty { title }
        val groupExtra: Boolean? =
            if (extras.containsKey(Notification.EXTRA_IS_GROUP_CONVERSATION)) {
                extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)
            } else {
                null
            }
        val isGroup = groupExtra ?: (lastSender.isNotEmpty() && lastSender != room)
        if (room.isEmpty()) room = lastSender
        if (room.isEmpty()) return null

        val cleaned = out.map { pm ->
            val sender = pm.sender.ifEmpty { if (isGroup) "" else room }
            ParsedMessage(sender, pm.body.replace('\n', ' ').trim(), pm.timestamp)
        }.filter { it.body.isNotEmpty() }

        if (cleaned.isEmpty()) return null
        return ParsedNotification(sbn.key, room, isGroup, cleaned, hasReplyAction(n))
    }

    fun toIncoming(parsed: ParsedNotification): List<Incoming> {
        return parsed.messages.map { m ->
            Incoming(
                room = parsed.room,
                sender = if (parsed.isGroup) m.sender else parsed.room,
                body = m.body,
                postedAt = m.timestamp,
                isGroup = parsed.isGroup,
                notifKey = parsed.key
            )
        }
    }
}

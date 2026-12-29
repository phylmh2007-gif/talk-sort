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

/** [notification] 이 null 이면 [reason] 에 건너뜀 사유 코드가 들어 있다. */
data class ParseOutcome(val notification: ParsedNotification?, val reason: String?)

/**
 * 카카오톡 알림 하나에서 방 이름·보낸 사람·내용을 최대한 안전하게 꺼낸다.
 *
 * 한국 카카오톡 알림은 버전·기기마다 모양이 달라서 아래를 모두 순서대로 본다.
 * 1) MessagingStyle: `android.messages`, `android.messages.historic` (Bundle[])
 * 2) InboxStyle: `android.textLines` (CharSequence[])
 * 3) `android.bigText` 여러 줄
 * 4) `android.text` 한 줄
 * 방 이름은 `android.conversationTitle` → 대화 바로가기(Conversation Shortcut) 이름 →
 * `android.hiddenConversationTitle` → `android.subText` → `android.summaryText` →
 * `android.title` 순으로 찾는다. (예전 단톡 알림은 title=보낸사람, subText=방 이름)
 * 숨은 API 없이 공개 extras·공개 API만 사용한다.
 */
object NotificationParser {
    const val KAKAO_PACKAGE = "com.kakao.talk"

    // 건너뜀 사유 코드 (진단 화면에 짧은 코드로 표시)
    const val SKIP_SUMMARY = "summary"
    const val SKIP_ONGOING = "ongoing"
    const val SKIP_EMPTY_TEXT = "empty_text"
    const val SKIP_NO_ROOM = "no_room"
    const val SKIP_PARSE_ERROR = "parse_error"
    const val SKIP_NO_NOTIFICATION = "no_notification"
    const val SKIP_NOT_KAKAO = "not_kakao"

    // MessagingStyle 메시지 Bundle의 키 (AOSP Notification.MessagingStyle.Message)
    private const val KEY_TEXT = "text"
    private const val KEY_TIME = "time"
    private const val KEY_SENDER = "sender"
    private const val KEY_SENDER_PERSON = "sender_person"

    // AOSP Notification 에 있지만 공개 상수로 안 열려 있는 extras 키
    private const val EXTRA_HISTORIC_MESSAGES = "android.messages.historic"
    private const val EXTRA_HIDDEN_CONVERSATION_TITLE = "android.hiddenConversationTitle"
    private const val EXTRA_SELF_DISPLAY_NAME = "android.selfDisplayName"
    private const val EXTRA_CONVERSATION_UNREAD = "android.conversationUnreadMessageCount"
    private const val EXTRA_IS_GROUP_CONVERSATION = "android.isGroupConversation"

    // 단톡방 알림의 "보낸사람 : 내용" 형태. 숫자가 든 시간 표현("오후 2:30", "내일 10:30")은 보낸사람으로 보지 않는다.
    private val SENDER_SPLIT = Regex("^([^:：\\n]{1,20}?)\\s*[:：]\\s*(.+)$", RegexOption.DOT_MATCHES_ALL)

    // "메시지 3개", "3개의 메시지" 처럼 요약 알림에만 쓰는 문구
    private val COUNT_LINE = Regex("^(\\d+\\s*개의?\\s*(새\\s*)?메시지|메시지\\s*\\d+\\s*개|새\\s*메시지\\s*\\d+\\s*개|\\d+\\s*건)$")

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

    fun parse(sbn: StatusBarNotification): ParsedNotification? = parseWithReason(sbn, null).notification

    /**
     * @param shortcutRoom 대화 바로가기(Conversation Shortcut)에서 읽은 방 이름.
     *   최신 카카오톡(9.7+, 안드로이드 11+)은 방 이름을 extras에 넣지 않고 바로가기에만 둔다.
     */
    fun parseWithReason(sbn: StatusBarNotification, shortcutRoom: String? = null): ParseOutcome {
        val n = sbn.notification ?: return ParseOutcome(null, SKIP_NO_NOTIFICATION)
        val extras = n.extras ?: return ParseOutcome(null, SKIP_EMPTY_TEXT)
        return try {
            parseInternal(sbn, n, extras, shortcutRoom)
        } catch (_: Throwable) {
            ParseOutcome(null, SKIP_PARSE_ERROR)
        }
    }

    @Suppress("DEPRECATION")
    private fun parseInternal(
        sbn: StatusBarNotification,
        n: Notification,
        extras: Bundle,
        shortcutRoom: String?
    ): ParseOutcome {
        val isSummary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0
        val isOngoing = n.flags and Notification.FLAG_ONGOING_EVENT != 0

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        val summaryText = extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString()?.trim().orEmpty()
        val convTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim().orEmpty()
        val hiddenConv = extras.getCharSequence(EXTRA_HIDDEN_CONVERSATION_TITLE)?.toString()?.trim().orEmpty()
        val selfName = extras.getCharSequence(EXTRA_SELF_DISPLAY_NAME)?.toString()?.trim().orEmpty()

        // 1) MessagingStyle 메시지 배열 (지난 메시지 + 현재 메시지)
        val styleMessages = ArrayList<ParsedMessage>()
        collectMessageBundles(extras, EXTRA_HISTORIC_MESSAGES, sbn.postTime, styleMessages)
        collectMessageBundles(extras, Notification.EXTRA_MESSAGES, sbn.postTime, styleMessages)

        // 요약 알림은 실제 메시지가 들어 있을 때만 읽는다. (보통 "카카오톡 · 메시지 3개" 뿐)
        if (isSummary && styleMessages.isEmpty()) return ParseOutcome(null, SKIP_SUMMARY)
        if (isOngoing) return ParseOutcome(null, SKIP_ONGOING)

        val out = ArrayList<ParsedMessage>()
        if (styleMessages.isNotEmpty()) {
            out.addAll(styleMessages.sortedBy { it.timestamp })
        } else {
            // 2) InboxStyle 줄 → 3) bigText 여러 줄 → 4) text 한 줄
            val inbox = charSequenceLines(extras, Notification.EXTRA_TEXT_LINES)
            val fromInbox = inbox.isNotEmpty()
            val fromBig = !fromInbox && bigText.isNotEmpty()
            val rawLines: List<String> = when {
                fromInbox -> inbox
                fromBig -> bigText.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
                text.isNotEmpty() -> listOf(text)
                else -> emptyList()
            }
            if (rawLines.isEmpty()) return ParseOutcome(null, SKIP_EMPTY_TEXT)
            // 제목과 본문이 같은 한 줄뿐이면 실제 내용이 없는 알림이다
            if (!fromInbox && !fromBig && rawLines.size == 1 && rawLines[0] == title) {
                return ParseOutcome(null, SKIP_EMPTY_TEXT)
            }
            for (line in rawLines) {
                val split = splitSenderLine(line)
                if (split != null) out.add(ParsedMessage(split.first, split.second, sbn.postTime))
                else out.add(ParsedMessage("", line, sbn.postTime))
            }
            // "메시지 3개" 같은 요약 문구만 있으면 버린다
            if (out.isNotEmpty() && out.all { COUNT_LINE.matches(it.body.trim()) } &&
                (title.isEmpty() || title == "카카오톡")
            ) {
                return ParseOutcome(null, SKIP_SUMMARY)
            }
        }

        // 방 이름 후보를 우선순위대로 (subText·summaryText 가 본문과 같으면 방 이름이 아니다)
        val roomCandidates = listOf(
            convTitle,
            shortcutRoom.orEmpty(),
            hiddenConv,
            subText.takeIf { it.isNotEmpty() && it != text }.orEmpty(),
            summaryText.takeIf { it.isNotEmpty() && it != text }.orEmpty(),
            title
        )
        var room = roomCandidates.firstOrNull { it.isNotEmpty() && !isCountLike(it) } ?: ""

        // 제목이 방 이름이 아니라 보낸사람인 경우 (예: title=김민수, subText=전체 업무)
        val titleSender = senderFromTitle(title, room, selfName)
        val distinctSenders = out.map { it.sender.trim() }.filter { it.isNotEmpty() && it != selfName }.distinct()
        val groupExtra: Boolean? =
            if (extras.containsKey(EXTRA_IS_GROUP_CONVERSATION)) {
                extras.getBoolean(EXTRA_IS_GROUP_CONVERSATION, false)
            } else {
                null
            }
        val hasOtherSender = titleSender.isNotEmpty() || out.any { it.sender.isNotEmpty() && it.sender != room }
        val isGroup = groupExtra ?: (hasOtherSender || distinctSenders.size > 1)

        if (room.isEmpty()) {
            room = out.lastOrNull { it.sender.isNotEmpty() }?.sender.orEmpty()
        }
        if (room.isEmpty()) return ParseOutcome(null, SKIP_NO_ROOM)

        val cleaned = out.map { pm ->
            val sender = when {
                pm.sender.isNotEmpty() -> pm.sender
                !isGroup -> room
                titleSender.isNotEmpty() -> titleSender
                else -> ""
            }
            ParsedMessage(sender, pm.body.replace('\n', ' ').trim(), pm.timestamp)
        }.filter { it.body.isNotEmpty() }
        if (cleaned.isEmpty()) return ParseOutcome(null, SKIP_EMPTY_TEXT)

        return ParseOutcome(ParsedNotification(sbn.key, room, isGroup, cleaned, hasReplyAction(n)), null)
    }

    @Suppress("DEPRECATION")
    private fun collectMessageBundles(
        extras: Bundle,
        key: String,
        fallbackTime: Long,
        out: MutableList<ParsedMessage>
    ) {
        val arr = try {
            extras.getParcelableArray(key)
        } catch (_: Throwable) {
            null
        } ?: return
        for (p in arr) {
            val b = p as? Bundle ?: continue
            val bodyText = b.getCharSequence(KEY_TEXT)?.toString()?.trim().orEmpty()
            if (bodyText.isEmpty()) continue
            var sender = ""
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                try {
                    val person = b.getParcelable(KEY_SENDER_PERSON, Person::class.java)
                    sender = person?.name?.toString()?.trim().orEmpty()
                } catch (_: Throwable) {
                    // 아래 sender 문자열로 넘어간다
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    val person = b.getParcelable<Person>(KEY_SENDER_PERSON)
                    sender = person?.name?.toString()?.trim().orEmpty()
                } catch (_: Throwable) {
                    // 아래 sender 문자열로 넘어간다
                }
            }
            if (sender.isEmpty()) sender = b.getCharSequence(KEY_SENDER)?.toString()?.trim().orEmpty()
            val ts = b.getLong(KEY_TIME, 0L)
            out.add(ParsedMessage(sender, bodyText, if (ts > 0L) ts else fallbackTime))
        }
    }

    private fun charSequenceLines(extras: Bundle, key: String): List<String> {
        val arr = try {
            extras.getCharSequenceArray(key)
        } catch (_: Throwable) {
            null
        } ?: return emptyList()
        return arr.mapNotNull { it?.toString()?.trim() }.filter { it.isNotEmpty() }
    }

    /** "보낸사람 : 내용" 이면 (보낸사람, 내용). 시간·숫자가 섞인 앞부분은 보낸사람으로 보지 않는다. */
    internal fun splitSenderLine(line: String): Pair<String, String>? {
        val m = SENDER_SPLIT.find(line) ?: return null
        val candidate = m.groupValues[1].trim()
        val body = m.groupValues[2].trim()
        if (candidate.isEmpty() || body.isEmpty()) return null
        if (candidate.any { it.isDigit() }) return null
        if (candidate.endsWith("시") || candidate.endsWith("분")) return null
        return candidate to body
    }

    private fun isCountLike(s: String): Boolean = COUNT_LINE.matches(s.trim())

    /**
     * 방 이름을 뺀 제목에서 보낸사람을 뽑는다.
     * MessagingStyle 제목은 "방 이름: 보낸사람" 형태로 만들어지고, 예전 단톡 알림 제목은 보낸사람 그 자체다.
     */
    private fun senderFromTitle(title: String, room: String, selfName: String): String {
        if (title.isEmpty()) return ""
        if (room.isNotEmpty()) {
            if (title == room) return ""
            for (sep in listOf(":", "：")) {
                val prefix = room + sep
                val prefixSp = "$room $sep"
                if (title.startsWith(prefix)) return title.substring(prefix.length).trim()
                if (title.startsWith(prefixSp)) return title.substring(prefixSp.length).trim()
            }
            if (title.contains(room)) {
                val after = title.substringAfter(room).trim().trimStart(':', '：', '-', '·', '|', ' ').trim()
                return if (after == selfName) "" else after
            }
        }
        return if (title == selfName) "" else title
    }

    /**
     * 진단용: 최근 카톡 알림의 extras **키 이름·형·길이만** 보여 준다.
     * 본문·방 이름·보낸사람·메시지 내용은 절대 넣지 않는다.
     */
    @Suppress("DEPRECATION")
    fun describeFormat(sbn: StatusBarNotification, shortcutRoom: String? = null): String {
        return try {
            val n = sbn.notification ?: return "알림 객체 없음"
            val extras = n.extras
            val sb = StringBuilder()
            sb.appendLine("package=${sbn.packageName}")
            sb.appendLine("flags=0x${Integer.toHexString(n.flags)}${flagNames(n.flags)}")
            val template = extras?.getCharSequence(Notification.EXTRA_TEMPLATE)?.toString().orEmpty()
            sb.appendLine("style=${template.substringAfterLast('$').ifEmpty { "-" }}")
            sb.appendLine("reply=${hasReplyAction(n)} · actions=${n.actions?.size ?: 0}")
            sb.appendLine("shortcut=${if (shortcutRoom.isNullOrEmpty()) "없음" else "있음(문자 ${shortcutRoom.length}자)"}")
            val keys = extras?.keySet()?.sorted() ?: emptyList()
            sb.appendLine("extras ${keys.size}개:")
            for (k in keys) {
                sb.appendLine("· $k: ${describeExtra(k, extras!!)}")
            }
            sb.toString().trim()
        } catch (_: Throwable) {
            "형식을 읽지 못했어요"
        }
    }

    private fun flagNames(flags: Int): String {
        val names = ArrayList<String>()
        if (flags and Notification.FLAG_GROUP_SUMMARY != 0) names.add("GROUP_SUMMARY")
        if (flags and Notification.FLAG_ONGOING_EVENT != 0) names.add("ONGOING_EVENT")
        if (flags and Notification.FLAG_AUTO_CANCEL != 0) names.add("AUTO_CANCEL")
        if (flags and Notification.FLAG_ONLY_ALERT_ONCE != 0) names.add("ONLY_ALERT_ONCE")
        if (flags and Notification.FLAG_LOCAL_ONLY != 0) names.add("LOCAL_ONLY")
        return if (names.isEmpty()) "" else " (${names.joinToString("|")})"
    }

    @Suppress("DEPRECATION")
    private fun describeExtra(key: String, extras: Bundle): String {
        return try {
            when (key) {
                Notification.EXTRA_MESSAGES, EXTRA_HISTORIC_MESSAGES -> describeBundleArray(extras, key)
                Notification.EXTRA_TEXT_LINES -> {
                    val arr = extras.getCharSequenceArray(key)
                    if (arr == null) "null"
                    else "줄 ${arr.size}개 (문자 길이 ${arr.joinToString(",") { (it?.length ?: 0).toString() }})"
                }
                EXTRA_IS_GROUP_CONVERSATION -> "Boolean ${extras.getBoolean(key)}"
                EXTRA_CONVERSATION_UNREAD -> "Int ${extras.getInt(key)}"
                else -> when (val v = extras.get(key)) {
                    null -> "null"
                    is CharSequence -> "문자 ${v.length}자"
                    is Boolean -> "Boolean $v"
                    is Bundle -> "Bundle(키 ${v.keySet().size}개)"
                    is Array<*> -> "배열 ${v.size}개"
                    is Number -> "숫자"
                    else -> {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && v is Person) {
                            "Person(이름 ${personNameLength(v)}자)"
                        } else {
                            v.javaClass.simpleName
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            "읽기 실패"
        }
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.P)
    private fun personNameLength(p: Person): Int = p.name?.length ?: 0

    @Suppress("DEPRECATION")
    private fun describeBundleArray(extras: Bundle, key: String): String {
        val arr = try {
            extras.getParcelableArray(key)
        } catch (_: Throwable) {
            null
        } ?: return "null"
        val parts = arr.mapNotNull { it as? Bundle }.map { b ->
            val textLen = b.getCharSequence(KEY_TEXT)?.length
            val senderLen = b.getCharSequence(KEY_SENDER)?.length
            val keys = b.keySet().sorted().joinToString(",")
            "text=${if (textLen != null) "문자 ${textLen}자" else "없음"}, " +
                "sender=${if (senderLen != null) "문자 ${senderLen}자" else "없음"}, keys=[$keys]"
        }
        return "배열 ${arr.size}개 [" + parts.joinToString(" / ") + "]"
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

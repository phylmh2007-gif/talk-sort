package com.phylmh.talksort

/**
 * 개인톡·단톡 메시지를 규칙 기반으로 3종(부탁·지시 / 일정 / 답장 필요)으로 나눈다.
 * 3종에 걸리지 않는 개인톡(인사·넵·감사·ㅎㅎ·이모티콘 등)은 빈 문자열을 돌려주고,
 * 저장할 때 기본 숨김(잡담 제외)으로 처리된다.
 */
object Classifier {
    const val KIND_ASK = "부탁·지시"
    const val KIND_SCHEDULE = "일정"
    const val KIND_REPLY = "답장 필요"

    private val ASK = listOf(
        "해 주세요", "해주세요", "해줘", "해 줘", "부탁", "전달", "제출", "보내",
        "확인해", "확인 부탁", "올려", "작성", "출력", "인쇄", "처리해", "정리해",
        "알려줘", "알려 주세요", "연락", "챙겨", "가져다", "넣어줘", "넣어 주세요",
        "빼줘", "세워", "올려줘", "보내줘", "붙여", "검토해", "회신"
    )

    private val SCHEDULE = listOf(
        "오늘", "내일", "모레", "월요일", "화요일", "수요일", "목요일", "금요일", "토요일", "일요일",
        "회의", "인솔", "마감", "변경", "당직", "예약", "일정", "출발", "도착", "오전", "오후", "출장"
    )

    private val SCHEDULE_REGEX = listOf(
        Regex("\\d{1,2}\\s*시"),
        Regex("\\d{1,2}\\s*:\\s*\\d{2}"),
        Regex("\\d{1,2}\\s*월\\s*\\d{1,2}\\s*일"),
        Regex("\\d{1,2}\\s*/\\s*\\d{1,2}")
    )

    private val REPLY = listOf(
        "가능하", "어떨까", "어때요", "어때", "계신가", "있나요", "있어요", "괜찮",
        "되나요", "할까요", "할래요", "되실까", "가능할까", "있으세요", "맞나요", "맞죠",
        "될까요", "되세요", "주실 수 있", "여쭤"
    )

    fun kindFor(body: String, @Suppress("UNUSED_PARAMETER") isGroup: Boolean): String {
        val s = body.trim()
        if (s.isEmpty()) return ""
        if (ASK.any { s.contains(it) }) return KIND_ASK
        if (SCHEDULE.any { s.contains(it) } || SCHEDULE_REGEX.any { it.containsMatchIn(s) }) return KIND_SCHEDULE
        if (s.contains("?") || s.contains("？") || REPLY.any { s.contains(it) }) return KIND_REPLY
        return ""
    }

    /** '잡담' 학습용 단어로 쓰는 정규화: 소문자, 공백·문장부호 제거(ㅋㅋ·ㅎㅎ 같은 자음은 남김). */
    fun normalizeBody(s: String): String {
        val noSpace = s.trim().lowercase().replace(Regex("\\s+"), "")
        val cleaned = noSpace.replace(Regex("[^0-9a-z가-힣ㄱ-ㅎㅏ-ㅣ]"), "")
        return if (cleaned.length >= 2) cleaned.take(40) else s.trim().lowercase().replace(Regex("\\s+"), " ").take(40)
    }
}

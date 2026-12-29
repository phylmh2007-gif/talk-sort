package com.phylmh.talksort

import org.junit.Assert.assertEquals
import org.junit.Test

class ClassifierTest {

    @Test
    fun askMessagesClassifiedAsAsk() {
        assertEquals(Classifier.KIND_ASK, Classifier.kindFor("서류 원본 서명 후 사무실 전달 부탁드려요.", false))
        assertEquals(Classifier.KIND_ASK, Classifier.kindFor("이번 주 업무계획표 오늘 15시까지 제출 부탁드립니다.", true))
        assertEquals(Classifier.KIND_ASK, Classifier.kindFor("사진 좀 보내줘", false))
    }

    @Test
    fun scheduleMessagesClassifiedAsSchedule() {
        assertEquals(Classifier.KIND_SCHEDULE, Classifier.kindFor("내일 10시 회의 시작합니다", false))
        assertEquals(Classifier.KIND_SCHEDULE, Classifier.kindFor("오후 2:30에 차량 출발", false))
        assertEquals(Classifier.KIND_SCHEDULE, Classifier.kindFor("금요일 당직 변경됐어요", false))
        // v0.3: 일반 업무 개인톡이 '출장' 같은 일정 낱말만으로도 걸리게 보강
        assertEquals(Classifier.KIND_SCHEDULE, Classifier.kindFor("목요일 출장 다녀옵니다", false))
    }

    @Test
    fun questionMessagesClassifiedAsReply() {
        assertEquals(Classifier.KIND_REPLY, Classifier.kindFor("자료 초안 다 됐어요? 확인 가능하세요?", false))
        assertEquals(Classifier.KIND_REPLY, Classifier.kindFor("이거 괜찮아요", false))
        assertEquals(Classifier.KIND_REPLY, Classifier.kindFor("잠깐 통화 되나요", false))
    }

    @Test
    fun chatterIsNotClassified() {
        assertEquals("", Classifier.kindFor("넵 감사합니다 ㅎㅎ", false))
        assertEquals("", Classifier.kindFor("ㅋㅋㅋㅋ", false))
        assertEquals("", Classifier.kindFor("이모티콘을 보냈습니다.", false))
    }

    @Test
    fun normalizeKeepsJunkTokensAndDropsPunctuation() {
        assertEquals("넵감사합니다ㅎㅎ", Classifier.normalizeBody("넵 감사합니다 ㅎㅎ"))
        assertEquals("ㅋㅋㅋㅋ", Classifier.normalizeBody("ㅋㅋㅋㅋ!!"))
        assertEquals("감사합니다", Classifier.normalizeBody("감사합니다~"))
    }
}

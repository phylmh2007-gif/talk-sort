# 톡정리 안드로이드 단독 앱 (v0.2)

카카오톡 알림을 폰 안에서만 읽어, **「오늘 처리함」 한 장 화면**으로 챙길 일만 모아 보여 주는 안드로이드 단독 앱이다.
StarLight·구글 시트·Apps Script·외부 서버를 전부 걷어냈고, **인터넷 권한`(INTERNET)`이 없다.**

## v0.2에서 고친 것 (2026-12-29)
v0.1은 알림 접근을 허용하고 카톡 알림이 상태바에 떠 있어도 `안 본 것 0건 · 숨긴 잡담 0건`으로 보이는 일이 있었다.
- **이미 떠 있는 카톡 알림 즉시 가져오기**: `onListenerConnected()`·앱 열기(`onResume`)·설정의 `지금 알림 다시 불러오기`에서
  `activeNotifications`를 전부 파싱·저장한다(기존 3초·동일 시각 중복 방지 유지).
- **서비스 연결 자동 복구**: 알림 접근은 허용됐는데 리스너가 살아 있지 않으면 `MainActivity.onResume()`에서
  `NotificationListenerService.requestRebind()`로 다시 연결한다.
- **최신·삼성 카톡 알림 형식 대응**: `android.messages`·`android.messages.historic`(MessagingStyle),
  `android.textLines`(InboxStyle), `android.bigText` 여러 줄, `android.subText`·`android.summaryText`(단톡 방 이름),
  `android.conversationTitle`·`android.hiddenConversationTitle`, 그리고 최신 카톡(9.7+, Android 11+)이 방 이름을 두는
  **대화 바로가기(Conversation Shortcut) `longLabel`**(`Ranking.getConversationShortcutInfo()`, API 31+)까지 읽는다.
  요약 알림(`FLAG_GROUP_SUMMARY`)은 실제 메시지가 들어 있을 때만 읽는다.
- **설정(⚙) 진단 1칸**: `연결 상태(연결됨/재연결 필요)` · `카톡 알림 수신 N건 · 파싱 성공 M건 · 새로 저장 K건 · 최근 수신 시각` ·
  `마지막 건너뜀 사유`(`summary`·`ongoing`·`empty_text`·`no_room`·`parse_error`…) · `지금 알림 다시 불러오기` ·
  `알림 원본 형식 보기`(최근 카톡 알림 extras의 **키 이름·형·길이만**, 본문·방 이름·보낸사람 값은 가림 — 복사 가능).
  진단 카운터에는 메시지 본문을 저장하지 않는다(`talksort_diag` SharedPreferences에 건수·짧은 코드만).

## 하는 일
- `NotificationListenerService`로 카카오톡(`com.kakao.talk`) 알림만 수신 → 폰 내부 SQLite에 저장
- 알림의 MessagingStyle extras(`android.messages` Bundle[])·InboxStyle·bigText·subText·대화 바로가기에서 방 이름·보낸 사람·내용·시각 추출
- 3초 안 같은 내용, 같은 알림 재표시는 중복 저장하지 않음
- 개인톡은 규칙 기반 3종 분류: `부탁·지시` / `일정` / `답장 필요`, 어디에도 안 걸리면 기본 숨김(잡담)
- 단톡방 메시지는 기본 표시, `[잡담]` 을 누른 **방 + 내용(단어)** 을 기억해 다음부터 숨김
- 카드: 방 색 배지 · (개인톡) 종류 태그 · 시간 · 본문 2줄, 누르면 앞뒤 3줄 맥락 펼침
- 카드 버튼: `[끝 ✓]` `[잡담]` `[답장]` `[카카오]`
  - `[답장]`은 그 알림이 아직 떠 있고 `RemoteInput` 답장 액션이 있을 때만 켜짐
  - `[카카오]`는 알림 `contentIntent`(없으면 카카오톡 실행)
- 상단: `안 본 것 N건` + 안 본 일이 있는 방만 나오는 가로 필터 칩(`전체 N`, 방이름 N …)
- 설정 시트: `알림 접근 허용` · `배터리 제한 없음` · `연결 상태` · `진단` · `지금 알림 다시 불러오기` ·
  `알림 원본 형식 보기` · `테스트 알림 넣기/지우기` · `숨긴 잡담 보기`
- 0건이면 `오늘 다 챙겼어요` 빈 화면, `[끝 ✓]` 뒤 `되돌리기` 스낵바

## 구조
```
android/
  settings.gradle.kts, build.gradle.kts, gradle.properties, gradlew
  app/build.gradle.kts                    AGP 8.5.2 / Kotlin 1.9.24 / compileSdk 34 / minSdk 26 / versionName 0.2 (code 2)
  app/src/main/AndroidManifest.xml        권한: REQUEST_IGNORE_BATTERY_OPTIMIZATIONS 만 (인터넷 없음)
  app/src/main/java/com/phylmh/talksort/
    MainActivity.kt                       한 장 화면·필터 칩·설정/숨긴 잡담 시트·진단 칸·답장 다이얼로그
    MessageAdapter.kt                     카드 목록·앞뒤 3줄 맥락 펼침
    KakaoNotificationListener.kt          알림 수신·activeNotifications 불러오기·대화 바로가기 방 이름·requestRebind
    NotificationIntake.kt                 알림 1건 파싱→저장→진단 카운터, 떠 있는 알림 일괄 동기화
    NotificationParser.kt                 알림 extras → 방/보낸사람/본문/시각, 건너뜀 사유, 형식 설명(본문 가림)
    Diagnostics.kt                        진단 카운터·마지막 건너뜀 사유·최근 원본 형식(키 이름만)
    NotificationReply.kt                  RemoteInput 답장 전송
    ActiveNotifications.kt                답장 가능한(아직 떠 있는) 알림 기억
    Classifier.kt                         부탁·지시 / 일정 / 답장 필요 분류 규칙
    Store.kt                              SQLite (messages, junk_rules) · 테스트 데이터
    UiHelpers.kt                          방·태그 색, 시간 표기
  app/src/test/java/com/phylmh/talksort/  ClassifierTest(순수 JUnit) · StoreTest · NotificationParserTest · NotificationIntakeTest · MainActivitySmokeTest(Robolectric)
  github-workflows/build-apk.yml          GitHub Actions 워크플로 템플릿 (→ .github/workflows/build-apk.yml)
```

## 빌드·테스트
```bash
cd android
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # 35개: Classifier 5 · Store 7 · NotificationParser 15 · NotificationIntake 7 · MainActivity 스모크 1
```
- JDK 17, Android SDK platform 34 / build-tools 34.0.0 필요
- `StoreTest`·`NotificationIntakeTest`·`MainActivitySmokeTest`는 Robolectric 4.13(SDK 34, `@SQLiteMode(LEGACY)`)로 실제 SQLite와 화면(View 인플레이트·카드·칩·펼침·완료·설정 시트)을 JVM에서 돌려 검사한다
- `NotificationParserTest`는 실제 `Notification.Builder` + `MessagingStyle`/`InboxStyle`/`BigTextStyle`로 만든 알림을 넣어 방 이름·보낸 사람·본문·답장 가능 여부·건너뜀 사유·형식 설명의 본문 가림을 검사한다
- 환경변수 `ROBOLECTRIC_DEPS_DIR`에 미리 받아 둔 `android-all-instrumented-14-robolectric-10818077-i6.jar`,
  `nativeruntime-dist-compat-1.0.12.jar`가 있으면 오프라인으로 테스트한다

## GitHub Actions 자동 빌드
GitHub 연결 토큰에 `workflows` 권한이 없으면 `.github/workflows/`에 파일을 올릴 수 없다.
권한이 생겼거나 GitHub 웹에서 파일을 추가할 때는 `github-workflows/build-apk.yml`을
`.github/workflows/build-apk.yml`로 복사해 올리면 된다.
- 실행: `android/**` push 또는 Actions 탭에서 `Build Android APK (톡정리)` 수동 실행
- 결과물: 아티팩트 `talk-sort-android-apk` → `talk-sort-v0.2.apk`

## 폰에서 할 일 (v0.1 사용자는 덮어쓰기 업데이트)
1. `talk-sort-v0.2.apk` 내려받아 설치 (출처를 모르는 앱 허용 → 설치). v0.1과 서명키가 같아 지우지 않고 덮어쓰면 된다.
2. 앱을 열고 설정(⚙) → `연결 상태: 연결됨` 확인 → `지금 알림 다시 불러오기` → `지금 떠 있는 카톡 알림 N건` 확인
3. 처음 설치라면 위에 더해 배너 `허용하기` → 목록에서 **톡정리** 켜기, 설정 → `배터리 제한 없음` → 허용

설치 직후 설정 → `테스트 알림 넣기`를 누르면 가상 메시지 4건으로 화면·필터·펼침·완료를 미리 볼 수 있다.

# 톡정리 안드로이드 단독 앱 (v0.4)

카카오톡 알림을 폰 안에서만 읽어, **「오늘 처리함」 한 장 화면**으로 챙길 일만 모아 보여 주는 안드로이드 단독 앱이다.
StarLight·구글 시트·Apps Script·외부 서버를 전부 걷어냈고, **인터넷 권한`(INTERNET)`이 없다.**

## v0.4에서 고친 것 (2026-12-29) — 실기기 피드백: 카톡 버튼 먹통 · 긴 내용 전체 보기 · 긴 방 이름

### 1) `[카톡]` 버튼이 아예 반응하지 않던 문제
- **공용 `KakaoOpener`** (`KakaoOpener.kt`) 를 새로 만들고 `[카톡]` 버튼과 답장 폴백(`ReplyFallback.openKakao`)이 함께 쓴다.
  1. 그 알림이 아직 떠 있으면 `contentIntent` 로 **그 채팅방**을 바로 연다. Android 14(API 34) 부터는 다른 앱 알림의 PendingIntent 로 액티비티를 띄울 때
     백그라운드 실행 제한에 걸려 `send()` 가 **예외 없이 아무 일도 안 하는** 경우가 있어 `ActivityOptions`(`MODE_BACKGROUND_ACTIVITY_START_ALLOWED`,
     `setPendingIntentBackgroundActivityStartMode`·`setPendingIntentCreatorBackgroundActivityStartMode`)로 명시 허용한다.
  2. 알림이 사라졌거나 보내지 못하면 `getLaunchIntentForPackage("com.kakao.talk")` 로 **카카오톡 앱 실행**(`FLAG_ACTIVITY_NEW_TASK`).
  3. 둘 다 안 되면 `카카오톡을 열 수 없어요 (앱 설치 확인)` 토스트를 띄운다 — 조용히 먹통이 되지 않는다.
- **안전 감시**: `contentIntent` 를 보낸 뒤 1.2초 뒤에도 이 화면이 그대로 앞에 떠 있으면(카톡이 안 올라옴) 카카오톡 앱 실행을 한 번 더 시도한다.
- **`<queries>` 확인**: `AndroidManifest.xml` 에 `<queries><package android:name="com.kakao.talk" /></queries>` 가 있어야 Android 11+ 에서
  `getLaunchIntentForPackage` 가 null 이 되지 않는다. 이미 있던 선언을 유지하고 `ManifestGuardTest` 로 지킨다. (`INTERNET` 권한은 그대로 없음)

### 2) 긴 내용을 끝까지 확인할 수 없던 문제 (파싱 + 펼침 UI)
- **파싱**: `NotificationParser` 가 MessagingStyle 본문을 짧게(잘라서) 주면서 `EXTRA_BIG_TEXT`·`EXTRA_TEXT_LINES` 에 전체 원문을 따로 넣는 경우,
  더 긴 쪽을 원문으로 택한다(`applyFuller`·`fullerBody`, 단톡 bigText 의 `보낸사람 : 내용` 접두어는 떼고 본문만).
  메시지가 여럿이면 줄을 짝지어 비교해 여러 메시지가 한 본문으로 합쳐지지 않게 한다.
- **펼침 UI**: 지금까지는 `앞뒤 3줄 맥락`(같은 방 다른 메시지)이 있어야만 카드를 펼칠 수 있어, 맥락 없이 온 긴 메시지 1건은 2줄 미리보기에서 더 볼 방법이 없었다.
  이제 본문이 30자를 넘으면 맥락이 없어도 **카드를 탭해 펼칠 수 있다**(`MessageAdapter.canExpand`).
  - 펼친 카드는 본문 `maxLines = Int.MAX_VALUE · ellipsize = null` 로 **원문 전체** 표시,
  - `앞뒤 3줄 맥락` 안의 메시지 줄도 줄 제한 없이 원문 전체,
  - 펼침 영역 오른쪽에 작은 **`[전체 복사]`** 버튼 — 저장된 원문 그대로 클립보드에 복사(`원문 전체를 복사했어요`),
  - 맥락이 자기 자신뿐이면 `앞뒤 3줄 맥락` 상자는 숨기고 본문만 전체로 보여 준다. 카드 액션 4버튼 한 줄(`[끝 ✓]`·`[잡담]`·`[답장]`·`[카톡]`) 디자인은 그대로.

### 3) 긴 단톡방 이름 축약 (표시용)
- 실기기처럼 `주정근 부장님 희망샘, 백건 선생님 희망샘, …` 같은 긴 단톡방 이름은 `RoomLabels.short` 로
  **첫 사람 + `외 N`**(안 들어가면 `외`, 그래도 길면 최대 14자 + `…`)로 줄여 카드 배지·필터 칩·검색/숨김 목록에 쓴다.
  **DB에 저장된 방 이름 원문은 그대로**이며 필터 선택도 원문 키로 한다.

## v0.3에서 바뀐 것 (2026-12-29) — 톡정리 v6 웹과 같은 밝은 디자인 + 답장 폴백

### 1) 디자인 전면 통일 (웹 v6와 1:1)
- **다크모드 제거, 밝은 라이트 고정**: `values-night/` 삭제 · `AppCompatDelegate.setDefaultNightMode(MODE_NIGHT_NO)` · `Theme.Material3.Light.NoActionBar`.
  폰이 다크모드여도 `#F4F6FA` 배경 + 상단 은은한 인디고/스카이 그라디언트 글로우 + `#FFFFFF` 카드 + `#15181E` 본문 + `#2563EB` 코발트 포인트.
- **헤더**: 톡정리 블루 아이콘 + `톡정리` + 오늘 날짜(`12/29 (화)`) + 연결 상태 칩(`연결됨`/`연결 중`/`알림 꺼짐`),
  `안 본 것 N건`(숫자·건 코발트) + **원형 진행률 링(%)** (`ProgressRingView` — 오늘 처리한 비율, 100%면 초록 링),
  오른쪽 원형 흰 버튼 **검색(지난 대화 검색)** · **새로고침** · **설정(톱니)**.
- **방별 필터 칩**: 안 본 카드가 있는 방만 가로 스크롤, 색 도트(개인톡 보라 · 단톡방 방 색), 선택 칩은 코발트 그라디언트.
- **카드**: 20dp 라운드 흰 카드 + 섬세한 테두리, 왼쪽 위 **방 색 배지**(단톡방=방 이름, 개인톡=`개인 채팅` 보라) + 개인톡 **`부탁·지시`/`일정`/`답장 필요`** 태그, 우측 시각,
  굵은 17sp 본문(2줄), 보낸 사람 원형 아바타(첫 글자 그라디언트)+이름,
  액션 한 줄 `[끝 ✓]`(에메랄드 그라디언트) · `[잡담]` · `[답장]`(RemoteInput) · `[카톡]`.
- **앞뒤 3줄 맥락 펼침**: 연한 회백색 둥근 맥락 상자, 대상 메시지는 좌측 코발트 포인트 바 + 연한 블루 배경 + 굵은 글씨, 아래 `잡담으로 숨기고 이 방의 비슷한 말은 앞으로 접어 두기`.
  펼친 카드는 코발트 테두리로 강조.
- **0건 완료 화면**: 검은 빈 화면 금지. 초록 체크 원형 일러스트(VectorDrawable `ic_done_art`) + `오늘 다 챙겼어요` +
  **오늘 처리한 일 N건 요약 카드**(최근 3건 + `외 N건`, 처리한 게 없으면 `잡담 N건은 조용히 접어 뒀어요`) + **안내 카드**(`알림 접근 허용`/`테스트 알림 넣기`).
- **설정 바텀시트**: 흰 라운드(위 24dp) 시트, 제목 + 원형 X 버튼, 그룹 라벨(연결·알림·대화), 아이콘 타일 + 제목 + 설명 + 상태 + 화살표가 있는 라운드 행 카드,
  아래 진단 카드. 항목: `알림 접근 허용` · `배터리 제한 없음` · `연결 상태` · `지금 알림 다시 불러오기` · `알림 원본 형식 보기` · `테스트 알림 넣기/지우기` · `숨긴 잡담 보기 (N건)` · `진단`.
- **지난 대화 검색 시트**(새 검색 버튼): 방 이름·보낸 사람·내용으로 로컬 SQLite 검색, 최근 대화 30건, 누르면 복사.

### 2) 답장 폴백 — "답장하기도 했는데 다시 하려니 안 눌리더라" 수정
- 원인: 카톡 알림의 `RemoteInput`/`PendingIntent`는 알림이 사라지거나 한 번 전송하면 취소(`CanceledException`)돼 다시 보낼 수 없다.
- 이제 `[답장]` 버튼은 **어떤 카드에서도 잠기지 않는다**(비활성/반투명 없음).
  - 알림이 아직 떠 있고 답장 액션이 있으면: 지금처럼 알림으로 바로 전송(`NotificationReply.trySend` → `SENT`).
  - 알림이 사라졌거나 이미 한 번 보내 만료됐으면: **입력한 답장 문구를 클립보드에 자동 복사** → 토스트
    `알림이 만료돼 바로 보낼 수 없어요. 답장을 복사했으니 카톡에서 붙여넣어 주세요` → **카톡 앱 열기**(알림 `contentIntent` 또는 카카오톡 실행).
  - 답장 입력창에도 지금 상태를 미리 알려 준다("지금 떠 있는 알림으로 바로 보내요" / "알림이 이미 사라졌거나 한 번 보낸 답장이에요. 보내기를 누르면 답장을 복사해 카톡을 열어 드려요").
- 관련 코드: `NotificationReply.Outcome`(`SENT`/`NO_ACTIVE`/`NO_REPLY_ACTION`/`EXPIRED`) · `ReplyFallback.copyAndOpen`.

### 3) 진단 보너스
- 분류기에 일정 낱말 `출장` 추가 — 개인톡 일반 업무 메시지가 일정으로 걸리게 보강.
- `알림이 이미 떠 있음`·`파싱`·`summary 건너뜀` 로직은 v0.2 그대로 보존(테스트 35개 포함 전부 통과).

### 4) 저장소
- `Store` DB 버전 2: `messages.done_at` 추가(끝 ✓ 누른 시각), v0.2 DB는 `ALTER TABLE`로 자동 이전.
- 추가 메서드: `doneToday(since)`(오늘 처리한 일 요약·진행률), `todayCount(since)`, `searchMessages(query)`(지난 대화 검색).

## v0.2에서 고친 것 (2026-12-29)
v0.1은 알림 접근을 허용하고 카톡 알림이 상태바에 떠 있어도 `안 본 것 0건 · 숨긴 잡담 0건`으로 보이는 일이 있었다.
- **이미 떠 있는 카톡 알림 즉시 가져오기**: `onListenerConnected()`·앱 열기(`onResume`)·설정의 `지금 알림 다시 불러오기`에서 `activeNotifications`를 전부 파싱·저장한다(기존 3초·동일 시각 중복 방지 유지).
- **서비스 연결 자동 복구**: 알림 접근은 허용됐는데 리스너가 살아 있지 않으면 `MainActivity.onResume()`에서 `NotificationListenerService.requestRebind()`로 다시 연결한다.
- **최신·삼성 카톡 알림 형식 대응**: `android.messages`·`android.messages.historic`(MessagingStyle), `android.textLines`(InboxStyle), `android.bigText` 여러 줄, `android.subText`·`android.summaryText`(단톡 방 이름), `android.conversationTitle`·`android.hiddenConversationTitle`, 최신 카톡(9.7+, Android 11+)이 방 이름을 두는 **대화 바로가기(Conversation Shortcut) `longLabel`**(`Ranking.getConversationShortcutInfo()`, API 31+)까지 읽는다. 요약 알림(`FLAG_GROUP_SUMMARY`)은 실제 메시지가 들어 있을 때만 읽는다.
- **설정(⚙) 진단 1칸**: `연결 상태(연결됨/재연결 필요)` · `카톡 알림 수신 N건 · 파싱 성공 M건 · 새로 저장 K건 · 최근 수신 시각` · `마지막 건너뜀 사유`(`summary`·`ongoing`·`empty_text`·`no_room`·`parse_error`…) · `알림 원본 형식 보기`(최근 카톡 알림 extras의 **키 이름·형·길이만**, 본문·방 이름·보낸사람 값은 가림 — 복사 가능). 진단 카운터에는 메시지 본문을 저장하지 않는다(`talksort_diag` SharedPreferences에 건수·짧은 코드만).

## 하는 일
- `NotificationListenerService`로 카카오톡(`com.kakao.talk`) 알림만 수신 → 폰 내부 SQLite에 저장
- 알림의 MessagingStyle extras(`android.messages` Bundle[])·InboxStyle·bigText·subText·대화 바로가기에서 방 이름·보낸 사람·내용·시각 추출
- 3초 안 같은 내용, 같은 알림 재표시는 중복 저장하지 않음
- 개인톡은 규칙 기반 3종 분류: `부탁·지시` / `일정` / `답장 필요`, 어디에도 안 걸리면 기본 숨김(잡담)
- 단톡방 메시지는 기본 표시, `[잡담]` 을 누른 **방 + 내용(단어)** 을 기억해 다음부터 숨김
- 카드: 방 색 배지 · (개인톡) 종류 태그 · 시각 · 원형 아바타+보낸 사람 · 본문 2줄, 누르면 앞뒤 3줄 맥락 펼침
- 카드 버튼: `[끝 ✓]` `[잡담]` `[답장]` `[카톡]`
  - `[답장]`은 항상 누를 수 있음: 알림이 떠 있으면 `RemoteInput` 답장, 만료됐으면 답장 복사 → 카톡 열기
  - `[카톡]`은 알림 `contentIntent`(없으면 카카오톡 실행)
- 상단: `안 본 것 N건` + 진행률 링 + 방 필터 칩(`전체 N`, 방이름 N …) + 검색/새로고침/설정 원형 버튼
- 설정 시트: `알림 접근 허용` · `배터리 제한 없음` · `연결 상태` · `지금 알림 다시 불러오기` · `알림 원본 형식 보기` · `테스트 알림 넣기/지우기` · `숨긴 잡담 보기` · `진단`
- 0건이면 초록 체크 일러스트와 `오늘 다 챙겼어요` + 오늘 처리한 일 요약 + 안내 카드, `[끝 ✓]` 뒤 `되돌리기` 스낵바

## 구조
```
android/
  settings.gradle.kts, build.gradle.kts, gradle.properties, gradlew
  app/build.gradle.kts                    AGP 8.5.2 / Kotlin 1.9.24 / compileSdk 34 / minSdk 26 / versionName 0.4 (code 4)
  app/src/main/AndroidManifest.xml        권한: REQUEST_IGNORE_BATTERY_OPTIMIZATIONS 만 (인터넷 없음)
  app/src/main/res/values-night/          (v0.3에서 삭제 — 밝은 테마 고정)
  app/src/main/res/drawable/              ic_logo·ic_search·ic_refresh·ic_gear·ic_check·ic_eye_off·ic_reply·ic_chat·ic_quote·ic_done_art(완료 일러스트) 등
  app/src/main/res/layout/
    activity_main.xml                     헤더·필터 칩·카드 목록·0건 완료 화면(일러스트·요약·안내)
    item_message.xml                      v6 카드(배지·태그·본문·아바타·맥락 상자·액션 줄)
  app/src/main/java/com/phylmh/talksort/
    MainActivity.kt                       헤더·칩·0건 화면·설정/숨긴 잡담/검색 시트·답장 다이얼로그·답장 폴백
    MessageAdapter.kt                     v6 카드 바인딩·앞뒤 3줄 맥락·긴 본문 펼침(맥락 없어도)·[전체 복사]
    KakaoOpener.kt                        [카톡]·답장 폴백 공용: contentIntent(API 34 opt-in) → 카톡 앱 실행(NEW_TASK) → FAILED
    Design.kt                             v6 색·모양 토큰(배지·태그·아바타·아이콘 tint)
    ProgressRingView.kt                   헤더 원형 진행률 링
    UiHelpers.kt                          방·태그 색(방 이름 표시 축약 RoomLabels), 시간·날짜 표기
    NotificationReply.kt                  RemoteInput 답장(Outcome) + ReplyFallback(복사→카톡 열기)
    KakaoNotificationListener.kt          알림 수신·activeNotifications 불러오기·대화 바로가기 방 이름·requestRebind
    NotificationIntake.kt                 알림 1건 파싱→저장→진단 카운터, 떠 있는 알림 일괄 동기화
    NotificationParser.kt                 알림 extras → 방/보낸사람/본문/시각, 건너뜀 사유, 형식 설명(본문 가림)
    Diagnostics.kt                        진단 카운터·마지막 건너뜀 사유·최근 원본 형식(키 이름만)
    ActiveNotifications.kt                답장 가능한(아직 떠 있는) 알림 기억
    Classifier.kt                         부탁·지시 / 일정 / 답장 필요 분류 규칙
    Store.kt                              SQLite (messages, junk_rules) · done_at · 검색 · 테스트 데이터
  app/src/test/java/com/phylmh/talksort/
    ClassifierTest(5) · StoreTest(9) · NotificationParserTest(19) · NotificationIntakeTest(7) · MainActivitySmokeTest(1)
    ReplyFallbackTest(4)                  답장 폴백(취소된 PendingIntent·알림 없음·정상 전송·버튼 잠금 없음 E2E)
    KakaoOpenerTest(5)                    v0.4 카톡 열기 1→2→3 경로·NEW_TASK·설치 없음 FAILED·답장 폴백 공용
    RoomLabelsTest(6)                     v0.4 긴 방 이름 축약(쉼표 나열·14자·DB 원문 보존)
    ExpandAndCopyTest(3)                  v0.4 E2E: 맥락 없는 긴 메시지 펼침·전체 복사·[카톡] 토스트/실행
    ManifestGuardTest(3)                  <queries> com.kakao.talk · INTERNET 권한 없음 · versionCode 4/0.4
    UiScreenshotTest(1)                   Robolectric 네이티브 그래픽으로 화면 PNG 렌더 → app/build/screenshots/ (expanded_long.png 포함)
  github-workflows/build-apk.yml          GitHub Actions 워크플로 템플릿 (→ .github/workflows/build-apk.yml)
```

## 빌드·테스트
```bash
cd android
export JAVA_HOME=/workspace/.cache/android-build/jdk-17.0.21.1+2
export GRADLE_USER_HOME=/workspace/.cache/android-build/gradle-home
export ANDROID_HOME=/workspace/.cache/android-build/sdk
export ROBOLECTRIC_DEPS_DIR=/workspace/.cache/android-build/robolectric-deps
# /tmp 이 작으면(JAVA_TOOL_OPTIONS 로 임시 폴더를 넓은 곳으로)
export JAVA_TOOL_OPTIONS="-Djava.io.tmpdir=/workspace/tmp/robo"
./gradlew --offline testDebugUnitTest lintDebug assembleDebug   # 63개 테스트 · lint error 0
```
- JDK 17, Android SDK platform 34 / build-tools 34.0.0 필요
- Robolectric 4.13(SDK 34, `@SQLiteMode(LEGACY)`)로 실제 SQLite와 화면(View 인플레이트·카드·칩·펼침·완료·설정 시트·답장 다이얼로그)을 JVM에서 검사
- `UiScreenshotTest`는 `@GraphicsMode(NATIVE)`로 화면을 실제로 그려 `app/build/screenshots/01_empty.png … 07_done_zero.png`,
  `08_long_collapsed.png`·`expanded_long.png`(v0.4 긴 본문 펼침)로 남긴다(디자인 검수용)
- `ROBOLECTRIC_DEPS_DIR`에 `android-all-instrumented-14-robolectric-10818077-i6.jar`, `nativeruntime-dist-compat-1.0.12.jar`가 있으면 오프라인 테스트

## GitHub Actions 자동 빌드
GitHub 연결 토큰에 `workflows` 권한이 없으면 `.github/workflows/`에 파일을 올릴 수 없다.
권한이 생겼거나 GitHub 웹에서 파일을 추가할 때는 `github-workflows/build-apk.yml`을 `.github/workflows/build-apk.yml`로 복사해 올리면 된다.
- 실행: `android/**` push 또는 Actions 탭에서 `Build Android APK (톡정리)` 수동 실행
- 결과물: 아티팩트 `talk-sort-android-apk` → `talk-sort-v0.4.apk`

## 폰에서 할 일 (v0.1~v0.3 사용자는 덮어쓰기 업데이트)
1. `talk-sort-v0.4.apk` 내려받아 설치 (출처를 모르는 앱 허용 → 설치). v0.1~v0.3과 서명키가 같아 지우지 않고 덮어쓰면 된다.
2. 긴 카톡은 **카드를 한 번 탭**하면 원문 전체가 펼쳐지고 `전체 복사`로 복사된다. `카톡` 버튼은 그 채팅방(알림이 떠 있으면) 또는 카카오톡 앱을 연다.
2. 앱을 열면 밝은 화면으로 바뀌고, 설정(⚙) → `연결 상태: 연결됨` 확인 → `지금 알림 다시 불러오기`
3. 처음 설치라면 위에 더해 배너 `허용하기` → 목록에서 **톡정리** 켜기, 설정 → `배터리 제한 없음` → 허용

설치 직후 설정 → `테스트 알림 넣기`를 누르면 가상 메시지 4건으로 화면·필터·펼침·완료·답장 폴백을 미리 볼 수 있다.

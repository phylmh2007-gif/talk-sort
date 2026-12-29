# 톡정리 안드로이드 단독 앱 (v0.1)

카카오톡 알림을 폰 안에서만 읽어, **「오늘 처리함」 한 장 화면**으로 챙길 일만 모아 보여 주는 안드로이드 단독 앱이다.
StarLight·구글 시트·Apps Script·외부 서버를 전부 걷어냈고, **인터넷 권한`(INTERNET)`이 없다.**

## 하는 일
- `NotificationListenerService`로 카카오톡(`com.kakao.talk`) 알림만 수신 → 폰 내부 SQLite에 저장
- 알림의 MessagingStyle extras(`android.messages` Bundle[])에서 방 이름·보낸 사람·내용·시각 추출
- 3초 안 같은 내용은 중복 저장하지 않음
- 개인톡은 규칙 기반 3종 분류: `부탁·지시` / `일정` / `답장 필요`, 어디에도 안 걸리면 기본 숨김(잡담)
- 단톡방 메시지는 기본 표시, `[잡담]` 을 누른 **방 + 내용(단어)** 을 기억해 다음부터 숨김
- 카드: 방 색 배지 · (개인톡) 종류 태그 · 시간 · 본문 2줄, 누르면 앞뒤 3줄 맥락 펼침
- 카드 버튼: `[끝 ✓]` `[잡담]` `[답장]` `[카카오]`
  - `[답장]`은 그 알림이 아직 떠 있고 `RemoteInput` 답장 액션이 있을 때만 켜짐
  - `[카카오]`는 알림 `contentIntent`(없으면 카카오톡 실행)
- 상단: `안 본 것 N건` + 안 본 일이 있는 방만 나오는 가로 필터 칩(`전체 N`, 방이름 N …)
- 설정 시트: `알림 접근 허용` · `배터리 제한 없음` · `테스트 알림 넣기/지우기` · `숨긴 잡담 보기`
- 0건이면 `오늘 다 챙겼어요` 빈 화면, `[끝 ✓]` 뒤 `되돌리기` 스낵바

## 구조
```
android/
  settings.gradle.kts, build.gradle.kts, gradle.properties, gradlew
  app/build.gradle.kts                    AGP 8.5.2 / Kotlin 1.9.24 / compileSdk 34 / minSdk 26
  app/src/main/AndroidManifest.xml        권한: REQUEST_IGNORE_BATTERY_OPTIMIZATIONS 만 (인터넷 없음)
  app/src/main/java/com/phylmh/talksort/
    MainActivity.kt                       한 장 화면·필터 칩·설정/숨긴 잡담 시트·답장 다이얼로그
    MessageAdapter.kt                     카드 목록·앞뒤 3줄 맥락 펼침
    KakaoNotificationListener.kt          알림 수신 → 저장
    NotificationParser.kt                 알림 extras → 방/보낸사람/본문/시각
    NotificationReply.kt                  RemoteInput 답장 전송
    ActiveNotifications.kt                답장 가능한(아직 떠 있는) 알림 기억
    Classifier.kt                         부탁·지시 / 일정 / 답장 필요 분류 규칙
    Store.kt                              SQLite (messages, junk_rules) · 테스트 데이터
    UiHelpers.kt                          방·태그 색, 시간 표기
  app/src/test/java/com/phylmh/talksort/  ClassifierTest(순수 JUnit) · StoreTest · NotificationParserTest · MainActivitySmokeTest(Robolectric)
  github-workflows/build-apk.yml          GitHub Actions 워크플로 템플릿 (→ .github/workflows/build-apk.yml)
```

## 빌드·테스트
```bash
cd android
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # 17개: Classifier 5 · Store 7 · NotificationParser 4 · MainActivity 스모크 1
```
- JDK 17, Android SDK platform 34 / build-tools 34.0.0 필요
- `StoreTest`·`MainActivitySmokeTest`는 Robolectric 4.13(SDK 34, `@SQLiteMode(LEGACY)`)로 실제 SQLite와 화면(View 인플레이트·카드·칩·펼침·완료·설정 시트)을 JVM에서 돌려 검사한다
- `NotificationParserTest`는 실제 `Notification.Builder` + `MessagingStyle`로 만든 알림을 넣어 방 이름·보낸 사람·본문·답장 가능 여부를 검사한다
- 환경변수 `ROBOLECTRIC_DEPS_DIR`에 미리 받아 둔 `android-all-instrumented-14-robolectric-10818077-i6.jar`,
  `nativeruntime-dist-compat-1.0.12.jar`가 있으면 오프라인으로 테스트한다

## GitHub Actions 자동 빌드
GitHub 연결 토큰에 `workflows` 권한이 없으면 `.github/workflows/`에 파일을 올릴 수 없다.
권한이 생겼거나 GitHub 웹에서 파일을 추가할 때는 `github-workflows/build-apk.yml`을
`.github/workflows/build-apk.yml`로 복사해 올리면 된다.
- 실행: `android/**` push 또는 Actions 탭에서 `Build Android APK (톡정리)` 수동 실행
- 결과물: 아티팩트 `talk-sort-android-apk` → `talk-sort-v0.1.apk`

## 폰에서 할 일 (3단계)
1. `talk-sort-v0.1.apk` 설치 (출처를 모르는 앱 허용 → 설치)
2. 앱 위 배너의 `허용하기`(또는 설정 → 알림 접근 허용) → 목록에서 **톡정리** 켜기
3. 설정 → 배터리 제한 없음 `필요해요` → 허용

설치 직후 설정 → `테스트 알림 넣기`를 누르면 가상 메시지 4건으로 화면·필터·펼침·완료를 미리 볼 수 있다.

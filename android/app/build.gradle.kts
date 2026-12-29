plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.phylmh.talksort"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.phylmh.talksort"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "0.1"
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                // Gradle가 사용자 home을 찾지 못하는 환경에서도 Robolectric 다운로드 캐시가 쓰이도록
                val home = System.getenv("HOME") ?: System.getProperty("user.home")
                if (!home.isNullOrEmpty()) it.systemProperty("user.home", home)
                // 로컬 검증용: 미리 받아 둔 Robolectric 안드로이드 jar 폴더가 있으면 오프라인으로 쓴다
                val roboDir = System.getenv("ROBOLECTRIC_DEPS_DIR")
                if (!roboDir.isNullOrEmpty()) {
                    it.systemProperty("robolectric.offline", "true")
                    it.systemProperty("robolectric.dependency.dir", roboDir)
                }
            }
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.13")
    testImplementation("androidx.test:core:1.6.1")
}

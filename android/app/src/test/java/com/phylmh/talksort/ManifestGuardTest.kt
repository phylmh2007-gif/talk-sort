package com.phylmh.talksort

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * v0.4 필수 가드 — 매니페스트·버전 확인.
 * 1) Android 11+ 에서 `getLaunchIntentForPackage("com.kakao.talk")` 가 null 이 되지 않도록
 *    `<queries><package android:name="com.kakao.talk" /></queries>` 가 반드시 있어야 한다.
 * 2) 인터넷 권한(INTERNET)은 절대 넣지 않는다 (모든 데이터는 폰 안 SQLite에만).
 * 3) 이번 배포는 versionCode 4 · versionName "0.4".
 */
class ManifestGuardTest {

    private val androidNs = "http://schemas.android.com/apk/res/android"

    private fun manifestFile(): File {
        val candidates = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml"))
        return candidates.firstOrNull { it.exists() } ?: error("AndroidManifest.xml 을 찾지 못했어요 (cwd=${File(".").absolutePath})")
    }

    private fun doc(file: File) =
        DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(file)

    @Test
    fun manifestDeclaresKakaoTalkQueriesPackage() {
        val root = doc(manifestFile()).documentElement
        val queries = root.getElementsByTagName("queries")
        assertTrue("<queries> 요소가 있어야 한다", queries.length > 0)
        var found = false
        for (i in 0 until queries.length) {
            val q = queries.item(i) as Element
            val pkgs = q.getElementsByTagName("package")
            for (j in 0 until pkgs.length) {
                val name = (pkgs.item(j) as Element).getAttributeNS(androidNs, "name")
                if (name == NotificationParser.KAKAO_PACKAGE) found = true
            }
        }
        assertTrue("<queries> 안에 <package android:name=\"com.kakao.talk\" /> 가 있어야 한다", found)
    }

    @Test
    fun noInternetPermission() {
        val root = doc(manifestFile()).documentElement
        val perms = root.getElementsByTagName("uses-permission")
        var internet = false
        for (i in 0 until perms.length) {
            val name = (perms.item(i) as Element).getAttributeNS(androidNs, "name")
            if (name.contains("INTERNET", ignoreCase = true)) internet = true
        }
        assertFalse("INTERNET 권한은 절대 추가하면 안 된다", internet)
    }

    @Test
    fun versionIsZeroFour() {
        val gradleFile = listOf(File("build.gradle.kts"), File("app/build.gradle.kts")).firstOrNull { it.exists() }
            ?: error("build.gradle.kts 를 찾지 못했어요")
        val text = gradleFile.readText()
        assertTrue("versionCode = 4", Regex("versionCode\\s*=\\s*4\\b").containsMatchIn(text))
        assertTrue("versionName = \"0.4\"", Regex("versionName\\s*=\\s*\"0\\.4\"").containsMatchIn(text))
        assertEquals("com.phylmh.talksort", Regex("applicationId\\s*=\\s*\"([^\"]+)\"").find(text)?.groupValues?.get(1))
    }
}

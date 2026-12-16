package edu.gcp.schedule.data.jw

import edu.gcp.schedule.data.update.ReleasePolicy
import org.junit.Assert.*
import org.junit.Test

class ReleasePolicyTest {
    @Test fun comparesNumericVersionsInsteadOfStrings() {
        assertTrue(ReleasePolicy.isNewer("v1.10.0", "1.9.9"))
        assertTrue(ReleasePolicy.isNewer("v1.0.1", "1.0.0-compact"))
        assertFalse(ReleasePolicy.isNewer("v1.0.0", "1.0.0-debug"))
        assertFalse(ReleasePolicy.isNewer("v0.9.9", "1.0.0"))
        assertFalse(ReleasePolicy.isNewer("v1.1.0-beta", "1.0.0"))
        assertFalse(ReleasePolicy.isNewer("not-a-version", "1.0.0"))
    }
    private fun asset(name: String) = """{"name":"$name","size":100,"browser_download_url":"https://github.com/l1621662/gcp-schedule/releases/download/v1.1.0/$name"}"""
    @Test fun separatesStableAndDebugAssets() {
        val body = """{"tag_name":"v1.1.0","body":"更新说明","assets":[${asset("app-release.apk")},${asset("app-compact.apk")},${asset("app-debug.apk")}] }"""
        assertTrue(ReleasePolicy.parse(body, false)!!.asset!!.url.endsWith("app-release.apk"))
        assertTrue(ReleasePolicy.parse(body, true)!!.asset!!.url.endsWith("app-compact.apk"))
    }
    @Test fun doesNotOfferReleaseApkToDebugInstallation() {
        val body = """{"tag_name":"v1.1.0","assets":[${asset("app-release.apk")}]}"""
        assertNull(ReleasePolicy.parse(body, true)!!.asset)
    }
    @Test fun rejectsUnrelatedDownloadLocations() {
        assertFalse(ReleasePolicy.trustedAssetUrl("http://github.com/l1621662/gcp-schedule/releases/download/v1.1.0/app.apk"))
        assertFalse(ReleasePolicy.trustedAssetUrl("https://github.com/other/repo/releases/download/v1.1.0/app.apk"))
        assertFalse(ReleasePolicy.trustedAssetUrl("https://github.com.evil.example/l1621662/gcp-schedule/releases/download/v1.1.0/app.apk"))
        assertTrue(ReleasePolicy.trustedAssetUrl("https://github.com/l1621662/gcp-schedule/releases/download/v1.1.0/app-release.apk"))
    }
    @Test fun excludesDraftAndPrereleaseBuilds() {
        assertNull(ReleasePolicy.parse("""{"tag_name":"v1.1.0","prerelease":true}""", false))
        assertNull(ReleasePolicy.parse("""{"tag_name":"v1.1.0","draft":true}""", false))
    }
}

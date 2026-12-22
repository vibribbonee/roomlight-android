package dev.vibribbonee.roomlight

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {
    @Test fun comparesVersions() {
        assertTrue(Updater.isNewer("0.2.1", "0.2.0"))
        assertTrue(Updater.isNewer("v0.10.0", "0.9.9"))
        assertTrue(Updater.isNewer("1.0", "0.9.9"))
        assertFalse(Updater.isNewer("0.2.0", "0.2.0"))
        assertFalse(Updater.isNewer("0.2.0", "0.2.0-beta"))
        assertFalse(Updater.isNewer("0.1.9", "0.2.0"))
    }

    private fun release(url: String, digest: String) = """{"tag_name":"v0.3.0","body":"## New\n- **Faster** printing","assets":[
        {"name":"notes.txt","browser_download_url":"https://github.com/vibribbonee/roomlight-android/releases/download/v0.3.0/notes.txt","size":3,"digest":"sha256:00"},
        {"name":"roomlight-0.3.0.apk","browser_download_url":"$url","size":1234,"digest":"$digest"}]}"""

    @Test fun readsTheApkFromARelease() {
        val r = Updater.parse(release("https://github.com/vibribbonee/roomlight-android/releases/download/v0.3.0/roomlight-0.3.0.apk", "sha256:ABCDEF"))!!
        assertEquals("0.3.0", r.version)
        assertEquals(1234, r.size)
        assertEquals("abcdef", r.sha256)
        assertEquals("New\n• Faster printing", r.notes)
    }

    @Test fun refusesFilesFromElsewhereOrWithoutChecksum() {
        assertNull(Updater.parse(release("https://example.com/roomlight.apk", "sha256:ab")))
        assertNull(Updater.parse(release("https://github.com/vibribbonee/roomlight-android/releases/download/v0.3.0/roomlight-0.3.0.apk", "")))
        assertNull(Updater.parse("""{"tag_name":"v0.3.0","assets":[]}"""))
    }

    @Test fun readsTheReleasePageWithoutTheApi() {
        val site = "https://github.com/vibribbonee/roomlight-android"
        assertEquals("v0.4.2", Updater.tagFrom("$site/releases/tag/v0.4.2"))
        assertNull(Updater.tagFrom("https://example.com/releases/tag/v0.4.2"))
        assertNull(Updater.tagFrom("$site/releases/tag/v0.4.2/../../evil"))
        assertNull(Updater.tagFrom("$site/releases"))
        val hex = "ab".repeat(32)
        assertEquals(hex, Updater.sha256From("${hex.uppercase()}  roomlight-0.4.2.apk\n"))
        assertNull(Updater.sha256From("Not Found"))
    }
}

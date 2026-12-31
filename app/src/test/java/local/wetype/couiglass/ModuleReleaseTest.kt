package local.wetype.couiglass

import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class ModuleReleaseTest {
    private val base = "https://github.com/qttkx213/WeType-COUI/releases"
    private val tag = "v0.6.0"
    private val page = "$base/tag/$tag"
    private val name = "WeType-COUI-0.6.0.apk"
    private val apk = "$base/download/$tag/$name"
    private val release = ModuleRelease("0.6.0", page, apk)

    @Test fun comparesComponentsNumericallyAndSkipsEqualOrOlderReleases() {
        assertTrue(release.newerThan("0.5.17"))
        assertTrue(release.copy(version = "0.6.10").newerThan("0.6.9"))
        assertTrue(release.copy(version = "0.10.0").newerThan("0.9.99"))
        assertTrue(release.copy(version = "1.0.0").newerThan("0.99.99"))
        assertFalse(release.newerThan("0.6.0"))
        assertFalse(release.newerThan("0.6.1"))
        assertFalse(release.newerThan("0.6.1 beta11"))
    }

    @Test fun stableSupersedesBetaOnlyForTheSameOrANewerBase() {
        val stable = release.copy(version = "0.6.1")
        for (beta in listOf("0.6.1beta9", "0.6.1 beta11")) {
            assertTrue(stable.newerThan(beta))
            assertTrue(release.copy(version = "0.6.2").newerThan(beta))
            assertFalse(release.newerThan(beta))
        }
    }

    @Test fun malformedVersionsCannotPromptForAnUpdate() {
        for (invalid in listOf("", "0.6", "0.6.0.1", "v0.5.1", "0.6.0-beta2", "00.4.0",
            "0.-1.2", "0.4.1 beta", "0.4.1 beta0", "0.4.1  beta2", "0.1.999999999999", "0.4.1\n")) {
            assertFalse(invalid, release.newerThan(invalid))
            assertFalse(invalid, release.copy(version = invalid).newerThan("0.1.0"))
        }
        assertFalse(release.copy(version = "0.6.1 beta12").newerThan("0.6.1 beta11"))
    }

    @Test fun onlyAcceptsPublishedStableTagsInThisRepository() {
        fun check(value: String, link: String, draft: Boolean = false, beta: Boolean = false) =
            ModuleRelease.verified(value, link, draft, beta, sequenceOf(name to apk))
        assertEquals(release, check(tag, page))
        assertNull(check(tag, page, draft = true))
        assertNull(check(tag, page, beta = true))
        for (bad in listOf("0.6.0", "v0.6.1beta3", "v0.6.0/../other", "v0.6.0-rc", "v0.6.0%2Fx"))
            assertNull(check(bad, "$base/tag/$bad"))
        for (bad in listOf("$page?next=other", page.replace("qttkx213", "another"), "$base/tag/v0.7.0",
            page.replace("github.com", "github.com.example"), page.replace("https:", "http:")))
            assertNull(check(tag, bad))
    }

    @Test fun onlyOffersTheMatchingOfficialApkOtherwiseKeepsTheVerifiedPage() {
        fun asset(vararg files: Pair<String, String>) =
            ModuleRelease.verified(tag, page, false, false, files.asSequence())
        val pageOnly = release.copy(apkUrl = null)
        assertEquals(pageOnly, asset())
        assertEquals(pageOnly, asset("embedded.apk" to apk, name to "$apk#other",
            name to apk.replace("github.com", "evil.example"),
            name to apk.replace("v0.6.0", "v0.5.1"), name to apk.replace("qttkx213", "another")))
        assertEquals(release, asset("notes" to page, name to apk))
    }

    @Test fun responseIsBoundedEvenWithoutAContentLength() {
        val payload = """{"name":"微键"}"""
        assertEquals(payload, ModuleRelease.readBody(payload.byteInputStream()))
        assertThrows(IOException::class.java) {
            ModuleRelease.readBody(ByteArray(512 * 1024 + 1).inputStream())
        }
    }
}

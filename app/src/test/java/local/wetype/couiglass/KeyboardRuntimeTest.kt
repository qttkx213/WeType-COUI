package local.wetype.couiglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardRuntimeTest {
    private fun reply(pid: Int = 41, version: String? = BuildConfig.VERSION_NAME, active: Boolean? = true,
                      expected: Boolean = HotUpdateBlocker.DEFAULT_ENABLED, stale: Boolean = false) =
        KeyboardRuntime.fromReply(pid, version, active, expected, stale)

    @Test fun hotUpdateBlockingDefaultsOnButHonorsAnExplicitOptOut() {
        assertTrue(HotUpdateBlocker.DEFAULT_ENABLED)
        assertEquals(RuntimeStatus.STALE, reply(active = false).status)
        assertEquals(RuntimeStatus.WORKING, reply(active = false, expected = false).status)
    }

    @Test fun onlyLiveMatchingKeyboardIsWorking() {
        assertEquals(RuntimeStatus.WORKING, reply().status)
        assertTrue(reply().canRestart)
        assertEquals(RuntimeStatus.UNKNOWN, reply(pid = 0).status)
        assertEquals(RuntimeStatus.UNKNOWN, reply(version = null).status)
        assertEquals(RuntimeStatus.UNKNOWN, reply(active = null).status)
    }

    @Test fun changingBackCancelsThePendingRestart() {
        assertTrue(reply(expected = false).canRestart)
        assertEquals(RuntimeStatus.WORKING, reply(expected = true).status)
        assertTrue(reply(version = "older").canRestart)
        assertTrue(reply(stale = true).canRestart)
    }

    @Test fun reenabledWithoutReceiverOffersManualRestartForSelectedKeyboard() {
        val unloaded = KeyboardRuntime.withoutReply(true, 0, false)
        assertEquals(RuntimeStatus.STALE, unloaded.status)
        assertFalse(unloaded.canRestart)
        assertEquals(RuntimeStatus.WAITING, KeyboardRuntime.withoutReply(false, 0, false).status)
        assertEquals(RuntimeStatus.UNKNOWN, KeyboardRuntime.withoutReply(true, 7, false).status)
        assertTrue(KeyboardRuntime.withoutReply(true, 7, true).canRestart)
    }

    @Test fun toastRequiresNewProcessAndCurrentSettings() {
        assertFalse(reply().restarted(41))
        assertFalse(reply(pid = 42, stale = true).restarted(41))
        assertFalse(reply(pid = 42, active = false).restarted(41))
        assertFalse(KeyboardRuntime(RuntimeStatus.WAITING).restarted(41))
        assertTrue(reply(pid = 42).restarted(41))
    }
}

package local.wetype.couiglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardRuntimeTest {
    private fun reply(pid: Int = 41, version: String? = BuildConfig.VERSION_NAME, active: Boolean? = true,
                      expected: Boolean = true, stale: Boolean = false) =
        KeyboardRuntime.fromReply(pid, version, active, expected, stale)

    @Test fun onlyLiveMatchingKeyboardIsWorking() {
        assertEquals(RuntimeStatus.WORKING, reply().status)
        assertFalse(reply().canRestart)
        assertEquals(RuntimeStatus.UNKNOWN, reply(pid = 0).status)
        assertEquals(RuntimeStatus.UNKNOWN, reply(version = null).status)
        assertEquals(RuntimeStatus.UNKNOWN, reply(active = null).status)
    }

    @Test fun changingBackCancelsThePendingRestart() {
        assertTrue(reply(expected = false).canRestart)
        assertFalse(reply(expected = true).canRestart)
        assertTrue(reply(version = "older").canRestart)
        assertTrue(reply(stale = true).canRestart)
    }

    @Test fun toastRequiresNewProcessAndCurrentSettings() {
        assertFalse(reply().restarted(41))
        assertFalse(reply(pid = 42, stale = true).restarted(41))
        assertFalse(reply(pid = 42, active = false).restarted(41))
        assertFalse(KeyboardRuntime(RuntimeStatus.WAITING).restarted(41))
        assertTrue(reply(pid = 42).restarted(41))
    }
}

package local.wetype.couiglass

internal enum class RuntimeStatus { CHECKING, WORKING, WAITING, STALE, RESTARTING, UNKNOWN }

internal data class KeyboardRuntime(val status: RuntimeStatus = RuntimeStatus.CHECKING, val pid: Int = 0) {
    val canRestart get() = pid > 0 && (status == RuntimeStatus.WORKING || status == RuntimeStatus.STALE)
    fun restarted(previous: Int) = status == RuntimeStatus.WORKING && pid > 0 && pid != previous

    companion object {
        // No receiver means the existing IME may have started while the module was disabled.
        // A scoped, selected IME needs a cold start, not an indefinite "waiting" indicator.
        fun withoutReply(selected: Boolean, targetPid: Int, stale: Boolean): KeyboardRuntime = when {
            stale && targetPid > 0 -> KeyboardRuntime(RuntimeStatus.STALE, targetPid)
            targetPid > 0 -> KeyboardRuntime(RuntimeStatus.UNKNOWN, targetPid)
            selected -> KeyboardRuntime(RuntimeStatus.STALE)
            else -> KeyboardRuntime(RuntimeStatus.WAITING)
        }

        fun fromReply(pid: Int, version: String?, activeBlock: Boolean?, expectedBlock: Boolean, stale: Boolean): KeyboardRuntime {
            if (pid <= 0 || version == null || activeBlock == null) return KeyboardRuntime(RuntimeStatus.UNKNOWN)
            val outdated = stale || version != BuildConfig.VERSION_NAME || activeBlock != expectedBlock
            return KeyboardRuntime(if (outdated) RuntimeStatus.STALE else RuntimeStatus.WORKING, pid)
        }
    }
}

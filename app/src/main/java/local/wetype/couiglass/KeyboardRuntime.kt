package local.wetype.couiglass

internal enum class RuntimeStatus { CHECKING, WORKING, WAITING, STALE, RESTARTING, UNKNOWN }

internal data class KeyboardRuntime(val status: RuntimeStatus = RuntimeStatus.CHECKING, val pid: Int = 0) {
    val canRestart get() = status == RuntimeStatus.STALE && pid > 0
    fun restarted(previous: Int) = status == RuntimeStatus.WORKING && pid > 0 && pid != previous

    companion object {
        fun fromReply(pid: Int, version: String?, activeBlock: Boolean?, expectedBlock: Boolean, stale: Boolean): KeyboardRuntime {
            if (pid <= 0 || version == null || activeBlock == null) return KeyboardRuntime(RuntimeStatus.UNKNOWN)
            val outdated = stale || version != BuildConfig.VERSION_NAME || activeBlock != expectedBlock
            return KeyboardRuntime(if (outdated) RuntimeStatus.STALE else RuntimeStatus.WORKING, pid)
        }
    }
}

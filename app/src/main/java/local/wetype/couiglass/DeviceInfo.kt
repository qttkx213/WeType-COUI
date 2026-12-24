package local.wetype.couiglass

import android.os.Build
import java.io.IOException

internal data class DeviceInfo(val model: String, val colorOS: String) {
    companion object {
        fun read(): DeviceInfo = DeviceInfo(
            modelName(Build.MANUFACTURER, Build.MODEL),
            colorOS(Build.DISPLAY) { key ->
                try {
                    ProcessBuilder("/system/bin/getprop", key).start().inputStream.bufferedReader().use { it.readLine().orEmpty() }
                } catch (_: IOException) { "" } catch (_: SecurityException) { "" }
            },
        )

        fun modelName(manufacturer: String, model: String): String {
            val name = model.trim().takeUnless { it.equals("unknown", true) }.orEmpty()
            if (name.isEmpty() || manufacturer.equals("unknown", true) || name.startsWith(manufacturer, true)) return name
            return "$manufacturer $name".trim()
        }

        // The compatibility level (e.g. V17.0.0) can lag the public release (17.0.2).
        fun colorOS(build: String, get: (String) -> String): String {
            fun property(key: String) = get("ro.build.version.$key").trim().removePrefix("V").removePrefix("v")
            val display = property("oplusrom.display").ifBlank { property("opporom.display") }
            if (display.isNotBlank()) return display
            val base = property("oplusrom").ifBlank { property("opporom") }
            if (base.isBlank()) return ""
            // E.g. MODEL123_17.0.2.301(CN01); never infer ColorOS from an unrelated ROM's build ID.
            val release = Regex("_(\\d+\\.\\d+\\.\\d+)\\.\\d+\\(").find(build)?.groupValues?.get(1)
            return release?.takeIf { it.substringBefore('.') == base.substringBefore('.') } ?: base
        }
    }
}

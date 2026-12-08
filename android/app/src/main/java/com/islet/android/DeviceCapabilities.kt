package com.islet.android

import android.os.Build

/**
 * Works out whether this phone already shows an island / capsule at the top of its screen.
 *
 * Android has no API for that, so the makers' own software is read instead. Where one exists,
 * Islet leaves its overlay off: two islands on top of each other look like a bug.
 */
object DeviceCapabilities {

    /** [label] names the maker's island, and [summary] is the sentence shown in Settings. */
    data class IslandSupport(val native: Boolean, val label: String, val summary: String)

    private val island: IslandSupport by lazy { detect() }

    fun islandSupport(): IslandSupport = island

    private fun detect(): IslandSupport {
        val device = listOf(Build.MANUFACTURER, Build.MODEL)
            .filter { !it.isNullOrBlank() }
            .joinToString(" ")
            .ifBlank { "This phone" }

        nativeIsland()?.let { name ->
            return IslandSupport(
                native = true,
                label = name,
                summary = "$device already has its own island ($name). Islet's island stays off there, so you never see two."
            )
        }
        return IslandSupport(
            native = false,
            label = "Islet",
            summary = "$device has no island of its own. Islet draws one at the top centre of the screen while music plays."
        )
    }

    /** The maker's own island, if this phone has one, or null. */
    private fun nativeIsland(): String? {
        // Xiaomi, Redmi and POCO: HyperOS 2 and newer
        val hyperOs = prop("ro.mi.os.version.name").ifBlank { prop("ro.mi.os.version.code") }
        if (hyperOs.isNotBlank() && major(hyperOs) >= 2) return "HyperOS ${major(hyperOs)}"

        // Honor: MagicOS 9 and newer (Magic Capsule)
        val magicOs = prop("ro.build.version.magic")
        if (magicOs.isNotBlank() && major(magicOs) >= 9) return "MagicOS ${major(magicOs)}"

        // OPPO, OnePlus and realme: ColorOS / OxygenOS 15 and newer (Live Alerts)
        val colorOs = prop("ro.build.version.oplusrom")
        if (colorOs.isNotBlank() && major(colorOs) >= 15) return "ColorOS ${major(colorOs)}"

        // Huawei: HarmonyOS 5 and newer (Live Window)
        val harmony = prop("ro.build.version.harmony")
        if (harmony.isNotBlank() && major(harmony) >= 5) return "HarmonyOS ${major(harmony)}"

        return null
    }

    /** The first number in a version name, so "OS2.0.7.0" reads as 2. */
    private fun major(version: String): Int =
        Regex("\\d+").find(version)?.value?.toIntOrNull() ?: 0

    /** Build properties are hidden, so this reads them through reflection and gives up quietly. */
    private fun prop(name: String): String = runCatching {
        val clazz = Class.forName("android.os.SystemProperties")
        val get = clazz.getMethod("get", String::class.java, String::class.java)
        (get.invoke(null, name, "") as? String).orEmpty()
    }.getOrDefault("")
}

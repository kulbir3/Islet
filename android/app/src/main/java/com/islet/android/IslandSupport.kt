package com.islet.android

import android.content.Context
import android.os.Build

/** When Islet's own island is allowed to show. */
enum class IslandMode(val label: String) {
    /** Only on phones that don't have an island of their own. */
    AUTO("Automatic"),

    /** Even on phones that do. */
    ALWAYS("Always show")
}

/**
 * Works out whether this phone already has a Dynamic Island of its own, so Islet doesn't draw a
 * second one on top of it.
 *
 * Android has no official way to ask that, so this goes by the phone maker and the version of its
 * system. It is a best guess, which is why Settings lets you override it.
 */
object IslandSupport {
    data class Detection(val hasNativeIsland: Boolean, val systemName: String, val explanation: String)

    /** The system properties the guess is based on. */
    val PROPERTY_KEYS = listOf(
        "ro.mi.os.version.name",        // Xiaomi HyperOS
        "ro.build.version.oplusrom",    // ColorOS, realme UI, OxygenOS
        "ro.vivo.os.version",           // OriginOS, Funtouch OS
        "ro.build.version.magic"        // Honor MagicOS
    )

    /** The guess, from the phone maker and its system properties. No Android classes needed, so it can be tested. */
    fun evaluate(brand: String, manufacturer: String, props: Map<String, String>): Detection {
        val maker = "$brand $manufacturer".lowercase()
        fun major(key: String): Int? = props[key]?.let { Regex("(\\d+)").find(it)?.value?.toIntOrNull() }

        return when {
            listOf("xiaomi", "redmi", "poco").any { it in maker } -> {
                val version = major("ro.mi.os.version.name")
                when {
                    version != null && version >= 3 -> native("HyperOS $version", "Super Island")
                    version != null -> none("HyperOS $version")
                    else -> none("Xiaomi")
                }
            }
            listOf("oppo", "realme", "oneplus").any { it in maker } -> {
                val version = major("ro.build.version.oplusrom")
                val name = if ("oneplus" in maker) "OxygenOS" else if ("realme" in maker) "realme UI" else "ColorOS"
                if (version != null && version >= 14) native("$name $version", "Fluid Cloud") else none(name)
            }
            listOf("vivo", "iqoo").any { it in maker } -> {
                val version = major("ro.vivo.os.version")
                if (version != null && version >= 15) native("OriginOS $version", "Atomic Island") else none("vivo")
            }
            "honor" in maker -> {
                val version = major("ro.build.version.magic")
                if (version != null && version >= 8) native("MagicOS $version", "Magic Capsule") else none("Honor")
            }
            else -> none(brand.replaceFirstChar { it.uppercase() })
        }
    }

    private fun native(system: String, feature: String) =
        Detection(true, system, "This phone ($system) has its own island, called $feature, so Islet's stays off in Automatic mode.")

    private fun none(system: String) =
        Detection(false, system, "This phone ($system) has no built-in island, so Islet adds one.")

    @Volatile
    private var cached: Detection? = null

    /** The guess for this phone. Reads a few system properties the first time, so call it off the main thread once at start. */
    fun detect(): Detection {
        cached?.let { return it }
        val props = PROPERTY_KEYS.associateWith { readProperty(it) }.filterValues { it.isNotBlank() }
        return evaluate(Build.BRAND, Build.MANUFACTURER, props).also { cached = it }
    }

    /** True when the island should be on screen now: it is switched on, and either forced or this phone has none. */
    fun shouldShow(context: Context): Boolean {
        if (!Prefs.enabled(context)) return false
        return when (Prefs.mode(context)) {
            IslandMode.ALWAYS -> true
            IslandMode.AUTO -> !detect().hasNativeIsland
        }
    }

    private fun readProperty(key: String): String = try {
        val process = Runtime.getRuntime().exec(arrayOf("getprop", key))
        try {
            process.inputStream.bufferedReader().use { it.readLine().orEmpty().trim() }
        } finally {
            process.destroy()
        }
    } catch (e: Exception) {
        ""
    }
}

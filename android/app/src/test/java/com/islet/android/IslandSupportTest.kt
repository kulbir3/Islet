package com.islet.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phones with their own island, and phones without: Islet adds its island only to the second kind. */
class IslandSupportTest {
    private fun detect(brand: String, manufacturer: String = brand, vararg props: Pair<String, String>) =
        IslandSupport.evaluate(brand, manufacturer, props.toMap())

    // ----- phones that have their own island

    @Test fun xiaomiWithHyperOs3HasOne() {
        val d = detect("Xiaomi", "Xiaomi", "ro.mi.os.version.name" to "OS3.0.4.0.WNCMIXM")
        assertTrue(d.hasNativeIsland)
        assertEquals("HyperOS 3", d.systemName)
    }

    @Test fun pocoAndRedmiCountAsXiaomi() {
        assertTrue(detect("POCO", "Xiaomi", "ro.mi.os.version.name" to "OS3.0.1").hasNativeIsland)
        assertTrue(detect("Redmi", "Xiaomi", "ro.mi.os.version.name" to "OS3.0.1").hasNativeIsland)
    }

    @Test fun realmeAndOnePlusOnColorOs14HaveOne() {
        assertTrue(detect("realme", "realme", "ro.build.version.oplusrom" to "V14.0.0").hasNativeIsland)
        assertTrue(detect("OnePlus", "OnePlus", "ro.build.version.oplusrom" to "V15.0.0").hasNativeIsland)
        assertTrue(detect("OPPO", "OPPO", "ro.build.version.oplusrom" to "V14.1.0").hasNativeIsland)
    }

    @Test fun vivoOnVersion15HasOne() {
        assertTrue(detect("vivo", "vivo", "ro.vivo.os.version" to "15.0").hasNativeIsland)
        assertTrue(detect("iQOO", "vivo", "ro.vivo.os.version" to "15.0").hasNativeIsland)
    }

    @Test fun honorOnMagicOs8HasOne() {
        assertTrue(detect("HONOR", "HONOR", "ro.build.version.magic" to "MagicOS 8.0.0").hasNativeIsland)
    }

    // ----- phones that don't: Islet's island is used

    @Test fun olderSystemsDoNotHaveOne() {
        assertFalse(detect("Xiaomi", "Xiaomi", "ro.mi.os.version.name" to "OS2.0.3").hasNativeIsland)
        assertFalse(detect("realme", "realme", "ro.build.version.oplusrom" to "V13.1.0").hasNativeIsland)
        assertFalse(detect("vivo", "vivo", "ro.vivo.os.version" to "14.0").hasNativeIsland)
        assertFalse(detect("HONOR", "HONOR", "ro.build.version.magic" to "MagicOS 7.2").hasNativeIsland)
    }

    @Test fun makersWithoutAnIslandDoNotHaveOne() {
        assertFalse(detect("samsung", "samsung").hasNativeIsland)
        assertFalse(detect("google", "Google").hasNativeIsland)
        assertFalse(detect("motorola", "motorola").hasNativeIsland)
        assertFalse(detect("nothing", "Nothing").hasNativeIsland)
    }

    @Test fun anUnreadableVersionMeansNoIsland() {
        // If the version can't be read, Islet's island is used rather than none at all
        assertFalse(detect("Xiaomi", "Xiaomi").hasNativeIsland)
        assertFalse(detect("realme", "realme", "ro.build.version.oplusrom" to "").hasNativeIsland)
    }

    @Test fun theExplanationNamesThePhoneAndWhatHappens() {
        val has = detect("Xiaomi", "Xiaomi", "ro.mi.os.version.name" to "OS3.0.4")
        assertTrue(has.explanation.contains("HyperOS 3"))
        assertTrue(has.explanation.contains("stays off"))
        val none = detect("samsung", "samsung")
        assertTrue(none.explanation.contains("adds one"))
    }
}

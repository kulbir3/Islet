package com.islet.android

/** The same look choices as Islet on the PC. */
enum class IslandTheme(val label: String) {
    /** Plain black. */
    MIDNIGHT("Midnight"),

    /** Dark grey. */
    GRAPHITE("Graphite"),

    /** Dark, tinted by the cover. */
    ALBUM_TINT("Album tint"),

    /** Frosted glass: see-through, lighter at the top, faintly tinted by the cover, with a lit edge. */
    GLASS("Glass")
}

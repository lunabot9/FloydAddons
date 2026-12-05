package gg.floyd.clickgui

/** Plain immutable values keep preset resolution independent of either UI framework. */
data class FloydUiPalette(val colors: Map<String, Int>) {
    operator fun get(name: String): Int = colors.getValue(name)

    companion object {
        const val DEFAULT_PRESET = "Midnight Silver"

        val roles = linkedMapOf(
            "Accent" to "Buttons, enabled controls, and selected categories.",
            "Page Background" to "Main settings page background.",
            "Sidebar Background" to "Category navigation background.",
            "Hover Background" to "Hovered navigation entries and search fields.",
            "Card Background" to "Settings cards and grouped rows.",
            "Control Background" to "Input controls and compact options.",
            "Popup Background" to "Dropdown menus and color picker surfaces.",
            "Border" to "Outer frame and control outlines.",
            "Primary Text" to "Titles, settings names, and normal text.",
            "Secondary Text" to "Descriptions and quieter labels.",
            "Accent Text" to "Text on selected categories and accent buttons.",
            "Control Thumb" to "Slider handles and switch thumbs.",
            "Control Track" to "Slider rails and inactive switches.",
            "Divider" to "The full-height divider between navigation and settings.",
            "Wordmark" to "The FLOYD title at the top of the sidebar.",
            "Shadow" to "Shadows used by popup menus and controls.",
        )

        private fun palette(vararg values: Long): FloydUiPalette {
            require(values.size == roles.size)
            return FloydUiPalette(roles.keys.zip(values.map { it.toInt() }).toMap())
        }

        // Golden Amber is byte-for-byte the original warm Floyd menu palette.
        val presets: Map<String, FloydUiPalette> = linkedMapOf(
            "Midnight Silver" to palette(0xFFCBD5E1, 0xFF181C23, 0xFF12161C, 0xFF303844, 0xFF242B35,
                0xFF2B3340, 0xFF303947, 0xFF525F70, 0xFFF1F5F9, 0xFFAAB6C5, 0xFF182230, 0xFFF8FAFC, 0xFF64748B, 0xFF525F70, 0xFFCBD5E1, 0xFF000000),
            "Golden Amber" to palette(0xFFFFB84D, 0xFF201911, 0xFF1A1510, 0xFF362A1C, 0xFF2A2115,
                0xFF2D251A, 0xFF33281B, 0xFF62503A, 0xFFF4ECDD, 0xFFB9AA95, 0xFF1B1408, 0xFFFFF3DA, 0xFF74624C, 0xFF62503A, 0xFFFFB84D, 0xFF000000),
            "Nebula Violet" to palette(0xFFB9A0FF, 0xFF191322, 0xFF14101C, 0xFF302340, 0xFF241B31,
                0xFF2B2039, 0xFF30223F, 0xFF584369, 0xFFF2EBFF, 0xFFB8A8CA, 0xFF1F1232, 0xFFF3EBFF, 0xFF67537B, 0xFF584369, 0xFFB9A0FF, 0xFF000000),
            "Glacier Blue" to palette(0xFF73CAFF, 0xFF111C26, 0xFF0D161F, 0xFF203849, 0xFF192B39,
                0xFF1D3242, 0xFF20394A, 0xFF3D6075, 0xFFE6F4FF, 0xFF9FB8CA, 0xFF082436, 0xFFE8F8FF, 0xFF4D6E83, 0xFF3D6075, 0xFF73CAFF, 0xFF000000),
            "Emerald Grove" to palette(0xFF71D6AA, 0xFF131E1A, 0xFF101914, 0xFF233B2F, 0xFF1B2D24,
                0xFF21352B, 0xFF263D31, 0xFF426751, 0xFFECF8EF, 0xFFA4BFAA, 0xFF0C2A1C, 0xFFE9FFF1, 0xFF55775F, 0xFF426751, 0xFF71D6AA, 0xFF000000),
            "Rose Quartz" to palette(0xFFF2A3BD, 0xFF22161C, 0xFF1B1217, 0xFF412A34, 0xFF312129,
                0xFF392630, 0xFF412B35, 0xFF734B5B, 0xFFFFEDF3, 0xFFC6A6B2, 0xFF35121F, 0xFFFFEFF4, 0xFF846171, 0xFF734B5B, 0xFFF2A3BD, 0xFF000000),
            // Append presets so existing saved selector indices retain their meaning.
            "Obsidian" to palette(0xFFB8BEC8, 0xFF090A0C, 0xFF060708, 0xFF202328, 0xFF121417,
                0xFF191C20, 0xFF1D2025, 0xFF41464F, 0xFFEEF0F3, 0xFFA0A6B0, 0xFF111419, 0xFFE4E7EC, 0xFF505762, 0xFF41464F, 0xFFB8BEC8, 0xFF000000),
            "Espresso" to palette(0xFFE29263, 0xFF130E0C, 0xFF090706, 0xFF39271E, 0xFF211713,
                0xFF2C1E17, 0xFF32221B, 0xFF70503C, 0xFFF5EBDF, 0xFFC1AA94, 0xFF241108, 0xFFFFE0C7, 0xFF7B5940, 0xFF4F3528, 0xFFE29263, 0xFF000000),
            "Petrol" to palette(0xFF19D3C5, 0xFF071413, 0xFF040B0C, 0xFF123936, 0xFF0C2423,
                0xFF10302E, 0xFF153431, 0xFF28665F, 0xFFE3FAF6, 0xFF91BFB8, 0xFF032522, 0xFFBEFFF3, 0xFF376F68, 0xFF234C49, 0xFF19D3C5, 0xFF000000),
            "Ember" to palette(0xFFFF6547, 0xFF120D0E, 0xFF080708, 0xFF38201E, 0xFF211618,
                0xFF2C1B1D, 0xFF332023, 0xFF75413A, 0xFFFFEEE9, 0xFFC8A49D, 0xFF290A05, 0xFFFFD2C6, 0xFF824B42, 0xFF502A26, 0xFFFF6547, 0xFF000000),
            "Acid Night" to palette(0xFFC7EB35, 0xFF11130A, 0xFF080A05, 0xFF2D3517, 0xFF1D2211,
                0xFF262D15, 0xFF2B311A, 0xFF596534, 0xFFF0F4DE, 0xFFB1BB8D, 0xFF1A2103, 0xFFF0FFAF, 0xFF67763C, 0xFF3F491F, 0xFFC7EB35, 0xFF000000),
            "Cobalt Ink" to palette(0xFF527BFF, 0xFF090D1B, 0xFF050710, 0xFF1C2854, 0xFF111A34,
                0xFF172243, 0xFF1C294C, 0xFF3E528C, 0xFFEAF0FF, 0xFFA5B4D7, 0xFF030917, 0xFFD6E2FF, 0xFF4C629F, 0xFF293966, 0xFF7898FF, 0xFF000000),
        )

        val default: FloydUiPalette get() = presets.getValue(DEFAULT_PRESET)
    }
}

package gg.floyd.utils.platform

/** Floyd's menu logic uses left=0, right=1, middle=2; SDL's native buttons start at 1. */
object MouseButtons {
    fun legacy(button: Int): Int {
        //? if >=26.3 {
        /*return when (button) { 1 -> 0; 3 -> 1; 2 -> 2; else -> button - 1 }
        *///?} else {
        return button
        //?}
    }
    fun native(button: Int): Int {
        //? if >=26.3 {
        /*return when (button) { 0 -> 1; 1 -> 3; 2 -> 2; else -> button + 1 }
        *///?} else {
        return button
        //?}
    }
}

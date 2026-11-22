package cn.izis.izisbridge

import android.graphics.Color

internal class SmartPalette(dark: Boolean) {
    private fun ink(night: String, day: String) = Color.parseColor(if (darkMode) night else day)
    private val darkMode = dark
    val background = ink("#111920", "#F1F5F0")
    val surface = ink("#1A252E", "#FCFDF9")
    val border = ink("#34434D", "#9BAEA5")
    val text = ink("#EDF3F4", "#1D2E29")
    val muted = ink("#AABDC5", "#435F55")
    val jade = ink("#9AD9CD", "#1D6857")
    val onJade = ink("#132724", "#FFFFFF")
    val jadeSurface = ink("#15332F", "#E0F0E8")
    val warning = ink("#F2C48A", "#754420")
    val warningSurface = ink("#2C2522", "#FFF3E1")
    val danger = ink("#F0A9A3", "#8F3439")
    val dangerSurface = ink("#261E24", "#FCEBE8")
}

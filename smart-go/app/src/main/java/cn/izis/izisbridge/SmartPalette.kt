package cn.izis.izisbridge

import android.graphics.Color

internal class SmartPalette(dark: Boolean) {
    private fun ink(night: String, day: String) = Color.parseColor(if (darkMode) night else day)
    private val darkMode = dark
    val background = ink("#151D1C", "#F6F2E9")
    val surface = ink("#202C29", "#FFFCF5")
    val border = ink("#45544F", "#9BAEA5")
    val text = ink("#EDF3F4", "#1D2E29")
    val muted = ink("#BBC8C0", "#435F55")
    val jade = ink("#9CD8B8", "#245D44")
    val onJade = ink("#132724", "#FFFFFF")
    val jadeSurface = ink("#15332F", "#DAECDB")
    val warning = ink("#F2C48A", "#754420")
    val warningSurface = ink("#2C2522", "#FFF3E1")
    val danger = ink("#F0A9A3", "#8F3439")
    val dangerSurface = ink("#261E24", "#FCEBE8")
}

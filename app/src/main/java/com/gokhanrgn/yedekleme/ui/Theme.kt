package com.gokhanrgn.yedekleme.ui

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.gokhanrgn.yedekleme.data.Category

private val Light = lightColorScheme(
    primary = Color(0xFF3D5AFE), onPrimary = Color.White,
    primaryContainer = Color(0xFFDFE0FF), onPrimaryContainer = Color(0xFF000F5C),
    secondaryContainer = Color(0xFFE1E2F9), background = Color(0xFFF8F8FF), surface = Color(0xFFF8F8FF)
)
private val Dark = darkColorScheme(
    primary = Color(0xFFBBC3FF), onPrimary = Color(0xFF001D93),
    primaryContainer = Color(0xFF1F3BDB), onPrimaryContainer = Color(0xFFDFE0FF),
    secondaryContainer = Color(0xFF424659), background = Color(0xFF111218), surface = Color(0xFF111218)
)

@Composable
fun AppTheme(mode: Int, dynamic: Boolean, content: @Composable () -> Unit) {
    val dark = when (mode) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    val context = LocalContext.current
    val colors = when {
        dynamic && Build.VERSION.SDK_INT >= 31 ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> Dark
        else -> Light
    }
    val view = LocalView.current
    SideEffect {
        (view.context as? Activity)?.window?.let { window ->
            val bars = WindowCompat.getInsetsController(window, view)
            bars.isAppearanceLightStatusBars = !dark
            bars.isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(colorScheme = colors, content = content)
}

val Category.icon: ImageVector
    get() = when (this) {
        Category.CONTACTS -> Icons.Rounded.Contacts
        Category.SMS -> Icons.AutoMirrored.Rounded.Message
        Category.CALLS -> Icons.Rounded.Call
        Category.CALENDAR -> Icons.Rounded.CalendarMonth
        Category.PHOTOS -> Icons.Rounded.PhotoLibrary
        Category.APPS -> Icons.Rounded.Apps
    }

val Category.color: Color
    get() = when (this) {
        Category.CONTACTS -> Color(0xFF3D5AFE)
        Category.SMS -> Color(0xFF00A86B)
        Category.CALLS -> Color(0xFFF59E0B)
        Category.CALENDAR -> Color(0xFFE5484D)
        Category.PHOTOS -> Color(0xFF8E4EC6)
        Category.APPS -> Color(0xFF0EA5C6)
    }

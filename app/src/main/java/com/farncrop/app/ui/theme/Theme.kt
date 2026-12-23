package com.farncrop.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp

val FarmGreen = Color(0xFF2E7D32)
val WarnYellow = Color(0xFFF9A825)
val AlertRed = Color(0xFFC62828)

private val colors = lightColorScheme(
    primary = FarmGreen,
    onPrimary = Color.White,
    secondary = Color(0xFF6D4C41),
    background = Color(0xFFFAFAF5),
    surface = Color.White,
    error = AlertRed,
)

// Larger text than normal: easier to read outdoors in bright sun.
private val base = Typography()
private val typography = Typography(
    headlineLarge = base.headlineLarge.copy(fontSize = 34.sp),
    headlineMedium = base.headlineMedium.copy(fontSize = 28.sp),
    titleLarge = base.titleLarge.copy(fontSize = 24.sp),
    bodyLarge = base.bodyLarge.copy(fontSize = 18.sp),
    labelLarge = base.labelLarge.copy(fontSize = 18.sp),
)

@Composable
fun FarnCropTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}

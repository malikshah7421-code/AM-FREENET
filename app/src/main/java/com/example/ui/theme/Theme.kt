package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme =
  lightColorScheme(
    primary = BrandCobalt,
    onPrimary = Color.White,
    primaryContainer = BrandCobaltContainer,
    onPrimaryContainer = BrandOnCobaltContainer,
    secondary = BrandCyan,
    onSecondary = Color.White,
    secondaryContainer = BrandCyanContainer,
    onSecondaryContainer = BrandOnCobaltContainer,
    tertiary = BrandViolet,
    onTertiary = Color.White,
    tertiaryContainer = BrandVioletContainer,
    onTertiaryContainer = BrandOnCobaltContainer,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    error = StatusCrimson,
    onError = Color.White,
  )

private val DarkColorScheme =
  darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkBackground,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = AccentVividCyan,
    onSecondary = DarkBackground,
    secondaryContainer = Color(0xFF0E3A4D),
    onSecondaryContainer = Color(0xFFCFFAFE),
    tertiary = AccentRoyalViolet,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFF2E1065),
    onTertiaryContainer = Color(0xFFEDE9FE),
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    error = StatusCrimson,
    onError = Color.White,
  )

val AmFreenetShapes =
  Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(26.dp),
  )

@Composable
fun AmFreenetTheme(
  darkTheme: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography,
    shapes = AmFreenetShapes,
    content = content,
  )
}

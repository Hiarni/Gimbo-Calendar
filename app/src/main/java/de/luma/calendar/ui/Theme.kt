package de.luma.calendar.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.*
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.core.view.WindowCompat
import de.luma.calendar.model.AppSettings
import de.luma.calendar.model.ThemeMode

val Inter = androidx.compose.ui.text.font.FontFamily(
    androidx.compose.ui.text.font.Font(de.luma.calendar.R.font.inter_regular, FontWeight.Normal),
    androidx.compose.ui.text.font.Font(de.luma.calendar.R.font.inter_medium, FontWeight.Medium),
    androidx.compose.ui.text.font.Font(de.luma.calendar.R.font.inter_semibold, FontWeight.SemiBold),
    androidx.compose.ui.text.font.Font(de.luma.calendar.R.font.inter_semibold, FontWeight.Bold),
)

@Composable
fun GimboTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = when (settings.theme) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val scheme = (if (settings.dynamicColor && android.os.Build.VERSION.SDK_INT >= 31) (if (dark) androidx.compose.material3.dynamicDarkColorScheme(context) else androidx.compose.material3.dynamicLightColorScheme(context).let { it.copy(background = it.surfaceContainer, surface = it.surfaceContainer, surfaceContainerLow = it.surfaceContainerLowest, surfaceContainer = it.surfaceContainerLowest, surfaceContainerHigh = it.surfaceContainerLow) }) else lumaColorScheme(settings, dark)).let { if (dark && settings.pureBlack) it.copy(background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF0B0B0D), surfaceContainer = Color(0xFF121215), surfaceContainerHigh = Color(0xFF19191D), surfaceContainerHighest = Color(0xFF212126)) else it }
    val activity = LocalActivity.current
    SideEffect {
        activity?.let {
            WindowCompat.getInsetsController(it.window, it.window.decorView).apply {
                isAppearanceLightStatusBars = scheme.background.luminance() > .5f
                isAppearanceLightNavigationBars = scheme.background.luminance() > .5f
            }
        }
    }
    val type=Typography().let { base -> Typography(
        displayLarge = base.displayLarge.copy(fontFamily = Inter), displayMedium = base.displayMedium.copy(fontFamily = Inter), displaySmall = base.displaySmall.copy(fontFamily = Inter),
        headlineLarge = base.headlineLarge.copy(fontFamily = Inter), headlineMedium = base.headlineMedium.copy(fontFamily = Inter), headlineSmall = base.headlineSmall.copy(fontFamily = Inter),
        titleLarge = base.titleLarge.copy(fontFamily = Inter), titleMedium = base.titleMedium.copy(fontFamily = Inter), titleSmall = base.titleSmall.copy(fontFamily = Inter),
        bodyLarge = base.bodyLarge.copy(fontFamily = Inter), bodyMedium = base.bodyMedium.copy(fontFamily = Inter), bodySmall = base.bodySmall.copy(fontFamily = Inter),
        labelLarge = base.labelLarge.copy(fontFamily = Inter), labelMedium = base.labelMedium.copy(fontFamily = Inter), labelSmall = base.labelSmall.copy(fontFamily = Inter)) }
    MaterialTheme(colorScheme=scheme,shapes=Shapes(extraSmall=RoundedCornerShape(8.dp),small=RoundedCornerShape(14.dp),medium=RoundedCornerShape(22.dp),large=RoundedCornerShape(28.dp),extraLarge=RoundedCornerShape(32.dp)),
        typography=type.copy(titleLarge=type.titleLarge.copy(fontWeight=FontWeight.SemiBold,letterSpacing=(-.3).sp),titleMedium=type.titleMedium.copy(letterSpacing=(-.2).sp),headlineSmall=type.headlineSmall.copy(fontWeight=FontWeight.SemiBold,letterSpacing=(-.4).sp),labelLarge=type.labelLarge.copy(letterSpacing=.1.sp)),content={ val density = androidx.compose.ui.platform.LocalDensity.current; androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density * settings.uiScale, density.fontScale), content = content) })
}

private fun shifted(color: Int, degrees: Float, saturation: Float): Int {
    val hsl = FloatArray(3); androidx.core.graphics.ColorUtils.colorToHSL(color, hsl)
    hsl[0] = (hsl[0] + degrees + 360f) % 360f; hsl[1] = (hsl[1] * saturation).coerceIn(0f, 1f)
    return androidx.core.graphics.ColorUtils.HSLToColor(hsl)
}

internal fun deepAccent(color: Int) = shifted(color or 0xFF000000.toInt(), 0f, 1.3f)

fun lumaColorScheme(settings: AppSettings, dark: Boolean): androidx.compose.material3.ColorScheme {
    val background = if (dark) 0xFF121216.toInt() else 0xFFECEFF3.toInt()
    val accentInt = readableAccent(if (dark) settings.accent.toInt() else deepAccent(settings.accent.toInt()), background)
    fun tone(base: Long, amount: Float = if (dark) .035f else .03f) = Color(androidx.core.graphics.ColorUtils.blendARGB(base.toInt(), accentInt, amount) or 0xFF000000.toInt())
    fun role(color: Int): Triple<Color, Color, Pair<Color, Color>> {
        val readable = readableAccent(color, background)
        val container = androidx.core.graphics.ColorUtils.blendARGB(if (dark) background else 0xFFFFFFFF.toInt(), readable, if (dark) .2f else .22f) or 0xFF000000.toInt()
        return Triple(Color(readable), Color(textOnAccent(readable)), Color(container) to Color(readableAccent(readable, container)))
    }
    val (primary, onPrimary, primaryBox) = role(accentInt)
    val (secondary, onSecondary, secondaryBox) = if (dark) role(shifted(accentInt, -28f, .65f)) else role(accentInt)
    val (tertiary, onTertiary, tertiaryBox) = role(shifted(accentInt, 42f, .9f))
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary, onPrimary = onPrimary, primaryContainer = primaryBox.first, onPrimaryContainer = primaryBox.second,
        secondary = secondary, onSecondary = onSecondary, secondaryContainer = secondaryBox.first, onSecondaryContainer = secondaryBox.second,
        tertiary = tertiary, onTertiary = onTertiary, tertiaryContainer = tertiaryBox.first, onTertiaryContainer = tertiaryBox.second,
        background = Color(background), onBackground = if (dark) Color(0xFFF4F4FA) else Color(0xFF14181F),
        surface = Color(background), onSurface = if (dark) Color(0xFFF4F4FA) else Color(0xFF14181F),
        surfaceVariant = tone(if (dark) 0xFF30303A else 0xFFE1E6EC),
        onSurfaceVariant = if (dark) Color(0xFFBBBAC7) else Color(0xFF465060),
        surfaceDim = tone(if (dark) 0xFF0D0D11 else 0xFFDFE4EA),
        surfaceBright = if (dark) tone(0xFF36363E) else Color.White,
        surfaceContainerLowest = if (dark) Color(0xFF0D0D11) else Color.White,
        surfaceContainerLow = if (dark) tone(0xFF18181E) else Color.White,
        surfaceContainer = if (dark) tone(0xFF1E1E25) else Color.White,
        surfaceContainerHigh = if (dark) tone(0xFF26262E) else Color(0xFFF7F9FB),
        surfaceContainerHighest = tone(if (dark) 0xFF31313B else 0xFFE4E9EF),
        surfaceTint = primary,
        outline = if (dark) Color(0xFF8D8C9B) else Color(0xFF727C8A),
        outlineVariant = tone(if (dark) 0xFF3B3B46 else 0xFFCBD2DB),
        inverseSurface = if (dark) Color(0xFFE8E7EF) else Color(0xFF25252D),
        inverseOnSurface = if (dark) Color(0xFF20202A) else Color(0xFFF4F4FA),
        inversePrimary = Color(readableAccent(accentInt, if (dark) 0xFFE8E7EF.toInt() else 0xFF25252D.toInt())),
    )
}

internal val FieldDialog = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
internal fun fieldDialogUnless(changed: Boolean) = androidx.compose.ui.window.DialogProperties(dismissOnBackPress = !changed, dismissOnClickOutside = !changed, usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
internal val SecureFieldDialog = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, securePolicy = androidx.compose.ui.window.SecureFlagPolicy.SecureOn)

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun InputDialog(onDismissRequest: () -> Unit, title: @Composable () -> Unit, text: @Composable () -> Unit, confirmButton: @Composable () -> Unit, dismissButton: @Composable (() -> Unit)? = null,
    properties: androidx.compose.ui.window.DialogProperties = FieldDialog) {
    val low = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480
    BasicAlertDialog(onDismissRequest, Modifier.safeDrawingPadding().padding(horizontal = 24.dp).widthIn(max = 560.dp), properties) {
        InputDialogBody(low && WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0, title, text, confirmButton, dismissButton)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun InputDialogBody(tight: Boolean, title: @Composable () -> Unit, text: @Composable () -> Unit, confirmButton: @Composable () -> Unit, dismissButton: @Composable (() -> Unit)?) {
    val scheme = MaterialTheme.colorScheme; val type = MaterialTheme.typography
    val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
    val turned = if (direction == androidx.compose.ui.unit.LayoutDirection.Ltr) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr
    Surface(Modifier.padding(vertical = if (tight) 4.dp else 24.dp), shape = AlertDialogDefaults.shape, color = AlertDialogDefaults.containerColor, tonalElevation = AlertDialogDefaults.TonalElevation) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = if (tight) 4.dp else 24.dp)) {
            if (!tight) CompositionLocalProvider(LocalContentColor provides scheme.onSurface) { ProvideTextStyle(type.headlineSmall) { Box(Modifier.padding(bottom = 16.dp)) { title() } } }
            CompositionLocalProvider(LocalContentColor provides scheme.onSurfaceVariant) { ProvideTextStyle(type.bodyMedium) { Box(Modifier.weight(1f, fill = false).padding(bottom = if (tight) 0.dp else 24.dp)) { text() } } }
            CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides turned) {
                FlowRow(Modifier.align(androidx.compose.ui.Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(if (tight) 0.dp else 4.dp)) {
                    CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides direction) { confirmButton(); dismissButton?.invoke() }
                }
            }
        }
    }
}

package com.example.core.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.example.domain.model.AppLanguage

val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.ARABIC }

/**
 * Provides runtime bilingual Arabic (RTL) / English (LTR) string lookup and automatic
 * LayoutDirection switching so UI flips smoothly with zero restart required.
 */
@Composable
fun ProvideAppLocale(
    language: AppLanguage,
    content: @Composable () -> Unit
) {
    val direction = if (language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(
        LocalAppLanguage provides language,
        LocalLayoutDirection provides direction,
        content = content
    )
}

@Composable
fun tr(ar: String, en: String): String {
    return if (LocalAppLanguage.current == AppLanguage.ARABIC) ar else en
}

fun trStatic(language: AppLanguage, ar: String, en: String): String {
    return if (language == AppLanguage.ARABIC) ar else en
}

package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Brightness4
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.StudioProfile
import com.example.ui.components.StudioSectionHeader
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.AppThemeStyle
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalStudioTheme

@Composable
internal fun AppearanceThemeSubScreen(
    profile: StudioProfile,
    themeStyle: AppThemeStyle,
    themeMode: AppThemeMode,
    onThemeStyleChange: (AppThemeStyle) -> Unit,
    onThemeModeChange: (AppThemeMode) -> Unit,
    appLanguage: AppLanguage = AppLanguage.ARABIC,
    onLanguageChange: (AppLanguage) -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val themeExtras = LocalStudioTheme.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { SubScreenTopBar(title = tr("ثيم ومظهر التطبيق", "Theme & Appearance"), onBack = onBack) }

        // Live Preview Hero Card
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = themeExtras.heroStart,
                border = BorderStroke(1.dp, themeExtras.heroAccent.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.linearGradient(colors = listOf(themeExtras.heroStart, themeExtras.heroEnd)))
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Palette,
                                    contentDescription = null,
                                    tint = themeExtras.heroAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = profile.studioName.ifBlank { tr("استوديو فاروق", "Farouk Studio") },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = themeExtras.heroAccent.copy(alpha = 0.2f),
                                border = BorderStroke(1.dp, themeExtras.heroAccent.copy(alpha = 0.6f))
                            ) {
                                Text(
                                    text = themeStyle.displayName(appLanguage),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = themeExtras.heroAccent,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Text(
                            text = tr(
                                "معاينة حية للألوان والتباين في الواجهة، الأزرار، وبطاقات الحجوزات.",
                                "Live preview of UI colors, contrast, buttons, and booking cards."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.8f)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("الوضع: ${themeMode.displayLabel(appLanguage)}", "Mode: ${themeMode.displayLabel(appLanguage)}"),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.72f)
                            )
                            Button(
                                onClick = {},
                                enabled = false,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    disabledContainerColor = themeExtras.accent,
                                    disabledContentColor = themeExtras.onAccent
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text(tr("حجز جديد", "New Booking"), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // App Language Selector (AR / EN)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioSectionHeader(title = tr("لغة التطبيق", "App Language"))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        AppLanguage.entries.forEach { lang ->
                            val selected = appLanguage == lang
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) themeExtras.accent else Color.Transparent)
                                    .clickable { onLanguageChange(lang) }
                                    .testTag("language_option_${lang.code}"),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = lang.nativeLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) themeExtras.onAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
                Text(
                    text = tr(
                        "تبقى صورة الإيصال المرسلة للعميل بالعربية / ثنائية اللغة للحفاظ على تناسق الإيصالات.",
                        "Client receipt images remain in Arabic / bilingual format for consistent delivery."
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Brightness Mode Segmented Selector
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioSectionHeader(title = tr("وضع الإضاءة", "Appearance Mode"))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        AppThemeMode.entries.forEach { mode ->
                            val selected = themeMode == mode
                            val modeIcon = when (mode) {
                                AppThemeMode.SYSTEM -> Icons.Outlined.Brightness4
                                AppThemeMode.DARK -> Icons.Outlined.DarkMode
                                AppThemeMode.LIGHT -> Icons.Outlined.LightMode
                            }
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) themeExtras.accent else Color.Transparent)
                                    .clickable { onThemeModeChange(mode) }
                                    .testTag("theme_mode_${mode.name.lowercase()}"),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = modeIcon,
                                    contentDescription = mode.displayLabel(appLanguage),
                                    tint = if (selected) themeExtras.onAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.size(5.dp))
                                Text(
                                    text = mode.displayLabel(appLanguage),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) themeExtras.onAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5 Luxury Theme Palettes (grouped cleanly inside one card)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioSectionHeader(
                    title = tr(
                        "طابع الألوان (${AppThemeStyle.entries.size} ثيمات فاخرة)",
                        "Color Palette (${AppThemeStyle.entries.size} luxury themes)"
                    )
                )
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        AppThemeStyle.entries.forEachIndexed { index, style ->
                            val selected = themeStyle == style
                            if (index > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.32f)
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                        else Color.Transparent
                                    )
                                    .clickable { onThemeStyleChange(style) }
                                    .testTag("theme_style_${style.name.lowercase()}")
                                    .padding(horizontal = 14.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(style.previewBg)
                                            .border(1.5.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(style.previewPrimary)
                                            .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape)
                                    )
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = style.displayName(appLanguage),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = style.displaySubtitle(appLanguage),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (selected) {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(themeExtras.accent),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = tr("مفعّل", "Active"),
                                            tint = themeExtras.onAccent,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

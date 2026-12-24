package com.example.feature.onboarding

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.common.tr
import com.example.domain.model.AppLanguage
import com.example.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(onFinished: () -> Unit) {
    var visible by remember { mutableStateOf(false) }
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(550), label = "splash_alpha")
    val scale by animateFloatAsState(if (visible) 1f else 0.88f, tween(550), label = "splash_scale")

    LaunchedEffect(Unit) {
        visible = true
        delay(1100L)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(NavyDeep, NavyPrimary))),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .alpha(alpha)
                .scale(scale),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.mtvox_icon_fg_1798073764272),
                contentDescription = "MTVOX",
                modifier = Modifier
                    .size(104.dp)
                    .clip(RoundedCornerShape(26.dp))
            )
            Spacer(Modifier.height(18.dp))
            Text(
                text = "MTVOX",
                color = Color.White,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = tr("مدير استهلاك الإنترنت المتقدم", "Advanced Internet Usage Manager"),
                color = MintAccent,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

private data class OnboardingPage(
    val icon: ImageVector,
    val titleAr: String,
    val titleEn: String,
    val bodyAr: String,
    val bodyEn: String
)

@Composable
fun OnboardingScreen(
    currentLanguage: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    onFinish: () -> Unit
) {
    val pages = remember {
        listOf(
            OnboardingPage(
                icon = Icons.Rounded.DataUsage,
                titleAr = "مراقبة دقيقة لكل بايت",
                titleEn = "Precision Data Monitoring",
                bodyAr = "تابع استهلاك Wi-Fi وبيانات الهاتف ولكل تطبيق على حدة من مصادر نظام Android الرسمية دون أرقام وهمية.",
                bodyEn = "Track Wi-Fi, mobile data, and per-app consumption using official Android system APIs with zero fabricated numbers."
            ),
            OnboardingPage(
                icon = Icons.Rounded.Shield,
                titleAr = "جدار حماية محلي 100%",
                titleEn = "100% Local App Firewall",
                bodyAr = "تحكم بالوصول إلى الإنترنت لكل تطبيق (سماح، حظر، Wi-Fi فقط، أو بيانات فقط) عبر VpnService محلي دون أي خادم خارجي.",
                bodyEn = "Block or restrict any app (Allow, Block, Wi-Fi Only, Mobile Only) through an on-device VpnService with no external server."
            ),
            OnboardingPage(
                icon = Icons.Rounded.Lock,
                titleAr = "خصوصية كاملة دون حساب",
                titleEn = "Private & Account-Free",
                bodyAr = "تُحفظ جميع الباقات والتنبيهات والتقارير محلياً على جهازك فقط. لا اشتراكات، لا سحابة خارجية، ولا تتبع.",
                bodyEn = "All plans, alerts, and reports stay locally on your device. No accounts, no cloud sync, and no subscriptions."
            )
        )
    }
    var pageIndex by remember { mutableIntStateOf(0) }
    val page = pages[pageIndex]

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top row: Language quick switch & Skip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AssistChip(
                onClick = {
                    onLanguageChange(
                        if (currentLanguage == AppLanguage.ARABIC) AppLanguage.ENGLISH else AppLanguage.ARABIC
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.Language, null, modifier = Modifier.size(18.dp)) },
                label = { Text(if (currentLanguage == AppLanguage.ARABIC) "English" else "العربية") },
                modifier = Modifier.testTag("onboarding_lang_chip")
            )
            TextButton(
                onClick = onFinish,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("onboarding_skip_button")
            ) {
                Text(tr("تخطي", "Skip"))
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(12.dp))

            // Hero art card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Brush.linearGradient(MtvoxThemeTokens.colors.heroGradient))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.mtvox_hero_shield_1798073763113),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(24.dp)
                        .size(64.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MintAccent.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = page.icon,
                        contentDescription = null,
                        tint = MintAccent,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }

            Spacer(Modifier.height(28.dp))

            Text(
                text = tr(page.titleAr, page.titleEn),
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = tr(page.bodyAr, page.bodyEn),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
            Spacer(Modifier.height(16.dp))
        }

        Spacer(Modifier.height(12.dp))

        // Dot indicators
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            pages.indices.forEach { idx ->
                val active = idx == pageIndex
                Box(
                    modifier = Modifier
                        .height(8.dp)
                        .width(if (active) 28.dp else 8.dp)
                        .clip(CircleShape)
                        .background(
                            if (active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outline
                        )
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        Button(
            onClick = {
                if (pageIndex < pages.lastIndex) pageIndex++ else onFinish()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("onboarding_next_button"),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        ) {
            Text(
                text = if (pageIndex < pages.lastIndex) tr("التالي", "Next") else tr("ابدأ الآن", "Get Started"),
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

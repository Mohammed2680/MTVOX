package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.common.ProvideAppLocale
import com.example.core.common.tr
import com.example.feature.analytics.AnalyticsScreen
import com.example.feature.applications.AppDetailsScreen
import com.example.feature.applications.AppUsageScreen
import com.example.feature.dashboard.DashboardScreen
import com.example.feature.firewall.FirewallScreen
import com.example.feature.more.*
import com.example.feature.onboarding.OnboardingScreen
import com.example.feature.onboarding.SplashScreen
import com.example.feature.plans.DataPlansScreen
import com.example.feature.tools.NetworkToolsScreen
import com.example.ui.MtvoxViewModel
import com.example.ui.theme.MtvoxTheme

private enum class MtvoxRoute {
    SPLASH,
    ONBOARDING,
    PERMISSION_SETUP,
    DASHBOARD,
    APPS,
    APP_DETAILS,
    FIREWALL,
    PLANS,
    MORE,
    TOOLS,
    ANALYTICS,
    NOTIFICATIONS,
    PERMISSIONS,
    SETTINGS
}

private data class NavTabItem(
    val route: MtvoxRoute,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val labelAr: String,
    val labelEn: String,
    val tag: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: MtvoxViewModel = viewModel()
            val prefs by vm.userPreferences.collectAsStateWithLifecycle()
            val unreadAlerts by vm.unreadAlertsCount.collectAsStateWithLifecycle()

            ProvideAppLocale(language = prefs.language) {
                MtvoxTheme(themeMode = prefs.themeMode, isArabic = prefs.language.isRtl) {
                    MtvoxAppShell(
                        viewModel = vm,
                        onboardingDone = prefs.onboardingCompleted,
                        unreadAlerts = unreadAlerts
                    )
                }
            }
        }
    }
}

@Composable
private fun MtvoxAppShell(
    viewModel: MtvoxViewModel,
    onboardingDone: Boolean,
    unreadAlerts: Int
) {
    val prefs by viewModel.userPreferences.collectAsStateWithLifecycle()
    val prefsLoaded by viewModel.prefsLoaded.collectAsStateWithLifecycle()
    val perms by viewModel.permissionStatus.collectAsStateWithLifecycle()
    var routeName by rememberSaveable { mutableStateOf(MtvoxRoute.SPLASH.name) }
    var selectedPackage by rememberSaveable { mutableStateOf<String?>(null) }
    var previousRouteName by rememberSaveable { mutableStateOf(MtvoxRoute.DASHBOARD.name) }
    var splashAnimFinished by rememberSaveable { mutableStateOf(false) }

    val route = remember(routeName) { MtvoxRoute.entries.firstOrNull { it.name == routeName } ?: MtvoxRoute.DASHBOARD }
    val previousRoute = remember(previousRouteName) { MtvoxRoute.entries.firstOrNull { it.name == previousRouteName } ?: MtvoxRoute.DASHBOARD }

    fun setRoute(target: MtvoxRoute) {
        routeName = target.name
    }

    val tabs = remember {
        listOf(
            NavTabItem(MtvoxRoute.DASHBOARD, Icons.Rounded.Home, Icons.Outlined.Home, "الرئيسية", "Home", "nav_dashboard"),
            NavTabItem(MtvoxRoute.APPS, Icons.Rounded.Apps, Icons.Outlined.Apps, "التطبيقات", "Apps", "nav_apps"),
            NavTabItem(MtvoxRoute.FIREWALL, Icons.Rounded.Shield, Icons.Outlined.Shield, "الحماية", "Firewall", "nav_firewall"),
            NavTabItem(MtvoxRoute.PLANS, Icons.Rounded.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet, "الباقات", "Plans", "nav_plans"),
            NavTabItem(MtvoxRoute.MORE, Icons.Rounded.GridView, Icons.Outlined.GridView, "المزيد", "More", "nav_more")
        )
    }

    val isTopLevel = route in setOf(
        MtvoxRoute.DASHBOARD,
        MtvoxRoute.APPS,
        MtvoxRoute.FIREWALL,
        MtvoxRoute.PLANS,
        MtvoxRoute.MORE
    )

    fun navigateSub(target: MtvoxRoute) {
        previousRouteName = route.name
        setRoute(target)
    }

    fun nextAfterOnboarding(): MtvoxRoute {
        return if (!prefs.permissionSetupCompleted && !perms.hasUsageAccess) {
            MtvoxRoute.PERMISSION_SETUP
        } else {
            MtvoxRoute.DASHBOARD
        }
    }

    LaunchedEffect(splashAnimFinished, prefsLoaded, route) {
        if (route == MtvoxRoute.SPLASH && splashAnimFinished && prefsLoaded) {
            setRoute(if (onboardingDone) nextAfterOnboarding() else MtvoxRoute.ONBOARDING)
        }
    }

    when (route) {
        MtvoxRoute.SPLASH -> {
            SplashScreen(
                onFinished = {
                    splashAnimFinished = true
                }
            )
        }
        MtvoxRoute.ONBOARDING -> {
            OnboardingScreen(
                currentLanguage = prefs.language,
                onLanguageChange = { viewModel.setLanguage(it) },
                onFinish = {
                    viewModel.completeOnboarding()
                    setRoute(nextAfterOnboarding())
                }
            )
        }
        MtvoxRoute.PERMISSION_SETUP -> {
            PermissionsScreen(
                viewModel = viewModel,
                onBack = {
                    viewModel.completePermissionSetup()
                    setRoute(MtvoxRoute.DASHBOARD)
                },
                isInitialSetup = true,
                onSkipOrContinue = {
                    viewModel.completePermissionSetup()
                    setRoute(MtvoxRoute.DASHBOARD)
                }
            )
        }
        else -> {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 600.dp

                Scaffold(
                    contentWindowInsets = WindowInsets.safeDrawing,
                    bottomBar = {
                        if (isTopLevel && !useRail) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                tonalElevation = 0.dp
                            ) {
                                tabs.forEach { tab ->
                                    val selected = route == tab.route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { setRoute(tab.route) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        ),
                                        icon = {
                                            if (tab.route == MtvoxRoute.MORE && unreadAlerts > 0) {
                                                BadgedBox(badge = { Badge { Text(unreadAlerts.coerceAtMost(9).toString()) } }) {
                                                    Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, null)
                                                }
                                            } else {
                                                Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, null)
                                            }
                                        },
                                        label = { Text(tr(tab.labelAr, tab.labelEn), maxLines = 1) },
                                        modifier = Modifier.testTag(tab.tag)
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (isTopLevel && useRail) {
                            NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                                Spacer(Modifier.height(12.dp))
                                tabs.forEach { tab ->
                                    val selected = route == tab.route
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { setRoute(tab.route) },
                                        colors = NavigationRailItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        ),
                                        icon = {
                                            if (tab.route == MtvoxRoute.MORE && unreadAlerts > 0) {
                                                BadgedBox(badge = { Badge { Text(unreadAlerts.coerceAtMost(9).toString()) } }) {
                                                    Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, null)
                                                }
                                            } else {
                                                Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, null)
                                            }
                                        },
                                        label = { Text(tr(tab.labelAr, tab.labelEn)) },
                                        modifier = Modifier.testTag(tab.tag)
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            Crossfade(
                                targetState = route,
                                animationSpec = tween(durationMillis = 180),
                                label = "mtvox_route_transition"
                            ) { currentRoute ->
                                when (currentRoute) {
                                    MtvoxRoute.DASHBOARD -> DashboardScreen(
                                        viewModel = viewModel,
                                        onNavigateToPermissions = { navigateSub(MtvoxRoute.PERMISSIONS) },
                                        onNavigateToPlans = { setRoute(MtvoxRoute.PLANS) },
                                        onNavigateToFirewall = { setRoute(MtvoxRoute.FIREWALL) },
                                        onNavigateToTools = { navigateSub(MtvoxRoute.TOOLS) },
                                        onNavigateToAnalytics = { navigateSub(MtvoxRoute.ANALYTICS) },
                                        onNavigateToNotifications = { navigateSub(MtvoxRoute.NOTIFICATIONS) },
                                        onNavigateToApps = { setRoute(MtvoxRoute.APPS) },
                                        onSelectApp = { pkg ->
                                            selectedPackage = pkg
                                            navigateSub(MtvoxRoute.APP_DETAILS)
                                        }
                                    )
                                    MtvoxRoute.APPS -> AppUsageScreen(
                                        viewModel = viewModel,
                                        onSelectApp = { pkg ->
                                            selectedPackage = pkg
                                            navigateSub(MtvoxRoute.APP_DETAILS)
                                        },
                                        onNavigateToPermissions = { navigateSub(MtvoxRoute.PERMISSIONS) }
                                    )
                                    MtvoxRoute.APP_DETAILS -> AppDetailsScreen(
                                        packageName = selectedPackage.orEmpty(),
                                        viewModel = viewModel,
                                        onBack = { setRoute(previousRoute) }
                                    )
                                    MtvoxRoute.FIREWALL -> FirewallScreen(viewModel = viewModel)
                                    MtvoxRoute.PLANS -> DataPlansScreen(viewModel = viewModel)
                                    MtvoxRoute.MORE -> MoreHubScreen(
                                        unreadAlerts = unreadAlerts,
                                        onOpenTools = { navigateSub(MtvoxRoute.TOOLS) },
                                        onOpenAnalytics = { navigateSub(MtvoxRoute.ANALYTICS) },
                                        onOpenNotifications = { navigateSub(MtvoxRoute.NOTIFICATIONS) },
                                        onOpenPermissions = { navigateSub(MtvoxRoute.PERMISSIONS) },
                                        onOpenSettings = { navigateSub(MtvoxRoute.SETTINGS) }
                                    )
                                    MtvoxRoute.TOOLS -> NetworkToolsScreen(
                                        viewModel = viewModel,
                                        onBack = { setRoute(previousRoute) }
                                    )
                                    MtvoxRoute.ANALYTICS -> AnalyticsScreen(
                                        viewModel = viewModel,
                                        onBack = { setRoute(previousRoute) }
                                    )
                                    MtvoxRoute.NOTIFICATIONS -> NotificationsScreen(
                                        viewModel = viewModel,
                                        onBack = { setRoute(previousRoute) }
                                    )
                                    MtvoxRoute.PERMISSIONS -> PermissionsScreen(
                                        viewModel = viewModel,
                                        onBack = { setRoute(previousRoute) }
                                    )
                                    MtvoxRoute.SETTINGS -> SettingsScreen(
                                        viewModel = viewModel,
                                        onBack = { setRoute(previousRoute) }
                                    )
                                    else -> Unit
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

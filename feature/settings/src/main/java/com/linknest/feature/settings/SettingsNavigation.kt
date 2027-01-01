package com.linknest.feature.settings

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink

const val SETTINGS_ROUTE = "settings"
const val HEALTH_REPORT_ROUTE = "health-report"
const val HEALTH_REPORT_AUTO_RUN_ARG = "autorun"
private const val HEALTH_REPORT_ROUTE_PATTERN =
    "$HEALTH_REPORT_ROUTE?$HEALTH_REPORT_AUTO_RUN_ARG={$HEALTH_REPORT_AUTO_RUN_ARG}"

fun NavController.navigateToSettings() {
    navigate(SETTINGS_ROUTE) { launchSingleTop = true }
}

fun NavController.navigateToHealthReport() {
    navigate(HEALTH_REPORT_ROUTE) { launchSingleTop = true }
}

fun NavGraphBuilder.settingsScreen(
    onBack: () -> Unit,
    onOpenHealthReport: () -> Unit,
    onOpenIssue: (LibraryIssue) -> Unit,
    onEditWebsite: (Long) -> Unit,
) {
    composable(
        route = SETTINGS_ROUTE,
        deepLinks = listOf(
            navDeepLink { uriPattern = "linknest://settings" },
        ),
    ) {
        SettingsRoute(
            onBack = onBack,
            onOpenHealthReport = onOpenHealthReport,
        )
    }

    composable(
        route = HEALTH_REPORT_ROUTE_PATTERN,
        // The launcher shortcut's deep link sets autorun; in-app navigation leaves it off.
        arguments = listOf(
            navArgument(HEALTH_REPORT_AUTO_RUN_ARG) {
                type = NavType.BoolType
                defaultValue = false
            },
        ),
        deepLinks = listOf(
            navDeepLink { uriPattern = "linknest://health-report" },
            navDeepLink { uriPattern = "linknest://health-report?$HEALTH_REPORT_AUTO_RUN_ARG={$HEALTH_REPORT_AUTO_RUN_ARG}" },
        ),
    ) {
        HealthReportRoute(
            onBack = onBack,
            onOpenIssue = onOpenIssue,
            onEditWebsite = onEditWebsite,
        )
    }
}

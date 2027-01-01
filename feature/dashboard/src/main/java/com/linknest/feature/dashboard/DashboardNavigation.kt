package com.linknest.feature.dashboard

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink

internal const val DASHBOARD_CATEGORY_ID_ARG = "categoryId"
// Not "websiteId": a website-edit deep link carries that name and would open the site underneath the editor.
internal const val DASHBOARD_WEBSITE_ID_ARG = "openWebsiteId"
const val DASHBOARD_ROUTE_PATTERN =
    "dashboard?$DASHBOARD_CATEGORY_ID_ARG={$DASHBOARD_CATEGORY_ID_ARG}&$DASHBOARD_WEBSITE_ID_ARG={$DASHBOARD_WEBSITE_ID_ARG}"

fun NavGraphBuilder.dashboardScreen(
    onAddWebsite: () -> Unit,
    onEditWebsite: (Long) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHealthReport: () -> Unit,
    onOpenWebsite: (Long, String) -> Unit,
) {
    composable(
        route = DASHBOARD_ROUTE_PATTERN,
        arguments = listOf(
            navArgument(DASHBOARD_CATEGORY_ID_ARG) {
                type = NavType.LongType
                defaultValue = -1L
            },
            navArgument(DASHBOARD_WEBSITE_ID_ARG) {
                type = NavType.LongType
                defaultValue = -1L
            },
        ),
        deepLinks = listOf(
            navDeepLink { uriPattern = "linknest://dashboard" },
            navDeepLink { uriPattern = "linknest://category/{$DASHBOARD_CATEGORY_ID_ARG}" },
            navDeepLink { uriPattern = "linknest://website/{$DASHBOARD_WEBSITE_ID_ARG}" },
        ),
    ) {
        DashboardRoute(
            onAddWebsite = onAddWebsite,
            onEditWebsite = onEditWebsite,
            onOpenSearch = onOpenSearch,
            onOpenSettings = onOpenSettings,
            onOpenHealthReport = onOpenHealthReport,
            onOpenWebsite = onOpenWebsite,
        )
    }
}

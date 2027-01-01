package com.linknest.app.navigation

import androidx.core.net.toUri
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.activity.ComponentActivity
import androidx.core.util.Consumer
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.linknest.app.R
import com.linknest.core.network.DEVICE_SCHEMES
import com.linknest.feature.addedit.addEditScreen
import com.linknest.feature.addedit.navigateToAddEdit
import com.linknest.feature.dashboard.DASHBOARD_ROUTE_PATTERN
import com.linknest.feature.dashboard.dashboardScreen
import com.linknest.feature.search.SearchSmartCollection
import com.linknest.feature.search.navigateToSearch
import com.linknest.feature.search.searchScreen
import com.linknest.feature.settings.LibraryIssue
import com.linknest.feature.settings.navigateToHealthReport
import com.linknest.feature.settings.navigateToSettings
import com.linknest.feature.settings.settingsScreen

@Composable
fun LinkNestNavHost(
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val context = LocalContext.current

    DisposableEffect(navController, context) {
        val activity = context as? ComponentActivity
        val listener = Consumer<Intent> { navController.handleDeepLink(it) }
        activity?.addOnNewIntentListener(listener)
        onDispose { activity?.removeOnNewIntentListener(listener) }
    }

    // The leaving screen stays tappable during its exit fade; a second Back must not pop the dashboard.
    val goBack: () -> Unit = {
        if (navController.previousBackStackEntry != null) navController.popBackStack()
    }

    NavHost(
        navController = navController,
        startDestination = DASHBOARD_ROUTE_PATTERN,
        modifier = modifier,
    ) {
        dashboardScreen(
            onAddWebsite = { navController.navigateToAddEdit() },
            onEditWebsite = { websiteId -> navController.navigateToAddEdit(websiteId = websiteId) },
            onOpenSearch = { navController.navigateToSearch() },
            onOpenSettings = { navController.navigateToSettings() },
            onOpenHealthReport = { navController.navigateToHealthReport() },
            onOpenWebsite = { _, url -> openExternalWebsite(context, url) },
        )
        addEditScreen(onDone = goBack)
        searchScreen(
            onBack = goBack,
            onOpenWebsite = { _, url -> openExternalWebsite(context, url) },
            onEditWebsite = { websiteId -> navController.navigateToAddEdit(websiteId = websiteId) },
        )
        settingsScreen(
            onBack = goBack,
            onOpenHealthReport = { navController.navigateToHealthReport() },
            onOpenIssue = { issue ->
                navController.navigateToSearch(
                    when (issue) {
                        LibraryIssue.BROKEN -> SearchSmartCollection.BROKEN
                        LibraryIssue.NEEDS_ATTENTION -> SearchSmartCollection.NEEDS_ATTENTION
                        LibraryIssue.DUPLICATES -> SearchSmartCollection.DUPLICATES
                        LibraryIssue.UNSORTED -> SearchSmartCollection.UNSORTED
                    },
                )
            },
            onEditWebsite = { websiteId -> navController.navigateToAddEdit(websiteId = websiteId) },
        )
    }
}

private fun openExternalWebsite(context: Context, url: String) {
    val parsed = runCatching { url.toUri() }.getOrNull()
    val scheme = parsed?.scheme?.lowercase()
    val host = parsed?.host
    val isWeb = scheme == "http" || scheme == "https"
    if ((!isWeb && scheme !in DEVICE_SCHEMES) || host.isNullOrBlank()) {
        Toast.makeText(context, R.string.link_cannot_open, Toast.LENGTH_SHORT).show()
        return
    }

    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, parsed).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
    } catch (_: ActivityNotFoundException) {
        val message = if (isWeb) {
            context.getString(R.string.link_no_browser)
        } else {
            context.getString(R.string.link_no_app, scheme.orEmpty().uppercase())
        }
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }
}

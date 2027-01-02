package com.gracie.app

import androidx.compose.runtime.Composable
import com.gracie.app.features.calendar.CalendarScreen
import com.gracie.app.navigation.CalendarRoute
import com.gracie.app.navigation.DetailRoute
import com.gracie.app.navigation.NuvioNavigator

@Composable
internal fun CalendarDestination(
    route: CalendarRoute,
    navController: NuvioNavigator,
) {
    val onBack = rememberGuardedPopBackStack(navController, route)
    CalendarScreen(
        onBack = onBack,
        onOpenSeries = { entry ->
            navController.navigate(DetailRoute(type = entry.contentType, id = entry.contentId, title = entry.name))
        },
    )
}

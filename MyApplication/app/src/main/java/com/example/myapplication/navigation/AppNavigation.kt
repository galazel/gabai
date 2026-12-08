package com.example.myapplication.navigation

import android.widget.Toast
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.myapplication.api_service.AuthEvents
import com.example.myapplication.api_service.AuthResponse
import com.example.myapplication.api_service.SessionManager
import com.example.myapplication.screens.*

/** Every route in the app, in one place. Routes with {id} are built with the helpers below. */
object Routes {
    // Before sign-in
    const val ONBOARDING = "onboarding"
    const val SIGN_UP = "signup"
    const val SIGN_IN = "signin"

    // Tabs (bottom bar)
    const val HOME = "dashboard"
    const val SEARCH = "search"
    const val PROFILE = "profile"
    const val HELP = "help"

    // Add a child & pair glasses
    const val ADD_PERSON = "add_person"
    const val EDIT_PERSON = "edit_person/{personId}"
    const val SCAN = "scan/{personId}"
    const val GLASSES_CONNECTED = "glasses_connected/{personId}"

    // Details (back arrow, no bottom bar)
    const val CHILD_PROFILE = "child_profile/{personId}"
    const val PLANNED_TRIPS = "planned_trips/{personId}"
    const val TRIP_TRACKING = "trip_tracking/{tripId}"
    const val ALERTS = "alerts?personId={personId}"
    const val ALERT_DETAIL = "alert_detail/{alertId}"
    const val CHAT = "chat/{kind}/{targetId}"

    fun editPerson(id: Int) = "edit_person/$id"
    fun scan(personId: Int) = "scan/$personId"
    fun glassesConnected(personId: Int) = "glasses_connected/$personId"
    fun childProfile(id: Int) = "child_profile/$id"
    fun plannedTrips(personId: Int) = "planned_trips/$personId"
    fun tripTracking(tripId: Int) = "trip_tracking/$tripId"
    fun alerts(personId: Int? = null) = if (personId == null) "alerts" else "alerts?personId=$personId"
    fun alertDetail(id: Int) = "alert_detail/$id"
    fun chat(kind: ChatKind, targetId: Int) = "chat/${kind.name.lowercase()}/$targetId"
}

private const val ANIM_MS = 300
private const val ARG_SETUP = "setup"

private fun AnimatedContentTransitionScope<NavBackStackEntry>.isTabSwitch(): Boolean =
    initialState.destination.route in TopLevelDestination.routes &&
        targetState.destination.route in TopLevelDestination.routes

/** Clears the whole back stack and makes [route] the new root (used after sign-in/out). */
private fun NavHostController.resetTo(route: String) {
    navigate(route) {
        popUpTo(graph.id) { inclusive = true }
        launchSingleTop = true
    }
}

private fun NavBackStackEntry.intArg(name: String): Int = arguments?.getInt(name) ?: -1
private fun intArgument(name: String) = navArgument(name) { type = NavType.IntType }

@Composable
fun AppNavigation() {
    val context = LocalContext.current
    val navController = rememberNavController()
    val startDest = remember { if (SessionManager.isLoggedIn(context)) Routes.HOME else Routes.ONBOARDING }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute in TopLevelDestination.routes

    // If the server rejects our token (expired / account removed), go back to sign in.
    LaunchedEffect(Unit) {
        AuthEvents.sessionExpired.collect {
            Toast.makeText(context, "Your session has ended. Please sign in again.", Toast.LENGTH_LONG).show()
            navController.resetTo(Routes.SIGN_IN)
        }
    }

    // Switching tabs keeps one copy of each tab and remembers its scroll state.
    val navigateToTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(Routes.HOME) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    val goBack: () -> Unit = { navController.popBackStack() }

    val onAuthenticated: (AuthResponse, String) -> Unit = { auth, next ->
        SessionManager.saveSession(context, auth.access_token, auth.email, auth.name)
        navController.resetTo(next)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (showBottomBar) {
                BottomNavBar(
                    currentRoute = currentRoute,
                    onNavigate = navigateToTab,
                    onAdd = { navController.navigate(Routes.ADD_PERSON) }
                )
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = startDest,
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding),
            enterTransition = {
                if (isTabSwitch()) fadeIn(tween(ANIM_MS))
                else slideInHorizontally(tween(ANIM_MS, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(ANIM_MS))
            },
            exitTransition = {
                if (isTabSwitch()) fadeOut(tween(ANIM_MS))
                else slideOutHorizontally(tween(ANIM_MS, easing = FastOutSlowInEasing)) { -it / 4 } + fadeOut(tween(ANIM_MS))
            },
            popEnterTransition = {
                if (isTabSwitch()) fadeIn(tween(ANIM_MS))
                else slideInHorizontally(tween(ANIM_MS, easing = FastOutSlowInEasing)) { -it / 4 } + fadeIn(tween(ANIM_MS))
            },
            popExitTransition = {
                if (isTabSwitch()) fadeOut(tween(ANIM_MS))
                else slideOutHorizontally(tween(ANIM_MS, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(ANIM_MS))
            }
        ) {
            // ---------------- Before sign-in ----------------
            composable(Routes.ONBOARDING) {
                OnboardingScreen(
                    onCreateAccount = { navController.navigate(Routes.SIGN_UP) },
                    onSignIn = { navController.navigate(Routes.SIGN_IN) }
                )
            }

            composable(Routes.SIGN_UP) {
                SetupAccount(
                    onSignUpSuccess = { auth -> onAuthenticated(auth, "${Routes.ADD_PERSON}?$ARG_SETUP=true") },
                    onNavigateToSignIn = {
                        navController.navigate(Routes.SIGN_IN) { popUpTo(Routes.SIGN_UP) { inclusive = true } }
                    }
                )
            }

            composable(Routes.SIGN_IN) {
                SignInScreen(
                    onSignInSuccess = { auth -> onAuthenticated(auth, Routes.HOME) },
                    onNavigateToSignUp = {
                        navController.navigate(Routes.SIGN_UP) { popUpTo(Routes.SIGN_IN) { inclusive = true } }
                    }
                )
            }

            // ---------------- Add a child & pair glasses ----------------
            composable(
                route = "${Routes.ADD_PERSON}?$ARG_SETUP={$ARG_SETUP}",
                arguments = listOf(navArgument(ARG_SETUP) { type = NavType.BoolType; defaultValue = false })
            ) { entry ->
                // Right after sign-up this is the first screen (nothing to go back to),
                // so offer "Skip for now" instead of a back arrow.
                val isFirstSetup = entry.arguments?.getBoolean(ARG_SETUP) == true
                AddPerson(
                    onSaved = { person -> navController.navigate(Routes.scan(person.id)) },
                    onBack = if (isFirstSetup) null else goBack,
                    onSkip = if (isFirstSetup) ({ navController.resetTo(Routes.HOME) }) else null
                )
            }

            composable(Routes.EDIT_PERSON, arguments = listOf(intArgument("personId"))) { entry ->
                AddPerson(
                    personId = entry.intArg("personId"),
                    onSaved = { goBack() },
                    onBack = goBack,
                    onDeleted = { navController.resetTo(Routes.HOME) }
                )
            }

            composable(Routes.SCAN, arguments = listOf(intArgument("personId"))) { entry ->
                val personId = entry.intArg("personId")
                ScanScreen(
                    personId = personId,
                    onPaired = {
                        navController.navigate(Routes.glassesConnected(personId)) {
                            popUpTo(Routes.SCAN) { inclusive = true }
                        }
                    },
                    onBack = goBack
                )
            }

            composable(Routes.GLASSES_CONNECTED, arguments = listOf(intArgument("personId"))) { entry ->
                val personId = entry.intArg("personId")
                SmartGlassesConnectedScreen(
                    personId = personId,
                    onContinueToProfile = {
                        navController.resetTo(Routes.HOME)
                        navController.navigate(Routes.childProfile(personId))
                    },
                    onGoToDashboard = { navController.resetTo(Routes.HOME) }
                )
            }

            // ---------------- Tabs ----------------
            composable(Routes.HOME) {
                DashboardScreen(
                    onOpenPerson = { navController.navigate(Routes.childProfile(it)) },
                    onOpenAlerts = { navController.navigate(Routes.alerts()) },
                    onAddPerson = { navController.navigate(Routes.ADD_PERSON) }
                )
            }

            composable(Routes.SEARCH) {
                SearchScreen(onOpenPerson = { navController.navigate(Routes.childProfile(it)) })
            }

            composable(Routes.PROFILE) {
                EditProfileScreen(
                    onSignOut = {
                        SessionManager.clearSession(context)
                        navController.resetTo(Routes.SIGN_IN)
                    }
                )
            }

            composable(Routes.HELP) {
                HelpScreen()
            }

            // ---------------- Details ----------------
            composable(Routes.CHILD_PROFILE, arguments = listOf(intArgument("personId"))) { entry ->
                val personId = entry.intArg("personId")
                PersonProfileScreen(
                    personId = personId,
                    onBack = goBack,
                    onOpenTrips = { navController.navigate(Routes.plannedTrips(personId)) },
                    onOpenAlerts = { navController.navigate(Routes.alerts(personId)) },
                    onEditPerson = { navController.navigate(Routes.editPerson(personId)) },
                    onMessage = { navController.navigate(Routes.chat(ChatKind.Person, personId)) },
                    onPairGlasses = { navController.navigate(Routes.scan(personId)) }
                )
            }

            composable(Routes.PLANNED_TRIPS, arguments = listOf(intArgument("personId"))) { entry ->
                PlannedTripsScreen(
                    personId = entry.intArg("personId"),
                    onBack = goBack,
                    onOpenTrip = { navController.navigate(Routes.tripTracking(it)) }
                )
            }

            composable(Routes.TRIP_TRACKING, arguments = listOf(intArgument("tripId"))) { entry ->
                val tripId = entry.intArg("tripId")
                TripTrackingScreen(
                    tripId = tripId,
                    onBack = goBack,
                    onMessage = { navController.navigate(Routes.chat(ChatKind.Trip, tripId)) }
                )
            }

            composable(
                Routes.ALERTS,
                arguments = listOf(navArgument("personId") { type = NavType.IntType; defaultValue = -1 })
            ) { entry ->
                EmergencyAlertListScreen(
                    personId = entry.intArg("personId").takeIf { it > 0 },
                    onBack = goBack,
                    onOpenAlert = { navController.navigate(Routes.alertDetail(it)) }
                )
            }

            composable(Routes.ALERT_DETAIL, arguments = listOf(intArgument("alertId"))) { entry ->
                val alertId = entry.intArg("alertId")
                EmergencySosScreen(
                    alertId = alertId,
                    onBack = goBack,
                    onMessage = { navController.navigate(Routes.chat(ChatKind.Alert, alertId)) }
                )
            }

            composable(
                Routes.CHAT,
                arguments = listOf(navArgument("kind") { type = NavType.StringType }, intArgument("targetId"))
            ) { entry ->
                ChatScreen(
                    kind = ChatKind.from(entry.arguments?.getString("kind")),
                    targetId = entry.intArg("targetId"),
                    onBack = goBack
                )
            }
        }
    }
}

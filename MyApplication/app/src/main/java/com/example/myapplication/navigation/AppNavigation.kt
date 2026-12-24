package com.example.myapplication.navigation

import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import com.example.myapplication.ui.Language
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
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
import com.example.myapplication.notifications.AlertWatchService
import com.example.myapplication.screens.*
import com.example.myapplication.ui.components.AppDialog
import com.example.myapplication.ui.tr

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
private const val ADD_PERSON_ROUTE = "${Routes.ADD_PERSON}?$ARG_SETUP={$ARG_SETUP}"

/** Half-finished work that a tapped notification must not throw away. */
private val FORMS = setOf(ADD_PERSON_ROUTE, Routes.EDIT_PERSON, Routes.SCAN)

private fun AnimatedContentTransitionScope<NavBackStackEntry>.isTabSwitch(): Boolean =
    initialState.destination.route in TopLevelDestination.routes &&
        targetState.destination.route in TopLevelDestination.routes

/** Clears the whole back stack and makes [route] the new root (used after sign-in/out). */
private fun NavHostController.resetTo(route: String) {
    TopLevelDestination.routes.forEach { clearBackStack(it) }     // nothing remembered from the last account
    navigate(route) {
        popUpTo(graph.id) { inclusive = true }
        launchSingleTop = true
    }
}

/**
 * Runs [action] only while [entry] is the screen on top. A screen can still be tapped, or finish
 * saving, while it slides away; acting on that would close or open one screen too many.
 */
private inline fun NavHostController.from(entry: NavBackStackEntry, action: NavHostController.() -> Unit) {
    if (currentBackStackEntry?.id == entry.id) action()
}

private fun NavHostController.goBack(entry: NavBackStackEntry) = from(entry) {
    // Never pop the last screen: that leaves an empty page.
    if (previousBackStackEntry != null) popBackStack() else resetTo(Routes.HOME)
}

/** Opens what a notification is about, with the dashboard behind it. */
private fun NavHostController.openFromNotification(route: String) {
    val current = currentBackStackEntry
    if (current?.shows(route) == true) return      // already there; keep what is being typed
    navigate(route) {
        if (current?.destination?.route !in FORMS) popUpTo(Routes.HOME)
        launchSingleTop = true
    }
}

private fun NavBackStackEntry.shows(route: String): Boolean = route == when (destination.route) {
    Routes.ALERT_DETAIL -> Routes.alertDetail(intArg("alertId"))
    Routes.CHAT -> Routes.chat(ChatKind.from(arguments?.getString("kind")), intArg("targetId"))
    else -> destination.route
}

private fun NavBackStackEntry.intArg(name: String): Int = arguments?.getInt(name) ?: -1
private fun intArgument(name: String) = navArgument(name) { type = NavType.IntType }

/**
 * Asks for what the app can't work without: reaching the server on the local network (Android 17+)
 * and, once [signedIn], showing notifications (Android 13+). Android allows one request at a time,
 * so both go in the same one.
 */
@Composable
private fun AskPermissions(signedIn: Boolean) {
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    LaunchedEffect(signedIn) {
        val missing = buildList {
            if (Build.VERSION.SDK_INT >= 37) add("android.permission.ACCESS_LOCAL_NETWORK")
            if (signedIn && Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) ask.launch(missing.toTypedArray())
    }
}

@Composable
fun AppNavigation(openRoute: String? = null, onRouteOpened: () -> Unit = {}) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val startDest = remember { if (SessionManager.isLoggedIn(context)) Routes.HOME else Routes.ONBOARDING }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute in TopLevelDestination.routes
    if (currentRoute != null) AskPermissions(signedIn = SessionManager.isLoggedIn(context))

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // If the server rejects our token (expired / account removed), go back to sign in.
    LaunchedEffect(Unit) {
        AuthEvents.sessionExpired.collect {
            // In the background nobody sees this screen change, so the service is left to say it in a notification.
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                AlertWatchService.stop(context)
                Toast.makeText(context, tr("Your session has ended. Please sign in again."), Toast.LENGTH_LONG).show()
            }
            navController.resetTo(Routes.SIGN_IN)
        }
    }

    // The AI explains alerts in the language of the account.
    val signedIn = currentRoute != null && SessionManager.isLoggedIn(context)
    LaunchedEffect(signedIn) { if (signedIn) Language.sync(context) }

    LaunchedEffect(openRoute) {
        if (openRoute != null) {
            if (openRoute != Routes.HOME && SessionManager.isLoggedIn(context)) {
                navController.openFromNotification(openRoute)
            }
            onRouteOpened()
        }
    }

    // Switching tabs keeps one copy of each tab and remembers its scroll state.
    // The bar can still be tapped while it is disappearing, hence the check.
    val onTab = { navController.currentDestination?.route in TopLevelDestination.routes }
    val navigateToTab: (String) -> Unit = { route ->
        if (onTab()) navController.navigate(route) {
            popUpTo(Routes.HOME) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    var passwordRemoved by rememberSaveable { mutableStateOf(false) }
    val onAuthenticated: (NavBackStackEntry, AuthResponse, String) -> Unit = { entry, auth, next ->
        navController.from(entry) {
            SessionManager.saveSession(context, auth.access_token, auth.email, auth.name)
            resetTo(next)
            passwordRemoved = auth.password_removed
        }
    }

    if (passwordRemoved) {
        AppDialog(
            title = tr("You now sign in with Google"),
            description = tr("To protect your account, its old password no longer works. Other phones that use this account were signed out and don't get emergency alerts until you sign in on them again."),
            icon = Icons.Default.Lock,
            dismissText = null,
            confirmText = tr("OK"),
            onDismiss = { passwordRemoved = false },
            onConfirm = { passwordRemoved = false }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (showBottomBar) {
                BottomNavBar(
                    currentRoute = currentRoute,
                    onNavigate = navigateToTab,
                    onAdd = { if (onTab()) navController.navigate(Routes.ADD_PERSON) }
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
            composable(Routes.ONBOARDING) { entry ->
                OnboardingScreen(
                    onCreateAccount = { navController.from(entry) { navigate(Routes.SIGN_UP) } },
                    onSignIn = { navController.from(entry) { navigate(Routes.SIGN_IN) } }
                )
            }

            composable(Routes.SIGN_UP) { entry ->
                SetupAccount(
                    onSignUpSuccess = { auth -> onAuthenticated(entry, auth, "${Routes.ADD_PERSON}?$ARG_SETUP=true") },
                    onNavigateToSignIn = {
                        navController.from(entry) { navigate(Routes.SIGN_IN) { popUpTo(Routes.SIGN_UP) { inclusive = true } } }
                    }
                )
            }

            composable(Routes.SIGN_IN) { entry ->
                SignInScreen(
                    onSignInSuccess = { auth -> onAuthenticated(entry, auth, Routes.HOME) },
                    onNavigateToSignUp = {
                        navController.from(entry) { navigate(Routes.SIGN_UP) { popUpTo(Routes.SIGN_IN) { inclusive = true } } }
                    }
                )
            }

            // ---------------- Add a child & pair glasses ----------------
            composable(
                route = ADD_PERSON_ROUTE,
                arguments = listOf(navArgument(ARG_SETUP) { type = NavType.BoolType; defaultValue = false })
            ) { entry ->
                // Right after sign-up this is the first screen (nothing to go back to),
                // so offer "Skip for now" instead of a back arrow.
                val isFirstSetup = entry.arguments?.getBoolean(ARG_SETUP) == true
                AddPerson(
                    // The person exists now, so the form must not be behind the scanner: going back
                    // leads to their profile instead, where the glasses can be paired later.
                    onSaved = { person ->
                        navController.from(entry) {
                            if (isFirstSetup) {
                                resetTo(Routes.HOME)
                                navigate(Routes.childProfile(person.id))
                            } else {
                                navigate(Routes.childProfile(person.id)) { popUpTo(ADD_PERSON_ROUTE) { inclusive = true } }
                            }
                            navigate(Routes.scan(person.id))
                        }
                    },
                    onBack = if (isFirstSetup) null else ({ navController.goBack(entry) }),
                    onSkip = if (isFirstSetup) ({ navController.from(entry) { resetTo(Routes.HOME) } }) else null
                )
            }

            composable(Routes.EDIT_PERSON, arguments = listOf(intArgument("personId"))) { entry ->
                AddPerson(
                    personId = entry.intArg("personId"),
                    onSaved = { navController.goBack(entry) },
                    onBack = { navController.goBack(entry) },
                    onDeleted = { navController.from(entry) { resetTo(Routes.HOME) } }
                )
            }

            composable(Routes.SCAN, arguments = listOf(intArgument("personId"))) { entry ->
                val personId = entry.intArg("personId")
                ScanScreen(
                    personId = personId,
                    onPaired = {
                        navController.from(entry) {
                            navigate(Routes.glassesConnected(personId)) { popUpTo(Routes.SCAN) { inclusive = true } }
                        }
                    },
                    onBack = { navController.goBack(entry) }
                )
            }

            composable(Routes.GLASSES_CONNECTED, arguments = listOf(intArgument("personId"))) { entry ->
                val personId = entry.intArg("personId")
                SmartGlassesConnectedScreen(
                    personId = personId,
                    onContinueToProfile = { navController.goBack(entry) },     // the profile is right behind
                    onGoToDashboard = { navController.from(entry) { resetTo(Routes.HOME) } }
                )
            }

            // ---------------- Tabs ----------------
            composable(Routes.HOME) { entry ->
                LaunchedEffect(Unit) { AlertWatchService.start(context) }
                DashboardScreen(
                    onOpenPerson = { navController.from(entry) { navigate(Routes.childProfile(it)) } },
                    onMessage = { navController.from(entry) { navigate(Routes.chat(ChatKind.Person, it)) } },
                    onOpenAlerts = { navController.from(entry) { navigate(Routes.alerts()) } },
                    onOpenAlert = { navController.from(entry) { navigate(Routes.alertDetail(it)) } }
                )
            }

            composable(Routes.SEARCH) { entry ->
                SearchScreen(onOpenPerson = { navController.from(entry) { navigate(Routes.childProfile(it)) } })
            }

            composable(Routes.PROFILE) {
                EditProfileScreen(
                    onSignOut = {
                        AlertWatchService.stop(context)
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
                    onBack = { navController.goBack(entry) },
                    onOpenTrips = { navController.from(entry) { navigate(Routes.plannedTrips(personId)) } },
                    onOpenAlerts = { navController.from(entry) { navigate(Routes.alerts(personId)) } },
                    onEditPerson = { navController.from(entry) { navigate(Routes.editPerson(personId)) } },
                    onMessage = { navController.from(entry) { navigate(Routes.chat(ChatKind.Person, personId)) } },
                    onPairGlasses = { navController.from(entry) { navigate(Routes.scan(personId)) } }
                )
            }

            composable(Routes.PLANNED_TRIPS, arguments = listOf(intArgument("personId"))) { entry ->
                PlannedTripsScreen(
                    personId = entry.intArg("personId"),
                    onBack = { navController.goBack(entry) },
                    onOpenTrip = { navController.from(entry) { navigate(Routes.tripTracking(it)) } }
                )
            }

            composable(Routes.TRIP_TRACKING, arguments = listOf(intArgument("tripId"))) { entry ->
                val tripId = entry.intArg("tripId")
                TripTrackingScreen(
                    tripId = tripId,
                    onBack = { navController.goBack(entry) },
                    onMessage = { navController.from(entry) { navigate(Routes.chat(ChatKind.Trip, tripId)) } }
                )
            }

            composable(
                Routes.ALERTS,
                arguments = listOf(navArgument("personId") { type = NavType.IntType; defaultValue = -1 })
            ) { entry ->
                EmergencyAlertListScreen(
                    personId = entry.intArg("personId").takeIf { it > 0 },
                    onBack = { navController.goBack(entry) },
                    onOpenAlert = { navController.from(entry) { navigate(Routes.alertDetail(it)) } }
                )
            }

            composable(Routes.ALERT_DETAIL, arguments = listOf(intArgument("alertId"))) { entry ->
                val alertId = entry.intArg("alertId")
                EmergencySosScreen(
                    alertId = alertId,
                    onBack = { navController.goBack(entry) },
                    onMessage = { navController.from(entry) { navigate(Routes.chat(ChatKind.Alert, alertId)) } }
                )
            }

            composable(
                Routes.CHAT,
                arguments = listOf(navArgument("kind") { type = NavType.StringType }, intArgument("targetId"))
            ) { entry ->
                ChatScreen(
                    kind = ChatKind.from(entry.arguments?.getString("kind")),
                    targetId = entry.intArg("targetId"),
                    onBack = { navController.goBack(entry) }
                )
            }
        }
    }
}

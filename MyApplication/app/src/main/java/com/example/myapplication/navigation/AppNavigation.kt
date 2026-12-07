package com.example.myapplication.navigation

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.myapplication.screens.*

@Composable
fun AppNavigation() {
    val navController = rememberNavController()

    val generalNavigator: (String) -> Unit = { route ->
        if (route == "add_person" || route == "dashboard" || route == "child_profile" || route == "edit_profile" || route == "help" || route == "search") {
            navController.navigate(route) {
                popUpTo("dashboard") { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = "onboarding",
        enterTransition = {
            slideInHorizontally(
                initialOffsetX = { fullWidth -> fullWidth },
                animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing)
            ) + fadeIn(animationSpec = tween(350))
        },
        exitTransition = {
            slideOutHorizontally(
                targetOffsetX = { fullWidth -> -fullWidth / 4 },
                animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing)
            ) + fadeOut(animationSpec = tween(350))
        },
        popEnterTransition = {
            slideInHorizontally(
                initialOffsetX = { fullWidth -> -fullWidth / 4 },
                animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing)
            ) + fadeIn(animationSpec = tween(350))
        },
        popExitTransition = {
            slideOutHorizontally(
                targetOffsetX = { fullWidth -> fullWidth },
                animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing)
            ) + fadeOut(animationSpec = tween(350))
        }
    ) {
        composable("onboarding") {
            OnboardingScreen(
                onNavigateToSignUp = {
                    navController.navigate("signup")
                }
            )
        }

        composable("signup") {
            SetupAccount(
                onSignUpSuccess = {
                    navController.navigate("add_person") {
                        popUpTo("onboarding") { inclusive = true }
                    }
                },
                onNavigateToSignIn = {
                    navController.navigate("signin")
                }
            )
        }

        composable("signin") {
            SignInScreen(
                onSignInSuccess = {
                    navController.navigate("dashboard") {
                        popUpTo("onboarding") { inclusive = true }
                    }
                },
                onNavigateToSignUp = {
                    navController.navigate("signup") {
                        popUpTo("signin") { inclusive = true }
                    }
                }
            )
        }

        composable("add_person") {
            AddPerson(
                onNext = {
                    navController.navigate("scan_screen")
                }
            )
        }

        composable("scan_screen") {
            ScanScreen(
                onScanSuccess = {
                    navController.navigate("glasses_connected")
                }
            )
        }

        composable("glasses_connected") {
            SmartGlassesConnectedScreen(
                onContinueToProfile = {
                    navController.navigate("child_profile") {
                        popUpTo("glasses_connected") { inclusive = true }
                    }
                },
                onGoToDashboard = {
                    navController.navigate("dashboard") {
                        popUpTo("glasses_connected") { inclusive = true }
                    }
                }
            )
        }

        composable("dashboard") {
            DashboardScreen(
                onNavigateToChildProfile = {
                    navController.navigate("child_profile")
                },
                onNavigate = generalNavigator
            )
        }

        composable("child_profile") {
            ChildProfileScreen(
                onNavigateToTrip = {
                    navController.navigate("planned_trips")
                },
                onNavigateToEmergency = {
                    navController.navigate("emergency_alert_list")
                },
                onNavigateToEditProfile = {
                    navController.navigate("edit_profile")
                },
                onCallClick = {
                    // Call action
                },
                onNavigate = generalNavigator
            )
        }

        composable("planned_trips") {
            PlannedTripsScreen(
                onNavigateToTracking = {
                    navController.navigate("trip_tracking")
                },
                onNavigate = generalNavigator
            )
        }

        composable("trip_tracking") {
            TripTrackingScreen(
                onNavigate = generalNavigator
            )
        }

        composable("emergency_alert_list") {
            EmergencyAlertListScreen(
                onNavigateToDetail = {
                    navController.navigate("emergency_sos")
                },
                onNavigate = generalNavigator
            )
        }

        composable("emergency_sos") {
            EmergencySosScreen(
                onNavigate = generalNavigator
            )
        }

        composable("edit_profile") {
            EditProfileScreen(
                onSave = {
                    navController.popBackStack()
                },
                onNavigate = generalNavigator
            )
        }

        composable("help") {
            HelpScreen(
                onNavigate = generalNavigator
            )
        }

        composable("search") {
            DashboardScreen(
                onNavigateToChildProfile = {
                    navController.navigate("child_profile")
                },
                onNavigate = generalNavigator
            )
        }
    }
}

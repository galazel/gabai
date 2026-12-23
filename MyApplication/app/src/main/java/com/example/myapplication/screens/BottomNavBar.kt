package com.example.myapplication.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.myapplication.navigation.Routes
import com.example.myapplication.ui.theme.*
import com.example.myapplication.ui.tr

/** The tabs in the bottom bar. Only these routes show the bar. */
enum class TopLevelDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    Home(Routes.HOME, "Home", Icons.Filled.Home, Icons.Outlined.Home),
    Search(Routes.SEARCH, "Search", Icons.Filled.Search, Icons.Outlined.Search),
    Profile(Routes.PROFILE, "Profile", Icons.Filled.Person, Icons.Outlined.Person),
    Help(Routes.HELP, "Help", Icons.AutoMirrored.Filled.Help, Icons.AutoMirrored.Outlined.HelpOutline);

    companion object {
        val routes: Set<String> = entries.map { it.route }.toSet()
    }
}

/**
 * Matches the Figma design: Home · Search · (+) · Profile · Help, with a large round
 * add button raised above the top edge of the bar.
 */
@Composable
fun BottomNavBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit,
    onAdd: () -> Unit
) {
    Box(Modifier.fillMaxWidth()) {
        Surface(color = Surface, shadowElevation = 12.dp, modifier = Modifier.padding(top = RaiseBy)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .height(76.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NavTab(TopLevelDestination.Home, currentRoute, onNavigate)
                NavTab(TopLevelDestination.Search, currentRoute, onNavigate)
                Spacer(Modifier.weight(1f)) // room for the raised + button
                NavTab(TopLevelDestination.Profile, currentRoute, onNavigate)
                NavTab(TopLevelDestination.Help, currentRoute, onNavigate)
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .size(AddButtonSize)
                .shadow(10.dp, CircleShape)
                .clip(CircleShape)
                .background(Brand)
                .clickable(role = Role.Button, onClickLabel = tr("Add person"), onClick = onAdd),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Add, contentDescription = tr("Add person"), tint = Surface, modifier = Modifier.size(36.dp))
        }
    }
}

private val AddButtonSize = 68.dp
private val RaiseBy = 22.dp // how far the + button sticks up above the bar

@Composable
private fun RowScope.NavTab(dest: TopLevelDestination, currentRoute: String?, onNavigate: (String) -> Unit) {
    val selected = currentRoute == dest.route
    val tint = if (selected) Brand else InkSubtle
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 32.dp),
                role = Role.Tab
            ) { if (!selected) onNavigate(dest.route) }
    ) {
        Icon(
            if (selected) dest.selectedIcon else dest.unselectedIcon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(28.dp)
        )
        Spacer(Modifier.height(4.dp))
        Text(tr(dest.label), maxLines = 1, style = MaterialTheme.typography.labelMedium, color = tint)
    }
}

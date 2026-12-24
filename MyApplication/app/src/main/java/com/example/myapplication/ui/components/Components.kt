package com.example.myapplication.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.myapplication.R
import com.example.myapplication.data.CountryCode
import com.example.myapplication.data.getAllCountryCodes
import com.example.myapplication.ui.theme.*
import com.example.myapplication.ui.tr

/** Spacing used by every screen so margins and gaps line up across the app. */
object Dimens {
    val ScreenPadding = 20.dp
    val SectionGap = 24.dp
    val ItemGap = 12.dp
    val FieldGap = 16.dp
    val ButtonHeight = 56.dp
}

enum class Tone { Neutral, Success, Warning, Danger }

private fun Tone.colors(): Pair<Color, Color> = when (this) {
    Tone.Neutral -> InkMuted to Skeleton
    Tone.Success -> Success to SuccessContainer
    Tone.Warning -> Warning to WarningContainer
    Tone.Danger -> Danger to DangerContainer
}

// ---------------------------------------------------------------------------------------------
// Screen scaffold
// ---------------------------------------------------------------------------------------------

/**
 * Standard screen frame: a top app bar (with a back arrow when [onBack] is set) over the
 * brand background. Every screen uses this so titles, back behaviour and padding match.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppScaffold(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    snackbarHostState: SnackbarHostState? = null,
    content: @Composable (PaddingValues) -> Unit
) {
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (subtitle != null) {
                            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = InkMuted, maxLines = 1)
                        }
                    }
                },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Back"))
                        }
                    }
                },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = Ink,
                    navigationIconContentColor = Ink,
                    actionIconContentColor = Ink
                )
            )
        },
        floatingActionButton = floatingActionButton,
        bottomBar = bottomBar,
        snackbarHost = { snackbarHostState?.let { SnackbarHost(it) } },
        content = content
    )
}

// ---------------------------------------------------------------------------------------------
// Buttons
// ---------------------------------------------------------------------------------------------

// Tighter than Material's default 24dp so two buttons fit side by side even with large phone text.
private val ButtonPadding = PaddingValues(horizontal = 12.dp)

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
    containerColor: Color = MaterialTheme.colorScheme.primary
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = Color.White,
            disabledContainerColor = containerColor.copy(alpha = 0.5f),
            disabledContentColor = Color.White
        ),
        contentPadding = ButtonPadding,
        modifier = modifier
            .fillMaxWidth()
            .height(Dimens.ButtonHeight)
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
        } else {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    iconPainter: androidx.compose.ui.graphics.painter.Painter? = null,
    contentColor: Color = Ink
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, Line),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = Surface, contentColor = contentColor),
        contentPadding = ButtonPadding,
        modifier = modifier
            .fillMaxWidth()
            .height(Dimens.ButtonHeight)
    ) {
        when {
            iconPainter != null -> {
                Icon(iconPainter, contentDescription = null, tint = Color.Unspecified, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
            }
            icon != null -> {
                Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
        }
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---------------------------------------------------------------------------------------------
// Form fields
// ---------------------------------------------------------------------------------------------

private val LabelGap = 6.dp

@Composable
fun FieldLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = InkMuted)
    Spacer(Modifier.height(LabelGap))
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Brand,
    unfocusedBorderColor = Line,
    errorBorderColor = Danger,
    focusedContainerColor = Surface,
    unfocusedContainerColor = Surface,
    errorContainerColor = Surface,
    disabledContainerColor = Surface,
    focusedPlaceholderColor = InkSubtle,
    unfocusedPlaceholderColor = InkSubtle,
    cursorColor = Brand
)

/**
 * Labelled text field with inline error text. Pass [error] = null for a valid field.
 * [isPassword] adds a show/hide toggle.
 */
@Composable
fun FormField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    error: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    imeAction: ImeAction = ImeAction.Next,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    isPassword: Boolean = false,
    singleLine: Boolean = true,
    enabled: Boolean = true,
    supportingText: String? = null
) {
    var visible by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxWidth()) {
        FieldLabel(label)
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = { if (placeholder.isNotEmpty()) Text(placeholder) },
            isError = error != null,
            supportingText = when {
                error != null -> ({ Text(error) })
                supportingText != null -> ({ Text(supportingText, color = InkSubtle) })
                else -> null
            },
            singleLine = singleLine,
            enabled = enabled,
            visualTransformation = if (isPassword && !visible) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (isPassword) KeyboardType.Password else keyboardType,
                capitalization = capitalization,
                imeAction = imeAction
            ),
            keyboardActions = keyboardActions,
            trailingIcon = if (isPassword) {
                {
                    IconButton(onClick = { visible = !visible }) {
                        Icon(
                            if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (visible) tr("Hide password") else tr("Show password"),
                            tint = InkSubtle
                        )
                    }
                }
            } else null,
            shape = MaterialTheme.shapes.small,
            colors = fieldColors(),
            textStyle = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** The country used before the user picks one. */
fun defaultCountry(): CountryCode {
    val all = getAllCountryCodes()
    return all.firstOrNull { it.iso == "PH" } ?: all.first()
}

/**
 * Phone number field with a searchable country-code picker. The selected [country] is
 * hoisted so the screen can validate the number for that country.
 */
@Composable
fun PhoneField(
    value: String,
    onValueChange: (String) -> Unit,
    country: CountryCode,
    onCountryChange: (CountryCode) -> Unit,
    modifier: Modifier = Modifier,
    label: String = tr("Mobile number"),
    error: String? = null,
    imeAction: ImeAction = ImeAction.Next
) {
    var showPicker by remember { mutableStateOf(false) }

    Column(modifier.fillMaxWidth()) {
        FieldLabel(label)
        OutlinedTextField(
            value = value,
            onValueChange = { new -> onValueChange(new.filter { it.isDigit() || it == ' ' || it == '-' }) },
            placeholder = { Text("917 123 4567") },
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = imeAction),
            leadingIcon = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(MaterialTheme.shapes.extraSmall)
                        .clickable(role = Role.Button, onClickLabel = tr("Change country")) { showPicker = true }
                        .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
                ) {
                    Text(country.flag, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.width(6.dp))
                    Text(country.dialCode, style = MaterialTheme.typography.titleSmall)
                    Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = InkSubtle)
                    VerticalDivider(Modifier.height(24.dp).padding(start = 4.dp), color = Line)
                }
            },
            shape = MaterialTheme.shapes.small,
            colors = fieldColors(),
            textStyle = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.fillMaxWidth()
        )
    }

    if (showPicker) {
        CountryPickerDialog(
            onDismiss = { showPicker = false },
            onSelect = {
                onCountryChange(it)
                showPicker = false
            }
        )
    }
}

@Composable
private fun CountryPickerDialog(onDismiss: () -> Unit, onSelect: (CountryCode) -> Unit) {
    val all = remember { getAllCountryCodes() }
    var query by remember { mutableStateOf("") }
    val filtered = remember(query) {
        if (query.isBlank()) all
        else all.filter {
            it.name.contains(query, true) || it.dialCode.contains(query) || it.iso.contains(query, true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Select country"), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(tr("Search country or code")) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                LazyColumn(Modifier.fillMaxWidth().height(300.dp)) {
                    items(filtered, key = { it.iso }) { c ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(c) }
                                .padding(vertical = 12.dp, horizontal = 4.dp)
                        ) {
                            Text(c.flag, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.width(12.dp))
                            Text(c.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Text(c.dialCode, style = MaterialTheme.typography.titleSmall, color = Brand)
                        }
                        HorizontalDivider(color = Line)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Close"), color = InkMuted) } },
        shape = MaterialTheme.shapes.large,
        containerColor = Surface
    )
}

// ---------------------------------------------------------------------------------------------
// Content building blocks
// ---------------------------------------------------------------------------------------------

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(actionLabel, style = MaterialTheme.typography.labelMedium, color = Brand)
            }
        }
    }
}

/** White rounded card with a hairline border; clickable when [onClick] is set. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = Surface,
    borderColor: Color = Line,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = CardDefaults.cardColors(containerColor = containerColor)
    val border = BorderStroke(1.dp, borderColor)
    val inner: @Composable ColumnScope.() -> Unit = { Column(Modifier.padding(contentPadding), content = content) }
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, colors = colors, border = border, content = inner)
    } else {
        Card(modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, colors = colors, border = border, content = inner)
    }
}

@Composable
fun IconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.Success,
    size: Dp = 44.dp,
    containerColor: Color? = null
) {
    val (fg, toneBg) = tone.colors()
    val bg = containerColor ?: toneBg
    Box(
        modifier = modifier.size(size).clip(CircleShape).background(bg),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
fun StatusPill(text: String, tone: Tone = Tone.Success, modifier: Modifier = Modifier) {
    val (fg, bg) = if (tone == Tone.Danger) Color.White to Danger else tone.colors()    // stands out on red cards too
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = fg,
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

/** Card row with an icon, title, subtitle and chevron — used for every "go to X" entry. */
@Composable
fun NavRowCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.Success
) {
    val danger = tone == Tone.Danger
    AppCard(
        modifier = modifier,
        onClick = onClick,
        containerColor = if (danger) DangerContainer else Surface,
        borderColor = if (danger) Danger.copy(alpha = 0.2f) else Line
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, tone = tone, containerColor = if (danger) Surface else null)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = if (danger) Danger else Ink)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = InkMuted)
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = if (danger) Danger else InkSubtle
            )
        }
    }
}

data class Stat(val value: String, val label: String)

@Composable
fun StatsCard(stats: List<Stat>, modifier: Modifier = Modifier, title: String? = null) {
    AppCard(modifier) {
        if (title != null) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(12.dp))
        }
        Row(Modifier.fillMaxWidth()) {
            stats.forEachIndexed { i, stat ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stat.value, style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        stat.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted,
                        textAlign = TextAlign.Center
                    )
                }
                if (i < stats.lastIndex) VerticalDivider(Modifier.height(40.dp).align(Alignment.CenterVertically), color = Line)
            }
        }
    }
}

/** How full the glasses' battery is. Turns amber at 20%, when it needs charging soon. */
@Composable
fun BatteryLabel(level: Int, modifier: Modifier = Modifier) {
    val low = level <= LOW_BATTERY
    val color = if (low) Warning else InkMuted
    Row(
        modifier.semantics(mergeDescendants = true) { contentDescription = tr("Battery {0} percent", level) + if (low) tr(", low") else "" },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(width = 24.dp, height = 12.dp).border(1.5.dp, color, RoundedCornerShape(3.dp)).padding(3.dp)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(level.coerceIn(4, 100) / 100f).background(color, RoundedCornerShape(1.dp)))
        }
        Box(Modifier.size(width = 2.dp, height = 5.dp).background(color))
        Spacer(Modifier.width(6.dp))
        Text("$level%", style = MaterialTheme.typography.labelMedium, color = color)
    }
}

const val LOW_BATTERY = 20

/** Actions that stay in reach at the bottom of a screen, however long it is. */
@Composable
fun BottomActions(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = Surface, shadowElevation = 12.dp) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = Dimens.ScreenPadding, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

/** Circular avatar with initials. [online] adds a dot: filled when the glasses are on, hollow when not. */
@Composable
fun PersonAvatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    online: Boolean? = null
) {
    Box(modifier.size(size)) {
        AvatarCircle(name, size)
        if (online != null) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(size * 0.3f)
                    .background(Surface, CircleShape)
                    .padding(2.dp)
                    .border(2.dp, if (online) Brand else InkSubtle, CircleShape)
                    .background(if (online) Brand else Surface, CircleShape)
            )
        }
    }
}

@Composable
private fun AvatarCircle(name: String, size: Dp) {
    Box(
        modifier = Modifier.size(size).clip(CircleShape).background(BrandSoft),
        contentAlignment = Alignment.Center
    ) {
        val initials = name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }
        Text(
            initials.ifEmpty { "?" },
            style = if (size >= 72.dp) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
            color = Navy
        )
    }
}

@Composable
fun LoadingOverlay(message: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(enabled = true, onClick = {}),
        contentAlignment = Alignment.Center
    ) {
        AppCard(Modifier.padding(48.dp).wrapContentWidth(), contentPadding = PaddingValues(24.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Brand)
                Spacer(Modifier.height(16.dp))
                Text(message, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

@Composable
fun PagerDots(
    count: Int,
    selected: Int,
    modifier: Modifier = Modifier,
    activeColor: Color = Brand,
    inactiveColor: Color = Line
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { i ->
            Box(
                Modifier
                    .height(6.dp)
                    .width(if (i == selected) 24.dp else 8.dp)
                    .clip(CircleShape)
                    .background(if (i == selected) activeColor else inactiveColor)
            )
        }
    }
}

/** Curved header with the logo, shared by Sign in and Sign up. */
@Composable
fun AuthHeader(modifier: Modifier = Modifier) {
    val curve = remember {
        GenericShape { size, _ ->
            moveTo(0f, 0f)
            lineTo(0f, size.height - 48f)
            quadraticTo(size.width / 2f, size.height + 48f, size.width, size.height - 48f)
            lineTo(size.width, 0f)
            close()
        }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(200.dp)
            .clip(curve)
            .background(Brush.verticalGradient(listOf(Navy, Indigo, Brand))),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(R.drawable.app_logo),
            contentDescription = tr("GABAI logo"),
            contentScale = ContentScale.Fit,
            modifier = Modifier.statusBarsPadding().size(96.dp)
        )
    }
}

/** Grey rounded block standing in for a map or photo that isn't wired up yet. */
@Composable
fun MediaPlaceholder(label: String, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Box(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(Skeleton)
            .border(1.dp, Line, MaterialTheme.shapes.small),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (icon != null) Icon(icon, contentDescription = null, tint = InkSubtle, modifier = Modifier.size(28.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = InkSubtle)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Dialog
// ---------------------------------------------------------------------------------------------

/**
 * The one modal style used across the app: icon tile + close button, title, description,
 * optional content (e.g. form fields) and a Cancel / Confirm button pair.
 * Set [destructive] for actions like sign out or delete — the confirm button turns red.
 */
@Composable
fun AppDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmText: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    icon: ImageVector? = null,
    dismissText: String? = tr("Cancel"),      // null: only the confirm button
    destructive: Boolean = false,
    confirmLoading: Boolean = false,
    content: (@Composable ColumnScope.() -> Unit)? = null
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = Surface),
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = Dimens.ScreenPadding)
                .imePadding()
        ) {
            Column(Modifier.padding(Dimens.ScreenPadding)) {
                Row(verticalAlignment = Alignment.Top) {
                    if (icon != null) {
                        Box(
                            Modifier
                                .size(48.dp)
                                .clip(MaterialTheme.shapes.small)
                                .border(1.dp, Line, MaterialTheme.shapes.small),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(icon, contentDescription = null, tint = if (destructive) Danger else Ink)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onDismiss, modifier = Modifier.offset(x = 12.dp, y = (-12).dp)) {
                        Icon(Icons.Default.Close, contentDescription = tr("Close"), tint = InkMuted)
                    }
                }
                Spacer(Modifier.height(Dimens.ItemGap))
                Text(title, style = MaterialTheme.typography.titleLarge)
                if (description != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(description, style = MaterialTheme.typography.bodyMedium, color = InkMuted)
                }
                if (content != null) {
                    Spacer(Modifier.height(Dimens.FieldGap))
                    content()
                }
                Spacer(Modifier.height(Dimens.SectionGap))
                Row(horizontalArrangement = Arrangement.spacedBy(Dimens.ItemGap)) {
                    if (dismissText != null) SecondaryButton(dismissText, onClick = onDismiss, modifier = Modifier.weight(1f))
                    PrimaryButton(
                        confirmText,
                        onClick = onConfirm,
                        loading = confirmLoading,
                        containerColor = if (destructive) Danger else Brand,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

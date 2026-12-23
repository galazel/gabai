package com.example.myapplication.screens

import com.example.myapplication.ui.Language
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.myapplication.models.ProfileUpdate
import com.example.myapplication.api_service.RetrofitClient
import com.example.myapplication.api_service.SessionManager
import com.example.myapplication.models.UserProfile
import com.example.myapplication.ui.*
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.theme.*
import kotlinx.coroutines.launch

/** The signed-in parent's own account (Profile tab). */
@Composable
fun EditProfileScreen(onSignOut: () -> Unit) {
    val loader = rememberLoader { RetrofitClient.api.getProfile() }
    var confirmSignOut by remember { mutableStateOf(false) }

    AppScaffold(title = tr("My profile")) { padding ->
        LoadContent(loader, Modifier.padding(padding)) { profile ->
            ProfileForm(
                profile = profile,
                onSaved = { loader.set(it) },
                onSignOut = { confirmSignOut = true },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .imePadding()
            )
        }
    }

    if (confirmSignOut) {
        AppDialog(
            title = tr("Sign out?"),
            description = tr("You'll stop receiving alerts on this phone until you sign in again."),
            icon = Icons.AutoMirrored.Filled.Logout,
            onDismiss = { confirmSignOut = false },
            confirmText = tr("Sign out"),
            onConfirm = {
                confirmSignOut = false
                onSignOut()
            },
            destructive = true
        )
    }
}

@Composable
private fun ProfileForm(
    profile: UserProfile,
    onSaved: (UserProfile) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    // Google accounts sign in through Google, so email and password are managed there.
    val isGoogle = profile.provider.equals("google", ignoreCase = true)

    var name by rememberSaveable(profile.id) { mutableStateOf(profile.name) }
    var email by rememberSaveable(profile.id) { mutableStateOf(profile.email) }
    var newPassword by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun nameError() = Validators.name(name)
    fun emailError() = if (isGoogle) null else Validators.email(email)
    fun passwordError() = if (isGoogle) null else Validators.optionalNewPassword(newPassword)
    fun confirmError() = if (newPassword.isEmpty()) null else Validators.confirmPassword(newPassword, confirmPassword)

    val changed = name.trim() != profile.name || (!isGoogle && email.trim() != profile.email) || newPassword.isNotEmpty()

    fun save() {
        submitted = true
        focusManager.clearFocus()
        if (listOf(nameError(), emailError(), passwordError(), confirmError()).any { it != null } || saving) return
        val body = ProfileUpdate(
            name = name.trim().takeIf { it != profile.name },
            email = email.trim().takeIf { !isGoogle && it != profile.email },
            newPassword = newPassword.takeIf { !isGoogle && it.isNotEmpty() }
        )
        saving = true
        error = null
        scope.launch {
            try {
                val res = RetrofitClient.api.updateProfile(body)
                // The token is tied to the email, so the server sends a fresh one.
                SessionManager.saveSession(context, res.accessToken, res.email, res.name)
                onSaved(UserProfile(res.id, res.email, res.name, res.phone, res.provider, res.language))
                newPassword = ""
                confirmPassword = ""
                submitted = false
                Toast.makeText(context, tr("Profile updated"), Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                error = friendlyError(e)
            } finally {
                saving = false
            }
        }
    }

    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimens.ScreenPadding)
    ) {
        PersonAvatar(name.ifBlank { profile.name }, size = 112.dp, modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(8.dp))
        Text(
            if (isGoogle) tr("Signed in with Google") else tr("Signed in with email"),
            style = MaterialTheme.typography.bodySmall,
            color = InkMuted,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )

        Spacer(Modifier.height(Dimens.SectionGap))
        ChoiceField(
            label = tr("Language of the app"),
            selected = Language.current,
            options = AppLanguage.entries,
            onSelect = {
                Language.choose(context, it)
                scope.launch { Language.sync(context) }
            },
            text = { it.label },
            supportingText = tr("Alerts, messages and the AI's explanations use it too.")
        )

        Spacer(Modifier.height(Dimens.SectionGap))
        SectionHeader(tr("Account details"))
        Spacer(Modifier.height(Dimens.ItemGap))

        FormField(
            label = tr("Full name"),
            value = name,
            onValueChange = { name = it },
            error = nameError().takeIf { submitted },
            capitalization = KeyboardCapitalization.Words
        )
        Spacer(Modifier.height(Dimens.FieldGap))
        FormField(
            label = tr("Email"),
            value = email,
            onValueChange = { email = it },
            error = emailError().takeIf { submitted },
            keyboardType = KeyboardType.Email,
            enabled = !isGoogle,
            supportingText = if (isGoogle) tr("Managed by your Google account") else null
        )

        if (!isGoogle) {
            Spacer(Modifier.height(Dimens.SectionGap))
            SectionHeader(tr("Change password"))
            Spacer(Modifier.height(Dimens.ItemGap))

            FormField(
                label = tr("New password"),
                value = newPassword,
                onValueChange = { newPassword = it },
                placeholder = tr("Leave blank to keep current"),
                error = passwordError().takeIf { submitted },
                isPassword = true
            )
            if (newPassword.isNotEmpty()) {
                Spacer(Modifier.height(Dimens.FieldGap))
                FormField(
                    label = tr("Confirm new password"),
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    error = confirmError().takeIf { submitted || confirmPassword.isNotEmpty() },
                    isPassword = true
                )
            }
        }

        if (error != null) {
            Spacer(Modifier.height(Dimens.FieldGap))
            Text(error!!, style = MaterialTheme.typography.bodyMedium, color = Danger)
        }

        Spacer(Modifier.height(Dimens.SectionGap))
        PrimaryButton(tr("Save changes"), onClick = ::save, enabled = changed, loading = saving)
        Spacer(Modifier.height(Dimens.ItemGap))
        SecondaryButton(
            tr("Sign out"),
            onClick = onSignOut,
            icon = Icons.AutoMirrored.Filled.Logout,
            contentColor = Danger
        )
        Spacer(Modifier.height(Dimens.SectionGap))
    }
}

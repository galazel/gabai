package com.example.myapplication.screens

import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.myapplication.R
import com.example.myapplication.api_service.AuthResponse
import com.example.myapplication.api_service.LoginRequest
import com.example.myapplication.api_service.RetrofitClient
import com.example.myapplication.api_service.loginWithGoogle
import com.example.myapplication.ui.Validators
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.theme.*
import kotlinx.coroutines.launch
import com.example.myapplication.ui.tr

@Composable
fun SignInScreen(
    onSignInSuccess: (AuthResponse) -> Unit,
    onNavigateToSignUp: () -> Unit
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    // Errors are only shown after the first submit attempt, then update live as the user types.
    var submitted by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    val emailError = Validators.email(email).takeIf { submitted }
    val passwordError = Validators.loginPassword(password).takeIf { submitted }

    fun submit() {
        submitted = true
        focusManager.clearFocus()
        if (Validators.email(email) != null || Validators.loginPassword(password) != null) return
        loading = true
        error = null
        scope.launch {
            try {
                onSignInSuccess(RetrofitClient.api.login(LoginRequest(email.trim(), password)))
            } catch (e: Exception) {
                Log.e("AUTH_ERROR", "Login failed", e)
                error = friendlyAuthError(e)
            } finally {
                loading = false
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Canvas)) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
        ) {
            AuthHeader()

            Column(Modifier.padding(horizontal = Dimens.ScreenPadding)) {
                Spacer(Modifier.height(8.dp))
                Text(tr("Welcome back"), style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(4.dp))
                Text(tr("Sign in to keep an eye on your loved ones."), style = MaterialTheme.typography.bodyMedium, color = InkMuted)
                Spacer(Modifier.height(Dimens.SectionGap))

                FormField(
                    label = tr("Email"),
                    value = email,
                    onValueChange = { email = it; error = null },
                    placeholder = "you@email.com",
                    error = emailError,
                    keyboardType = KeyboardType.Email
                )
                Spacer(Modifier.height(Dimens.FieldGap))
                FormField(
                    label = tr("Password"),
                    value = password,
                    onValueChange = { password = it; error = null },
                    placeholder = tr("Your password"),
                    error = passwordError,
                    isPassword = true,
                    imeAction = ImeAction.Done,
                    keyboardActions = KeyboardActions(onDone = { submit() })
                )

                TextButton(
                    onClick = { Toast.makeText(context, tr("Password reset isn't available yet"), Toast.LENGTH_SHORT).show() },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(tr("Forgot password?"), style = MaterialTheme.typography.labelMedium, color = Brand)
                }

                error?.let { FormErrorBanner(it) }

                Spacer(Modifier.height(Dimens.ItemGap))
                PrimaryButton(tr("Sign in"), onClick = ::submit, loading = loading)

                OrDivider()

                SecondaryButton(
                    text = tr("Continue with Google"),
                    iconPainter = painterResource(R.drawable.google_g),
                    enabled = !loading,
                    onClick = {
                        loading = true
                        error = null
                        scope.launch {
                            try {
                                val result = loginWithGoogle(context)
                                // null means the user closed the account picker: nothing to report.
                                if (result != null) onSignInSuccess(result)
                            } catch (e: Exception) {
                                Log.e("AUTH_ERROR", "Google Login Exception", e)
                                error = friendlyAuthError(e)
                            } finally {
                                loading = false
                            }
                        }
                    }
                )

                AuthSwitchRow(prompt = tr("Don't have an account?"), action = tr("Sign up"), onClick = onNavigateToSignUp)
            }
        }

        if (loading) LoadingOverlay(tr("Signing you in…"))
    }
}

// ---- Pieces shared by Sign in / Sign up ---------------------------------------------------

@Composable
internal fun OrDivider() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = Dimens.FieldGap)
    ) {
        HorizontalDivider(Modifier.weight(1f), color = Line)
        Text(tr("or"), style = MaterialTheme.typography.bodySmall, color = InkSubtle, modifier = Modifier.padding(horizontal = 12.dp))
        HorizontalDivider(Modifier.weight(1f), color = Line)
    }
}

@Composable
internal fun AuthSwitchRow(prompt: String, action: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = Dimens.FieldGap),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(prompt, style = MaterialTheme.typography.bodyMedium, color = InkMuted)
        TextButton(onClick = onClick) {
            Text(action, style = MaterialTheme.typography.titleSmall, color = Brand)
        }
    }
}

@Composable
internal fun FormErrorBanner(message: String, actionLabel: String? = null, onAction: () -> Unit = {}) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
            .background(DangerContainer, MaterialTheme.shapes.small)
            .padding(start = 12.dp, end = if (actionLabel != null) 4.dp else 12.dp, top = 12.dp, bottom = 12.dp)
    ) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = Danger, modifier = Modifier.weight(1f))
        if (actionLabel != null) {
            TextButton(onClick = onAction) {
                Text(actionLabel, style = MaterialTheme.typography.labelLarge, color = Brand)
            }
        }
    }
}

/** Auth errors use the server's own message ("Invalid email or password", "Email already registered"). */
@Suppress("UNUSED_PARAMETER")
internal fun friendlyAuthError(e: Exception, signUp: Boolean = false): String =
    com.example.myapplication.ui.friendlyError(e)

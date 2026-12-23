package com.example.myapplication.screens

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.myapplication.R
import com.example.myapplication.api_service.AuthResponse
import com.example.myapplication.api_service.RegisterRequest
import com.example.myapplication.api_service.RetrofitClient
import com.example.myapplication.api_service.loginWithGoogle
import com.example.myapplication.ui.Validators
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.theme.*
import kotlinx.coroutines.launch
import com.example.myapplication.ui.tr

@Composable
fun SetupAccount(
    onSignUpSuccess: (AuthResponse) -> Unit,
    onNavigateToSignIn: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // An email the server already has an account for; blocks re-sending it until it's changed.
    var takenEmail by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    fun nameError() = Validators.name(name, tr("Full name"))
    fun normalizedEmail() = email.trim().lowercase()
    fun emailError() = Validators.email(email)
        ?: tr("An account with this email already exists").takeIf { normalizedEmail() == takenEmail }
    fun passwordError() = Validators.newPassword(password)
    fun confirmError() = Validators.confirmPassword(password, confirmPassword)

    fun submit() {
        submitted = true
        focusManager.clearFocus()
        val invalid = listOf(nameError(), emailError(), passwordError(), confirmError()).any { it != null }
        if (invalid) return
        loading = true
        error = null
        scope.launch {
            try {
                val auth = RetrofitClient.api.register(
                    RegisterRequest(
                        name = name.trim(),
                        email = normalizedEmail(),
                        password = password
                    )
                )
                onSignUpSuccess(auth)
            } catch (e: Exception) {
                Log.e("AUTH_ERROR", "Register failed", e)
                if (e is retrofit2.HttpException && e.code() == 409) takenEmail = normalizedEmail()
                error = friendlyAuthError(e, signUp = true)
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
                Text(tr("Create your account"), style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    tr("It takes a minute. You'll add a loved one next."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted
                )
                Spacer(Modifier.height(Dimens.SectionGap))

                FormField(
                    label = tr("Full name"),
                    value = name,
                    onValueChange = { name = it; error = null },
                    placeholder = "Juan Dela Cruz",
                    error = nameError().takeIf { submitted },
                    capitalization = KeyboardCapitalization.Words
                )
                Spacer(Modifier.height(Dimens.FieldGap))
                FormField(
                    label = tr("Email"),
                    value = email,
                    onValueChange = { email = it; error = null },
                    placeholder = "you@email.com",
                    error = emailError().takeIf { submitted },
                    keyboardType = KeyboardType.Email
                )
                Spacer(Modifier.height(Dimens.FieldGap))
                FormField(
                    label = tr("Password"),
                    value = password,
                    onValueChange = { password = it; error = null },
                    placeholder = tr("At least {0} characters", Validators.MIN_PASSWORD_LENGTH),
                    error = passwordError().takeIf { submitted },
                    supportingText = tr("Use {0}+ characters with a letter and a number", Validators.MIN_PASSWORD_LENGTH),
                    isPassword = true
                )
                Spacer(Modifier.height(Dimens.FieldGap))
                FormField(
                    label = tr("Confirm password"),
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it; error = null },
                    placeholder = tr("Re-enter your password"),
                    // Show a mismatch as soon as they've typed something, not only after submit.
                    error = confirmError().takeIf { submitted || confirmPassword.isNotEmpty() },
                    isPassword = true,
                    imeAction = ImeAction.Done,
                    keyboardActions = KeyboardActions(onDone = { submit() })
                )

                Spacer(Modifier.height(Dimens.SectionGap))
                error?.let {
                    FormErrorBanner(
                        it,
                        actionLabel = tr("Sign in instead").takeIf { takenEmail != null && normalizedEmail() == takenEmail },
                        onAction = onNavigateToSignIn
                    )
                }
                PrimaryButton(tr("Create account"), onClick = ::submit, loading = loading)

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
                                if (result != null) onSignUpSuccess(result)
                            } catch (e: Exception) {
                                Log.e("AUTH_ERROR", "Google Sign up error", e)
                                error = friendlyAuthError(e, signUp = true)
                            } finally {
                                loading = false
                            }
                        }
                    }
                )

                AuthSwitchRow(prompt = tr("Already have an account?"), action = tr("Sign in"), onClick = onNavigateToSignIn)
            }
        }

        if (loading) LoadingOverlay(tr("Creating your account…"))
    }
}

package com.example.ui.screens

import android.util.Patterns
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.data.auth.onGoogleSignInClicked
import com.example.data.auth.sendPasswordReset
import com.example.data.auth.signInWithEmail
import com.example.data.auth.signUpWithEmail
import com.example.data.local.DashboardHistoryPrefs
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.SaaSCard
import com.example.ui.components.blueHeaderGradientBrush
import com.example.ui.theme.EmeraldContainerLight
import com.example.ui.theme.EmeraldOnContainerLight
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.LocalIsDarkTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private enum class AuthMode {
    LOGIN,
    SIGN_UP
}

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = LocalIsDarkTheme.current
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val historyPrefs = remember(context) { DashboardHistoryPrefs(context.applicationContext) }

    var authMode by remember { mutableStateOf(AuthMode.LOGIN) }
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var confirmPasswordVisible by remember { mutableStateOf(false) }
    var rememberMe by remember { mutableStateOf(true) }

    var isLoading by remember { mutableStateOf(false) }
    var isGoogleLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var infoMessage by remember { mutableStateOf<String?>(null) }
    var showForgotDialog by remember { mutableStateOf(false) }
    var activeInfoPage by remember { mutableStateOf<PublicInfoPage?>(null) }

    LaunchedEffect(historyPrefs) {
        val (savedRemember, savedEmail) = historyPrefs.observeRememberedAuth().first()
        rememberMe = savedRemember
        if (savedRemember && savedEmail.isNotBlank() && email.isBlank()) {
            email = savedEmail
        }
    }

    activeInfoPage?.let { page ->
        PublicInfoScreen(
            initialPage = page,
            onClose = { activeInfoPage = null }
        )
        return
    }

    val headerBrush = remember(isDark) { blueHeaderGradientBrush(isDark) }

    val validateAndSubmit: () -> Unit = {
        errorMessage = null
        infoMessage = null
        val cleanName = fullName.trim()
        val cleanEmail = email.trim()

        val validationError = when {
            authMode == AuthMode.SIGN_UP && cleanName.length < 2 ->
                "Please enter your full name."
            cleanEmail.isBlank() ->
                "Please enter your email address."
            !Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches() ->
                "Please enter a valid email address (for example, name@domain.com)."
            password.isBlank() ->
                "Please enter your password."
            authMode == AuthMode.SIGN_UP && password.length < 6 ->
                "Password must be at least 6 characters long."
            authMode == AuthMode.SIGN_UP && password != confirmPassword ->
                "Passwords do not match. Please re-type your password."
            else -> null
        }

        if (validationError != null) {
            errorMessage = validationError
        } else {
            isLoading = true
            val onDone = {
                scope.launch {
                    historyPrefs.saveRememberedAuth(rememberMe, cleanEmail)
                }
                isLoading = false
                onAuthSuccess()
            }
            val onFail: (String) -> Unit = { msg ->
                isLoading = false
                errorMessage = msg
            }
            if (authMode == AuthMode.LOGIN) {
                signInWithEmail(cleanEmail, password, onDone, onFail, scope)
            } else {
                signUpWithEmail(cleanName, cleanEmail, password, onDone, onFail, scope)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Tasteful blue gradient brand header banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(headerBrush)
                    .padding(horizontal = 20.dp, vertical = 22.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color.White.copy(alpha = 0.14f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.32f))
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_app_icon_emblem),
                            contentDescription = "EmailScoutier brand emblem",
                            modifier = Modifier
                                .padding(4.dp)
                                .size(58.dp)
                                .clip(RoundedCornerShape(14.dp)),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "EmailScoutier",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Prospecting & Gmail Outreach Workspace",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.88f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Main Auth Card
            SaaSCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Segmented Log In / Sign Up Switch
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            AuthSegmentTab(
                                label = "Log In",
                                selected = authMode == AuthMode.LOGIN,
                                onClick = {
                                    authMode = AuthMode.LOGIN
                                    errorMessage = null
                                    infoMessage = null
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("auth_tab_login")
                            )
                            AuthSegmentTab(
                                label = "Sign Up",
                                selected = authMode == AuthMode.SIGN_UP,
                                onClick = {
                                    authMode = AuthMode.SIGN_UP
                                    errorMessage = null
                                    infoMessage = null
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("auth_tab_signup")
                            )
                        }
                    }

                    AnimatedContent(
                        targetState = authMode,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "auth_mode_header"
                    ) { mode ->
                        Column {
                            Text(
                                text = if (mode == AuthMode.LOGIN) "Welcome back" else "Create your free account",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (mode == AuthMode.LOGIN) {
                                    "Sign in to access your campaigns, scraper & Gmail senders."
                                } else {
                                    "Get started with your private isolated workspace."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    errorMessage?.takeIf { it.isNotBlank() }?.let { errMsg ->
                        ErrorBannerCard(message = errMsg)
                    }

                    infoMessage?.takeIf { it.isNotBlank() }?.let { okMsg ->
                        val okBg = if (isDark) MaterialTheme.colorScheme.tertiaryContainer else EmeraldContainerLight
                        val okFg = if (isDark) MaterialTheme.colorScheme.onTertiaryContainer else EmeraldOnContainerLight
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = okBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Outlined.CheckCircleOutline,
                                    contentDescription = "Success",
                                    tint = if (isDark) okFg else EmeraldSuccess,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = okMsg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = okFg
                                )
                            }
                        }
                    }

                    // Full Name (Sign Up only)
                    AnimatedVisibility(visible = authMode == AuthMode.SIGN_UP) {
                        OutlinedTextField(
                            value = fullName,
                            onValueChange = { fullName = it },
                            label = { Text("Full Name") },
                            placeholder = { Text("Adeleke Samuel") },
                            leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Words,
                                imeAction = ImeAction.Next
                            ),
                            enabled = !isLoading && !isGoogleLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("auth_full_name_input")
                        )
                    }

                    // Email Address
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email Address") },
                        placeholder = { Text("you@example.com") },
                        leadingIcon = { Icon(Icons.Outlined.Email, contentDescription = null) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next
                        ),
                        enabled = !isLoading && !isGoogleLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_email_input")
                    )

                    // Password
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        placeholder = { Text(if (authMode == AuthMode.SIGN_UP) "At least 6 characters" else "Enter your password") },
                        leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                        trailingIcon = {
                            IconButton(
                                onClick = { passwordVisible = !passwordVisible },
                                modifier = Modifier.testTag("auth_toggle_password_visibility")
                            ) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (passwordVisible) "Hide password" else "Show password"
                                )
                            }
                        },
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = if (authMode == AuthMode.SIGN_UP) ImeAction.Next else ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { if (authMode == AuthMode.LOGIN && !isLoading && !isGoogleLoading) validateAndSubmit() }
                        ),
                        enabled = !isLoading && !isGoogleLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_password_input")
                    )

                    // Confirm Password (Sign Up only)
                    AnimatedVisibility(visible = authMode == AuthMode.SIGN_UP) {
                        OutlinedTextField(
                            value = confirmPassword,
                            onValueChange = { confirmPassword = it },
                            label = { Text("Confirm Password") },
                            placeholder = { Text("Re-enter your password") },
                            leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                            trailingIcon = {
                                IconButton(
                                    onClick = { confirmPasswordVisible = !confirmPasswordVisible },
                                    modifier = Modifier.testTag("auth_toggle_confirm_password_visibility")
                                ) {
                                    Icon(
                                        imageVector = if (confirmPasswordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = if (confirmPasswordVisible) "Hide confirm password" else "Show confirm password"
                                    )
                                }
                            },
                            visualTransformation = if (confirmPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { if (!isLoading && !isGoogleLoading) validateAndSubmit() }
                            ),
                            enabled = !isLoading && !isGoogleLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("auth_confirm_password_input")
                        )
                    }

                    // Remember Me + Forgot Password row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = !isLoading && !isGoogleLoading) {
                                    rememberMe = !rememberMe
                                }
                                .padding(end = 6.dp)
                                .testTag("auth_remember_me_row")
                        ) {
                            Checkbox(
                                checked = rememberMe,
                                onCheckedChange = { rememberMe = it },
                                enabled = !isLoading && !isGoogleLoading
                            )
                            Text(
                                text = "Remember email",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        if (authMode == AuthMode.LOGIN) {
                            TextButton(
                                onClick = {
                                    errorMessage = null
                                    showForgotDialog = true
                                },
                                enabled = !isLoading && !isGoogleLoading,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("auth_forgot_password_btn")
                            ) {
                                Text("Forgot password?", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    // Primary Email/Password Submit Button
                    Button(
                        onClick = validateAndSubmit,
                        enabled = !isLoading && !isGoogleLoading,
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("auth_submit_button")
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(if (authMode == AuthMode.LOGIN) "Signing in..." else "Creating account...")
                        } else {
                            Text(
                                text = if (authMode == AuthMode.LOGIN) "Log In" else "Create Account",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }

                    // Divider
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HorizontalDivider(modifier = Modifier.weight(1f))
                        Text(
                            text = "OR",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HorizontalDivider(modifier = Modifier.weight(1f))
                    }

                    // Google Sign-In Button (keeps existing Firebase Google users working seamlessly)
                    OutlinedButton(
                        onClick = {
                            errorMessage = null
                            infoMessage = null
                            isGoogleLoading = true
                            onGoogleSignInClicked(
                                context = context,
                                credentialManager = credentialManager,
                                onAuthSuccess = {
                                    isGoogleLoading = false
                                    onAuthSuccess()
                                },
                                onAuthError = { msg ->
                                    isGoogleLoading = false
                                    errorMessage = msg
                                },
                                scope = scope,
                                onAuthCancelled = { isGoogleLoading = false }
                            )
                        },
                        enabled = !isLoading && !isGoogleLoading,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("google_sign_in_button")
                    ) {
                        if (isGoogleLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Connecting Google...")
                        } else {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_google_g),
                                contentDescription = "Google logo",
                                tint = Color.Unspecified,
                                modifier = Modifier
                                    .size(20.dp)
                                    .testTag("google_g_icon")
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Continue with Google",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Compact Feature Highlights
            SaaSCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AuthHighlightRow(
                        icon = Icons.Outlined.MarkEmailRead,
                        title = "Verified Gmail API Sending",
                        subtitle = "Authorize sender accounts directly via Google OAuth."
                    )
                    AuthHighlightRow(
                        icon = Icons.Outlined.CloudDone,
                        title = "Chunked Scraper & Background Queues",
                        subtitle = "Unlimited store discovery and persistent delivery."
                    )
                    AuthHighlightRow(
                        icon = Icons.Outlined.Analytics,
                        title = "Private & Isolated Workspace",
                        subtitle = "Your campaigns, leads & inbox stay scoped to your account."
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Shield,
                    contentDescription = "Secured by Firebase Auth",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Secured by Firebase Auth · Passwords are never stored locally",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { activeInfoPage = PublicInfoPage.HOME },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("auth_link_overview")
                ) {
                    Text("About", style = MaterialTheme.typography.labelMedium)
                }
                TextButton(
                    onClick = { activeInfoPage = PublicInfoPage.PRIVACY },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("auth_link_privacy")
                ) {
                    Text("Privacy Policy", style = MaterialTheme.typography.labelMedium)
                }
                TextButton(
                    onClick = { activeInfoPage = PublicInfoPage.TERMS },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("auth_link_terms")
                ) {
                    Text("Terms", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }

    if (showForgotDialog) {
        ForgotPasswordDialog(
            initialEmail = email,
            onDismiss = { showForgotDialog = false },
            onSendReset = { resetEmail ->
                showForgotDialog = false
                isLoading = true
                errorMessage = null
                infoMessage = null
                sendPasswordReset(
                    email = resetEmail,
                    onSuccess = { msg ->
                        isLoading = false
                        infoMessage = msg
                    },
                    onError = { msg ->
                        isLoading = false
                        errorMessage = msg
                    },
                    scope = scope
                )
            }
        )
    }
}

@Composable
private fun AuthSegmentTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
        tonalElevation = if (selected) 2.dp else 0.dp,
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}

@Composable
private fun ForgotPasswordDialog(
    initialEmail: String,
    onDismiss: () -> Unit,
    onSendReset: (String) -> Unit
) {
    var resetEmail by remember(initialEmail) { mutableStateOf(initialEmail) }
    var localError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reset Password") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Enter your account email and we will send a password reset link via Firebase Auth.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = resetEmail,
                    onValueChange = {
                        resetEmail = it
                        localError = null
                    },
                    label = { Text("Email Address") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    isError = localError != null,
                    supportingText = localError?.let { msg -> { Text(msg) } },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("forgot_password_email_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = resetEmail.trim()
                    if (!Patterns.EMAIL_ADDRESS.matcher(clean).matches()) {
                        localError = "Please enter a valid email address."
                    } else {
                        onSendReset(clean)
                    }
                },
                modifier = Modifier.testTag("forgot_password_send_btn")
            ) {
                Text("Send Reset Link")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun AuthHighlightRow(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

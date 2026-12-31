package com.example.ui.screens

import android.util.Patterns
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockReset
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.credentials.CredentialManager
import com.example.R
import com.example.data.auth.onGoogleSignInClicked
import com.example.data.auth.sendPasswordReset
import com.example.data.auth.signInWithEmail
import com.example.data.auth.signUpWithEmail
import com.example.data.local.DashboardHistoryPrefs
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.OnboardingFormCard
import com.example.ui.components.OnboardingGlassChipData
import com.example.ui.components.OnboardingInputShape
import com.example.ui.components.OnboardingSecondaryButton
import com.example.ui.components.OnboardingSplitScaffold
import com.example.ui.components.OnboardingVisualSpec
import com.example.ui.components.PrimaryBrandButton
import com.example.ui.components.onboardingOutlinedTextFieldColors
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
    val credentialManager = remember(context) {
        runCatching { CredentialManager.create(context) }.getOrNull()
    }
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
        val saved = runCatching { historyPrefs.observeRememberedAuth().first() }.getOrNull()
        if (saved != null) {
            rememberMe = saved.first
            if (saved.first && saved.second.isNotBlank() && email.isBlank()) {
                email = saved.second
            }
        }
    }

    activeInfoPage?.let { page ->
        PublicInfoScreen(
            initialPage = page,
            onClose = { activeInfoPage = null }
        )
        return
    }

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
                errorMessage = com.example.util.AppErrorMapper.sanitizeUserMessage(
                    msg,
                    fallback = if (authMode == AuthMode.SIGN_UP) {
                        "Unable to create account right now. Please try again."
                    } else {
                        "Unable to sign in right now. Please try again."
                    }
                )
            }
            if (authMode == AuthMode.LOGIN) {
                signInWithEmail(cleanEmail, password, onDone, onFail, scope)
            } else {
                signUpWithEmail(cleanName, cleanEmail, password, onDone, onFail, scope)
            }
        }
    }

    val visualSpec = remember(authMode) {
        OnboardingVisualSpec(
            badgeText = "EMAILSCOUTIER",
            title = if (authMode == AuthMode.LOGIN) {
                "Smarter outreach from one workspace"
            } else {
                "Launch your private outreach workspace"
            },
            subtitle = "Discover verified store leads, craft tailored messages, and send via Gmail OAuth.",
            primaryChip = OnboardingGlassChipData(
                icon = Icons.Outlined.MarkEmailRead,
                label = "Verified Delivery",
                value = "Gmail OAuth"
            ),
            secondaryChip = OnboardingGlassChipData(
                icon = Icons.Outlined.CloudDone,
                label = "Bulk Discovery",
                value = "Chunked Scraper"
            ),
            tertiaryChip = OnboardingGlassChipData(
                icon = Icons.Outlined.AutoAwesome,
                label = "Personalization",
                value = "Per-Store AI Messaging"
            ),
            stepIndex = null
        )
    }

    val fieldColors = onboardingOutlinedTextFieldColors()

    OnboardingSplitScaffold(
        visualSpec = visualSpec,
        footerContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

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
                    Text(
                        text = "About",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                TextButton(
                    onClick = { activeInfoPage = PublicInfoPage.PRIVACY },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("auth_link_privacy")
                ) {
                    Text(
                        text = "Privacy Policy",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                TextButton(
                    onClick = { activeInfoPage = PublicInfoPage.TERMS },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("auth_link_terms")
                ) {
                    Text(
                        text = "Terms",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    ) {
        // Editorial Greeting Header
        AnimatedContent(
            targetState = authMode,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "auth_mode_header"
        ) { mode ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (mode == AuthMode.LOGIN) "Welcome back" else "Create your free account",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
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

        // Segmented Log In / Sign Up Switch
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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

        errorMessage?.takeIf { it.isNotBlank() }?.let { errMsg ->
            ErrorBannerCard(message = errMsg)
        }

        infoMessage?.takeIf { it.isNotBlank() }?.let { okMsg ->
            val okBg = if (isDark) MaterialTheme.colorScheme.tertiaryContainer else EmeraldContainerLight
            val okFg = if (isDark) MaterialTheme.colorScheme.onTertiaryContainer else EmeraldOnContainerLight
            Surface(
                shape = RoundedCornerShape(14.dp),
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
                shape = OnboardingInputShape,
                colors = fieldColors,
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
            shape = OnboardingInputShape,
            colors = fieldColors,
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
            shape = OnboardingInputShape,
            colors = fieldColors,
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
                shape = OnboardingInputShape,
                colors = fieldColors,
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
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !isLoading && !isGoogleLoading) {
                        rememberMe = !rememberMe
                    }
                    .padding(end = 6.dp)
                    .testTag("auth_remember_me_row")
            ) {
                Checkbox(
                    checked = rememberMe,
                    onCheckedChange = { rememberMe = it },
                    enabled = !isLoading && !isGoogleLoading,
                    colors = CheckboxDefaults.colors(
                        checkedColor = MaterialTheme.colorScheme.primary,
                        checkmarkColor = MaterialTheme.colorScheme.onPrimary
                    )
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
                    Text(
                        text = "Forgot password?",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            }
        }

        // Primary EmailScoutier Blue Submit Button
        PrimaryBrandButton(
            onClick = validateAndSubmit,
            text = if (authMode == AuthMode.LOGIN) "Log In" else "Create Account",
            isLoading = isLoading,
            loadingText = if (authMode == AuthMode.LOGIN) "Signing in..." else "Creating account...",
            enabled = !isLoading && !isGoogleLoading,
            modifier = Modifier.testTag("auth_submit_button")
        )

        // Divider
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HorizontalDivider(
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.outlineVariant
            )
            Text(
                text = "OR",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HorizontalDivider(
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.outlineVariant
            )
        }

        // Continue with Google (Multicolor 'G' preserved)
        OnboardingSecondaryButton(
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
            modifier = Modifier.testTag("google_sign_in_button")
        ) {
            if (isGoogleLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Connecting Google...",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                )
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
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (authMode == AuthMode.LOGIN) "New to EmailScoutier?" else "Already have an account?",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(
                onClick = {
                    authMode = if (authMode == AuthMode.LOGIN) AuthMode.SIGN_UP else AuthMode.LOGIN
                    errorMessage = null
                    infoMessage = null
                },
                enabled = !isLoading && !isGoogleLoading,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("auth_switch_mode_link")
            ) {
                Text(
                    text = if (authMode == AuthMode.LOGIN) "Create one" else "Log In",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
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
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        tonalElevation = 0.dp,
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimary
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
    val fieldColors = onboardingOutlinedTextFieldColors()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            OnboardingFormCard(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)),
                        modifier = Modifier.size(46.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.LockReset,
                                contentDescription = "Reset password",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Reset Password",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Password recovery via Firebase Auth",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    text = "Enter your account email and we will send a password reset link to your inbox.",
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
                    placeholder = { Text("you@example.com") },
                    leadingIcon = { Icon(Icons.Outlined.Email, contentDescription = null) },
                    shape = OnboardingInputShape,
                    colors = fieldColors,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Done
                    ),
                    isError = localError != null,
                    supportingText = localError?.let { msg -> { Text(msg) } },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("forgot_password_email_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .height(48.dp)
                            .weight(0.40f)
                    ) {
                        Text(
                            text = "Cancel",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    PrimaryBrandButton(
                        onClick = {
                            val clean = resetEmail.trim()
                            if (!Patterns.EMAIL_ADDRESS.matcher(clean).matches()) {
                                localError = "Please enter a valid email address."
                            } else {
                                onSendReset(clean)
                            }
                        },
                        text = "Send Reset Link",
                        modifier = Modifier
                            .weight(0.60f)
                            .testTag("forgot_password_send_btn")
                    )
                }
            }
        }
    }
}

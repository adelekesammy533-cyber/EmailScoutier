package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MarkEmailUnread
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.auth.CountryDialCode
import com.example.auth.VerificationSupport
import com.example.data.auth.applyEmailVerificationCode
import com.example.data.auth.linkOrUpdatePhoneCredential
import com.example.data.auth.reloadAndCheckEmailVerified
import com.example.data.auth.sendEmailVerificationLink
import com.example.data.auth.startPhoneVerification
import com.example.data.auth.verifyPhoneOtpAndLink
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.FrostedCircleIconButton
import com.example.ui.components.SaaSCard
import com.example.ui.components.blueHeaderGradientBrush
import com.example.ui.theme.AmberContainerLight
import com.example.ui.theme.AmberOnContainerLight
import com.example.ui.theme.EmeraldContainerLight
import com.example.ui.theme.EmeraldOnContainerLight
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.MonoFontFamily
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.delay

/**
 * Reusable country dial-code dropdown paired with a phone number field.
 * Outputs normalized E.164 values through [VerificationSupport.combineToE164].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CountryDialCodePhoneRow(
    selectedCountry: CountryDialCode,
    localNumber: String,
    onCountrySelected: (CountryDialCode) -> Unit,
    onLocalNumberChange: (String) -> Unit,
    isError: Boolean = false,
    errorMessage: String? = null,
    enabled: Boolean = true,
    countryTestTag: String = "phone_country_code_dropdown",
    phoneTestTag: String = "phone_number_input",
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            ExposedDropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { if (enabled) expanded = !expanded },
                modifier = Modifier.width(126.dp)
            ) {
                OutlinedTextField(
                    value = selectedCountry.label,
                    onValueChange = {},
                    readOnly = true,
                    enabled = enabled,
                    label = { Text("Code") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                    singleLine = true,
                    modifier = Modifier
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = enabled)
                        .fillMaxWidth()
                        .testTag(countryTestTag)
                )
                ExposedDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    modifier = Modifier.heightIn(max = 320.dp)
                ) {
                    VerificationSupport.COUNTRY_DIAL_CODES.forEach { country ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = country.fullLabel,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            onClick = {
                                onCountrySelected(country)
                                expanded = false
                            }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = localNumber,
                onValueChange = { raw ->
                    onLocalNumberChange(raw.filter { it.isDigit() || it == ' ' || it == '-' || it == '(' || it == ')' || it == '+' }.take(20))
                },
                enabled = enabled,
                label = { Text("Phone Number *") },
                placeholder = { Text(if (selectedCountry.dialCode == "+1") "555 234 5678" else "803 123 4567") },
                leadingIcon = { Icon(Icons.Outlined.Phone, contentDescription = null) },
                isError = isError,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
                modifier = Modifier
                    .weight(1f)
                    .testTag(phoneTestTag)
            )
        }
        if (isError && !errorMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 4.dp)
            )
        }
    }
}

/**
 * 6-digit OTP entry input using a single synchronized [BasicTextField] layered over
 * 6 styled digit boxes. Supports auto-advance, clean backspace, and SMS snippet paste.
 */
@Composable
fun OtpCodeInputBoxes(
    otpValue: String,
    onOtpChange: (String) -> Unit,
    enabled: Boolean = true,
    isError: Boolean = false,
    onDone: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val focusRequester = remember { FocusRequester() }
    val digits = otpValue.take(VerificationSupport.OTP_LENGTH)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) {
                runCatching { focusRequester.requestFocus() }
            },
        contentAlignment = Alignment.Center
    ) {
        // Hidden/transparent real input capturing keyboard typing, backspace & paste
        BasicTextField(
            value = digits,
            onValueChange = { raw ->
                val sanitized = VerificationSupport.sanitizeOtpInput(raw)
                onOtpChange(sanitized)
            },
            enabled = enabled,
            singleLine = true,
            cursorBrush = SolidColor(Color.Transparent),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            decorationBox = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                ) {
                    repeat(VerificationSupport.OTP_LENGTH) { index ->
                        val ch = digits.getOrNull(index)?.toString().orEmpty()
                        val isActive = index == digits.length && enabled
                        val borderColor = when {
                            isError -> MaterialTheme.colorScheme.error
                            isActive -> MaterialTheme.colorScheme.primary
                            ch.isNotEmpty() -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                            else -> MaterialTheme.colorScheme.outlineVariant
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (ch.isNotEmpty()) MaterialTheme.colorScheme.surfaceContainerLow
                                    else MaterialTheme.colorScheme.surface
                                )
                                .border(
                                    width = if (isActive) 2.dp else 1.dp,
                                    color = borderColor,
                                    shape = RoundedCornerShape(12.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = ch,
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .testTag("otp_code_input")
        )
    }
}

@Composable
private fun VerificationSuccessBanner(text: String) {
    val isDark = LocalIsDarkTheme.current
    val bg = if (isDark) MaterialTheme.colorScheme.tertiaryContainer else EmeraldContainerLight
    val fg = if (isDark) MaterialTheme.colorScheme.onTertiaryContainer else EmeraldOnContainerLight
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bg,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.CheckCircleOutline,
                contentDescription = "Success",
                tint = if (isDark) fg else EmeraldSuccess,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = fg
            )
        }
    }
}

@Composable
private fun AdminSetupRequiredBanner(message: String) {
    val isDark = LocalIsDarkTheme.current
    val bg = if (isDark) Color(0xFF422006) else AmberContainerLight
    val fg = if (isDark) Color(0xFFFEF3C7) else AmberOnContainerLight
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.3f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("phone_setup_required_banner")
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = "Firebase setup required",
                tint = fg,
                modifier = Modifier.size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Firebase Phone Auth Setup Required",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = fg
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = fg
                )
            }
        }
    }
}

/**
 * Mandatory Email Verification gate shown after email/password sign-up (or re-login
 * while unverified). Also reused inside [EmailVerificationDialog] from Settings.
 */
@Composable
fun EmailVerificationScreen(
    userEmail: String,
    isModal: Boolean = false,
    onEmailVerified: () -> Unit,
    onSignOutOrClose: () -> Unit
) {
    if (!isModal) {
        BackHandler(enabled = true) { /* blocked until verified or signed out */ }
    }
    val scope = rememberCoroutineScope()
    val isDark = LocalIsDarkTheme.current
    val headerBrush = remember(isDark) { blueHeaderGradientBrush(isDark) }

    var isSending by remember { mutableStateOf(false) }
    var isChecking by remember { mutableStateOf(false) }
    var isApplyingCode by remember { mutableStateOf(false) }
    var cooldownSeconds by remember { mutableIntStateOf(0) }
    var actionCodeInput by remember { mutableStateOf("") }
    var showCodeField by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(cooldownSeconds) {
        if (cooldownSeconds > 0) {
            delay(1000L)
            cooldownSeconds--
        }
    }

    val busy = isSending || isChecking || isApplyingCode

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(headerBrush)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .align(Alignment.Center)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Verify Your Email",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                    Text(
                        text = if (isModal) "Account verification" else "Step 1 of 3 · Confirm your email address",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                FrostedCircleIconButton(
                    onClick = onSignOutOrClose,
                    enabled = !busy,
                    contentDescription = if (isModal) "Close" else "Sign out",
                    modifier = Modifier.testTag(if (isModal) "email_verify_close_btn" else "email_verify_sign_out_icon_btn")
                ) {
                    Icon(
                        imageVector = if (isModal) Icons.Outlined.Close else Icons.AutoMirrored.Outlined.Logout,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Outlined.MarkEmailUnread,
                                        contentDescription = "Verification email",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Check your inbox",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = userEmail.ifBlank { "Your registered email" },
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Text(
                            text = "We sent a verification link to your email address. Open the email (check Spam/Promotions if you don't see it), tap the link, and then tap \"I've verified — check again\" below.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        statusMessage?.let { VerificationSuccessBanner(it) }
                        errorMessage?.let { ErrorBannerCard(it) }

                        Button(
                            onClick = {
                                errorMessage = null
                                statusMessage = null
                                isChecking = true
                                reloadAndCheckEmailVerified(
                                    onResult = { verified, err ->
                                        isChecking = false
                                        when {
                                            verified -> onEmailVerified()
                                            !err.isNullOrBlank() -> errorMessage = err
                                            else -> errorMessage = "Your email is not verified yet. Open the link we sent to ${userEmail.ifBlank { "your inbox" }} and try again."
                                        }
                                    },
                                    scope = scope
                                )
                            },
                            enabled = !busy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("email_verify_check_btn")
                        ) {
                            if (isChecking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Checking...")
                            } else {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("I've verified — check again")
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                errorMessage = null
                                statusMessage = null
                                isSending = true
                                sendEmailVerificationLink(
                                    onSuccess = { msg ->
                                        isSending = false
                                        if (msg.contains("already verified", ignoreCase = true)) {
                                            onEmailVerified()
                                        } else {
                                            statusMessage = msg
                                            cooldownSeconds = VerificationSupport.RESEND_COOLDOWN_SECONDS
                                        }
                                    },
                                    onError = { msg ->
                                        isSending = false
                                        errorMessage = msg
                                    },
                                    scope = scope
                                )
                            },
                            enabled = !busy && cooldownSeconds == 0,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("email_verify_resend_btn")
                        ) {
                            if (isSending) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Sending...")
                            } else {
                                Text(
                                    if (cooldownSeconds > 0) VerificationSupport.formatCooldown(cooldownSeconds)
                                    else "Resend verification email"
                                )
                            }
                        }

                        HorizontalDivider()

                        TextButton(
                            onClick = { showCodeField = !showCodeField },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("email_verify_toggle_code_btn")
                        ) {
                            Text(
                                if (showCodeField) "Hide code / link entry"
                                else "Have a verification code or link?"
                            )
                        }

                        AnimatedVisibility(visible = showCodeField) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = actionCodeInput,
                                    onValueChange = { actionCodeInput = it },
                                    label = { Text("Verification code or link") },
                                    placeholder = { Text("Paste code or full email link") },
                                    singleLine = true,
                                    enabled = !busy,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("email_verify_code_input")
                                )
                                OutlinedButton(
                                    onClick = {
                                        errorMessage = null
                                        statusMessage = null
                                        isApplyingCode = true
                                        applyEmailVerificationCode(
                                            rawCodeOrLink = actionCodeInput,
                                            onVerified = {
                                                isApplyingCode = false
                                                actionCodeInput = ""
                                                onEmailVerified()
                                            },
                                            onError = { err ->
                                                isApplyingCode = false
                                                errorMessage = err
                                            },
                                            scope = scope
                                        )
                                    },
                                    enabled = !busy && actionCodeInput.isNotBlank(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("email_verify_apply_code_btn")
                                ) {
                                    if (isApplyingCode) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Verifying...")
                                    } else {
                                        Text("Verify Code / Link")
                                    }
                                }
                            }
                        }
                    }
                }

                if (!isModal) {
                    TextButton(
                        onClick = onSignOutOrClose,
                        enabled = !busy,
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .height(48.dp)
                            .testTag("email_verify_sign_out_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.Logout,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sign Out & Switch Account", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

/**
 * Mandatory Phone Verification screen using Firebase Phone Auth SMS OTP linking.
 * Displays clear plain-English setup instructions if Phone Auth or SHA fingerprints
 * are not configured in Firebase Console. Never logs or stores OTP codes.
 */
@Composable
fun PhoneVerificationScreen(
    initialPhone: String,
    initialCountryName: String = "",
    isModal: Boolean = false,
    onPhoneVerified: (e164Phone: String) -> Unit,
    onPhoneNumberChanged: (e164Phone: String) -> Unit = {},
    onSignOutOrClose: () -> Unit
) {
    if (!isModal) {
        BackHandler(enabled = true) { /* blocked until verified or signed out */ }
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = LocalIsDarkTheme.current
    val headerBrush = remember(isDark) { blueHeaderGradientBrush(isDark) }

    val (initCountry, initLocal) = remember(initialPhone, initialCountryName) {
        VerificationSupport.splitE164(initialPhone, initialCountryName)
    }
    var selectedCountry by remember(initCountry) { mutableStateOf(initCountry) }
    var localNumber by remember(initLocal) { mutableStateOf(initLocal) }
    var activeE164 by remember { mutableStateOf("") }

    var verificationId by remember { mutableStateOf<String?>(null) }
    var resendToken by remember { mutableStateOf<PhoneAuthProvider.ForceResendingToken?>(null) }
    // Ephemeral in-memory OTP state — never persisted or logged
    var otpCode by remember { mutableStateOf("") }

    var isSendingSms by remember { mutableStateOf(false) }
    var isVerifyingOtp by remember { mutableStateOf(false) }
    var cooldownSeconds by remember { mutableIntStateOf(0) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSetupError by remember { mutableStateOf(false) }
    var phoneFieldError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(cooldownSeconds) {
        if (cooldownSeconds > 0) {
            delay(1000L)
            cooldownSeconds--
        }
    }

    val isOtpStage = !verificationId.isNullOrBlank()
    val busy = isSendingSms || isVerifyingOtp

    val triggerSendSms: (isResend: Boolean) -> Unit = { isResend ->
        errorMessage = null
        statusMessage = null
        isSetupError = false
        val validationErr = VerificationSupport.validatePhoneWithDialCode(selectedCountry.dialCode, localNumber)
        if (validationErr != null) {
            phoneFieldError = validationErr
        } else {
            phoneFieldError = null
            val e164 = VerificationSupport.combineToE164(selectedCountry.dialCode, localNumber)
            activeE164 = e164
            onPhoneNumberChanged(e164)
            isSendingSms = true
            startPhoneVerification(
                context = context,
                e164Phone = e164,
                resendingToken = if (isResend) resendToken else null,
                onCodeSent = { vId, token ->
                    isSendingSms = false
                    verificationId = vId
                    resendToken = token
                    otpCode = ""
                    cooldownSeconds = VerificationSupport.RESEND_COOLDOWN_SECONDS
                    statusMessage = "A 6-digit verification code was sent to ${VerificationSupport.maskPhone(e164)}."
                },
                onAutoVerified = { credential ->
                    isSendingSms = false
                    isVerifyingOtp = true
                    linkOrUpdatePhoneCredential(
                        credential = credential,
                        expectedE164Phone = e164,
                        onSuccess = { verifiedPhone ->
                            isVerifyingOtp = false
                            otpCode = ""
                            onPhoneVerified(verifiedPhone)
                        },
                        onError = { msg, setupMissing ->
                            isVerifyingOtp = false
                            isSetupError = setupMissing
                            errorMessage = msg
                        },
                        scope = scope
                    )
                },
                onError = { msg, setupMissing ->
                    isSendingSms = false
                    isSetupError = setupMissing
                    errorMessage = msg
                }
            )
        }
    }

    val submitOtp: () -> Unit = submit@{
        val vId = verificationId ?: return@submit
        errorMessage = null
        statusMessage = null
        isSetupError = false
        if (otpCode.length != VerificationSupport.OTP_LENGTH) {
            errorMessage = "Enter the full 6-digit code from your SMS."
            return@submit
        }
        isVerifyingOtp = true
        verifyPhoneOtpAndLink(
            verificationId = vId,
            rawOtpCode = otpCode,
            expectedE164Phone = activeE164,
            onSuccess = { verifiedPhone ->
                isVerifyingOtp = false
                otpCode = ""
                onPhoneVerified(verifiedPhone)
            },
            onError = { msg, setupMissing ->
                isVerifyingOtp = false
                isSetupError = setupMissing
                errorMessage = msg
            },
            scope = scope
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(headerBrush)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .align(Alignment.Center)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Verify Your Phone",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                    Text(
                        text = if (isModal) "SMS phone verification" else "Step 3 of 3 · Secure your workspace with SMS",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                FrostedCircleIconButton(
                    onClick = onSignOutOrClose,
                    enabled = !busy,
                    contentDescription = if (isModal) "Close" else "Sign out",
                    modifier = Modifier.testTag(if (isModal) "phone_verify_close_btn" else "phone_verify_sign_out_icon_btn")
                ) {
                    Icon(
                        imageVector = if (isModal) Icons.Outlined.Close else Icons.AutoMirrored.Outlined.Logout,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isOtpStage) Icons.Outlined.Sms else Icons.Outlined.VerifiedUser,
                                        contentDescription = "Phone verification",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isOtpStage) "Enter 6-digit SMS code" else "Confirm your phone number",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (isOtpStage) {
                                        "Sent to $activeE164"
                                    } else {
                                        "Select your country code and receive a one-time SMS code via Firebase Phone Auth."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (!isOtpStage) {
                            CountryDialCodePhoneRow(
                                selectedCountry = selectedCountry,
                                localNumber = localNumber,
                                onCountrySelected = {
                                    selectedCountry = it
                                    phoneFieldError = null
                                },
                                onLocalNumberChange = {
                                    localNumber = it
                                    phoneFieldError = null
                                },
                                isError = phoneFieldError != null,
                                errorMessage = phoneFieldError,
                                enabled = !busy,
                                countryTestTag = "verify_phone_country_dropdown",
                                phoneTestTag = "verify_phone_number_input"
                            )

                            statusMessage?.let { VerificationSuccessBanner(it) }
                            if (isSetupError && !errorMessage.isNullOrBlank()) {
                                AdminSetupRequiredBanner(errorMessage.orEmpty())
                            } else {
                                errorMessage?.let { ErrorBannerCard(it) }
                            }

                            Button(
                                onClick = { triggerSendSms(false) },
                                enabled = !busy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("phone_verify_send_btn")
                            ) {
                                if (isSendingSms) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Sending SMS code...")
                                } else {
                                    Icon(Icons.Outlined.Sms, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Send 6-Digit SMS Code")
                                }
                            }
                        } else {
                            OtpCodeInputBoxes(
                                otpValue = otpCode,
                                onOtpChange = {
                                    otpCode = it
                                    errorMessage = null
                                },
                                enabled = !busy,
                                isError = !errorMessage.isNullOrBlank(),
                                onDone = submitOtp
                            )

                            Text(
                                text = "Paste the 6-digit code directly or type each digit. We never store your OTP code.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )

                            statusMessage?.let { VerificationSuccessBanner(it) }
                            if (isSetupError && !errorMessage.isNullOrBlank()) {
                                AdminSetupRequiredBanner(errorMessage.orEmpty())
                            } else {
                                errorMessage?.let { ErrorBannerCard(it) }
                            }

                            Button(
                                onClick = submitOtp,
                                enabled = !busy && otpCode.length == VerificationSupport.OTP_LENGTH,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("phone_verify_confirm_btn")
                            ) {
                                if (isVerifyingOtp) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Verifying code...")
                                } else {
                                    Text("Verify & Continue")
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { triggerSendSms(true) },
                                    enabled = !busy && cooldownSeconds == 0,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("phone_verify_resend_btn")
                                ) {
                                    Text(
                                        text = if (cooldownSeconds > 0) VerificationSupport.formatCooldown(cooldownSeconds)
                                        else "Resend code",
                                        maxLines = 1
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        verificationId = null
                                        otpCode = ""
                                        statusMessage = null
                                        errorMessage = null
                                        isSetupError = false
                                    },
                                    enabled = !busy,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("phone_verify_change_number_btn")
                                ) {
                                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Change number", maxLines = 1)
                                }
                            }
                        }
                    }
                }

                if (!isModal) {
                    TextButton(
                        onClick = onSignOutOrClose,
                        enabled = !busy,
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .height(48.dp)
                            .testTag("phone_verify_sign_out_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.Logout,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sign Out & Switch Account", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
fun EmailVerificationDialog(
    userEmail: String,
    onEmailVerified: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        EmailVerificationScreen(
            userEmail = userEmail,
            isModal = true,
            onEmailVerified = onEmailVerified,
            onSignOutOrClose = onDismiss
        )
    }
}

@Composable
fun PhoneVerificationDialog(
    initialPhone: String,
    initialCountryName: String,
    onPhoneVerified: (e164Phone: String) -> Unit,
    onPhoneNumberChanged: (e164Phone: String) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        PhoneVerificationScreen(
            initialPhone = initialPhone,
            initialCountryName = initialCountryName,
            isModal = true,
            onPhoneVerified = onPhoneVerified,
            onPhoneNumberChanged = onPhoneNumberChanged,
            onSignOutOrClose = onDismiss
        )
    }
}

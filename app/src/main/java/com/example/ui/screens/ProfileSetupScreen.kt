package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LocationCity
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.profile.AvatarCatalog
import com.example.profile.AvatarType
import com.example.profile.ProfileValidationErrors
import com.example.profile.ProfileValidator
import com.example.profile.UserProfileForm
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.FrostedCircleIconButton
import com.example.ui.components.InitialsGradientCircle
import com.example.ui.components.PresetAvatarVisual
import com.example.ui.components.SaaSCard
import com.example.ui.components.UserAvatar
import com.example.ui.components.blueHeaderGradientBrush
import com.example.ui.components.encodePickedImageToDataUri
import com.example.ui.theme.LocalIsDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Compulsory onboarding screen shown immediately after account creation (or restart/re-login
 * when profile is incomplete). Navigation back past this screen is blocked until every required
 * field and avatar choice passes validation and saves to Firestore.
 */
@Composable
fun ProfileCompletionScreen(
    initialForm: UserProfileForm,
    userEmail: String,
    isSaving: Boolean,
    errorMessage: String?,
    onSaveProfile: (UserProfileForm) -> Unit,
    onSignOut: () -> Unit
) {
    // Block hardware/gesture back navigation until profile is completed.
    BackHandler(enabled = true) { /* intentionally blocked until profile is completed */ }

    val isDark = LocalIsDarkTheme.current
    val headerBrush = remember(isDark) { blueHeaderGradientBrush(isDark) }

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
                    .widthIn(max = 640.dp)
                    .align(Alignment.Center)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Complete Your Profile",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                    Text(
                        text = "Step 2 of 3 · ${userEmail.ifBlank { "Complete your profile & avatar" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                FrostedCircleIconButton(
                    onClick = onSignOut,
                    enabled = !isSaving,
                    contentDescription = "Sign out",
                    modifier = Modifier.testTag("profile_gate_sign_out_btn")
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.Logout,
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
                    .widthIn(max = 640.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Required before entering EmailScoutier. Pick an avatar (or upload a photo) and complete all required fields.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }

            ProfileFormContent(
                initialForm = initialForm,
                userEmail = userEmail,
                isSaving = isSaving,
                externalError = errorMessage,
                submitLabel = "Complete & Enter Workspace",
                submitTestTag = "profile_complete_submit_btn",
                onSubmit = onSaveProfile
            )
            Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

/**
 * Full-screen dialog launched from Settings to edit the saved profile and avatar at any time.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileEditDialog(
    initialForm: UserProfileForm,
    userEmail: String,
    isSaving: Boolean,
    errorMessage: String?,
    onSaveProfile: (UserProfileForm) -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val headerBrush = remember(isDark) { blueHeaderGradientBrush(isDark) }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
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
            ) {
                TopAppBar(
                    windowInsets = WindowInsets.statusBars,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = Color.White,
                        navigationIconContentColor = Color.White
                    ),
                    title = {
                        Text(
                            text = "Edit Profile & Avatar",
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        FrostedCircleIconButton(
                            onClick = { if (!isSaving) onDismiss() },
                            enabled = !isSaving,
                            contentDescription = "Close profile editor",
                            modifier = Modifier.testTag("profile_edit_close_btn")
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(20.dp))
                        }
                    }
                )
            }
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .align(Alignment.CenterHorizontally)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                ProfileFormContent(
                    initialForm = initialForm,
                    userEmail = userEmail,
                    isSaving = isSaving,
                    externalError = errorMessage,
                    submitLabel = "Save Profile Changes",
                    submitTestTag = "profile_edit_save_btn",
                    onSubmit = onSaveProfile
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ProfileFormContent(
    initialForm: UserProfileForm,
    userEmail: String,
    isSaving: Boolean,
    externalError: String?,
    submitLabel: String,
    submitTestTag: String,
    onSubmit: (UserProfileForm) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var form by remember(initialForm) { mutableStateOf(initialForm) }
    var attemptedSubmit by remember { mutableStateOf(false) }
    var isProcessingPhoto by remember { mutableStateOf(false) }
    var photoError by remember { mutableStateOf<String?>(null) }
    var countryExpanded by remember { mutableStateOf(false) }

    val (initialDialCountry, initialLocalPhone) = remember(initialForm.phoneNumber, initialForm.country) {
        com.example.auth.VerificationSupport.splitE164(initialForm.phoneNumber, initialForm.country)
    }
    var selectedDialCountry by remember(initialDialCountry) { mutableStateOf(initialDialCountry) }
    var localPhoneNumber by remember(initialLocalPhone) { mutableStateOf(initialLocalPhone) }

    val validation: ProfileValidationErrors = remember(form) {
        ProfileValidator.validate(form)
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isProcessingPhoto = true
        photoError = null
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                encodePickedImageToDataUri(context, uri)
            }
            isProcessingPhoto = false
            res.onSuccess { dataUri ->
                form = form.copy(avatarType = AvatarType.PHOTO.key, avatarValue = dataUri)
            }.onFailure { err ->
                photoError = err.localizedMessage ?: "Could not load selected image."
            }
        }
    }

    val filteredCountries = remember(form.country) {
        val q = form.country.trim().lowercase()
        if (q.isBlank()) ProfileValidator.POPULAR_COUNTRIES
        else ProfileValidator.POPULAR_COUNTRIES.filter { it.lowercase().contains(q) }
    }

    // Live Avatar Preview & Picker Card
    SaaSCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                UserAvatar(
                    avatarType = form.avatarType,
                    avatarValue = form.avatarValue,
                    fullName = form.fullName,
                    email = userEmail,
                    size = 76.dp,
                    borderWidth = 2.dp,
                    borderColor = if (attemptedSubmit && validation.avatarError != null) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.testTag("profile_live_avatar_preview")
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Profile Picture / Avatar *",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = when (AvatarType.fromRaw(form.avatarType)) {
                            AvatarType.PHOTO -> "Custom photo selected"
                            AvatarType.PRESET -> "Built-in avatar: ${AvatarCatalog.findPreset(form.avatarValue)?.label ?: "Selected"}"
                            AvatarType.INITIALS -> "Initials gradient: ${AvatarCatalog.computeInitials(form.fullName, userEmail)}"
                            null -> "Required: upload a photo or pick one below"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        enabled = !isProcessingPhoto && !isSaving,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("profile_upload_photo_btn")
                    ) {
                        if (isProcessingPhoto) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (form.avatarType == AvatarType.PHOTO.key) "Change Photo" else "Upload Photo")
                    }
                }
            }

            photoError?.let { ErrorBannerCard(message = it) }
            if (attemptedSubmit && validation.avatarError != null) {
                Text(
                    text = validation.avatarError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("profile_avatar_error")
                )
            }

            Text(
                text = "Built-in Premium Avatars",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AvatarCatalog.PRESET_AVATARS.forEach { option ->
                    val selected = form.avatarType == AvatarType.PRESET.key && form.avatarValue == option.id
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                form = form.copy(
                                    avatarType = AvatarType.PRESET.key,
                                    avatarValue = option.id
                                )
                            }
                            .padding(4.dp)
                            .testTag("avatar_preset_${option.id}")
                    ) {
                        Box(contentAlignment = Alignment.BottomEnd) {
                            Surface(
                                shape = CircleShape,
                                border = BorderStroke(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                )
                            ) {
                                PresetAvatarVisual(option = option, size = 54.dp)
                            }
                            if (selected) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Outlined.Check,
                                            contentDescription = "Selected",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }

            Text(
                text = "Initials Gradient Avatars",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AvatarCatalog.INITIALS_GRADIENTS.forEach { grad ->
                    val selected = form.avatarType == AvatarType.INITIALS.key && form.avatarValue == grad.id
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                form = form.copy(
                                    avatarType = AvatarType.INITIALS.key,
                                    avatarValue = grad.id
                                )
                            }
                            .padding(4.dp)
                            .testTag("avatar_initials_${grad.id}")
                    ) {
                        Box(contentAlignment = Alignment.BottomEnd) {
                            Surface(
                                shape = CircleShape,
                                border = BorderStroke(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                )
                            ) {
                                InitialsGradientCircle(
                                    fullName = form.fullName,
                                    email = userEmail,
                                    startColor = Color(grad.startColorHex),
                                    endColor = Color(grad.endColorHex),
                                    size = 54.dp
                                )
                            }
                            if (selected) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Outlined.Check,
                                            contentDescription = "Selected",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = grad.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }

    // Profile Details Form Card
    SaaSCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Profile Details",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )

            OutlinedTextField(
                value = form.fullName,
                onValueChange = { form = form.copy(fullName = it) },
                label = { Text("Full Name *") },
                leadingIcon = { Icon(Icons.Outlined.PersonOutline, contentDescription = null) },
                isError = attemptedSubmit && validation.fullNameError != null,
                supportingText = if (attemptedSubmit && validation.fullNameError != null) {
                    { Text(validation.fullNameError) }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_full_name_input")
            )

            CountryDialCodePhoneRow(
                selectedCountry = selectedDialCountry,
                localNumber = localPhoneNumber,
                onCountrySelected = { dial ->
                    selectedDialCountry = dial
                    val e164 = com.example.auth.VerificationSupport.combineToE164(dial.dialCode, localPhoneNumber)
                    form = form.copy(
                        phoneNumber = e164.ifBlank { localPhoneNumber },
                        country = form.country.ifBlank { dial.countryName }
                    )
                },
                onLocalNumberChange = { rawLocal ->
                    localPhoneNumber = rawLocal
                    val e164 = com.example.auth.VerificationSupport.combineToE164(selectedDialCountry.dialCode, rawLocal)
                    form = form.copy(phoneNumber = e164.ifBlank { rawLocal })
                },
                isError = attemptedSubmit && validation.phoneError != null,
                errorMessage = if (attemptedSubmit) validation.phoneError else null,
                countryTestTag = "profile_country_code_dropdown",
                phoneTestTag = "profile_phone_input"
            )

            ExposedDropdownMenuBox(
                expanded = countryExpanded && filteredCountries.isNotEmpty(),
                onExpandedChange = { countryExpanded = !countryExpanded }
            ) {
                OutlinedTextField(
                    value = form.country,
                    onValueChange = {
                        form = form.copy(country = it)
                        countryExpanded = true
                    },
                    label = { Text("Country *") },
                    leadingIcon = { Icon(Icons.Outlined.Public, contentDescription = null) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = countryExpanded) },
                    isError = attemptedSubmit && validation.countryError != null,
                    supportingText = if (attemptedSubmit && validation.countryError != null) {
                        { Text(validation.countryError) }
                    } else null,
                    singleLine = true,
                    modifier = Modifier
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable, enabled = true)
                        .fillMaxWidth()
                        .testTag("profile_country_input")
                )
                ExposedDropdownMenu(
                    expanded = countryExpanded && filteredCountries.isNotEmpty(),
                    onDismissRequest = { countryExpanded = false }
                ) {
                    filteredCountries.take(10).forEach { countryName ->
                        DropdownMenuItem(
                            text = { Text(countryName) },
                            onClick = {
                                form = form.copy(country = countryName)
                                countryExpanded = false
                            }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = form.city,
                onValueChange = { form = form.copy(city = it) },
                label = { Text("City *") },
                leadingIcon = { Icon(Icons.Outlined.LocationCity, contentDescription = null) },
                isError = attemptedSubmit && validation.cityError != null,
                supportingText = if (attemptedSubmit && validation.cityError != null) {
                    { Text(validation.cityError) }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_city_input")
            )

            OutlinedTextField(
                value = form.businessRole,
                onValueChange = { form = form.copy(businessRole = it) },
                label = { Text("Business / Role *") },
                placeholder = { Text("e.g., Agency Owner, Founder") },
                leadingIcon = { Icon(Icons.Outlined.Badge, contentDescription = null) },
                isError = attemptedSubmit && validation.businessRoleError != null,
                supportingText = if (attemptedSubmit && validation.businessRoleError != null) {
                    { Text(validation.businessRoleError) }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_role_input")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ProfileValidator.ROLE_SUGGESTIONS.forEach { role ->
                    FilterChip(
                        selected = form.businessRole.equals(role, ignoreCase = true),
                        onClick = { form = form.copy(businessRole = role) },
                        label = { Text(role) }
                    )
                }
            }

            OutlinedTextField(
                value = form.website,
                onValueChange = { form = form.copy(website = it) },
                label = { Text("Website (Optional)") },
                placeholder = { Text("https://yourstore.com") },
                leadingIcon = { Icon(Icons.Outlined.Language, contentDescription = null) },
                isError = attemptedSubmit && validation.websiteError != null,
                supportingText = if (attemptedSubmit && validation.websiteError != null) {
                    { Text(validation.websiteError) }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_website_input")
            )
        }
    }

    if (attemptedSubmit && !validation.isValid) {
        validation.summaryMessage?.let { ErrorBannerCard(message = it) }
    }
    externalError?.let { ErrorBannerCard(message = it) }

    Button(
        onClick = {
            attemptedSubmit = true
            if (validation.isValid) {
                onSubmit(form)
            }
        },
        enabled = !isSaving && !isProcessingPhoto,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .testTag(submitTestTag)
    ) {
        if (isSaving) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = 2.dp
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Saving...")
        } else {
            Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(submitLabel)
        }
    }
}

package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LocationCity
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.auth.VerificationSupport
import com.example.profile.AvatarCatalog
import com.example.profile.AvatarType
import com.example.profile.ProfileValidationErrors
import com.example.profile.ProfileValidator
import com.example.profile.UserProfileForm
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.InitialsGradientCircle
import com.example.ui.components.OnboardingGlassChipData
import com.example.ui.components.OnboardingInputShape
import com.example.ui.components.OnboardingSecondaryButton
import com.example.ui.components.OnboardingSplitScaffold
import com.example.ui.components.OnboardingVisualSpec
import com.example.ui.components.PresetAvatarVisual
import com.example.ui.components.PrimaryBrandButton
import com.example.ui.components.UserAvatar
import com.example.ui.components.encodePickedImageToDataUri
import com.example.ui.components.onboardingOutlinedTextFieldColors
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

    val visualSpec = remember(userEmail) {
        OnboardingVisualSpec(
            badgeText = "STEP 2 OF 3 · PROFILE",
            title = "Complete your workspace profile",
            subtitle = "Pick your avatar and confirm details for ${userEmail.ifBlank { "your account" }}.",
            primaryChip = OnboardingGlassChipData(
                icon = Icons.Outlined.Badge,
                label = "Identity",
                value = "Avatar & Role"
            ),
            secondaryChip = OnboardingGlassChipData(
                icon = Icons.Outlined.Public,
                label = "Location",
                value = "Country & City"
            ),
            tertiaryChip = OnboardingGlassChipData(
                icon = Icons.Outlined.Save,
                label = "Cloud Sync",
                value = "Saved to Account"
            ),
            stepIndex = 2,
            totalSteps = 3
        )
    }

    OnboardingSplitScaffold(
        visualSpec = visualSpec,
        topActionIcon = Icons.AutoMirrored.Outlined.Logout,
        topActionDescription = "Sign out",
        topActionEnabled = !isSaving,
        topActionTestTag = "profile_gate_sign_out_btn",
        onTopActionClick = onSignOut
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Complete Your Profile",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Step 2 of 3 · ${userEmail.ifBlank { "Complete your profile & avatar" }}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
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
    }
}

/**
 * Full-screen dialog launched from Settings to edit the saved profile and avatar at any time.
 */
@Composable
fun ProfileEditDialog(
    initialForm: UserProfileForm,
    userEmail: String,
    isSaving: Boolean,
    errorMessage: String?,
    onSaveProfile: (UserProfileForm) -> Unit,
    onDismiss: () -> Unit
) {
    val visualSpec = remember {
        OnboardingVisualSpec(
            badgeText = "PROFILE",
            title = "Edit profile & avatar",
            subtitle = "Update your display avatar, phone number, and business identity anytime.",
            primaryChip = OnboardingGlassChipData(
                icon = Icons.Outlined.AddAPhoto,
                label = "Avatar",
                value = "Photo or Preset"
            ),
            secondaryChip = OnboardingGlassChipData(
                icon = Icons.Outlined.Badge,
                label = "Business Role",
                value = "Workspace Info"
            ),
            tertiaryChip = OnboardingGlassChipData(
                icon = Icons.Outlined.Language,
                label = "Public Link",
                value = "Optional Website"
            ),
            stepIndex = null
        )
    }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        OnboardingSplitScaffold(
            visualSpec = visualSpec,
            topActionIcon = Icons.Outlined.Close,
            topActionDescription = "Close profile editor",
            topActionEnabled = !isSaving,
            topActionTestTag = "profile_edit_close_btn",
            onTopActionClick = { if (!isSaving) onDismiss() }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Edit Profile & Avatar",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = userEmail.ifBlank { "Keep your workspace profile up to date" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            ProfileFormContent(
                initialForm = initialForm,
                userEmail = userEmail,
                isSaving = isSaving,
                externalError = errorMessage,
                submitLabel = "Save Profile Changes",
                submitTestTag = "profile_edit_save_btn",
                onSubmit = onSaveProfile
            )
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
        VerificationSupport.splitE164(initialForm.phoneNumber, initialForm.country)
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
                photoError = com.example.util.AppErrorMapper.sanitizeUserMessage(
                    err.localizedMessage ?: err.message,
                    "Could not load selected image."
                )
            }
        }
    }

    val filteredCountries = remember(form.country) {
        val q = form.country.trim().lowercase()
        if (q.isBlank()) ProfileValidator.POPULAR_COUNTRIES
        else ProfileValidator.POPULAR_COUNTRIES.filter { it.lowercase().contains(q) }
    }

    val fieldColors = onboardingOutlinedTextFieldColors()

    // Live Avatar Preview & Picker Section inside obsidian/light nested surface
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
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
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Profile Picture / Avatar *",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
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
                    OnboardingSecondaryButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        enabled = !isProcessingPhoto && !isSaving,
                        modifier = Modifier.testTag("profile_upload_photo_btn")
                    ) {
                        if (isProcessingPhoto) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (form.avatarType == AvatarType.PHOTO.key) "Change Photo" else "Upload Photo",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                        )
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
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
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
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }

            Text(
                text = "Initials Gradient Avatars",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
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
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }

    // Profile Details Form Fields inside the Form Card
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Profile Details",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )

        OutlinedTextField(
            value = form.fullName,
            onValueChange = { form = form.copy(fullName = it) },
            label = { Text("Full Name *") },
            leadingIcon = { Icon(Icons.Outlined.PersonOutline, contentDescription = null) },
            shape = OnboardingInputShape,
            colors = fieldColors,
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
                val e164 = VerificationSupport.combineToE164(dial.dialCode, localPhoneNumber)
                form = form.copy(
                    phoneNumber = e164.ifBlank { localPhoneNumber },
                    country = form.country.ifBlank { dial.countryName }
                )
            },
            onLocalNumberChange = { rawLocal ->
                localPhoneNumber = rawLocal
                val e164 = VerificationSupport.combineToE164(selectedDialCountry.dialCode, rawLocal)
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
                shape = OnboardingInputShape,
                colors = fieldColors,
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
            shape = OnboardingInputShape,
            colors = fieldColors,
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
            shape = OnboardingInputShape,
            colors = fieldColors,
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
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ProfileValidator.ROLE_SUGGESTIONS.forEach { role ->
                FilterChip(
                    selected = form.businessRole.equals(role, ignoreCase = true),
                    onClick = { form = form.copy(businessRole = role) },
                    label = { Text(role) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
            }
        }

        OutlinedTextField(
            value = form.website,
            onValueChange = { form = form.copy(website = it) },
            label = { Text("Website (Optional)") },
            placeholder = { Text("https://yourstore.com") },
            leadingIcon = { Icon(Icons.Outlined.Language, contentDescription = null) },
            shape = OnboardingInputShape,
            colors = fieldColors,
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

    if (attemptedSubmit && !validation.isValid) {
        validation.summaryMessage?.let { ErrorBannerCard(message = it) }
    }
    externalError?.let { ErrorBannerCard(message = it) }

    PrimaryBrandButton(
        onClick = {
            attemptedSubmit = true
            if (validation.isValid) {
                onSubmit(form)
            }
        },
        text = submitLabel,
        isLoading = isSaving,
        loadingText = "Saving...",
        leadingIcon = Icons.Outlined.Save,
        enabled = !isSaving && !isProcessingPhoto,
        modifier = Modifier.testTag(submitTestTag)
    )
}

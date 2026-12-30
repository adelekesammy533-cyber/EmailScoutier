package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.components.SaaSCard

enum class PublicInfoPage(val label: String) {
    HOME("Overview"),
    PRIVACY("Privacy Policy"),
    TERMS("Terms of Service")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PublicInfoScreen(
    initialPage: PublicInfoPage,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activePage by remember(initialPage) { mutableStateOf(initialPage) }

    BackHandler(onBack = onClose)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(activePage.label) },
                navigationIcon = {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("public_info_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PublicInfoPage.entries.forEach { page ->
                    FilterChip(
                        selected = activePage == page,
                        onClick = { activePage = page },
                        label = { Text(page.label) },
                        modifier = Modifier.testTag("public_info_tab_${page.name.lowercase()}")
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (activePage) {
                    PublicInfoPage.HOME -> {
                        item {
                            InfoSectionCard(
                                title = "EmailScoutier — Gmail Campaign Management",
                                body = "EmailScoutier is a free Android email prospecting and outreach platform. Connect multiple independent Gmail accounts through Google OAuth 2.0, organize contacts and CSV imports, assign one dedicated sender per campaign, and audit real-time Gmail API delivery logs."
                            )
                        }
                        item {
                            InfoSectionCard(
                                title = "Key Capabilities",
                                bullets = listOf(
                                    "Connect 50+ independent Gmail accounts without overwriting existing connections.",
                                    "Strict single-sender campaign assignment with zero cross-account rotation.",
                                    "Interactive CSV import wizard, contact lists, and suppression compliance.",
                                    "Grouped campaigns view with live Gmail account status and delivery audit logs.",
                                    "Background scheduling with configurable intervals, daily limits, and instant Pause/Stop."
                                )
                            )
                        }
                        item {
                            InfoSectionCard(
                                title = "Contact & Support",
                                body = "Owner / Operator: Adeleke Samuel\nPrice: Free\nSupport & Privacy Email: samueladeleke533@gmail.com\nMailing Address: Ogun State, Nigeria\nWebsite: https://emailscoutier.web.app\nPrivacy Policy: https://emailscoutier.web.app/privacy\nTerms of Service: https://emailscoutier.web.app/terms"
                            )
                        }
                    }

                    PublicInfoPage.PRIVACY -> {
                        item {
                            InfoSectionCard(
                                title = "Effective & Updated Dates",
                                body = "Application: EmailScoutier (Free Android App)\nEffective Date: 30 December 2026\nLast Updated: 30 December 2026\nPrivacy Policy URL: https://emailscoutier.web.app/privacy"
                            )
                        }
                        item {
                            InfoSectionCard(
                                title = "1. Google Account Information Collected",
                                bullets = listOf(
                                    "App Sign-In (Firebase Authentication): Firebase UID, Google email address, and display name to isolate your private workspace (/users/{uid}).",
                                    "Connected Gmail Accounts (OAuth 2.0): Authorized Gmail address, Google account ID, display name, and profile image URL.",
                                    "Workspace Data: Contact lists, prospect records, campaign templates, sending settings, notifications, and delivery audit logs."
                                )
                            )
                        }
                        item {
                            InfoSectionCard(
                                title = "2. Gmail Permissions Used",
                                bullets = listOf(
                                    "openid, email, profile: Identify the selected Google account and prevent duplicate connections.",
                                    "gmail.send: Send direct emails and campaign emails strictly from the Gmail account you select.",
                                    "gmail.readonly: Call users/me/profile to verify the connected sender address and authorization status. EmailScoutier does not scan, download, index, or sell inbox message contents."
                                )
                            )
                        }
                        item {
                            InfoSectionCard(
                                title = "3. Storage, Encryption & Token Security",
                                bullets = listOf(
                                    "Per-user Firestore isolation enforced by zero-trust security rules (request.auth.uid == userId).",
                                    "OAuth access tokens are cached independently per account in protected runtime memory.",
                                    "Persisted token references for background sending are encrypted using AES-256-GCM via Android Keystore (TokenCipher). No OAuth client secrets or plaintext refresh tokens are embedded in the app.",
                                    "All traffic uses HTTPS/TLS. Release builds disable HTTP request logging and exclude local preferences from Android cloud backup."
                                )
                            )
                        }
                        item {
                            InfoSectionCard(
                                title = "4. Google Limited Use Disclosure",
                                body = "EmailScoutier's use and transfer to any other app of information received from Google APIs will adhere to the Google API Services User Data Policy, including the Limited Use requirements. We never sell Google user data, never use it for ads, never train AI/ML models on Gmail data, and never allow humans to read it except with affirmative consent or legal necessity."
                            )
                        }
                        item {
                            InfoSectionCard(
                                title = "5. Retention, Disconnecting & Data Deletion",
                                bullets = listOf(
                                    "Disconnect or delete any Gmail account inside Gmail Accounts to immediately clear stored encrypted token fields.",
                                    "Revoke access anytime via Google Account Permissions (myaccount.google.com/permissions).",
                                    "Request full workspace deletion by emailing samueladeleke533@gmail.com from your workspace Google account. Deletion is completed within 30 days after a verified request (unless retention is required by law)."
                                )
                            )
                        }
                        item {
                            InfoSectionCard(
                                title = "6. Contact Information",
                                body = "Owner / Operator: Adeleke Samuel\nPrivacy / Support Email: samueladeleke533@gmail.com\nMailing Address: Ogun State, Nigeria\nWebsite: https://emailscoutier.web.app\nPrivacy Policy URL: https://emailscoutier.web.app/privacy"
                            )
                        }
                    }

                    PublicInfoPage.TERMS -> {
                        item {
                            InfoSectionCard(
                                title = "Effective & Updated Dates",
                                body = "Application: EmailScoutier (Free Android App)\nEffective Date: 30 December 2026\nLast Updated: 30 December 2026\nTerms URL: https://emailscoutier.web.app/terms"
                            )
                        }
                        item {
                            InfoSectionCard(
                                title = "1. Eligibility & Account Responsibilities",
                                bullets = listOf(
                                    "Minimum age to use EmailScoutier is 18.",
                                    "Keep your Google account, Android device, and connected Gmail accounts secure.",
                                    "Only connect Gmail or Google Workspace accounts you own or are explicitly authorized to use.",
                                    "You are responsible for all contacts, messages, and campaigns created in your workspace."
                                )
                            )
                        }
                        item {
                            InfoSectionCard(
                                title = "2. Campaign & Email Sending Rules",
                                bullets = listOf(
                                    "Each campaign sends strictly through its single assigned connected Gmail account.",
                                    "Do not rotate accounts or attempt to evade Gmail API quotas, rate limits, or restrictions.",
                                    "Obtain required recipient permissions, honor unsubscribe requests promptly, and comply with CAN-SPAM, GDPR, CASL, and Gmail Program Policies."
                                )
                            )
                        }
                        item {
                            InfoSectionCard(
                                title = "3. Prohibited Uses & Enforcement",
                                bullets = listOf(
                                    "Spam, unsolicited bulk email, purchased/scraped lists, phishing, spoofing, malware, and unauthorized sending are strictly prohibited.",
                                    "We may suspend or terminate access for policy violations, abuse, or security risks.",
                                    "You may stop using the app, disconnect accounts, and request data deletion at any time."
                                )
                            )
                        }
                        item {
                            InfoSectionCard(
                                title = "4. Governing Law & Contact",
                                body = "Governing Law: Nigeria\nOwner / Operator: Adeleke Samuel\nPrice: Free\nSupport / Legal Email: samueladeleke533@gmail.com\nMailing Address: Ogun State, Nigeria\nWebsite: https://emailscoutier.web.app\nTerms URL: https://emailscoutier.web.app/terms"
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoSectionCard(
    title: String,
    body: String? = null,
    bullets: List<String> = emptyList()
) {
    SaaSCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!body.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (bullets.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                bullets.forEach { bullet ->
                    Row(modifier = Modifier.padding(vertical = 3.dp)) {
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = bullet,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

package com.example

import com.example.data.model.Campaign
import com.example.data.model.CampaignLog
import com.example.data.model.CampaignLogStatus
import com.example.data.model.Contact
import com.example.scraper.BulkEmailScraper
import com.example.scraper.EmailValidityLabel
import com.example.worker.AgentOperatorEngine
import com.example.worker.AssistantQuickAction
import com.example.worker.CampaignProTools
import com.example.worker.OperatorAccountOption
import com.example.worker.OperatorClearTarget
import com.example.worker.OperatorExportType
import com.example.worker.OperatorScreenTarget
import com.example.worker.OutreachAssistantEngine
import com.example.worker.PendingOperatorAction
import com.example.worker.ScoutDraftStage
import com.example.worker.SpamRiskLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V21ProFeaturesTest {

    private val sampleAccounts = listOf(
        OperatorAccountOption(id = "a1", email = "samvocal341@gmail.com", dailySent = 10, dailyLimit = 200),
        OperatorAccountOption(id = "a2", email = "maverick2luna@gmail.com", dailySent = 0, dailyLimit = 200)
    )

    @Test
    fun classifyEmail_labelsCorrectly() {
        assertEquals(EmailValidityLabel.VALID_BUSINESS, BulkEmailScraper.classifyEmail("alex@mystore.com"))
        assertEquals(EmailValidityLabel.GMAIL_PERSONAL, BulkEmailScraper.classifyEmail("owner@gmail.com"))
        assertEquals(EmailValidityLabel.ROLE_BASED, BulkEmailScraper.classifyEmail("support@mystore.com"))
        assertEquals(EmailValidityLabel.SUSPICIOUS, BulkEmailScraper.classifyEmail("not-an-email"))
    }

    @Test
    fun spamRiskAnalyzer_flagsHighRiskAndLowRisk() {
        val clean = CampaignProTools.analyzeSpamRisk(
            subject = "Quick idea for Example Store",
            body = "Hi Alex, I noticed a small checkout issue. Open to a brief summary?",
            hasUnsubscribeFooter = true
        )
        assertEquals(SpamRiskLevel.LOW, clean.level)

        val risky = CampaignProTools.analyzeSpamRisk(
            subject = "URGENT BUY NOW FREE MONEY!!!",
            body = "Click here guaranteed https://a.com https://b.com https://c.com",
            hasUnsubscribeFooter = false
        )
        assertEquals(SpamRiskLevel.HIGH, risky.level)
        assertTrue(risky.hints.isNotEmpty())
    }

    @Test
    fun pickAbSubject_isDeterministicAndRespectsBlankB() {
        assertEquals("Sub A", CampaignProTools.pickAbSubject("Sub A", "", "a@b.com"))
        val pick1 = CampaignProTools.pickAbSubject("Sub A", "Sub B", "test@example.com")
        val pick2 = CampaignProTools.pickAbSubject("Sub A", "Sub B", "test@example.com")
        assertEquals(pick1, pick2)
        assertTrue(pick1 == "Sub A" || pick1 == "Sub B")
    }

    @Test
    fun csvExports_includeHeadersAndNeutralizeFormulas() {
        val camp = Campaign(name = "=DangerCampaign")
        val logs = listOf(
            CampaignLog(
                recipientEmail = "lead@store.com",
                senderEmail = "me@gmail.com",
                status = CampaignLogStatus.SUBMITTED.name
            )
        )
        val campCsv = CampaignProTools.buildCampaignResultsCsv(camp, logs)
        assertTrue(campCsv.contains("Campaign,Recipient,Sender,Status"))
        assertTrue(campCsv.contains("\"'=DangerCampaign\""))

        val contactsCsv = CampaignProTools.buildContactsCsv(
            listOf(Contact(email = "a@store.com", firstName = "Sam", tags = listOf("vip", "store")))
        )
        assertTrue(contactsCsv.contains("Email,First Name,Last Name"))
        assertTrue(contactsCsv.contains("vip; store"))
    }

    @Test
    fun outreachAssistant_handlesQuickActions() {
        val cold = OutreachAssistantEngine.respond(
            userPrompt = "Write a cold email for acmeshop.com",
            quickAction = AssistantQuickAction.WRITE_COLD_EMAIL
        )
        assertTrue(cold.body.contains("acmeshop.com"))
        assertNotNull(cold.suggestedCta)

        val improved = OutreachAssistantEngine.respond(
            userPrompt = "Improve: URGENT!! BUY NOW free money",
            quickAction = AssistantQuickAction.IMPROVE_MESSAGE
        )
        assertTrue(improved.body.contains("Spam-risk check"))
    }

    @Test
    fun agentOperator_scout1000MultiStepFlowRequiresConfirmation() {
        val step1 = AgentOperatorEngine.handleCommand(
            rawInput = "scout 1000",
            activeScoutDraft = null,
            activeScoutStage = null,
            connectedAccounts = sampleAccounts
        )
        assertEquals(ScoutDraftStage.AWAITING_ACCOUNTS_AND_QUOTA, step1.nextScoutStage)
        assertTrue(step1.showAccountSelector)
        assertTrue(step1.showQuotaChoices)
        assertNull(step1.pendingAction)
        assertTrue(step1.message.contains("How many per Gmail account"))

        val step2 = AgentOperatorEngine.handleCommand(
            rawInput = "200 each using all accounts",
            activeScoutDraft = step1.nextScoutDraft,
            activeScoutStage = step1.nextScoutStage,
            connectedAccounts = sampleAccounts
        )
        assertEquals(ScoutDraftStage.AWAITING_CONFIRMATION, step2.nextScoutStage)
        assertTrue(step2.showPlanActions)
        val pending = step2.pendingAction as? PendingOperatorAction.ScoutPlan
        assertNotNull(pending)
        assertEquals(1000, pending?.plan?.totalTarget)
        assertEquals(200, pending?.plan?.perAccountLimit)
        assertEquals(2, pending?.plan?.selectedAccountIds?.size)
        assertTrue(step2.message.contains("CTA:"))
    }

    @Test
    fun agentOperator_alwaysConfirmsClearExportScraperAndUpdate() {
        val clearRes = AgentOperatorEngine.handleCommand("clear activity", null, null, sampleAccounts)
        val clearAction = clearRes.pendingAction as? PendingOperatorAction.ClearHistory
        assertEquals(OperatorClearTarget.ACTIVITY, clearAction?.target)

        val exportRes = AgentOperatorEngine.handleCommand("export contacts", null, null, sampleAccounts)
        val exportAction = exportRes.pendingAction as? PendingOperatorAction.ExportData
        assertEquals(OperatorExportType.CONTACTS_CSV, exportAction?.exportType)

        val scrapeRes = AgentOperatorEngine.handleCommand("scrape shopone.com shoptwo.com", null, null, sampleAccounts)
        val scrapeAction = scrapeRes.pendingAction as? PendingOperatorAction.StartScraper
        assertNotNull(scrapeAction)
        assertTrue(scrapeAction!!.domainsText.contains("shopone.com"))

        val updateRes = AgentOperatorEngine.handleCommand("update app", null, null, sampleAccounts)
        val updateAction = updateRes.pendingAction as? PendingOperatorAction.OpenUpdatePage
        assertEquals(AgentOperatorEngine.UPDATE_DOWNLOAD_URL, updateAction?.url)
    }

    @Test
    fun agentOperator_navigatesAndClarifiesUnclearCommands() {
        val navRes = AgentOperatorEngine.handleCommand("open analytics", null, null, sampleAccounts)
        assertEquals(OperatorScreenTarget.ANALYTICS, navRes.navigateImmediately)

        val vagueRes = AgentOperatorEngine.handleCommand("blorbxyz", null, null, sampleAccounts)
        assertNull(vagueRes.navigateImmediately)
        assertTrue(vagueRes.quickChoices.isNotEmpty())
    }
}

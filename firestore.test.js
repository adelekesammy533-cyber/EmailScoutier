const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

function validNow() {
  return new Date(Date.now() - 1500);
}

test("Unauthenticated user: cannot read or write any workspace collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("contacts").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("campaigns").doc("c1").set({
      userId: ALICE_UID,
      name: "Unauth",
    })
  );
});

test("User isolation: Bob cannot read or write Alice's contacts, campaigns, or notifications", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = validNow();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("contacts").doc("ct1").set({
      userId: ALICE_UID,
      email: "lead@acme.io",
      firstName: "Jane",
      lastName: "Doe",
      company: "Acme",
      role: "VP Sales",
      listId: "list1",
      listName: "Q1 SaaS",
      tags: ["enterprise"],
      status: "ACTIVE",
      source: "MANUAL",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("contacts").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("contacts").doc("ct1").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("contacts").doc("ct1").update({
      firstName: "Hacked",
      updatedAt: validNow(),
    })
  );
});

test("UserSettings: create, update, and shadow-field rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = validNow();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      dailySendQuota: 200,
      defaultSendIntervalSec: 15,
      notifyCampaignStart: true,
      notifyCampaignComplete: true,
      notifyCampaignError: true,
      notifyGmailAuth: true,
      unsubscribeFooterEnabled: true,
      unsubscribeFooterText: "Reply STOP to unsubscribe.",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      dailySendQuota: 350,
      updatedAt: validNow(),
    })
  );

  // Reject ghost field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: validNow(),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      dailySendQuota: 100,
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Campaigns & logs: create, run progress, terminal lock, and log creation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = validNow();

  const campaignRef = aliceDb.collection("users").doc(ALICE_UID).collection("campaigns").doc("camp1");
  await assertSucceeds(
    campaignRef.set({
      userId: ALICE_UID,
      name: "Q4 Founder Outreach",
      subject: "Quick question for {{company}}",
      bodyTemplate: "Hi {{firstName}}, reaching out about...",
      listId: "ALL_ACTIVE",
      listName: "All Active Contacts",
      senderAccountId: "acct1",
      senderEmail: "alice@gmail.com",
      senderAccountIds: ["acct1", "acct2"],
      senderEmails: ["alice@gmail.com", "alice.sales@gmail.com"],
      status: "DRAFT",
      intervalSeconds: 15,
      scheduledAtEpochMs: 0,
      totalRecipients: 10,
      processedCount: 0,
      submittedCount: 0,
      failedCount: 0,
      suppressedSkippedCount: 0,
      lastSentContactId: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Reject @DocumentId 'id' leakage
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("campaigns").doc("camp2").set({
      id: "camp2",
      userId: ALICE_UID,
      name: "Bad",
      subject: "Bad",
      bodyTemplate: "Bad",
      listId: "ALL_ACTIVE",
      listName: "All",
      senderAccountId: "acct1",
      senderEmail: "alice@gmail.com",
      senderAccountIds: ["acct1"],
      senderEmails: ["alice@gmail.com"],
      status: "DRAFT",
      intervalSeconds: 15,
      scheduledAtEpochMs: 0,
      totalRecipients: 0,
      processedCount: 0,
      submittedCount: 0,
      failedCount: 0,
      suppressedSkippedCount: 0,
      lastSentContactId: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Transition to RUNNING and then COMPLETED
  await assertSucceeds(
    campaignRef.update({
      status: "RUNNING",
      startedAt: validNow(),
      updatedAt: validNow(),
    })
  );

  await assertSucceeds(
    campaignRef.collection("logs").doc("log1").set({
      userId: ALICE_UID,
      campaignId: "camp1",
      contactId: "ct1",
      recipientEmail: "lead@acme.io",
      senderEmail: "alice@gmail.com",
      status: "SUBMITTED",
      gmailMessageId: "msg_abc_123",
      createdAt: validNow(),
    })
  );

  await assertSucceeds(
    campaignRef.update({
      status: "COMPLETED",
      processedCount: 1,
      submittedCount: 1,
      completedAt: validNow(),
      updatedAt: validNow(),
    })
  );

  // Terminal state lock: cannot update COMPLETED campaign
  await assertFails(
    campaignRef.update({
      status: "RUNNING",
      updatedAt: validNow(),
    })
  );
});

test("Multi-Gmail accounts & notifications: independent connections, default flag, and isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = validNow();

  const acctA = aliceDb.collection("users").doc(ALICE_UID).collection("gmail_accounts").doc("acct_a");
  const acctB = aliceDb.collection("users").doc(ALICE_UID).collection("gmail_accounts").doc("acct_b");

  await assertSucceeds(
    acctA.set({
      userId: ALICE_UID,
      email: "a@gmail.com",
      displayName: "Account A",
      googleAccountId: "gid_a",
      photoUrl: "https://example.com/a.jpg",
      encryptedAccessToken: "enc_a",
      encryptedRefreshToken: "play_services",
      tokenExpiryEpochMs: Date.now() + 3600000,
      status: "CONNECTED",
      defaultAccount: true,
      dailySentCount: 0,
      dailyLimit: 200,
      totalSentCount: 0,
      lastVerifiedAt: ts,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    acctB.set({
      userId: ALICE_UID,
      email: "b@gmail.com",
      displayName: "Account B",
      googleAccountId: "gid_b",
      photoUrl: "https://example.com/b.jpg",
      encryptedAccessToken: "enc_b",
      encryptedRefreshToken: "play_services",
      tokenExpiryEpochMs: Date.now() + 3600000,
      status: "CONNECTED",
      defaultAccount: false,
      dailySentCount: 0,
      dailyLimit: 200,
      totalSentCount: 0,
      lastVerifiedAt: ts,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Unauthenticated users cannot read or write gmail_accounts
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("gmail_accounts").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("gmail_accounts").doc("acct_unauth").set({
      userId: ALICE_UID,
      email: "unauth@gmail.com",
      displayName: "Unauth",
      status: "CONNECTED",
      dailySentCount: 0,
      dailyLimit: 200,
      totalSentCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Switch default to B and disconnect A independently
  await assertSucceeds(acctA.update({ defaultAccount: false, status: "DISCONNECTED", updatedAt: validNow() }));
  await assertSucceeds(acctB.update({ defaultAccount: true, lastUsedAt: validNow(), updatedAt: validNow() }));

  // Minimal create (optional fields omitted) succeeds for owner
  const acctC = aliceDb.collection("users").doc(ALICE_UID).collection("gmail_accounts").doc("acct_c_gmail_com");
  await assertSucceeds(
    acctC.set({
      userId: ALICE_UID,
      email: "c@gmail.com",
      displayName: "Account C",
      status: "CONNECTED",
      dailySentCount: 0,
      dailyLimit: 200,
      totalSentCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(acctC.get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("gmail_accounts").get());
  await assertSucceeds(acctC.delete());

  // Bob cannot read, create, update, or delete Alice's Gmail connections
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("gmail_accounts").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("gmail_accounts").doc("acct_a").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("gmail_accounts").doc("acct_bob").set({
      userId: ALICE_UID,
      email: "hijack@gmail.com",
      displayName: "Hijack",
      status: "CONNECTED",
      dailySentCount: 0,
      dailyLimit: 200,
      totalSentCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("gmail_accounts").doc("acct_a").delete());

  const notifRef = aliceDb.collection("users").doc(ALICE_UID).collection("notifications").doc("n1");
  await assertSucceeds(
    notifRef.set({
      userId: ALICE_UID,
      type: "CAMPAIGN_STARTED",
      title: "Campaign Started",
      message: "Q4 Founder Outreach is now running.",
      campaignId: "camp1",
      read: false,
      createdAt: ts,
    })
  );

  await assertSucceeds(notifRef.update({ read: true }));
  await assertFails(notifRef.update({ title: "Tampered" }));
});

test("v2.2 Gmail modify scope, RedeemCodes atomic redemption, SupportMessages, AdminRequests, and Assistant config", async () => {
  const adminUid = "admin_001";
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const adminClaimDb = testEnv.authenticatedContext(adminUid, { admin: true }).firestore();
  const ts = validNow();
  const codeHash = "a".repeat(64);
  const expiredHash = "b".repeat(64);

  // 1. gmail_accounts allows hasModifyScope on create & update
  const gmailRef = aliceDb.collection("users").doc(ALICE_UID).collection("gmail_accounts").doc("alice_gmail");
  await assertSucceeds(
    gmailRef.set({
      userId: ALICE_UID,
      email: "alice@gmail.com",
      displayName: "Alice",
      status: "CONNECTED",
      defaultAccount: true,
      hasModifyScope: false,
      dailySentCount: 0,
      dailyLimit: 200,
      totalSentCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    gmailRef.update({
      hasModifyScope: true,
      updatedAt: validNow(),
    })
  );

  // 2. Client cannot create/list/delete redeemCodes or write admins
  await assertFails(aliceDb.collection("admins").doc(ALICE_UID).set({ role: "admin" }));
  await assertFails(aliceDb.collection("redeemCodes").get());
  await assertFails(
    aliceDb.collection("redeemCodes").doc(codeHash).set({
      active: true,
      tier: "PRO",
      maxUses: 5,
      usedCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Admin can create hashed redeem codes
  await assertSucceeds(
    adminClaimDb.collection("redeemCodes").doc(codeHash).set({
      active: true,
      tier: "PRO",
      maxUses: 2,
      usedCount: 0,
      expiresAtEpochMs: Date.now() + 86400000,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    adminClaimDb.collection("redeemCodes").doc(expiredHash).set({
      active: true,
      tier: "PRO",
      maxUses: 5,
      usedCount: 0,
      expiresAtEpochMs: Date.now() - 10000,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Alice atomically redeems codeHash (batch increments usedCount + writes redemption + writes entitlement)
  const validBatch = aliceDb.batch();
  validBatch.update(aliceDb.collection("redeemCodes").doc(codeHash), {
    usedCount: 1,
    updatedAt: validNow(),
  });
  validBatch.set(aliceDb.collection("redeemCodes").doc(codeHash).collection("redemptions").doc(ALICE_UID), {
    userId: ALICE_UID,
    redeemedAt: validNow(),
  });
  validBatch.set(aliceDb.collection("users").doc(ALICE_UID).collection("entitlements").doc("premium"), {
    userId: ALICE_UID,
    tier: "PRO",
    active: true,
    redeemedCodeHash: codeHash,
    expiresAtEpochMs: 0,
    redeemedAt: validNow(),
    updatedAt: validNow(),
  });
  await assertSucceeds(validBatch.commit());

  // Alice cannot redeem the same code twice
  const doubleBatch = aliceDb.batch();
  doubleBatch.update(aliceDb.collection("redeemCodes").doc(codeHash), {
    usedCount: 2,
    updatedAt: validNow(),
  });
  doubleBatch.set(aliceDb.collection("redeemCodes").doc(codeHash).collection("redemptions").doc(ALICE_UID), {
    userId: ALICE_UID,
    redeemedAt: validNow(),
  });
  await assertFails(doubleBatch.commit());

  // Bob cannot redeem an expired code
  const expiredBatch = bobDb.batch();
  expiredBatch.update(bobDb.collection("redeemCodes").doc(expiredHash), {
    usedCount: 1,
    updatedAt: validNow(),
  });
  expiredBatch.set(bobDb.collection("redeemCodes").doc(expiredHash).collection("redemptions").doc(BOB_UID), {
    userId: BOB_UID,
    redeemedAt: validNow(),
  });
  expiredBatch.set(bobDb.collection("users").doc(BOB_UID).collection("entitlements").doc("premium"), {
    userId: BOB_UID,
    tier: "PRO",
    active: true,
    redeemedCodeHash: expiredHash,
    expiresAtEpochMs: 0,
    redeemedAt: validNow(),
    updatedAt: validNow(),
  });
  await assertFails(expiredBatch.commit());

  // 3. appSettings/assistant: admin writes, signed-in user reads only
  await assertFails(
    aliceDb.collection("appSettings").doc("assistant").set({
      assistantName: "Fake Bot",
      greeting: "Hi",
      supportEmail: "fake@example.com",
      supportHours: "24/7",
      enabled: true,
      faqs: [],
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    adminClaimDb.collection("appSettings").doc("assistant").set({
      assistantName: "EmailScoutier Support",
      greeting: "Welcome!",
      supportEmail: "support@emailscoutier.app",
      supportHours: "Mon-Fri 9-5 UTC",
      enabled: true,
      faqs: [{ question: "Q1", answer: "A1" }],
      updatedAt: validNow(),
    })
  );
  await assertSucceeds(aliceDb.collection("appSettings").doc("assistant").get());

  // 4. supportMessages: user creates OPEN message, cannot spoof reply or read Bob's, admin replies
  const msgRef = aliceDb.collection("supportMessages").doc("msg_1");
  await assertSucceeds(
    msgRef.set({
      userId: ALICE_UID,
      userName: "Alice",
      userEmail: "alice@example.com",
      category: "GMAIL_SYNC",
      subject: "Archive action disabled",
      message: "How do I grant the modify permission for archive?",
      status: "OPEN",
      adminReply: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(bobDb.collection("supportMessages").doc("msg_1").get());
  await assertFails(
    aliceDb.collection("supportMessages").doc("msg_bad").set({
      userId: ALICE_UID,
      userName: "Alice",
      userEmail: "alice@example.com",
      category: "GENERAL",
      subject: "Spoof",
      message: "Trying to pre-mark as resolved.",
      status: "RESOLVED",
      adminReply: "Fake reply",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    adminClaimDb.collection("supportMessages").doc("msg_1").update({
      status: "REPLIED",
      adminReply: "Open Gmail Accounts and tap Reconnect & Grant Modify Scope.",
      repliedAt: validNow(),
      updatedAt: validNow(),
    })
  );

  // 5. adminRequests: user creates PENDING request, cannot self-approve, admin approves
  const reqRef = aliceDb.collection("adminRequests").doc("req_1");
  await assertSucceeds(
    reqRef.set({
      userId: ALICE_UID,
      userName: "Alice",
      userEmail: "alice@example.com",
      requestType: "PREMIUM_HELP",
      title: "Need team redeem code",
      details: "Requesting a multi-seat redeem code for 3 outreach senders.",
      status: "PENDING",
      adminNote: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    aliceDb.collection("adminRequests").doc("req_1").update({
      status: "APPROVED",
      updatedAt: validNow(),
    })
  );
  await assertSucceeds(
    adminClaimDb.collection("adminRequests").doc("req_1").update({
      status: "APPROVED",
      adminNote: "Approved — check your email for the code.",
      updatedAt: validNow(),
    })
  );
});


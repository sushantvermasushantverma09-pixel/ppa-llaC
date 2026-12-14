const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_001";
const BOB_UID = "bob_uid_002";
const CAROL_UID = "carol_uid_003";
const DAVE_UID = "dave_uid_004";
const EVE_UID = "eve_uid_005";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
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

test("Unauthenticated user cannot read or write any QuadCall collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 2000);
  await assertFails(unauthDb.collection("call_rooms").doc("482910").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      dialCode: "112233",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(unauthDb.collection("call_invites").where("calleeUid", "==", ALICE_UID).get());
});

test("User profile & contacts isolate PII to owner and block cross-user access", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      dialCode: "112233",
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      fcmToken: "fcm_valid_registration_token_12345",
      updatedAt: new Date(Date.now() - 1500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      fcmToken: "short",
      updatedAt: new Date(Date.now() - 1400),
    })
  );

  // Cross-user PII read/write rejected
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Contacts subcollection CRUD scoped to owner
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("contacts").doc(BOB_UID).set({
      ownerId: ALICE_UID,
      contactUid: BOB_UID,
      displayName: "Bob",
      dialCode: "445566",
      speedDialSlot: 1,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("contacts").get());
});

test("Dial codes support exact get lookup and forbid list scraping", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("dial_codes").doc("112233").set({
      ownerUid: ALICE_UID,
      displayName: "Alice",
      dialCode: "112233",
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(bobDb.collection("dial_codes").doc("112233").get());
  await assertFails(bobDb.collection("dial_codes").get());
  await assertFails(
    bobDb.collection("dial_codes").doc("112233").update({
      displayName: "Spoof",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Call room enforces 4-participant cap, query alignment, and terminal state locking", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("call_rooms").doc("482910").set({
      hostUid: ALICE_UID,
      roomName: "Design Sync",
      roomCode: "482910",
      callMode: "VIDEO",
      status: "ACTIVE",
      participantUids: [ALICE_UID],
      maxParticipants: 4,
      lowDataMode: false,
      noiseCancellationEnabled: true,
      spatialAudioEnabled: true,
      e2eeFingerprint: "9F2A-41C8-E01B-77D3",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Unfiltered list fails; participant-scoped list succeeds
  await assertFails(aliceDb.collection("call_rooms").get());
  await assertSucceeds(
    aliceDb.collection("call_rooms").where("participantUids", "array-contains", ALICE_UID).get()
  );

  // Joining up to 4 succeeds
  await assertSucceeds(
    bobDb.collection("call_rooms").doc("482910").update({
      participantUids: [ALICE_UID, BOB_UID, CAROL_UID, DAVE_UID],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // 5th participant is strictly rejected by rules
  await assertFails(
    eveDb.collection("call_rooms").doc("482910").update({
      participantUids: [ALICE_UID, BOB_UID, CAROL_UID, DAVE_UID, EVE_UID],
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Shadow update with extra field rejected
  await assertFails(
    aliceDb.collection("call_rooms").doc("482910").update({
      isVerified: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Host ends room -> terminal state locks further updates
  await assertSucceeds(
    aliceDb.collection("call_rooms").doc("482910").update({
      status: "ENDED",
      participantUids: [],
      updatedAt: new Date(Date.now() - 400),
    })
  );
  await assertFails(
    bobDb.collection("call_rooms").doc("482910").update({
      participantUids: [BOB_UID],
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Room participants and WebRTC signals validate room membership and sender identity", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("call_rooms").doc("550123").set({
      hostUid: ALICE_UID,
      roomName: "Standup",
      roomCode: "550123",
      callMode: "VOICE",
      status: "ACTIVE",
      participantUids: [ALICE_UID, BOB_UID],
      maxParticipants: 4,
      lowDataMode: false,
      noiseCancellationEnabled: true,
      spatialAudioEnabled: true,
      e2eeFingerprint: "1A2B-3C4D-5E6F-7081",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Participant docs
  await assertSucceeds(
    aliceDb.collection("call_rooms").doc("550123").collection("participants").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "Alice",
      audioMuted: false,
      videoEnabled: false,
      spatialSlot: 0,
      noiseCancellationActive: true,
      networkQuality: "EXCELLENT",
      joinedAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    bobDb.collection("call_rooms").doc("550123").collection("participants").doc(ALICE_UID).get()
  );
  await assertFails(
    eveDb.collection("call_rooms").doc("550123").collection("participants").doc(ALICE_UID).get()
  );

  // WebRTC signals
  await assertSucceeds(
    aliceDb.collection("call_rooms").doc("550123").collection("signals").doc("sig_1").set({
      fromUid: ALICE_UID,
      toUid: BOB_UID,
      signalType: "OFFER",
      payload: "v=0\r\no=- 123 2 IN IP4 127.0.0.1\r\n",
      createdAt: past,
    })
  );
  await assertSucceeds(
    bobDb.collection("call_rooms").doc("550123").collection("signals").where("toUid", "==", BOB_UID).get()
  );
  await assertFails(
    eveDb.collection("call_rooms").doc("550123").collection("signals").where("toUid", "==", BOB_UID).get()
  );
});

test("Call invites allow caller to ring callee and callee to accept/decline only once", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const past = new Date(Date.now() - 3000);

  await assertSucceeds(
    aliceDb.collection("call_invites").doc("inv_1").set({
      callerUid: ALICE_UID,
      callerName: "Alice",
      calleeUid: BOB_UID,
      roomId: "482910",
      roomName: "Design Sync",
      callMode: "VIDEO",
      status: "RINGING",
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(bobDb.collection("call_invites").where("calleeUid", "==", BOB_UID).get());
  await assertFails(eveDb.collection("call_invites").doc("inv_1").get());

  // Callee accepts invite
  await assertSucceeds(
    bobDb.collection("call_invites").doc("inv_1").update({
      status: "ACCEPTED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Terminal state prevents re-transitioning ACCEPTED -> DECLINED
  await assertFails(
    bobDb.collection("call_invites").doc("inv_1").update({
      status: "DECLINED",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Phone hash lookup supports exact get only, blocks list scraping, and isolates private phoneNumber", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 2000);
  const validHash = "a".repeat(64);

  // User saves private phoneNumber & phoneHash on own profile
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      dialCode: "112233",
      phoneNumber: "+919876543210",
      phoneHash: validHash,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());

  // Register SHA-256 phone hash lookup without exposing raw phoneNumber
  await assertSucceeds(
    aliceDb.collection("phone_hashes").doc(validHash).set({
      ownerUid: ALICE_UID,
      displayName: "Alice",
      dialCode: "112233",
      phoneHash: validHash,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Exact get by Bob succeeds; list scraping fails; spoofed update fails; invalid hash fails
  await assertSucceeds(bobDb.collection("phone_hashes").doc(validHash).get());
  await assertFails(bobDb.collection("phone_hashes").get());
  await assertFails(
    bobDb.collection("phone_hashes").doc(validHash).update({
      displayName: "Spoof",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    bobDb.collection("phone_hashes").doc("invalid_short_hash").set({
      ownerUid: BOB_UID,
      displayName: "Bob",
      dialCode: "445566",
      phoneHash: "invalid_short_hash",
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("Chat messages isolate 1:1 conversations to participants and validate sender identity", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const past = new Date(Date.now() - 2000);
  const chatId = `${ALICE_UID}_${BOB_UID}`;

  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").set({
      chatId,
      senderUid: ALICE_UID,
      recipientUid: BOB_UID,
      participantUids: [ALICE_UID, BOB_UID],
      text: "Hey Bob, jumping on QuadCall now!",
      createdAt: past,
    })
  );

  // Filtered participant list succeeds for Bob, fails unfiltered or for Eve
  await assertSucceeds(
    bobDb.collection("chats").doc(chatId).collection("messages")
      .where("participantUids", "array-contains", BOB_UID)
      .get()
  );
  await assertFails(
    eveDb.collection("chats").doc(chatId).collection("messages").get()
  );
  await assertFails(
    eveDb.collection("chats").doc(chatId).collection("messages")
      .where("participantUids", "array-contains", BOB_UID)
      .get()
  );
  await assertFails(
    eveDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").get()
  );
  await assertFails(
    bobDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").update({
      text: "Tampered",
    })
  );
});

test("Email OTP challenges isolate verification state to owner and lock after VERIFIED", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 2000);
  const validHash = "a".repeat(64);
  const challengeRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("otp_challenges")
    .doc("otp_1");

  await assertSucceeds(
    challengeRef.set({
      userId: ALICE_UID,
      email: "alice@gmail.com",
      deliveryMode: "DIRECT_API",
      status: "DISPATCHING",
      otpHash: validHash,
      otpSalt: "1234567890abcdef",
      attempts: 0,
      maxAttempts: 5,
      expiresAtMillis: Date.now() + 600000,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Cross-user read & write rejected
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("otp_challenges").doc("otp_1").get()
  );

  // Owner updates status to SENT and then VERIFIED
  await assertSucceeds(
    challengeRef.update({
      status: "SENT",
      updatedAt: new Date(Date.now() - 1500),
    })
  );
  await assertSucceeds(
    challengeRef.update({
      attempts: 1,
      status: "VERIFIED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Terminal VERIFIED lock rejects further tampering
  await assertFails(
    challengeRef.update({
      status: "SENT",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("User settings isolate preferences to owner, validate schema, and protect immutable fields", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 2000);
  const settingsRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("settings")
    .doc("preferences");

  await assertSucceeds(
    settingsRef.set({
      userId: ALICE_UID,
      themeMode: "LIGHT",
      aiNoiseCancellation: false,
      autoGainControl: true,
      opusCodecEnabled: true,
      spatialAudio: false,
      lowDataMode: true,
      highVolumeRingtoneOverride: false,
      vibrateOnIncoming: true,
      messageNotificationsEnabled: true,
      callJoinLeaveSoundsEnabled: true,
      settingsLocked: false,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Cross-user read & write rejected
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("settings").doc("preferences").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("settings").doc("preferences").update({
      themeMode: "DARK",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Owner updates settings & enables lock
  await assertSucceeds(
    settingsRef.update({
      settingsLocked: true,
      lowDataMode: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject invalid enum or immutable createdAt mutation
  await assertFails(
    settingsRef.update({
      themeMode: "NEON",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    settingsRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Message alerts isolate incoming chat notifications to recipient and block spoofing", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const past = new Date(Date.now() - 2000);
  const chatId = `${ALICE_UID}_${BOB_UID}`;

  await assertSucceeds(
    aliceDb.collection("message_alerts").doc("msg_alert_1").set({
      chatId,
      messageId: "msg_alert_1",
      senderUid: ALICE_UID,
      senderName: "Alice",
      recipientUid: BOB_UID,
      text: "Hello Bob!",
      createdAt: past,
    })
  );

  // Recipient lists own alerts; Eve cannot read or spoof
  await assertSucceeds(
    bobDb.collection("message_alerts").where("recipientUid", "==", BOB_UID).get()
  );
  await assertFails(
    eveDb.collection("message_alerts").where("recipientUid", "==", BOB_UID).get()
  );
  await assertFails(
    eveDb.collection("message_alerts").doc("msg_alert_1").get()
  );
  await assertFails(
    eveDb.collection("message_alerts").doc("msg_alert_2").set({
      chatId,
      messageId: "msg_alert_2",
      senderUid: ALICE_UID,
      senderName: "Spoof",
      recipientUid: BOB_UID,
      text: "Spoofed",
      createdAt: past,
    })
  );

  // Recipient consumes alert via delete; updates blocked
  await assertFails(
    bobDb.collection("message_alerts").doc("msg_alert_1").update({ text: "Edited" })
  );
  await assertSucceeds(
    bobDb.collection("message_alerts").doc("msg_alert_1").delete()
  );
});

test("Google Sign-In phone confirmation stores { uid, name, email, photoUrl, phoneNumber, fcmToken } securely", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 2000);
  const validHash = "b".repeat(64);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      uid: ALICE_UID,
      displayName: "Alice Google",
      name: "Alice Google",
      email: "alice@gmail.com",
      photoUrl: "https://lh3.googleusercontent.com/a/example",
      phoneNumber: "+919876543210",
      phoneHash: validHash,
      fcmToken: "fcm_token_google_signin_123456",
      dialCode: "112233",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Spoofed uid or cross-user read blocked
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      uid: BOB_UID,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
});


const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_host_123";
const BOB_UID = "bob_guest_456";
const CHARLIE_UID = "charlie_guest_789";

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

test("Unauthenticated user: cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("meetings").doc("ZRK100").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("meetings").doc("ZRK100").set({
      hostUid: ALICE_UID,
      hostName: "ئەلى",
      title: "تېست يىغىن",
      meetingCode: "ZRK100",
      status: "active",
      maxParticipants: 500,
      participantCount: 0,
      screenSharingUid: "",
      screenSharingName: "",
      recordingActive: false,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("User profile PII isolation: owner can read/write, other user cannot", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "ئەلى",
      email: "ali@gmail.com",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob cannot read Alice's private profile PII
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").where("userId", "==", ALICE_UID).get());

  // Alice cannot mutate immutable email or userId
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      email: "spoof@gmail.com",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Meetings: host create, 500-capacity participant join, screen share, chat, moderation & terminal lock", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const t0 = new Date(Date.now() - 10000);

  // 1. Alice creates a 500-capacity meeting
  await assertSucceeds(
    aliceDb.collection("meetings").doc("ZRK500").set({
      hostUid: ALICE_UID,
      hostName: "ئەلى",
      title: "زېرەك يىغىن سىنىقى",
      meetingCode: "ZRK500",
      status: "active",
      maxParticipants: 500,
      participantCount: 0,
      screenSharingUid: "",
      screenSharingName: "",
      recordingActive: false,
      createdAt: t0,
      updatedAt: t0,
    })
  );

  // Reject ghost field ("id") or capacity > 500
  await assertFails(
    aliceDb.collection("meetings").doc("ZRK999").set({
      id: "ZRK999",
      hostUid: ALICE_UID,
      hostName: "ئەلى",
      title: "Ghost ID",
      meetingCode: "ZRK999",
      status: "active",
      maxParticipants: 500,
      participantCount: 0,
      screenSharingUid: "",
      screenSharingName: "",
      recordingActive: false,
      createdAt: t0,
      updatedAt: t0,
    })
  );

  // Unfiltered list on meetings fails; host-filtered list succeeds
  await assertFails(bobDb.collection("meetings").get());
  await assertSucceeds(aliceDb.collection("meetings").where("hostUid", "==", ALICE_UID).get());

  // 2. Alice & Bob join as participants
  await assertSucceeds(
    aliceDb.collection("meetings").doc("ZRK500").collection("participants").doc(ALICE_UID).set({
      uid: ALICE_UID,
      meetingId: "ZRK500",
      displayName: "ئەلى",
      role: "host",
      audioEnabled: true,
      videoEnabled: true,
      screenSharing: false,
      handRaised: false,
      audioLevel: 20,
      createdAt: t0,
      updatedAt: t0,
    })
  );
  await assertSucceeds(
    aliceDb.collection("meetings").doc("ZRK500").update({
      participantCount: 1,
      updatedAt: new Date(Date.now() - 5000),
    })
  );

  // Bob cannot claim "host" role on join
  await assertFails(
    bobDb.collection("meetings").doc("ZRK500").collection("participants").doc(BOB_UID).set({
      uid: BOB_UID,
      meetingId: "ZRK500",
      displayName: "باتۇر",
      role: "host",
      audioEnabled: true,
      videoEnabled: false,
      screenSharing: false,
      handRaised: false,
      audioLevel: 0,
      createdAt: t0,
      updatedAt: t0,
    })
  );

  // Bob joins validly as participant
  await assertSucceeds(
    bobDb.collection("meetings").doc("ZRK500").collection("participants").doc(BOB_UID).set({
      uid: BOB_UID,
      meetingId: "ZRK500",
      displayName: "باتۇر",
      role: "participant",
      audioEnabled: true,
      videoEnabled: false,
      screenSharing: false,
      handRaised: false,
      audioLevel: 0,
      createdAt: t0,
      updatedAt: t0,
    })
  );
  await assertSucceeds(
    bobDb.collection("meetings").doc("ZRK500").update({
      participantCount: 2,
      updatedAt: new Date(Date.now() - 4000),
    })
  );

  // Filtered participant list query succeeds
  await assertSucceeds(
    bobDb.collection("meetings").doc("ZRK500").collection("participants").where("meetingId", "==", "ZRK500").get()
  );

  // 3. Bob toggles screen share & sends chat; non-participant Charlie cannot send chat
  await assertSucceeds(
    bobDb.collection("meetings").doc("ZRK500").update({
      screenSharingUid: BOB_UID,
      screenSharingName: "باتۇر",
      updatedAt: new Date(Date.now() - 3000),
    })
  );
  await assertSucceeds(
    bobDb.collection("meetings").doc("ZRK500").collection("messages").doc("msg_1").set({
      meetingId: "ZRK500",
      senderUid: BOB_UID,
      senderName: "باتۇر",
      text: "ئەسسالامۇ ئەلەيكۇم!",
      createdAt: new Date(Date.now() - 2500),
    })
  );
  await assertFails(
    charlieDb.collection("meetings").doc("ZRK500").collection("messages").doc("msg_2").set({
      meetingId: "ZRK500",
      senderUid: CHARLIE_UID,
      senderName: "چارلى",
      text: "رۇخسەتسىز ئۇچۇر",
      createdAt: new Date(Date.now() - 2000),
    })
  );

  // 4. Host Alice mutes Bob; Bob cannot mute Alice
  await assertSucceeds(
    aliceDb.collection("meetings").doc("ZRK500").collection("participants").doc(BOB_UID).update({
      audioEnabled: false,
      updatedAt: new Date(Date.now() - 1500),
    })
  );
  await assertFails(
    bobDb.collection("meetings").doc("ZRK500").collection("participants").doc(ALICE_UID).update({
      audioEnabled: false,
      updatedAt: new Date(Date.now() - 1400),
    })
  );

  // 5. Host ends meeting -> terminal lock prevents further updates
  await assertSucceeds(
    aliceDb.collection("meetings").doc("ZRK500").update({
      status: "ended",
      screenSharingUid: "",
      screenSharingName: "",
      recordingActive: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("meetings").doc("ZRK500").update({
      status: "active",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Local recordings metadata: owner-only CRUD with path-traversal filename validation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("recordings").doc("rec_1").set({
      userId: ALICE_UID,
      meetingId: "ZRK500",
      meetingTitle: "زېرەك يىغىن سىنىقى",
      fileName: "rec_zrk500_001.m4a",
      durationSeconds: 125,
      fileSizeBytes: 512000,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Path traversal filename rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("recordings").doc("rec_bad").set({
      userId: ALICE_UID,
      meetingId: "ZRK500",
      meetingTitle: "Bad",
      fileName: "../../etc/passwd.m4a",
      durationSeconds: 10,
      fileSizeBytes: 100,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Cross-user read/write rejected
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("recordings").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("recordings").get());
});

test("WebRTC signaling: participant can send/receive target-scoped signals; non-participants and cross-target reads fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await testEnv.withSecurityRulesDisabled(async (context) => {
    const adminDb = context.firestore();
    await adminDb.collection("meetings").doc("ZRK700").set({
      hostUid: ALICE_UID,
      hostName: "ئەلى",
      title: "ئاۋاز سىنىقى",
      meetingCode: "ZRK700",
      status: "active",
      maxParticipants: 500,
      participantCount: 2,
      screenSharingUid: "",
      screenSharingName: "",
      recordingActive: false,
      createdAt: now,
      updatedAt: now,
    });
    await adminDb.collection("meetings").doc("ZRK700").collection("participants").doc(ALICE_UID).set({
      uid: ALICE_UID,
      meetingId: "ZRK700",
      displayName: "ئەلى",
      role: "host",
      audioEnabled: true,
      videoEnabled: false,
      screenSharing: false,
      handRaised: false,
      audioLevel: 0,
      createdAt: now,
      updatedAt: now,
    });
    await adminDb.collection("meetings").doc("ZRK700").collection("participants").doc(BOB_UID).set({
      uid: BOB_UID,
      meetingId: "ZRK700",
      displayName: "باتۇر",
      role: "participant",
      audioEnabled: true,
      videoEnabled: false,
      screenSharing: false,
      handRaised: false,
      audioLevel: 0,
      createdAt: now,
      updatedAt: now,
    });
  });

  // Alice sends WebRTC offer to Bob
  await assertSucceeds(
    aliceDb.collection("meetings").doc("ZRK700").collection("signals").doc("sig_1").set({
      meetingId: "ZRK700",
      senderUid: ALICE_UID,
      targetUid: BOB_UID,
      type: "offer",
      sessionId: "sess_1",
      sdp: "v=0\r\no=- 123 2 IN IP4 127.0.0.1\r\n",
      sdpMid: "",
      sdpMLineIndex: 0,
      createdAt: now,
    })
  );

  // Non-participant Charlie cannot send signals
  await assertFails(
    charlieDb.collection("meetings").doc("ZRK700").collection("signals").doc("sig_bad").set({
      meetingId: "ZRK700",
      senderUid: CHARLIE_UID,
      targetUid: BOB_UID,
      type: "offer",
      sessionId: "sess_2",
      sdp: "v=0",
      sdpMid: "",
      sdpMLineIndex: 0,
      createdAt: now,
    })
  );

  // Bob can query signals targeted to Bob; Charlie cannot read Bob's signals
  await assertSucceeds(
    bobDb.collection("meetings").doc("ZRK700").collection("signals")
      .where("meetingId", "==", "ZRK700")
      .where("targetUid", "==", BOB_UID)
      .get()
  );
  await assertFails(
    charlieDb.collection("meetings").doc("ZRK700").collection("signals")
      .where("meetingId", "==", "ZRK700")
      .where("targetUid", "==", BOB_UID)
      .get()
  );

  // Bob consumes and deletes the signal
  await assertSucceeds(
    bobDb.collection("meetings").doc("ZRK700").collection("signals").doc("sig_1").delete()
  );
});


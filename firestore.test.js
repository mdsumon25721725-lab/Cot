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
const CHARLIE_UID = "charlie_789";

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

const past = (ms = 5000) => new Date(Date.now() - ms);

function validServerPayload(ownerId, publicServer = true, inviteCode = "PULSE-AB12") {
  const now = past(10000);
  return {
    name: "Global Lounge",
    description: "Real-time community hangout for everyone.",
    category: "Hangout",
    accentColorHex: "#5865F2",
    iconInitials: "GL",
    inviteCode,
    ownerId,
    publicServer,
    memberUids: [ownerId],
    memberCount: 1,
    createdAt: now,
    updatedAt: now,
  };
}

test("Unauthenticated users are blocked everywhere", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("servers").where("publicServer", "==", true).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("inviteCodes").doc("PULSE-AB12").get());
  await assertFails(unauthDb.collection("servers").doc("srv_1").set(validServerPayload(ALICE_UID)));
});

test("User profile isolation and partial updates", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = past(10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      privateUsername: "alice_secret",
      displayName: "Alice",
      status: "Online",
      bio: "Hello Pulse!",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob cannot read or edit Alice's private profile (nor see privateUsername)
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ displayName: "Hacked", updatedAt: past(1000) }));

  // Alice can update her own status while preserving createdAt and privateUsername
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      status: "Gaming",
      updatedAt: past(1000),
    })
  );

  // Reject mutating privateUsername after creation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      privateUsername: "new_secret",
      updatedAt: past(1000),
    })
  );

  // Reject ghost field / email PII / future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: past(1000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      status: "Away",
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Atomic public server creation, discovery, join, channel, chat, reaction, edit & delete", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = past(10000);
  const serverId = "srv_global";

  // 1. Alice creates public server + owner member + #general + invite code + joinedServer bookmark in one batch
  const createBatch = aliceDb.batch();
  createBatch.set(aliceDb.collection("servers").doc(serverId), validServerPayload(ALICE_UID, true, "PULSE-7788"));
  createBatch.set(aliceDb.collection("inviteCodes").doc("PULSE-7788"), {
    serverId,
    ownerId: ALICE_UID,
    serverName: "Global Lounge",
    publicServer: true,
    createdAt: now,
  });
  createBatch.set(aliceDb.collection("servers").doc(serverId).collection("members").doc(ALICE_UID), {
    userId: ALICE_UID,
    serverId,
    displayName: "Alice",
    status: "Online",
    role: "OWNER",
    publicRoom: true,
    memberUids: [ALICE_UID],
    joinedAt: now,
    updatedAt: now,
  });
  createBatch.set(aliceDb.collection("servers").doc(serverId).collection("channels").doc("general"), {
    serverId,
    name: "general",
    topic: "Welcome to Global Lounge!",
    createdBy: ALICE_UID,
    publicRoom: true,
    memberUids: [ALICE_UID],
    createdAt: now,
    updatedAt: now,
  });
  createBatch.set(aliceDb.collection("users").doc(ALICE_UID).collection("joinedServers").doc(serverId), {
    serverId,
    serverName: "Global Lounge",
    iconInitials: "GL",
    accentColorHex: "#5865F2",
    inviteCode: "PULSE-7788",
    publicServer: true,
    role: "OWNER",
    joinedAt: now,
    updatedAt: now,
  });
  await assertSucceeds(createBatch.commit());

  // 2. Unfiltered list on servers fails; publicServer filter succeeds
  await assertFails(bobDb.collection("servers").get());
  await assertSucceeds(bobDb.collection("servers").where("publicServer", "==", true).get());

  // 3. Invite code direct lookup succeeds; listing inviteCodes fails
  await assertSucceeds(bobDb.collection("inviteCodes").doc("PULSE-7788").get());
  await assertFails(bobDb.collection("inviteCodes").get());

  // 4. Bob joins atomically
  const joinBatch = bobDb.batch();
  joinBatch.set(aliceDb.collection("servers").doc(serverId).collection("members").doc(BOB_UID).path
    ? bobDb.collection("servers").doc(serverId).collection("members").doc(BOB_UID)
    : null, {
    userId: BOB_UID,
    serverId,
    displayName: "Bob",
    status: "Online",
    role: "MEMBER",
    publicRoom: true,
    memberUids: [ALICE_UID],
    joinedAt: past(5000),
    updatedAt: past(5000),
  });
  joinBatch.update(bobDb.collection("servers").doc(serverId), {
    memberCount: 2,
    updatedAt: past(5000),
  });
  joinBatch.set(bobDb.collection("users").doc(BOB_UID).collection("joinedServers").doc(serverId), {
    serverId,
    serverName: "Global Lounge",
    iconInitials: "GL",
    accentColorHex: "#5865F2",
    inviteCode: "PULSE-7788",
    publicServer: true,
    role: "MEMBER",
    joinedAt: past(5000),
    updatedAt: past(5000),
  });
  await assertSucceeds(joinBatch.commit());

  // 5. Bob queries channels & members with publicRoom == true filter
  await assertSucceeds(
    bobDb.collection("servers").doc(serverId).collection("channels").where("publicRoom", "==", true).get()
  );
  await assertSucceeds(
    bobDb.collection("servers").doc(serverId).collection("members").where("publicRoom", "==", true).get()
  );
  await assertFails(
    bobDb.collection("servers").doc(serverId).collection("channels").get()
  );

  // 6. Bob sends a real-time message (no @DocumentId `id` field)
  const msgRef = bobDb.collection("servers").doc(serverId).collection("channels").doc("general").collection("messages").doc("msg_1");
  await assertSucceeds(
    msgRef.set({
      serverId,
      channelId: "general",
      authorId: BOB_UID,
      authorName: "Bob",
      text: "Hey everyone! Real-time chat works!",
      publicRoom: true,
      memberUids: [ALICE_UID],
      edited: false,
      reactions: {},
      createdAt: past(3000),
      updatedAt: past(3000),
    })
  );

  // Reject sending message with `id` key
  await assertFails(
    bobDb.collection("servers").doc(serverId).collection("channels").doc("general").collection("messages").doc("msg_bad").set({
      id: "msg_bad",
      serverId,
      channelId: "general",
      authorId: BOB_UID,
      authorName: "Bob",
      text: "Should fail",
      publicRoom: true,
      memberUids: [ALICE_UID],
      edited: false,
      reactions: {},
      createdAt: past(3000),
      updatedAt: past(3000),
    })
  );

  // 7. Alice reacts with valid emoji on Bob's message; cannot react as Bob or edit Bob's text
  const aliceMsgRef = aliceDb.collection("servers").doc(serverId).collection("channels").doc("general").collection("messages").doc("msg_1");
  await assertSucceeds(
    aliceMsgRef.update({
      [`reactions.${ALICE_UID}`]: "🔥",
      updatedAt: past(2000),
    })
  );
  await assertFails(
    aliceMsgRef.update({
      [`reactions.${BOB_UID}`]: "👍",
      updatedAt: past(2000),
    })
  );
  await assertFails(
    aliceMsgRef.update({
      text: "Hijacked",
      edited: true,
      updatedAt: past(2000),
    })
  );

  // 8. Bob edits his own message and toggles off Alice? No, Bob only deletes own message
  await assertSucceeds(
    msgRef.update({
      text: "Hey everyone! Real-time chat works amazingly!",
      edited: true,
      updatedAt: past(1000),
    })
  );
  await assertFails(aliceMsgRef.delete());

  // 9. Bob cannot delete #general or spoof server ownership
  await assertFails(bobDb.collection("servers").doc(serverId).collection("channels").doc("general").delete());
  await assertFails(bobDb.collection("servers").doc(serverId).update({ name: "Hijacked", updatedAt: past(500) }));

  // 10. Bob leaves atomically
  const leaveBatch = bobDb.batch();
  leaveBatch.delete(bobDb.collection("servers").doc(serverId).collection("members").doc(BOB_UID));
  leaveBatch.update(bobDb.collection("servers").doc(serverId), {
    memberCount: 1,
    updatedAt: past(500),
  });
  leaveBatch.delete(bobDb.collection("users").doc(BOB_UID).collection("joinedServers").doc(serverId));
  await assertSucceeds(leaveBatch.commit());
});

test("Private invite-only server isolates non-members", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = past(10000);
  const serverId = "srv_private";

  const batch = aliceDb.batch();
  batch.set(aliceDb.collection("servers").doc(serverId), validServerPayload(ALICE_UID, false, "PRIV-9900"));
  batch.set(aliceDb.collection("servers").doc(serverId).collection("members").doc(ALICE_UID), {
    userId: ALICE_UID,
    serverId,
    displayName: "Alice",
    status: "Focus",
    role: "OWNER",
    publicRoom: false,
    memberUids: [ALICE_UID],
    joinedAt: now,
    updatedAt: now,
  });
  batch.set(aliceDb.collection("servers").doc(serverId).collection("channels").doc("general"), {
    serverId,
    name: "general",
    topic: "Private group",
    createdBy: ALICE_UID,
    publicRoom: false,
    memberUids: [ALICE_UID],
    createdAt: now,
    updatedAt: now,
  });
  await assertSucceeds(batch.commit());

  // Charlie cannot read private server or its channels/messages directly or via unfiltered/spoofed queries
  await assertFails(charlieDb.collection("servers").doc(serverId).get());
  await assertFails(charlieDb.collection("servers").doc(serverId).collection("channels").doc("general").get());
  await assertFails(charlieDb.collection("servers").doc(serverId).collection("channels").get());
  await assertFails(
    charlieDb.collection("servers").doc(serverId).collection("channels").where("memberUids", "array-contains", ALICE_UID).get()
  );
  // Querying publicRoom == true is safely scoped and returns zero private channels
  const publicQuerySnap = await assertSucceeds(
    charlieDb.collection("servers").doc(serverId).collection("channels").where("publicRoom", "==", true).get()
  );
  if (publicQuerySnap.size !== 0) {
    throw new Error(`Expected 0 public channels, got ${publicQuerySnap.size}`);
  }
  await assertFails(
    charlieDb.collection("servers").doc(serverId).collection("channels").doc("general").collection("messages").where("memberUids", "array-contains", ALICE_UID).get()
  );
  // Alice CAN read her private server channels with memberUids query
  const aliceSnap = await assertSucceeds(
    aliceDb.collection("servers").doc(serverId).collection("channels").where("memberUids", "array-contains", ALICE_UID).get()
  );
  if (aliceSnap.size !== 1) {
    throw new Error(`Expected 1 private channel for Alice, got ${aliceSnap.size}`);
  }
});

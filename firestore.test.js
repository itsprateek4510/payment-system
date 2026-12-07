const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");

const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

let testEnv;

function dbFor(uid) {
  return testEnv.authenticatedContext(uid).firestore();
}

function unauthDb() {
  return testEnv.unauthenticatedContext().firestore();
}

function pastDate(msOffset = 2000) {
  return new Date(Date.now() - msOffset);
}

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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  await testEnv.clearFirestore();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const admin = ctx.firestore();
    const now = pastDate(5000);
    await admin.collection("accounts").doc("alice_at_meshpay").set({
      ownerUid: "aliceUid",
      vpa: "alice@meshpay",
      holderName: "Alice",
      balance: 10000.0,
      currency: "INR",
      status: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    });
    await admin.collection("accounts").doc("bob_at_meshpay").set({
      ownerUid: "bobUid",
      vpa: "bob@meshpay",
      holderName: "Bob",
      balance: 5000.0,
      currency: "INR",
      status: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    });
  });
});

test("blocks unauthenticated reads and writes", async () => {
  const udb = unauthDb();
  await assertFails(udb.collection("accounts").doc("alice_at_meshpay").get());
  await assertFails(
    udb.collection("accounts").doc("eve_at_meshpay").set({
      ownerUid: "eveUid",
      vpa: "eve@meshpay",
      holderName: "Eve",
      balance: 1000.0,
      currency: "INR",
      status: "ACTIVE",
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
});

test("allows owner-scoped account creation and filtered list, blocks balance tampering & ghost fields", async () => {
  const charlieDb = dbFor("charlieUid");
  const now = pastDate();

  await assertSucceeds(
    charlieDb.collection("accounts").doc("charlie_at_meshpay").set({
      ownerUid: "charlieUid",
      vpa: "charlie@meshpay",
      holderName: "Charlie",
      balance: 10000.0,
      currency: "INR",
      status: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Filtered list succeeds
  await assertSucceeds(
    charlieDb.collection("accounts").where("ownerUid", "==", "charlieUid").get()
  );

  // Unfiltered list fails
  await assertFails(charlieDb.collection("accounts").get());

  // Direct balance tampering fails
  await assertFails(
    charlieDb.collection("accounts").doc("charlie_at_meshpay").update({
      balance: 99999.0,
      updatedAt: pastDate(500),
    })
  );

  // Future timestamp tampering fails
  await assertFails(
    charlieDb.collection("accounts").doc("charlie2_at_meshpay").set({
      ownerUid: "charlieUid",
      vpa: "charlie2@meshpay",
      holderName: "Charlie 2",
      balance: 1000.0,
      currency: "INR",
      status: "ACTIVE",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: pastDate(),
    })
  );

  // Shadow ghost field fails
  await assertFails(
    charlieDb.collection("accounts").doc("charlie3_at_meshpay").set({
      ownerUid: "charlieUid",
      vpa: "charlie3@meshpay",
      holderName: "Charlie 3",
      balance: 1000.0,
      currency: "INR",
      status: "ACTIVE",
      isAdmin: true,
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
});

test("allows atomic QR payment settlement across Alice and Bob, blocks replay & unauthorized debit", async () => {
  const bobDb = dbFor("bobUid");
  const aliceDb = dbFor("aliceUid");
  const payId = "pay-req-1001";
  const now = pastDate();

  await assertSucceeds(
    bobDb.collection("payment_requests").doc(payId).set({
      receiverUid: "bobUid",
      receiverAccountId: "bob_at_meshpay",
      receiverVpa: "bob@meshpay",
      receiverName: "Bob",
      amount: 250.0,
      currency: "INR",
      note: "Coffee",
      status: "PENDING",
      qrPayload: `upimesh://pay/${payId}`,
      participantUids: ["bobUid"],
      createdAt: now,
      expiresAt: Date.now() + 900000,
    })
  );

  const idemKey = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
  const txId = "tx-qr-1001";

  await assertSucceeds(
    aliceDb.runTransaction(async (tx) => {
      const senderRef = aliceDb.collection("accounts").doc("alice_at_meshpay");
      const receiverRef = aliceDb.collection("accounts").doc("bob_at_meshpay");
      const reqRef = aliceDb.collection("payment_requests").doc(payId);

      const senderSnap = await tx.get(senderRef);
      const receiverSnap = await tx.get(receiverRef);
      const reqSnap = await tx.get(reqRef);
      assert.equal(reqSnap.data().status, "PENDING");

      const amt = reqSnap.data().amount;
      const t = pastDate(500);

      tx.set(aliceDb.collection("idempotency_keys").doc(idemKey), {
        ownerUid: "aliceUid",
        state: "SETTLED",
        settlementType: "DIRECT_QR",
        createdAt: t,
      });
      tx.set(aliceDb.collection("transactions").doc(txId), {
        packetHash: idemKey,
        senderUid: "aliceUid",
        receiverUid: "bobUid",
        senderVpa: "alice@meshpay",
        receiverVpa: "bob@meshpay",
        amount: amt,
        currency: "INR",
        status: "SETTLED",
        settlementType: "DIRECT_QR",
        bridgeUid: "aliceUid",
        bridgeLabel: "Pixel-Test",
        hopCount: 0,
        participantUids: ["aliceUid", "bobUid"],
        signedAt: Date.now() - 1000,
        createdAt: t,
      });
      tx.update(senderRef, {
        balance: senderSnap.data().balance - amt,
        lastTxId: txId,
        updatedAt: t,
      });
      tx.update(receiverRef, {
        balance: receiverSnap.data().balance + amt,
        lastTxId: txId,
        updatedAt: t,
      });
      tx.update(reqRef, {
        status: "SETTLED",
        senderUid: "aliceUid",
        senderVpa: "alice@meshpay",
        settledTransactionId: txId,
        settledAt: t,
        participantUids: ["bobUid", "aliceUid"],
      });
      tx.set(aliceDb.collection("ledger_entries").doc(`${txId}_debit`), {
        ownerUid: "aliceUid",
        transactionId: txId,
        accountVpa: "alice@meshpay",
        direction: "DEBIT",
        amount: amt,
        balanceAfter: senderSnap.data().balance - amt,
        createdAt: t,
      });
      tx.set(aliceDb.collection("ledger_entries").doc(`${txId}_credit`), {
        ownerUid: "bobUid",
        transactionId: txId,
        accountVpa: "bob@meshpay",
        direction: "CREDIT",
        amount: amt,
        balanceAfter: receiverSnap.data().balance + amt,
        createdAt: t,
      });
    })
  );

  // Replay with same idemKey fails
  await assertFails(
    aliceDb.collection("idempotency_keys").doc(idemKey).set({
      ownerUid: "aliceUid",
      state: "SETTLED",
      settlementType: "DIRECT_QR",
      createdAt: pastDate(100),
    })
  );
});

test("allows third-party bridge settlement of offline mesh packet & scopes participant queries", async () => {
  const bridgeDb = dbFor("charlieBridgeUid");
  const packetHash = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
  const txId = "tx-mesh-2001";
  const t = pastDate(500);

  await assertSucceeds(
    bridgeDb.runTransaction(async (tx) => {
      const senderRef = bridgeDb.collection("accounts").doc("alice_at_meshpay");
      const receiverRef = bridgeDb.collection("accounts").doc("bob_at_meshpay");
      const senderSnap = await tx.get(senderRef);
      const receiverSnap = await tx.get(receiverRef);
      const amt = 150.0;

      tx.set(bridgeDb.collection("idempotency_keys").doc(packetHash), {
        ownerUid: "charlieBridgeUid",
        state: "SETTLED",
        settlementType: "MESH_BRIDGE",
        createdAt: t,
      });
      tx.set(bridgeDb.collection("transactions").doc(txId), {
        packetHash,
        senderUid: "aliceUid",
        receiverUid: "bobUid",
        senderVpa: "alice@meshpay",
        receiverVpa: "bob@meshpay",
        amount: amt,
        currency: "INR",
        status: "SETTLED",
        settlementType: "MESH_BRIDGE",
        bridgeUid: "charlieBridgeUid",
        bridgeLabel: "Bridge-Phone-C",
        hopCount: 2,
        participantUids: ["aliceUid", "bobUid", "charlieBridgeUid"],
        signedAt: Date.now() - 2000,
        createdAt: t,
      });
      tx.update(senderRef, {
        balance: senderSnap.data().balance - amt,
        lastTxId: txId,
        updatedAt: t,
      });
      tx.update(receiverRef, {
        balance: receiverSnap.data().balance + amt,
        lastTxId: txId,
        updatedAt: t,
      });
    })
  );

  // Participant-scoped transaction queries succeed
  await assertSucceeds(
    dbFor("aliceUid").collection("transactions").where("participantUids", "array-contains", "aliceUid").get()
  );
  await assertSucceeds(
    dbFor("bobUid").collection("transactions").where("participantUids", "array-contains", "bobUid").get()
  );

  // Unrelated user cannot scrape transactions
  await assertFails(dbFor("eveUid").collection("transactions").get());

  // Bridge upload audit log creation & scoped list
  await assertSucceeds(
    bridgeDb.collection("bridge_uploads").doc("up-1").set({
      bridgeUid: "charlieBridgeUid",
      packetHash,
      bridgeNodeLabel: "Bridge-Phone-C",
      hopCount: 2,
      result: "SETTLED",
      createdAt: pastDate(200),
    })
  );
  await assertSucceeds(
    bridgeDb.collection("bridge_uploads").where("bridgeUid", "==", "charlieBridgeUid").get()
  );
  await assertFails(dbFor("eveUid").collection("bridge_uploads").get());
});

test("blocks unauthorized DIRECT_QR debit, non-owner profile edit, and app_config overwrite", async () => {
  const bobDb = dbFor("bobUid");
  const aliceDb = dbFor("aliceUid");
  const t = pastDate(500);

  // App config can be created once, but not overwritten or deleted
  await assertSucceeds(
    aliceDb.collection("app_config").doc("mesh_network").set({
      publicKey: "A".repeat(64),
      privateKey: "B".repeat(64),
      createdByUid: "aliceUid",
      createdAt: t,
    })
  );
  await assertFails(
    bobDb.collection("app_config").doc("mesh_network").update({
      publicKey: "C".repeat(64),
    })
  );
  await assertFails(bobDb.collection("app_config").doc("mesh_network").delete());

  // Non-owner cannot edit Alice's holderName
  await assertFails(
    bobDb.collection("accounts").doc("alice_at_meshpay").update({
      holderName: "Hacked Alice",
      updatedAt: t,
    })
  );

  // Bob cannot submit a DIRECT_QR transaction claiming Alice as sender
  const badTxId = "tx-bad-qr-999";
  const badHash = "cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc";
  await assertFails(
    bobDb.runTransaction(async (tx) => {
      tx.set(bobDb.collection("idempotency_keys").doc(badHash), {
        ownerUid: "bobUid",
        state: "SETTLED",
        settlementType: "DIRECT_QR",
        createdAt: t,
      });
      tx.set(bobDb.collection("transactions").doc(badTxId), {
        packetHash: badHash,
        senderUid: "aliceUid",
        receiverUid: "bobUid",
        senderVpa: "alice@meshpay",
        receiverVpa: "bob@meshpay",
        amount: 500.0,
        currency: "INR",
        status: "SETTLED",
        settlementType: "DIRECT_QR",
        bridgeUid: "bobUid",
        bridgeLabel: "Evil-Phone",
        hopCount: 0,
        participantUids: ["aliceUid", "bobUid"],
        signedAt: Date.now() - 1000,
        createdAt: t,
      });
    })
  );
});

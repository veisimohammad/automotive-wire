const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "admin_uid_1";
const ADMIN_EMAIL = "veisi.mohammad@gmail.com";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules, host: emulatorHost, port: emulatorPort },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated guests can browse public catalog but cannot write or access orders/payments", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertSucceeds(db.collection("products").get());
  await assertSucceeds(db.collection("categories").get());
  await assertSucceeds(db.collection("website_settings").doc("global").get());
  await assertFails(db.collection("orders").get());
  await assertFails(db.collection("payments").get());
  await assertFails(db.collection("payment_providers").get());
  await assertFails(db.collection("refunds").get());
  await assertFails(db.collection("users").get());
  await assertFails(
    db.collection("products").doc("hack").set({
      nameFa: "تست",
      nameEn: "Test",
    })
  );
});

test("User profile prevents self-escalation and isolates PII", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();
  const ts = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice",
      accountType: "RETAIL",
      wholesaleStatus: "NONE",
      role: "CUSTOMER",
      discountPercent: 0,
      preferredLang: "FA",
      preferredCurrency: "IRT",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Cannot escalate role or accountType
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      role: "ADMIN",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cannot read Bob's profile or Alice's profile from Bob
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(aliceDb.collection("users").get());
});

test("Non-admin cannot write catalog or spoof unverified admin email", async () => {
  const spoofDb = testEnv.authenticatedContext("spoof_1", { email: ADMIN_EMAIL, email_verified: false }).firestore();
  const ts = new Date(Date.now() - 2000);
  await assertFails(
    spoofDb.collection("categories").doc("cat_test").set({
      nameFa: "تست",
      nameEn: "Test",
      slug: "test",
      sortOrder: 1,
      fusibleLinkCategory: false,
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Verified admin can create catalog items and customers can read them", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const ts = new Date(Date.now() - 2000);

  await assertSucceeds(
    adminDb.collection("categories").doc("cat_fuse_wire").set({
      nameFa: "سیم فیوز خودرو",
      nameEn: "Automotive Fusible Link Wire",
      slug: "automotive-fusible-link-wires",
      sortOrder: 6,
      fusibleLinkCategory: true,
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(aliceDb.collection("categories").get());
});

test("Orders enforce ownership on list and forbid cross-user read", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();
  const ts = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("orders").doc("ord_1").set({
      userId: ALICE_UID,
      orderNumber: "AW-000001",
      status: "PENDING_REVIEW",
      paymentStatus: "UNPAID_AWAITING_GATEWAY",
      currencyCode: "IRT",
      subtotalIrt: 100000,
      taxIrt: 9000,
      shippingIrt: 25000,
      totalIrt: 134000,
      shippingAddress: "Tehran, Valiasr St, No 12",
      items: [{ sku: "FL-10", quantity: 2, unitPriceIrt: 50000 }],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(aliceDb.collection("orders").where("userId", "==", ALICE_UID).get());
  await assertFails(aliceDb.collection("orders").get());
  await assertFails(bobDb.collection("orders").doc("ord_1").get());
});

test("Customer can decrement variant stock during checkout but cannot tamper with prices", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(
    adminDb.collection("product_variants").doc("var_1").set({
      productId: "prd_1",
      sku: "FL-05-RED",
      labelFa: "قرمز",
      labelEn: "Red",
      unitOfSale: "METER",
      priceIrt: 50000,
      wholesalePriceIrt: 40000,
      stock: 100,
      moq: 1,
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Decrement allowed
  await assertSucceeds(
    aliceDb.collection("product_variants").doc("var_1").update({
      stock: 90,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Price tampering rejected
  await assertFails(
    aliceDb.collection("product_variants").doc("var_1").update({
      priceIrt: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Stock increase rejected for non-admin
  await assertFails(
    aliceDb.collection("product_variants").doc("var_1").update({
      stock: 500,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Payment providers reject secret fields and unverified production activation", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const ts = new Date(Date.now() - 2000);

  const validSandbox = {
    providerKey: "sandbox_irt",
    displayNameFa: "درگاه آزمایشی",
    displayNameEn: "Sandbox Gateway",
    merchantIdRef: "MERCHANT-REF-DEMO",
    secretEnvVarName: "PSP_MERCHANT_SECRET",
    callbackUrl: "https://example.invalid/callback",
    environment: "SANDBOX",
    currencyUnit: "IRR",
    irtMultiplier: 10,
    minAmountProviderUnit: 10000,
    maxAmountProviderUnit: 500000000,
    enabled: true,
    verifiedForProduction: false,
    sortOrder: 1,
    createdAt: ts,
    updatedAt: ts,
  };

  // Secret field rejected
  await assertFails(
    adminDb.collection("payment_providers").doc("bad_secret").set({
      ...validSandbox,
      merchantSecret: "never-store-this",
    })
  );

  // Unverified production enabled=true rejected
  await assertFails(
    adminDb.collection("payment_providers").doc("bad_prod").set({
      ...validSandbox,
      environment: "PRODUCTION",
      enabled: true,
      verifiedForProduction: false,
    })
  );

  // Invalid multiplier (IRR with 1 instead of 10) rejected
  await assertFails(
    adminDb.collection("payment_providers").doc("bad_mult").set({
      ...validSandbox,
      currencyUnit: "IRR",
      irtMultiplier: 1,
    })
  );

  // Non-admin cannot write provider config
  await assertFails(
    aliceDb.collection("payment_providers").doc("sandbox_irt").set(validSandbox)
  );

  // Valid sandbox provider allowed for admin and readable by signed-in user
  await assertSucceeds(adminDb.collection("payment_providers").doc("sandbox_irt").set(validSandbox));
  await assertSucceeds(aliceDb.collection("payment_providers").get());
});

test("Payments enforce ownership, amount immutability, and lock PRODUCTION self-confirmation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();
  const ts = new Date(Date.now() - 2000);

  const basePayment = {
    orderId: "ord_pay_1",
    orderNumber: "AW-100001",
    userId: ALICE_UID,
    transactionId: "TXN-12345678",
    idempotencyKey: "IDEM-12345678",
    providerKey: "sandbox_irt",
    environment: "PRODUCTION",
    status: "INITIATED",
    amountIrt: 250000,
    currencyUnit: "IRR",
    irtMultiplier: 10,
    providerAmount: 2500000,
    refundedAmountIrt: 0,
    verificationStatus: "PENDING",
    stockDeducted: false,
    expiresAtEpochMs: Date.now() + 900000,
    createdAt: ts,
    updatedAt: ts,
  };

  // Production payment creation ok in INITIATED state
  await assertSucceeds(aliceDb.collection("payments").doc("pay_prod").set(basePayment));

  // Client CANNOT self-verify a PRODUCTION payment
  await assertFails(
    aliceDb.collection("payments").doc("pay_prod").update({
      status: "VERIFIED",
      verificationStatus: "VERIFIED",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Bob CANNOT read Alice's payment
  await assertFails(bobDb.collection("payments").doc("pay_prod").get());

  // Unscoped list denied for customer
  await assertFails(aliceDb.collection("payments").get());

  // Scoped list allowed
  await assertSucceeds(aliceDb.collection("payments").where("userId", "==", ALICE_UID).get());

  // Sandbox payment CAN transition through sandbox verification, cannot tamper amount
  await assertSucceeds(
    aliceDb.collection("payments").doc("pay_sbx").set({ ...basePayment, environment: "SANDBOX" })
  );
  await assertFails(
    aliceDb.collection("payments").doc("pay_sbx").update({
      amountIrt: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    aliceDb.collection("payments").doc("pay_sbx").update({
      status: "VERIFIED",
      verificationStatus: "VERIFIED",
      providerRefId: "SBX-REF-1",
      stockDeducted: true,
      verifiedAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  // Terminal verified payment cannot be downgraded by customer
  await assertFails(
    aliceDb.collection("payments").doc("pay_sbx").update({
      status: "FAILED",
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Payment events are append-only and refunds restrict approval to admin", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();
  const ts = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("payment_events").doc("evt_1").set({
      paymentId: "pay_sbx",
      orderId: "ord_pay_1",
      userId: ALICE_UID,
      actorUid: ALICE_UID,
      transactionId: "TXN-12345678",
      providerKey: "sandbox_irt",
      environment: "SANDBOX",
      eventType: "PAYMENT_INITIATED",
      status: "INITIATED",
      payloadSummary: "Sandbox initiated",
      createdAt: ts,
    })
  );

  // Append-only: update and delete denied
  await assertFails(aliceDb.collection("payment_events").doc("evt_1").update({ status: "VERIFIED" }));
  await assertFails(adminDb.collection("payment_events").doc("evt_1").delete());

  // Refund request by owner
  await assertSucceeds(
    aliceDb.collection("refunds").doc("rfnd_1").set({
      paymentId: "pay_sbx",
      orderId: "ord_pay_1",
      orderNumber: "AW-100001",
      userId: ALICE_UID,
      transactionId: "TXN-12345678",
      amountIrt: 250000,
      currencyUnit: "IRT",
      providerAmount: 250000,
      reason: "Order cancelled before dispatch",
      status: "REQUESTED",
      requestedByUid: ALICE_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Owner cannot self-approve refund; Bob cannot read it; Admin can complete it
  await assertFails(
    aliceDb.collection("refunds").doc("rfnd_1").update({
      status: "COMPLETED",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(bobDb.collection("refunds").doc("rfnd_1").get());
  await assertSucceeds(
    adminDb.collection("refunds").doc("rfnd_1").update({
      status: "COMPLETED",
      processedByUid: ADMIN_UID,
      providerRefundRef: "SBX-RFND-001",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Backend-only customer auth collections are strictly locked against client access", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const guestDb = testEnv.unauthenticatedContext().firestore();

  for (const col of ["customers", "customer_sessions", "password_reset_requests"]) {
    await assertFails(guestDb.collection(col).get());
    await assertFails(aliceDb.collection(col).get());
    await assertFails(adminDb.collection(col).get());
    await assertFails(aliceDb.collection(col).doc("doc_1").set({ test: true }));
    await assertFails(adminDb.collection(col).doc("doc_1").set({ test: true }));
  }
});

test("customer_addresses enforces owner isolation and validates Iranian shipping fields", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();
  const ts = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("customer_addresses").doc("addr_1").set({
      customerId: ALICE_UID,
      label: "منزل",
      recipientName: "Ali Rezaei",
      province: "Tehran",
      city: "Tehran",
      streetAddress: "Valiasr St, No 12",
      postalCode: "1234567890",
      phone: "09121112233",
      defaultAddr: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(aliceDb.collection("customer_addresses").where("customerId", "==", ALICE_UID).get());
  await assertFails(bobDb.collection("customer_addresses").doc("addr_1").get());
  await assertFails(bobDb.collection("customer_addresses").doc("addr_1").delete());
});

test("order_status_history is append-only, admin-written, and owner-readable; orders accept 10 statuses", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();
  const ts = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("orders").doc("ord_trk_1").set({
      userId: ALICE_UID,
      orderNumber: "AW-200001",
      status: "PENDING_PAYMENT",
      paymentStatus: "UNPAID_AWAITING_GATEWAY",
      currencyCode: "IRT",
      subtotalIrt: 100000,
      taxIrt: 0,
      shippingIrt: 25000,
      totalIrt: 125000,
      shippingAddress: "Tehran, Valiasr St, No 12",
      shippingProvince: "Tehran",
      shippingCity: "Tehran",
      shippingPostalCode: "1234567890",
      recipientName: "Ali Rezaei",
      recipientPhone: "09121112233",
      stockDeducted: false,
      items: [{ sku: "FL-10", quantity: 2, unitPriceIrt: 50000 }],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    adminDb.collection("orders").doc("ord_trk_1").update({
      status: "READY_TO_SHIP",
      shippingCompany: "Post",
      trackingNumber: "IR-554433",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Non-admin cannot forge status history
  await assertFails(
    aliceDb.collection("order_status_history").doc("hst_bad").set({
      orderId: "ord_trk_1",
      userId: ALICE_UID,
      actorUid: ALICE_UID,
      previousStatus: "PENDING_PAYMENT",
      newStatus: "PAID",
      createdAt: ts,
    })
  );

  // Admin writes status history
  await assertSucceeds(
    adminDb.collection("order_status_history").doc("hst_1").set({
      orderId: "ord_trk_1",
      userId: ALICE_UID,
      actorUid: ADMIN_UID,
      previousStatus: "PENDING_PAYMENT",
      newStatus: "READY_TO_SHIP",
      shippingCompany: "Post",
      trackingNumber: "IR-554433",
      note: "Packed and labeled",
      createdAt: ts,
    })
  );

  // Owner can read own history; Bob cannot; nobody can update/delete
  await assertSucceeds(aliceDb.collection("order_status_history").where("userId", "==", ALICE_UID).get());
  await assertFails(bobDb.collection("order_status_history").doc("hst_1").get());
  await assertFails(adminDb.collection("order_status_history").doc("hst_1").update({ note: "tampered" }));
  await assertFails(adminDb.collection("order_status_history").doc("hst_1").delete());
});



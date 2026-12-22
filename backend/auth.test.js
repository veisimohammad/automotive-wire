"use strict";

const { test } = require("node:test");
const assert = require("node:assert/strict");
const {
  CustomerAuthService,
  InMemoryAuthStore,
  normalizeIranianMobile,
  verifyPassword,
} = require("./authService");
const { createAppServer } = require("./server");

class TestSmsAdapter {
  constructor() {
    this.sent = [];
  }
  async sendOtp(mobile, code, purpose) {
    this.sent.push({ mobile, code, purpose });
  }
}

test("normalizes Iranian mobile numbers including Persian digits", () => {
  assert.equal(normalizeIranianMobile("09123456789"), "09123456789");
  assert.equal(normalizeIranianMobile("+98 912 345 6789"), "09123456789");
  assert.equal(normalizeIranianMobile("۰۹۱۲۳۴۵۶۷۸۹"), "09123456789");
  assert.equal(normalizeIranianMobile("02112345678"), null);
  assert.equal(normalizeIranianMobile("12345"), null);
});

test("registration hashes password, verifies single-use OTP, and prevents duplicates", async () => {
  let now = 1_700_000_000_000;
  const sms = new TestSmsAdapter();
  const svc = new CustomerAuthService({
    store: new InMemoryAuthStore(),
    smsAdapter: sms,
    clockMs: () => now,
  });

  const reg = await svc.register({
    firstName: "Ali",
    lastName: "Rezaei",
    mobile: "+989121112233",
    password: "StrongPassword123!",
    email: "ali@example.com",
  });
  assert.equal(reg.ok, true);
  assert.equal(sms.sent.length, 1);

  // Plaintext password is NEVER stored
  const stored = svc.store.customers.get(svc.store.customerIdByMobile.get("09121112233"));
  assert.notEqual(stored.passwordHash, "StrongPassword123!");
  assert.equal(verifyPassword("StrongPassword123!", stored.passwordHash), true);

  // Login rejected before mobile OTP verification
  const preLogin = svc.login({ mobile: "09121112233", password: "StrongPassword123!" });
  assert.equal(preLogin.ok, false);
  assert.equal(preLogin.error, "MOBILE_NOT_VERIFIED");

  // Verify OTP succeeds & issues HttpOnly cookie
  const verified = svc.verifyMobileOtp({
    mobile: "09121112233",
    otpRequestId: reg.otpRequestId,
    otpCode: sms.sent[0].code,
  });
  assert.equal(verified.ok, true);
  assert.ok(verified.cookies.some((c) => c.includes("HttpOnly") && c.includes("SameSite=Lax")));

  // Reusing OTP fails (single-use)
  const reuse = svc.verifyMobileOtp({
    mobile: "09121112233",
    otpRequestId: reg.otpRequestId,
    otpCode: sms.sent[0].code,
  });
  assert.equal(reuse.ok, false);
  assert.equal(reuse.error, "OTP_ALREADY_USED");

  // Duplicate verified mobile rejected
  const dup = await svc.register({
    firstName: "Fake",
    lastName: "User",
    mobile: "09121112233",
    password: "AnotherPassword123!",
  });
  assert.equal(dup.ok, false);
  assert.equal(dup.error, "MOBILE_ALREADY_REGISTERED");
});

test("expired OTP is rejected and password recovery revokes existing sessions", async () => {
  let now = 1_700_000_000_000;
  const sms = new TestSmsAdapter();
  const svc = new CustomerAuthService({
    store: new InMemoryAuthStore(),
    smsAdapter: sms,
    otpTtlMs: 60_000,
    clockMs: () => now,
  });

  const reg = await svc.register({
    firstName: "Sara",
    lastName: "Karimi",
    mobile: "09129998877",
    password: "InitialPassword9!",
  });
  const ok = svc.verifyMobileOtp({
    mobile: "09129998877",
    otpRequestId: reg.otpRequestId,
    otpCode: sms.sent[0].code,
  });
  assert.equal(ok.ok, true);
  const oldSessionToken = ok.sessionToken;

  // Generic response for non-existent account (no enumeration)
  const unknown = await svc.requestPasswordReset({ mobile: "09350000000" });
  assert.equal(unknown.ok, true);
  assert.equal(sms.sent.length, 1);

  // Real reset request
  const resetReq = await svc.requestPasswordReset({ mobile: "09129998877" });
  assert.equal(resetReq.ok, true);
  assert.equal(sms.sent.length, 2);

  // Reset password before expiry invalidates old session
  const resetDone = svc.resetPassword({
    mobile: "09129998877",
    otpRequestId: resetReq.otpRequestId,
    otpCode: sms.sent[1].code,
    newPassword: "NewStrongPassword9!",
  });
  assert.equal(resetDone.ok, true);
  assert.equal(svc.validateSession(oldSessionToken), null);

  // Old password fails, new password succeeds
  assert.equal(svc.login({ mobile: "09129998877", password: "InitialPassword9!" }).ok, false);
  assert.equal(svc.login({ mobile: "09129998877", password: "NewStrongPassword9!" }).ok, true);

  // Expired OTP test
  const resetReq2 = await svc.requestPasswordReset({ mobile: "09129998877" });
  now += 120_000;
  const expired = svc.resetPassword({
    mobile: "09129998877",
    otpRequestId: resetReq2.otpRequestId,
    otpCode: sms.sent[2].code,
    newPassword: "YetAnotherPassword9!",
  });
  assert.equal(expired.ok, false);
  assert.equal(expired.error, "OTP_EXPIRED");
});

test("recalculates order prices server-side, isolates customer orders, and tracks status history", async () => {
  const sms = new TestSmsAdapter();
  const store = new InMemoryAuthStore();
  store.catalogVariants.set("var_1", { sku: "FL-10", name: "Fuse Wire 10mm", priceIrt: 50000, stock: 20 });
  const svc = new CustomerAuthService({ store, smsAdapter: sms });

  const regA = await svc.register({ firstName: "Ali", lastName: "One", mobile: "09120000001", password: "Password123!" });
  const a = svc.verifyMobileOtp({ mobile: "09120000001", otpRequestId: regA.otpRequestId, otpCode: sms.sent[0].code });
  const regB = await svc.register({ firstName: "Bob", lastName: "Two", mobile: "09120000002", password: "Password123!" });
  const b = svc.verifyMobileOtp({ mobile: "09120000002", otpRequestId: regB.otpRequestId, otpCode: sms.sent[1].code });

  // Client tries submitting fake unitPriceIrt = 1; server MUST use 50000
  const created = svc.createOrderForAuthenticatedCustomer({
    customer: a.customer,
    items: [{ variantId: "var_1", quantity: 3, unitPriceIrt: 1 }],
    shipping: { recipientName: "A One", province: "Tehran", city: "Tehran", streetAddress: "Valiasr", postalCode: "1234567890", phone: "09120000001" },
    flatShippingIrt: 25000,
  });
  assert.equal(created.ok, true);
  assert.equal(created.order.subtotalIrt, 150000);
  assert.equal(created.order.totalIrt, 175000);

  // Customer B cannot read Customer A's order
  assert.equal(svc.getOrderForCustomer({ customer: b.customer, orderId: created.order.orderId }).status, 403);

  // Admin updates status + shipping company + tracking number with auditable history
  svc.adminUpdateOrderStatus({
    adminActorId: "admin_1",
    orderId: created.order.orderId,
    newStatus: "SHIPPED",
    shippingCompany: "Post",
    trackingNumber: "IR-987654",
    note: "Handed to carrier",
  });
  const tracked = svc.getOrderForCustomer({ customer: a.customer, orderId: created.order.orderId });
  assert.equal(tracked.ok, true);
  assert.equal(tracked.order.status, "SHIPPED");
  assert.equal(tracked.order.shippingCompany, "Post");
  assert.equal(tracked.order.trackingNumber, "IR-987654");
  assert.equal(tracked.history.length, 2);
  assert.equal(tracked.history[1].newStatus, "SHIPPED");
});

test("HTTP server enforces auth cookies and CSRF token on state-changing routes", async () => {
  const sms = new TestSmsAdapter();
  const svc = new CustomerAuthService({ store: new InMemoryAuthStore(), smsAdapter: sms });
  const server = createAppServer(svc);
  await new Promise((r) => server.listen(0, r));
  const baseUrl = `http://127.0.0.1:${server.address().port}`;
  try {
    // Guest cannot hit authenticated checkout endpoint
    const guestOrder = await fetch(`${baseUrl}/api/orders`, { method: "POST", body: "{}" });
    assert.equal(guestOrder.status, 401);

    const reg = await (
      await fetch(`${baseUrl}/api/auth/register`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ firstName: "Reza", lastName: "Ahmadi", mobile: "09123334455", password: "StrongPassword1!" }),
      })
    ).json();
    assert.equal(reg.ok, true);

    const verifyRes = await fetch(`${baseUrl}/api/auth/verify-otp`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ mobile: "09123334455", otpRequestId: reg.otpRequestId, otpCode: sms.sent[0].code }),
    });
    const setCookies = verifyRes.headers.getSetCookie();
    const verifyBody = await verifyRes.json();
    assert.equal(verifyBody.ok, true);
    const cookieHeader = setCookies.map((c) => c.split(";")[0]).join("; ");

    // Mutation without CSRF header rejected (403)
    const noCsrf = await fetch(`${baseUrl}/api/auth/logout`, {
      method: "POST",
      headers: { Cookie: cookieHeader },
    });
    assert.equal(noCsrf.status, 403);

    // Mutation with valid CSRF header succeeds (200)
    const withCsrf = await fetch(`${baseUrl}/api/auth/logout`, {
      method: "POST",
      headers: { Cookie: cookieHeader, "X-CSRF-Token": verifyBody.csrfToken },
    });
    assert.equal(withCsrf.status, 200);
  } finally {
    server.close();
  }
});


test("order creation rejects invalid quantities and enforces MOQ with idempotent retries", async () => {
  const sms = new TestSmsAdapter();
  const store = new InMemoryAuthStore();
  store.catalogVariants.set("var_moq", {
    sku: "WIRE-MOQ",
    name: "Automotive Wire",
    priceIrt: 12500,
    stock: 20,
    moq: 2,
  });
  const svc = new CustomerAuthService({ store, smsAdapter: sms });
  const reg = await svc.register({
    firstName: "Nima",
    lastName: "Test",
    mobile: "09120001122",
    password: "StrongPassword123!",
  });
  const verified = svc.verifyMobileOtp({
    mobile: "09120001122",
    otpRequestId: reg.otpRequestId,
    otpCode: sms.sent[0].code,
  });

  const base = {
    customer: verified.customer,
    shipping: {},
    idempotencyKey: "checkout-test-0001",
  };
  assert.equal(
    svc.createOrderForAuthenticatedCustomer({
      ...base,
      items: [{ variantId: "var_moq", quantity: 1 }],
    }).error,
    "MINIMUM_ORDER_QUANTITY:WIRE-MOQ"
  );
  assert.equal(
    svc.createOrderForAuthenticatedCustomer({
      ...base,
      items: [{ variantId: "var_moq", quantity: 1.5 }],
    }).error,
    "INVALID_QUANTITY"
  );
  assert.equal(
    svc.createOrderForAuthenticatedCustomer({
      ...base,
      items: [{ variantId: "var_moq", quantity: Number.NaN }],
    }).error,
    "INVALID_QUANTITY"
  );

  const created = svc.createOrderForAuthenticatedCustomer({
    ...base,
    items: [{ variantId: "var_moq", quantity: 2 }],
  });
  assert.equal(created.ok, true);
  assert.equal(created.order.totalIrt, 25000);

  const retry = svc.createOrderForAuthenticatedCustomer({
    ...base,
    items: [{ variantId: "var_moq", quantity: 2 }],
  });
  assert.equal(retry.ok, true);
  assert.equal(retry.duplicate, true);
  assert.equal(retry.order.orderId, created.order.orderId);
  assert.equal(store.orders.size, 1);
});


test("production auth refuses missing or weak OTP HMAC secrets", () => {
  assert.throws(
    () => new CustomerAuthService({ isProduction: true, otpSecret: "too-short" }),
    /OTP_HMAC_SECRET_REQUIRED/
  );
  assert.doesNotThrow(
    () => new CustomerAuthService({ isProduction: true, otpSecret: "a".repeat(32) })
  );
});

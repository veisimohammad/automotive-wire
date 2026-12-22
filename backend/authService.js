"use strict";

const crypto = require("crypto");

/**
 * All supported order lifecycle statuses (authoritative backend enum).
 */
const ORDER_STATUSES = [
  "PENDING_PAYMENT",
  "PAID",
  "PROCESSING",
  "READY_TO_SHIP",
  "SHIPPED",
  "DELIVERED",
  "CANCELLED",
  "PAYMENT_FAILED",
  "REFUND_PENDING",
  "REFUNDED",
];

/**
 * Normalize Persian/Arabic digits and Iranian mobile number formats to canonical 09xxxxxxxxx.
 * Returns null if the value is not a valid Iranian mobile number.
 */
function normalizeIranianMobile(raw) {
  if (typeof raw !== "string") return null;
  const persian = "۰۱۲۳۴۵۶۷۸۹";
  const arabic = "٠١٢٣٤٥٦٧٨٩";
  let out = "";
  for (const ch of raw.trim()) {
    const pIdx = persian.indexOf(ch);
    const aIdx = arabic.indexOf(ch);
    if (pIdx >= 0) out += String(pIdx);
    else if (aIdx >= 0) out += String(aIdx);
    else if (/\d|\+/.test(ch)) out += ch;
  }
  if (out.startsWith("+98")) out = "0" + out.slice(3);
  else if (out.startsWith("0098")) out = "0" + out.slice(4);
  else if (out.startsWith("98") && out.length === 12) out = "0" + out.slice(2);
  if (!/^09\d{9}$/.test(out)) return null;
  return out;
}

/**
 * Password hashing using Node's built-in scrypt (memory-hard KDF) with random 16-byte salt.
 * Note: For Argon2id in production, pass an argon2Adapter implementing { hash, verify }.
 */
function hashPassword(plainPassword, saltHex = crypto.randomBytes(16).toString("hex")) {
  if (typeof plainPassword !== "string" || plainPassword.length < 8) {
    throw new Error("Password must be at least 8 characters long.");
  }
  const N = 16384;
  const r = 8;
  const p = 1;
  const derived = crypto.scryptSync(plainPassword, Buffer.from(saltHex, "hex"), 64, { N, r, p });
  return `scrypt$${N}$${r}$${p}$${saltHex}$${derived.toString("hex")}`;
}

function verifyPassword(plainPassword, storedHash) {
  if (typeof plainPassword !== "string" || typeof storedHash !== "string") return false;
  const parts = storedHash.split("$");
  if (parts.length !== 6 || parts[0] !== "scrypt") return false;
  const N = Number(parts[1]);
  const r = Number(parts[2]);
  const p = Number(parts[3]);
  const saltHex = parts[4];
  const expectedHex = parts[5];
  if (!Number.isFinite(N) || !Number.isFinite(r) || !Number.isFinite(p)) return false;
  const derived = crypto.scryptSync(plainPassword, Buffer.from(saltHex, "hex"), 64, { N, r, p });
  const expected = Buffer.from(expectedHex, "hex");
  if (derived.length !== expected.length) return false;
  return crypto.timingSafeEqual(derived, expected);
}

function hashOtp(otpCode, secretKey) {
  return crypto.createHmac("sha256", secretKey).update(String(otpCode)).digest("hex");
}

function safeEqualHex(a, b) {
  if (typeof a !== "string" || typeof b !== "string") return false;
  const bufA = Buffer.from(a, "hex");
  const bufB = Buffer.from(b, "hex");
  if (bufA.length === 0 || bufA.length !== bufB.length) return false;
  return crypto.timingSafeEqual(bufA, bufB);
}

/**
 * Default SMS provider adapter — intentionally refuses live delivery until an
 * authorized Iranian SMS provider (credentials via env vars) is configured.
 */
class UnconfiguredSmsAdapter {
  async sendOtp(/* mobile, code, purpose */) {
    throw new Error("SMS_PROVIDER_NOT_CONFIGURED: Configure an authorized Iranian SMS provider in server env.");
  }
}

/**
 * Sliding-window in-memory rate limiter (use Redis / distributed store in multi-instance prod).
 */
class RateLimiter {
  constructor(clockMs = () => Date.now()) {
    this.clockMs = clockMs;
    this.buckets = new Map();
  }

  consume(key, maxAttempts, windowMs) {
    const now = this.clockMs();
    const list = (this.buckets.get(key) || []).filter((ts) => now - ts < windowMs);
    if (list.length >= maxAttempts) {
      this.buckets.set(key, list);
      return { allowed: false, remaining: 0 };
    }
    list.push(now);
    if (!this.buckets.has(key) && this.buckets.size >= 10000) {
      const oldestKey = this.buckets.keys().next().value;
      if (oldestKey !== undefined) this.buckets.delete(oldestKey);
    }
    this.buckets.set(key, list);
    return { allowed: true, remaining: maxAttempts - list.length };
  }
}

/**
 * In-memory data store mirroring the Firestore collections:
 * customers, customer_addresses, customer_sessions, orders, order_status_history,
 * payments, password_reset_requests.
 * Swap with a Firestore Admin SDK adapter for persistent production deployments.
 */
class InMemoryAuthStore {
  constructor() {
    this.customers = new Map();
    this.customerIdByMobile = new Map();
    this.addresses = new Map();
    this.sessions = new Map();
    this.otpRequests = new Map();
    this.orders = new Map();
    this.orderHistory = new Map();
    this.catalogVariants = new Map();
    this.orderIdempotency = new Map();
  }
}

class CustomerAuthService {
  constructor({
    store = new InMemoryAuthStore(),
    smsAdapter = new UnconfiguredSmsAdapter(),
    otpSecret = process.env.OTP_HMAC_SECRET,
    sessionTtlMs = 7 * 24 * 60 * 60 * 1000,
    otpTtlMs = 5 * 60 * 1000,
    isProduction = process.env.NODE_ENV === "production",
    clockMs = () => Date.now(),
  } = {}) {
    this.store = store;
    this.smsAdapter = smsAdapter;
    if (isProduction && (typeof otpSecret !== "string" || Buffer.byteLength(otpSecret, "utf8") < 32)) {
      throw new Error("OTP_HMAC_SECRET_REQUIRED: Production requires a secret of at least 32 bytes.");
    }
    this.otpSecret = otpSecret || crypto.randomBytes(32).toString("hex");
    this.sessionTtlMs = sessionTtlMs;
    this.otpTtlMs = otpTtlMs;
    this.isProduction = isProduction;
    this.clockMs = clockMs;
    this.limiter = new RateLimiter(clockMs);
  }

  _generateOtp() {
    return String(crypto.randomInt(100000, 1000000));
  }

  _publicCustomer(c) {
    return {
      customerId: c.customerId,
      firstName: c.firstName,
      lastName: c.lastName,
      mobile: c.mobile,
      mobileVerified: c.mobileVerified,
      email: c.email || null,
      role: c.role || "CUSTOMER",
      createdAt: c.createdAt,
      updatedAt: c.updatedAt,
    };
  }

  _createSession(customerId) {
    const token = crypto.randomBytes(32).toString("base64url");
    const csrfToken = crypto.randomBytes(24).toString("base64url");
    const tokenHash = crypto.createHash("sha256").update(token).digest("hex");
    const now = this.clockMs();
    const record = {
      sessionId: `ses_${crypto.randomBytes(8).toString("hex")}`,
      tokenHash,
      csrfToken,
      customerId,
      revoked: false,
      createdAt: now,
      expiresAt: now + this.sessionTtlMs,
    };
    this.store.sessions.set(tokenHash, record);
    return { token, csrfToken, session: record };
  }

  buildSessionCookies(token, csrfToken) {
    const maxAgeSec = Math.floor(this.sessionTtlMs / 1000);
    const secureFlag = this.isProduction ? "; Secure" : "";
    return [
      `aw_session=${token}; HttpOnly; SameSite=Lax; Path=/; Max-Age=${maxAgeSec}${secureFlag}`,
      `aw_csrf=${csrfToken}; SameSite=Lax; Path=/; Max-Age=${maxAgeSec}${secureFlag}`,
    ];
  }

  buildClearCookies() {
    const secureFlag = this.isProduction ? "; Secure" : "";
    return [
      `aw_session=; HttpOnly; SameSite=Lax; Path=/; Max-Age=0${secureFlag}`,
      `aw_csrf=; SameSite=Lax; Path=/; Max-Age=0${secureFlag}`,
    ];
  }

  validateSession(rawToken) {
    if (typeof rawToken !== "string" || !rawToken) return null;
    const tokenHash = crypto.createHash("sha256").update(rawToken).digest("hex");
    const ses = this.store.sessions.get(tokenHash);
    if (!ses || ses.revoked || this.clockMs() > ses.expiresAt) return null;
    const customer = this.store.customers.get(ses.customerId);
    if (!customer) return null;
    return { session: ses, customer };
  }

  verifyCsrf(session, csrfHeader) {
    if (!session || typeof csrfHeader !== "string" || !csrfHeader) return false;
    const a = Buffer.from(session.csrfToken);
    const b = Buffer.from(csrfHeader);
    if (a.length !== b.length) return false;
    return crypto.timingSafeEqual(a, b);
  }

  revokeAllCustomerSessions(customerId) {
    for (const ses of this.store.sessions.values()) {
      if (ses.customerId === customerId) {
        ses.revoked = true;
      }
    }
  }

  revokeSession(rawToken) {
    if (!rawToken) return;
    const tokenHash = crypto.createHash("sha256").update(rawToken).digest("hex");
    const ses = this.store.sessions.get(tokenHash);
    if (ses) ses.revoked = true;
  }

  async _issueOtp({ mobile, purpose, ipKey = "local" }) {
    const rate = this.limiter.consume(`otp:${purpose}:${mobile}:${ipKey}`, 5, 10 * 60 * 1000);
    if (!rate.allowed) {
      return { ok: false, status: 429, error: "RATE_LIMITED" };
    }
    const code = this._generateOtp();
    const requestId = `otp_${crypto.randomBytes(8).toString("hex")}`;
    const now = this.clockMs();
    this.store.otpRequests.set(requestId, {
      requestId,
      mobile,
      purpose,
      otpHash: hashOtp(code, this.otpSecret),
      attempts: 0,
      maxAttempts: 5,
      used: false,
      createdAt: now,
      expiresAt: now + this.otpTtlMs,
    });
    await this.smsAdapter.sendOtp(mobile, code, purpose);
    return { ok: true, requestId };
  }

  async register({ firstName, lastName, mobile, password, email, ipKey = "local" }) {
    const normMobile = normalizeIranianMobile(mobile);
    if (!normMobile) return { ok: false, status: 400, error: "INVALID_MOBILE" };
    if (typeof firstName !== "string" || firstName.trim().length < 2) {
      return { ok: false, status: 400, error: "FIRST_NAME_REQUIRED" };
    }
    if (typeof lastName !== "string" || lastName.trim().length < 2) {
      return { ok: false, status: 400, error: "LAST_NAME_REQUIRED" };
    }
    if (typeof password !== "string" || password.length < 8) {
      return { ok: false, status: 400, error: "WEAK_PASSWORD" };
    }
    if (this.store.customerIdByMobile.has(normMobile)) {
      const existing = this.store.customers.get(this.store.customerIdByMobile.get(normMobile));
      if (existing && existing.mobileVerified) {
        return { ok: false, status: 409, error: "MOBILE_ALREADY_REGISTERED" };
      }
    }

    const now = this.clockMs();
    const existingId = this.store.customerIdByMobile.get(normMobile);
    const customerId = existingId || `cus_${crypto.randomBytes(8).toString("hex")}`;
    const customer = {
      customerId,
      firstName: firstName.trim().slice(0, 80),
      lastName: lastName.trim().slice(0, 80),
      mobile: normMobile,
      mobileVerified: false,
      email: email && String(email).trim() ? String(email).trim().slice(0, 200) : null,
      passwordHash: hashPassword(password),
      role: "CUSTOMER",
      createdAt: existingId ? this.store.customers.get(existingId).createdAt : now,
      updatedAt: now,
    };

    const otpRes = await this._issueOtp({ mobile: normMobile, purpose: "VERIFY_MOBILE", ipKey });
    if (!otpRes.ok) return otpRes;

    this.store.customers.set(customerId, customer);
    this.store.customerIdByMobile.set(normMobile, customerId);
    return {
      ok: true,
      status: 201,
      otpRequestId: otpRes.requestId,
      message: "OTP sent to verify mobile number.",
    };
  }

  verifyMobileOtp({ mobile, otpRequestId, otpCode }) {
    const normMobile = normalizeIranianMobile(mobile);
    if (!normMobile) return { ok: false, status: 400, error: "INVALID_MOBILE" };
    const req = this.store.otpRequests.get(otpRequestId);
    if (!req || req.purpose !== "VERIFY_MOBILE" || req.mobile !== normMobile) {
      return { ok: false, status: 400, error: "INVALID_OTP" };
    }
    if (req.used) return { ok: false, status: 400, error: "OTP_ALREADY_USED" };
    if (this.clockMs() > req.expiresAt) return { ok: false, status: 400, error: "OTP_EXPIRED" };
    if (req.attempts >= req.maxAttempts) return { ok: false, status: 429, error: "OTP_LOCKED" };

    req.attempts += 1;
    const candidateHash = hashOtp(String(otpCode || "").trim(), this.otpSecret);
    if (!safeEqualHex(candidateHash, req.otpHash)) {
      return { ok: false, status: 400, error: "INVALID_OTP" };
    }

    req.used = true;
    const customerId = this.store.customerIdByMobile.get(normMobile);
    const customer = customerId ? this.store.customers.get(customerId) : null;
    if (!customer) return { ok: false, status: 400, error: "INVALID_OTP" };

    customer.mobileVerified = true;
    customer.updatedAt = this.clockMs();

    const { token, csrfToken } = this._createSession(customer.customerId);
    return {
      ok: true,
      status: 200,
      customer: this._publicCustomer(customer),
      sessionToken: token,
      csrfToken,
      cookies: this.buildSessionCookies(token, csrfToken),
    };
  }

  login({ mobile, password, ipKey = "local" }) {
    const normMobile = normalizeIranianMobile(mobile);
    const rate = this.limiter.consume(`login:${normMobile || "invalid"}:${ipKey}`, 10, 15 * 60 * 1000);
    if (!rate.allowed) return { ok: false, status: 429, error: "RATE_LIMITED" };
    if (!normMobile || typeof password !== "string") {
      return { ok: false, status: 401, error: "INVALID_CREDENTIALS" };
    }
    const customerId = this.store.customerIdByMobile.get(normMobile);
    const customer = customerId ? this.store.customers.get(customerId) : null;
    // Generic error message prevents account enumeration
    if (!customer || !verifyPassword(password, customer.passwordHash)) {
      return { ok: false, status: 401, error: "INVALID_CREDENTIALS" };
    }
    if (!customer.mobileVerified) {
      return { ok: false, status: 403, error: "MOBILE_NOT_VERIFIED" };
    }
    const { token, csrfToken } = this._createSession(customer.customerId);
    return {
      ok: true,
      status: 200,
      customer: this._publicCustomer(customer),
      sessionToken: token,
      csrfToken,
      cookies: this.buildSessionCookies(token, csrfToken),
    };
  }

  async requestPasswordReset({ mobile, ipKey = "local" }) {
    const normMobile = normalizeIranianMobile(mobile);
    const rate = this.limiter.consume(`reset_req:${normMobile || "invalid"}:${ipKey}`, 5, 15 * 60 * 1000);
    if (!rate.allowed) return { ok: false, status: 429, error: "RATE_LIMITED" };

    // Always return generic success message to prevent account enumeration
    if (!normMobile) {
      return { ok: true, status: 200, message: "If the account exists, an OTP has been sent." };
    }
    const customerId = this.store.customerIdByMobile.get(normMobile);
    if (!customerId) {
      return { ok: true, status: 200, message: "If the account exists, an OTP has been sent." };
    }
    const otpRes = await this._issueOtp({ mobile: normMobile, purpose: "PASSWORD_RESET", ipKey });
    if (!otpRes.ok) return otpRes;
    return {
      ok: true,
      status: 200,
      otpRequestId: otpRes.requestId,
      message: "If the account exists, an OTP has been sent.",
    };
  }

  resetPassword({ mobile, otpRequestId, otpCode, newPassword }) {
    const normMobile = normalizeIranianMobile(mobile);
    if (!normMobile || typeof newPassword !== "string" || newPassword.length < 8) {
      return { ok: false, status: 400, error: "INVALID_REQUEST" };
    }
    const req = this.store.otpRequests.get(otpRequestId);
    if (!req || req.purpose !== "PASSWORD_RESET" || req.mobile !== normMobile) {
      return { ok: false, status: 400, error: "INVALID_OTP" };
    }
    if (req.used) return { ok: false, status: 400, error: "OTP_ALREADY_USED" };
    if (this.clockMs() > req.expiresAt) return { ok: false, status: 400, error: "OTP_EXPIRED" };
    if (req.attempts >= req.maxAttempts) return { ok: false, status: 429, error: "OTP_LOCKED" };

    req.attempts += 1;
    const candidateHash = hashOtp(String(otpCode || "").trim(), this.otpSecret);
    if (!safeEqualHex(candidateHash, req.otpHash)) {
      return { ok: false, status: 400, error: "INVALID_OTP" };
    }

    const customerId = this.store.customerIdByMobile.get(normMobile);
    const customer = customerId ? this.store.customers.get(customerId) : null;
    if (!customer) return { ok: false, status: 400, error: "INVALID_OTP" };

    req.used = true;
    customer.passwordHash = hashPassword(newPassword);
    customer.updatedAt = this.clockMs();
    // Critical: invalidate all active sessions after password reset
    this.revokeAllCustomerSessions(customer.customerId);
    return { ok: true, status: 200 };
  }

  changePassword({ session, currentPassword, newPassword }) {
    if (!session) return { ok: false, status: 401, error: "UNAUTHORIZED" };
    const customer = this.store.customers.get(session.customerId);
    if (!customer || !verifyPassword(currentPassword, customer.passwordHash)) {
      return { ok: false, status: 400, error: "INVALID_CURRENT_PASSWORD" };
    }
    if (typeof newPassword !== "string" || newPassword.length < 8) {
      return { ok: false, status: 400, error: "WEAK_PASSWORD" };
    }
    customer.passwordHash = hashPassword(newPassword);
    customer.updatedAt = this.clockMs();
    this.revokeAllCustomerSessions(customer.customerId);
    return { ok: true, status: 200 };
  }

  createOrderForAuthenticatedCustomer({ customer, items, shipping, taxPercent = 0, flatShippingIrt = 0, idempotencyKey }) {
    if (!customer || !customer.mobileVerified) {
      return { ok: false, status: 401, error: "VERIFIED_ACCOUNT_REQUIRED" };
    }
    if (!Array.isArray(items) || items.length === 0 || items.length > 50) {
      return { ok: false, status: 400, error: "INVALID_CART" };
    }
    if (idempotencyKey !== undefined &&
        (typeof idempotencyKey !== "string" || idempotencyKey.length < 8 || idempotencyKey.length > 128)) {
      return { ok: false, status: 400, error: "INVALID_IDEMPOTENCY_KEY" };
    }
    const idempotencyMapKey = idempotencyKey ? `${customer.customerId}:${idempotencyKey}` : null;
    if (idempotencyMapKey && this.store.orderIdempotency.has(idempotencyMapKey)) {
      const existingOrderId = this.store.orderIdempotency.get(idempotencyMapKey);
      const existingOrder = this.store.orders.get(existingOrderId);
      if (existingOrder) return { ok: true, status: 200, duplicate: true, order: existingOrder };
    }
    if (!Number.isFinite(taxPercent) || taxPercent < 0 || taxPercent > 100 ||
        !Number.isSafeInteger(flatShippingIrt) || flatShippingIrt < 0) {
      return { ok: false, status: 400, error: "INVALID_ORDER_TOTALS" };
    }

    const quantities = new Map();
    for (const item of items) {
      if (!item || typeof item.variantId !== "string" || !item.variantId.trim()) {
        return { ok: false, status: 400, error: "INVALID_VARIANT" };
      }
      const qty = item.quantity;
      if (!Number.isSafeInteger(qty) || qty <= 0 || qty > 1_000_000) {
        return { ok: false, status: 400, error: "INVALID_QUANTITY" };
      }
      quantities.set(item.variantId, (quantities.get(item.variantId) || 0) + qty);
    }

    let subtotalIrt = 0;
    const normalizedItems = [];
    for (const [variantId, qty] of quantities) {
      const variant = this.store.catalogVariants.get(variantId);
      if (!variant) return { ok: false, status: 400, error: `UNKNOWN_VARIANT:${variantId}` };
      const moq = Number.isSafeInteger(variant.moq) && variant.moq > 0 ? variant.moq : 1;
      if (qty < moq) return { ok: false, status: 400, error: `MINIMUM_ORDER_QUANTITY:${variant.sku}` };
      if (!Number.isSafeInteger(variant.stock) || variant.stock < 0 ||
          !Number.isSafeInteger(variant.priceIrt) || variant.priceIrt <= 0) {
        return { ok: false, status: 409, error: "INVALID_CATALOG_VARIANT" };
      }
      if (variant.stock < qty) return { ok: false, status: 409, error: `INSUFFICIENT_STOCK:${variant.sku}` };
      const lineTotal = variant.priceIrt * qty;
      if (!Number.isSafeInteger(lineTotal)) return { ok: false, status: 400, error: "ORDER_AMOUNT_OVERFLOW" };
      subtotalIrt += lineTotal;
      if (!Number.isSafeInteger(subtotalIrt)) return { ok: false, status: 400, error: "ORDER_AMOUNT_OVERFLOW" };
      normalizedItems.push({
        variantId,
        sku: variant.sku,
        name: variant.name,
        quantity: qty,
        unitPriceIrt: variant.priceIrt,
        lineTotalIrt: lineTotal,
      });
    }

    const taxIrt = Math.round(subtotalIrt * (taxPercent / 100));
    const totalIrt = subtotalIrt + taxIrt + flatShippingIrt;
    if (!Number.isSafeInteger(taxIrt) || !Number.isSafeInteger(totalIrt)) {
      return { ok: false, status: 400, error: "ORDER_AMOUNT_OVERFLOW" };
    }
    const now = this.clockMs();
    const orderId = `ord_${crypto.randomBytes(6).toString("hex")}`;
    const order = {
      orderId,
      orderNumber: `AW-${String(now).slice(-6)}`,
      customerId: customer.customerId,
      status: "PENDING_PAYMENT",
      paymentStatus: "UNPAID_AWAITING_GATEWAY",
      items: normalizedItems,
      subtotalIrt,
      taxIrt,
      shippingIrt: flatShippingIrt,
      totalIrt,
      shippingAddress: shipping,
      shippingCompany: null,
      trackingNumber: null,
      createdAt: now,
      updatedAt: now,
    };
    this.store.orders.set(orderId, order);
    this.store.orderHistory.set(orderId, [
      {
        historyId: `hst_${crypto.randomBytes(6).toString("hex")}`,
        orderId,
        customerId: customer.customerId,
        previousStatus: null,
        newStatus: "PENDING_PAYMENT",
        actorId: customer.customerId,
        shippingCompany: null,
        trackingNumber: null,
        note: "Order created awaiting payment",
        createdAt: now,
      },
    ]);
    if (idempotencyMapKey) this.store.orderIdempotency.set(idempotencyMapKey, orderId);
    return { ok: true, status: 201, order };
  }

  getOrderForCustomer({ customer, orderId }) {
    const order = this.store.orders.get(orderId);
    if (!order) return { ok: false, status: 404, error: "NOT_FOUND" };
    if (!customer || order.customerId !== customer.customerId) {
      return { ok: false, status: 403, error: "FORBIDDEN" };
    }
    const history = (this.store.orderHistory.get(orderId) || []).slice().sort((a, b) => a.createdAt - b.createdAt);
    return { ok: true, status: 200, order, history };
  }

  adminUpdateOrderStatus({ adminActorId, orderId, newStatus, shippingCompany, trackingNumber, note }) {
    if (!ORDER_STATUSES.includes(newStatus)) {
      return { ok: false, status: 400, error: "INVALID_ORDER_STATUS" };
    }
    const order = this.store.orders.get(orderId);
    if (!order) return { ok: false, status: 404, error: "NOT_FOUND" };
    const previousStatus = order.status;
    const now = this.clockMs();
    order.status = newStatus;
    if (shippingCompany !== undefined) order.shippingCompany = shippingCompany || null;
    if (trackingNumber !== undefined) order.trackingNumber = trackingNumber || null;
    order.updatedAt = now;

    const history = this.store.orderHistory.get(orderId) || [];
    history.push({
      historyId: `hst_${crypto.randomBytes(6).toString("hex")}`,
      orderId,
      customerId: order.customerId,
      previousStatus,
      newStatus,
      actorId: adminActorId,
      shippingCompany: order.shippingCompany,
      trackingNumber: order.trackingNumber,
      note: note ? String(note).slice(0, 400) : null,
      createdAt: now,
    });
    this.store.orderHistory.set(orderId, history);
    return { ok: true, status: 200, order, history };
  }

  updateCustomerProfile({ customer, firstName, lastName, email }) {
    if (!customer) return { ok: false, status: 401, error: "UNAUTHORIZED" };
    if (typeof firstName === "string" && firstName.trim().length >= 2) {
      customer.firstName = firstName.trim().slice(0, 80);
    }
    if (typeof lastName === "string" && lastName.trim().length >= 2) {
      customer.lastName = lastName.trim().slice(0, 80);
    }
    if (email !== undefined) {
      customer.email = email && String(email).trim() ? String(email).trim().slice(0, 200) : null;
    }
    customer.updatedAt = this.clockMs();
    return { ok: true, status: 200, customer: this._publicCustomer(customer) };
  }

  listAddresses(customerId) {
    return Array.from(this.store.addresses.values()).filter((a) => a.customerId === customerId);
  }

  saveAddress({ customerId, addressId, label, recipientName, province, city, streetAddress, postalCode, phone, defaultAddr }) {
    const normPhone = normalizeIranianMobile(phone);
    if (!recipientName || !province || !city || !streetAddress || !postalCode || !normPhone) {
      return { ok: false, status: 400, error: "INVALID_ADDRESS_FIELDS" };
    }
    const id = addressId && this.store.addresses.has(addressId) ? addressId : `addr_${crypto.randomBytes(6).toString("hex")}`;
    const existing = this.store.addresses.get(id);
    if (existing && existing.customerId !== customerId) {
      return { ok: false, status: 403, error: "FORBIDDEN" };
    }
    const now = this.clockMs();
    if (defaultAddr) {
      for (const a of this.store.addresses.values()) {
        if (a.customerId === customerId) a.defaultAddr = false;
      }
    }
    const record = {
      addressId: id,
      customerId,
      label: String(label || "آدرس").trim().slice(0, 60),
      recipientName: String(recipientName).trim().slice(0, 120),
      province: String(province).trim().slice(0, 80),
      city: String(city).trim().slice(0, 80),
      streetAddress: String(streetAddress).trim().slice(0, 400),
      postalCode: String(postalCode).trim().slice(0, 20),
      phone: normPhone,
      defaultAddr: Boolean(defaultAddr),
      createdAt: existing ? existing.createdAt : now,
      updatedAt: now,
    };
    this.store.addresses.set(id, record);
    return { ok: true, status: existing ? 200 : 201, address: record };
  }

  deleteAddress({ customerId, addressId }) {
    const existing = this.store.addresses.get(addressId);
    if (!existing) return { ok: false, status: 404, error: "NOT_FOUND" };
    if (existing.customerId !== customerId) return { ok: false, status: 403, error: "FORBIDDEN" };
    this.store.addresses.delete(addressId);
    return { ok: true, status: 200 };
  }

  listOrdersForCustomer(customerId) {
    return Array.from(this.store.orders.values())
      .filter((o) => o.customerId === customerId)
      .sort((a, b) => b.createdAt - a.createdAt)
      .map((o) => ({
        ...o,
        history: (this.store.orderHistory.get(o.orderId) || []).slice().sort((a, b) => a.createdAt - b.createdAt),
      }));
  }

  listAllOrders() {
    return Array.from(this.store.orders.values())
      .sort((a, b) => b.createdAt - a.createdAt)
      .map((o) => ({
        ...o,
        history: (this.store.orderHistory.get(o.orderId) || []).slice().sort((a, b) => a.createdAt - b.createdAt),
      }));
  }
}

module.exports = {
  ORDER_STATUSES,
  normalizeIranianMobile,
  hashPassword,
  verifyPassword,
  InMemoryAuthStore,
  UnconfiguredSmsAdapter,
  CustomerAuthService,
};

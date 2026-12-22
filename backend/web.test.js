"use strict";

const { test } = require("node:test");
const assert = require("node:assert/strict");
const {
  CustomerAuthService,
  InMemoryAuthStore,
  hashPassword,
  ORDER_STATUSES,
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

async function startServer() {
  const sms = new TestSmsAdapter();
  const store = new InMemoryAuthStore();
  const svc = new CustomerAuthService({ store, smsAdapter: sms });
  // Seed a verified admin account for testing admin routes
  store.customers.set("adm_1", {
    customerId: "adm_1",
    firstName: "Store",
    lastName: "Admin",
    mobile: "09120000099",
    mobileVerified: true,
    email: "admin@example.com",
    passwordHash: hashPassword("AdminStrong123!"),
    role: "ADMIN",
    createdAt: Date.now(),
    updatedAt: Date.now(),
  });
  store.customerIdByMobile.set("09120000099", "adm_1");

  const server = createAppServer(svc);
  await new Promise((resolve) => server.listen(0, resolve));
  const baseUrl = `http://127.0.0.1:${server.address().port}`;
  return { server, baseUrl, sms, svc };
}

function cookieFrom(res) {
  return res.headers.getSetCookie().map((c) => c.split(";")[0]).join("; ");
}

test("serves complete static website assets and blocks path traversal", async () => {
  const { server, baseUrl } = await startServer();
  try {
    const assets = [
      ["/", "text/html"],
      ["/styles.css", "text/css"],
      ["/i18n.js", "application/javascript"],
      ["/app.js", "application/javascript"],
      ["/favicon.svg", "image/svg+xml"],
      ["/assets/fonts/vazirmatn.ttf", "font/ttf"],
      ["/assets/images/hero-wire.jpg", "image/jpeg"],
    ];
    for (const [route, expectedType] of assets) {
      const res = await fetch(`${baseUrl}${route}`);
      assert.equal(res.status, 200, `Expected 200 for ${route}`);
      assert.ok(
        (res.headers.get("content-type") || "").includes(expectedType),
        `Expected ${expectedType} for ${route}, got ${res.headers.get("content-type")}`
      );
      assert.equal(res.headers.get("x-content-type-options"), "nosniff");
    }

    const html = await (await fetch(`${baseUrl}/`)).text();
    assert.ok(html.includes('dir="rtl"'));
    assert.ok(html.includes("app.js"));

    // Path traversal must be rejected and never leak backend code
    const encTrav = await fetch(`${baseUrl}/%2e%2e/backend/server.js`);
    assert.ok([403, 404].includes(encTrav.status));
    const encBody = await encTrav.text();
    assert.equal(encBody.includes("createAppServer"), false);

    const rawTrav = await fetch(`${baseUrl}/..%5Cbackend%5Cserver.js`);
    assert.ok([403, 404].includes(rawTrav.status));
  } finally {
    server.close();
  }
});

test("public storefront exposes 19 categories, empty catalog, IRT/USD/EUR, and 10 statuses", async () => {
  const { server, baseUrl } = await startServer();
  try {
    const res = await fetch(`${baseUrl}/api/storefront`);
    assert.equal(res.status, 200);
    const body = await res.json();
    assert.equal(body.ok, true);
    assert.equal(body.categories.length, 19);
    assert.equal(body.categories.filter((c) => c.fusibleLinkCategory).length, 1);
    assert.deepEqual(body.products, []);
    assert.deepEqual(body.currencies.map((c) => c.code), ["IRT", "USD", "EUR"]);
    assert.equal(body.orderStatuses.length, 10);
    assert.deepEqual(body.orderStatuses, ORDER_STATUSES);
  } finally {
    server.close();
  }
});

test("end-to-end web commerce: admin setup, auth, checkout, sandbox payment idempotency, tracking & isolation", async () => {
  const { server, baseUrl, sms } = await startServer();
  try {
    // 1. Unauthorized checks
    assert.equal((await fetch(`${baseUrl}/api/orders`)).status, 401);
    assert.equal((await fetch(`${baseUrl}/api/admin/overview`)).status, 401);

    // 2. Admin login
    const admLoginRes = await fetch(`${baseUrl}/api/auth/login`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ mobile: "09120000099", password: "AdminStrong123!" }),
    });
    const admCookie = cookieFrom(admLoginRes);
    const admBody = await admLoginRes.json();
    assert.equal(admBody.ok, true);
    const admHeaders = {
      "Content-Type": "application/json",
      Cookie: admCookie,
      "X-CSRF-Token": admBody.csrfToken,
    };

    // 3. Reject secret field in settings & payment providers, reject unverified production
    const badSettings = await fetch(`${baseUrl}/api/admin/settings`, {
      method: "POST",
      headers: admHeaders,
      body: JSON.stringify({ storeNameFa: "تست", merchantSecret: "do-not-store" }),
    });
    assert.equal(badSettings.status, 400);
    assert.equal((await badSettings.json()).error, "SECRET_FIELDS_FORBIDDEN");

    const badProd = await fetch(`${baseUrl}/api/admin/payment-providers`, {
      method: "POST",
      headers: admHeaders,
      body: JSON.stringify({
        providerKey: "live_psp",
        environment: "PRODUCTION",
        enabled: true,
        verifiedForProduction: false,
      }),
    });
    assert.equal(badProd.status, 400);
    assert.equal((await badProd.json()).error, "PRODUCTION_LOCKED_UNVERIFIED");

    // 4. Update shipping settings & add verified product
    const okSettings = await fetch(`${baseUrl}/api/admin/settings`, {
      method: "POST",
      headers: admHeaders,
      body: JSON.stringify({ flatShippingIrt: 25000, taxPercent: 0 }),
    });
    assert.equal(okSettings.status, 200);

    const addPrdRes = await fetch(`${baseUrl}/api/admin/products`, {
      method: "POST",
      headers: admHeaders,
      body: JSON.stringify({
        sku: "FL-12MM-RED",
        mpn: "MPN-FL12",
        nameFa: "سیم فیوز ۱۲ میلیمتر",
        nameEn: "Fusible Link Wire 12mm",
        categoryId: "cat_fuse_wire",
        fusibleLink: true,
        priceIrt: 120000,
        stock: 10,
      }),
    });
    assert.equal(addPrdRes.status, 201);
    const { product } = await addPrdRes.json();

    // 5. Customer A registers + verifies OTP
    const regA = await (await fetch(`${baseUrl}/api/auth/register`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        firstName: "Ali",
        lastName: "Mohammadi",
        mobile: "09121112200",
        password: "CustomerPassword1!",
      }),
    })).json();
    assert.equal(regA.ok, true);

    const verA = await fetch(`${baseUrl}/api/auth/verify-otp`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        mobile: "09121112200",
        otpRequestId: regA.otpRequestId,
        otpCode: sms.sent[0].code,
      }),
    });
    const custACookie = cookieFrom(verA);
    const custABody = await verA.json();
    const custAHeaders = {
      "Content-Type": "application/json",
      Cookie: custACookie,
      "X-CSRF-Token": custABody.csrfToken,
    };

    // Customer cannot access admin routes
    assert.equal((await fetch(`${baseUrl}/api/admin/overview`, { headers: { Cookie: custACookie } })).status, 403);

    // Profile update + Address CRUD
    const profRes = await (await fetch(`${baseUrl}/api/auth/profile`, {
      method: "POST",
      headers: custAHeaders,
      body: JSON.stringify({ firstName: "Alireza", lastName: "Mohammadi", email: "ali@example.com" }),
    })).json();
    assert.equal(profRes.ok, true);
    assert.equal(profRes.customer.firstName, "Alireza");

    const addrRes = await (await fetch(`${baseUrl}/api/addresses`, {
      method: "POST",
      headers: custAHeaders,
      body: JSON.stringify({
        label: "Workshop",
        recipientName: "Alireza Mohammadi",
        province: "Tehran",
        city: "Tehran",
        streetAddress: "Enghelab St",
        postalCode: "1314654321",
        phone: "09121112200",
      }),
    })).json();
    assert.equal(addrRes.ok, true);

    const delAddrRes = await fetch(`${baseUrl}/api/addresses/${addrRes.address.addressId}`, {
      method: "DELETE",
      headers: custAHeaders,
    });
    assert.equal(delAddrRes.status, 200);

    // 6. Checkout order with spoofed price — server MUST recalculate real total
    const invalidQtyRes = await fetch(`${baseUrl}/api/orders`, {
      method: "POST",
      headers: { ...custAHeaders, "Idempotency-Key": "checkout-invalid-qty" },
      body: JSON.stringify({ items: [{ variantId: product.variantId, quantity: 1.25 }] }),
    });
    assert.equal(invalidQtyRes.status, 400);
    assert.equal((await invalidQtyRes.json()).error, "INVALID_QUANTITY");

    const orderRes = await (await fetch(`${baseUrl}/api/orders`, {
      method: "POST",
      headers: { ...custAHeaders, "Idempotency-Key": "checkout-web-test-0001" },
      body: JSON.stringify({
        items: [{ variantId: product.variantId, quantity: 3, unitPriceIrt: 1 }],
        shipping: {
          recipientName: "Alireza",
          province: "Tehran",
          city: "Tehran",
          streetAddress: "Valiasr St",
          postalCode: "1234567890",
          recipientPhone: "09121112200",
        },
      }),
    })).json();
    assert.equal(orderRes.ok, true);
    assert.equal(orderRes.order.subtotalIrt, 360000);
    assert.equal(orderRes.order.totalIrt, 385000);

    const retryOrderRes = await (await fetch(`${baseUrl}/api/orders`, {
      method: "POST",
      headers: { ...custAHeaders, "Idempotency-Key": "checkout-web-test-0001" },
      body: JSON.stringify({
        items: [{ variantId: product.variantId, quantity: 3 }],
        shipping: {},
      }),
    })).json();
    assert.equal(retryOrderRes.ok, true);
    assert.equal(retryOrderRes.duplicate, true);
    assert.equal(retryOrderRes.order.orderId, orderRes.order.orderId);

    // 7. Sandbox payment initiate (IRT -> IRR x10) + verify SUCCESS + duplicate replay
    const initPay = await (await fetch(`${baseUrl}/api/payments/sandbox/initiate`, {
      method: "POST",
      headers: custAHeaders,
      body: JSON.stringify({ orderId: orderRes.order.orderId, providerKey: "sandbox_irt" }),
    })).json();
    assert.equal(initPay.ok, true);
    assert.equal(initPay.payment.currencyUnit, "IRR");
    assert.equal(initPay.payment.providerAmount, 3850000);

    const verPay = await (await fetch(`${baseUrl}/api/payments/sandbox/verify`, {
      method: "POST",
      headers: custAHeaders,
      body: JSON.stringify({ paymentId: initPay.payment.paymentId, outcome: "SUCCESS" }),
    })).json();
    assert.equal(verPay.ok, true);
    assert.equal(verPay.payment.status, "VERIFIED");

    // Verify stock deducted ONCE (10 - 3 = 7)
    let storefront = await (await fetch(`${baseUrl}/api/storefront`)).json();
    assert.equal(storefront.products[0].stock, 7);

    // Duplicate callback ignored & stock stays 7
    const dupPay = await (await fetch(`${baseUrl}/api/payments/sandbox/verify`, {
      method: "POST",
      headers: custAHeaders,
      body: JSON.stringify({ paymentId: initPay.payment.paymentId, outcome: "SUCCESS" }),
    })).json();
    assert.equal(dupPay.ok, true);
    assert.equal(dupPay.duplicateIgnored, true);

    storefront = await (await fetch(`${baseUrl}/api/storefront`)).json();
    assert.equal(storefront.products[0].stock, 7);

    // Re-initiating payment on already PAID order is rejected (409)
    const reInit = await fetch(`${baseUrl}/api/payments/sandbox/initiate`, {
      method: "POST",
      headers: custAHeaders,
      body: JSON.stringify({ orderId: orderRes.order.orderId }),
    });
    assert.equal(reInit.status, 409);

    // 8. Admin updates order to SHIPPED with carrier & tracking number
    const shipRes = await (await fetch(`${baseUrl}/api/admin/orders/status`, {
      method: "POST",
      headers: admHeaders,
      body: JSON.stringify({
        orderId: orderRes.order.orderId,
        newStatus: "SHIPPED",
        shippingCompany: "Post",
        trackingNumber: "IR-554433",
        note: "Dispatched from warehouse",
      }),
    })).json();
    assert.equal(shipRes.ok, true);

    // Customer A inspects chronological timeline
    const tracked = await (await fetch(`${baseUrl}/api/orders/${orderRes.order.orderId}`, {
      headers: { Cookie: custACookie },
    })).json();
    assert.equal(tracked.ok, true);
    assert.equal(tracked.order.status, "SHIPPED");
    assert.deepEqual(tracked.history.map((h) => h.newStatus), ["PENDING_PAYMENT", "PAID", "SHIPPED"]);

    // 9. Customer B cannot read Customer A's order
    const regB = await (await fetch(`${baseUrl}/api/auth/register`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        firstName: "Sara",
        lastName: "Rezaei",
        mobile: "09129998811",
        password: "CustomerPassword2!",
      }),
    })).json();
    const verB = await fetch(`${baseUrl}/api/auth/verify-otp`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        mobile: "09129998811",
        otpRequestId: regB.otpRequestId,
        otpCode: sms.sent[1].code,
      }),
    });
    const custBCookie = cookieFrom(verB);
    const forbidden = await fetch(`${baseUrl}/api/orders/${orderRes.order.orderId}`, {
      headers: { Cookie: custBCookie },
    });
    assert.equal(forbidden.status, 403);
  } finally {
    server.close();
  }
});

"use strict";

const { test } = require("node:test");
const assert = require("node:assert/strict");
const { CustomerAuthService, InMemoryAuthStore, hashPassword } = require("./authService");
const { createWebStoreState } = require("./storeData");
const { createAppServer } = require("./server");

function cookieFrom(response) {
  return response.headers.getSetCookie().map((value) => value.split(";")[0]).join("; ");
}

async function startCommerceServer() {
  const store = new InMemoryAuthStore();
  const now = Date.now();
  for (const [id, mobile, firstName] of [
    ["cus_one", "09120000001", "Customer"],
    ["cus_two", "09120000002", "Second"],
  ]) {
    store.customers.set(id, {
      customerId: id,
      firstName,
      lastName: "Test",
      mobile,
      mobileVerified: true,
      email: null,
      passwordHash: hashPassword("StrongPass123!"),
      role: "CUSTOMER",
      createdAt: now,
      updatedAt: now,
    });
    store.customerIdByMobile.set(mobile, id);
  }

  const web = createWebStoreState();
  web.products.push({
    id: "prd_wire_1",
    variantId: "var_wire_1",
    sku: "WIRE-1",
    nameFa: "سیم آزمایشی",
    nameEn: "Test wire",
    unitOfSale: "METER",
    moq: 2,
    archived: false,
  });
  store.catalogVariants.set("var_wire_1", {
    sku: "WIRE-1",
    name: "Test wire",
    priceIrt: 12500,
    stock: 20,
    moq: 2,
    unitOfSale: "METER",
  });

  const service = new CustomerAuthService({ store });
  const server = createAppServer(service, web);
  await new Promise((resolve) => server.listen(0, resolve));
  const baseUrl = `http://127.0.0.1:${server.address().port}`;

  async function login(mobile) {
    const response = await fetch(`${baseUrl}/api/auth/login`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ mobile, password: "StrongPass123!" }),
    });
    const body = await response.json();
    assert.equal(response.status, 200);
    return {
      cookie: cookieFrom(response),
      csrf: body.csrfToken,
    };
  }

  return { server, baseUrl, login, web };
}

test("cart and wishlist APIs enforce authentication, ownership, stock and server pricing", async () => {
  const { server, baseUrl, login, web } = await startCommerceServer();
  try {
    assert.equal((await fetch(`${baseUrl}/api/cart`)).status, 401);
    assert.equal((await fetch(`${baseUrl}/api/wishlist`)).status, 401);

    const one = await login("09120000001");
    const two = await login("09120000002");
    const headers = {
      "Content-Type": "application/json",
      Cookie: one.cookie,
      "X-CSRF-Token": one.csrf,
    };

    const belowMoq = await fetch(`${baseUrl}/api/cart`, {
      method: "POST",
      headers,
      body: JSON.stringify({ variantId: "var_wire_1", quantity: 1 }),
    });
    assert.equal(belowMoq.status, 400);
    assert.equal((await belowMoq.json()).error, "MINIMUM_ORDER_QUANTITY");

    const added = await fetch(`${baseUrl}/api/cart`, {
      method: "POST",
      headers,
      body: JSON.stringify({ variantId: "var_wire_1", quantity: 3, unitPriceIrt: 1 }),
    });
    assert.equal(added.status, 200);
    const addedBody = await added.json();
    assert.equal(addedBody.item.unitPriceIrt, 12500);
    assert.equal(addedBody.item.quantity, 3);

    const otherCart = await fetch(`${baseUrl}/api/cart`, {
      headers: { Cookie: two.cookie },
    });
    assert.deepEqual((await otherCart.json()).items, []);

    const tooMany = await fetch(`${baseUrl}/api/cart`, {
      method: "POST",
      headers,
      body: JSON.stringify({ variantId: "var_wire_1", quantity: 21 }),
    });
    assert.equal(tooMany.status, 409);
    assert.equal((await tooMany.json()).error, "INSUFFICIENT_STOCK");

    const wish = await fetch(`${baseUrl}/api/wishlist`, {
      method: "POST",
      headers,
      body: JSON.stringify({ productId: "prd_wire_1" }),
    });
    assert.equal(wish.status, 200);
    assert.equal((await wish.json()).items.length, 1);

    const otherWishlist = await fetch(`${baseUrl}/api/wishlist`, {
      headers: { Cookie: two.cookie },
    });
    assert.deepEqual((await otherWishlist.json()).items, []);

    const removed = await fetch(`${baseUrl}/api/cart/var_wire_1`, {
      method: "DELETE",
      headers,
    });
    assert.deepEqual((await removed.json()).items, []);
    assert.equal(web.carts.cus_one.length, 0);
  } finally {
    server.close();
  }
});

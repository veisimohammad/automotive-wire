"use strict";

const { test } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("fs");
const os = require("os");
const path = require("path");
const { createPersistentState } = require("./persistence");
const { createAppServer } = require("./server");

class TestSmsAdapter {
  constructor() { this.sent = []; }
  async sendOtp(mobile, code, purpose) { this.sent.push({ mobile, code, purpose }); }
}

function temporaryFile() {
  const directory = fs.mkdtempSync(path.join(os.tmpdir(), "aco-port-store-"));
  return { directory, filePath: path.join(directory, "state.json") };
}

test("persistent state restores auth maps and web store data after restart", () => {
  const temp = temporaryFile();
  try {
    const first = createPersistentState({ filePath: temp.filePath });
    first.authStore.customers.set("cus_1", {
      customerId: "cus_1",
      mobile: "09120000001",
      passwordHash: "pbkdf2-hash-only",
    });
    first.authStore.customerIdByMobile.set("09120000001", "cus_1");
    first.authStore.sessions.set("session-hash", { customerId: "cus_1", revoked: false });
    first.authStore.catalogVariants.set("var_1", { sku: "WIRE-1", priceIrt: 1200, stock: 5 });
    first.webStoreState.settings.flatShippingIrt = 25000;
    first.webStoreState.products.push({ id: "prd_1", sku: "WIRE-1" });
    first.save();

    const second = createPersistentState({ filePath: temp.filePath });
    assert.equal(second.authStore.customers.get("cus_1").passwordHash, "pbkdf2-hash-only");
    assert.equal(second.authStore.customerIdByMobile.get("09120000001"), "cus_1");
    assert.equal(second.authStore.sessions.get("session-hash").customerId, "cus_1");
    assert.equal(second.authStore.catalogVariants.get("var_1").stock, 5);
    assert.equal(second.webStoreState.settings.flatShippingIrt, 25000);
    assert.equal(second.webStoreState.products[0].sku, "WIRE-1");
    if (process.platform !== "win32") {
      assert.equal(fs.statSync(temp.filePath).mode & 0o777, 0o600);
    }
  } finally {
    fs.rmSync(temp.directory, { recursive: true, force: true });
  }
});

test("persistent state refuses corrupt or unsupported files instead of silently resetting", () => {
  const temp = temporaryFile();
  try {
    fs.writeFileSync(temp.filePath, "{broken", "utf8");
    assert.throws(() => createPersistentState({ filePath: temp.filePath }), /STORE_DATA_CORRUPT/);
    fs.writeFileSync(temp.filePath, JSON.stringify({ version: 999, auth: {}, web: {} }), "utf8");
    assert.throws(() => createPersistentState({ filePath: temp.filePath }), /STORE_DATA_CORRUPT/);
  } finally {
    fs.rmSync(temp.directory, { recursive: true, force: true });
  }
});

test("HTTP state-changing requests are persisted and restored by a new server instance", async () => {
  const temp = temporaryFile();
  let server;
  try {
    const first = createPersistentState({ filePath: temp.filePath });
    const service = first.createService({ smsAdapter: new TestSmsAdapter() });
    server = createAppServer(service, first.webStoreState, first);
    await new Promise((resolve) => server.listen(0, resolve));
    const baseUrl = `http://127.0.0.1:${server.address().port}`;

    const response = await fetch(`${baseUrl}/api/auth/register`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        firstName: "Test",
        lastName: "Customer",
        mobile: "09121112233",
        password: "StrongPassword123!",
      }),
    });
    assert.equal(response.status, 201);
    const result = await response.json();
    assert.equal(result.ok, true);
    await new Promise((resolve) => setTimeout(resolve, 20));
    await new Promise((resolve) => server.close(resolve));
    server = null;

    const restarted = createPersistentState({ filePath: temp.filePath });
    assert.equal(restarted.authStore.customerIdByMobile.get("09121112233") !== undefined, true);
    const customerId = restarted.authStore.customerIdByMobile.get("09121112233");
    assert.equal(restarted.authStore.customers.get(customerId).mobileVerified, false);
  } finally {
    if (server?.listening) await new Promise((resolve) => server.close(resolve));
    fs.rmSync(temp.directory, { recursive: true, force: true });
  }
});

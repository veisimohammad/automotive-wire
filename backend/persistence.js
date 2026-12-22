"use strict";

const fs = require("fs");
const path = require("path");
const crypto = require("crypto");
const { InMemoryAuthStore, CustomerAuthService } = require("./authService");
const { createWebStoreState } = require("./storeData");

const STORAGE_VERSION = 1;
const DEFAULT_FILE = path.resolve(__dirname, "..", "data", "store-state.json");

function mapEntries(map, name) {
  if (!(map instanceof Map)) throw new TypeError(`Invalid in-memory store map: ${name}`);
  return Array.from(map.entries());
}

function hydrateMap(value, name) {
  if (!Array.isArray(value)) throw new Error(`STORE_DATA_CORRUPT: ${name} must be an array`);
  for (const entry of value) {
    if (!Array.isArray(entry) || entry.length !== 2) {
      throw new Error(`STORE_DATA_CORRUPT: invalid map entry in ${name}`);
    }
  }
  return new Map(value);
}

function serializeState(authStore, webStoreState) {
  return {
    version: STORAGE_VERSION,
    savedAt: new Date().toISOString(),
    auth: {
      customers: mapEntries(authStore.customers, "customers"),
      customerIdByMobile: mapEntries(authStore.customerIdByMobile, "customerIdByMobile"),
      addresses: mapEntries(authStore.addresses, "addresses"),
      sessions: mapEntries(authStore.sessions, "sessions"),
      otpRequests: mapEntries(authStore.otpRequests, "otpRequests"),
      orders: mapEntries(authStore.orders, "orders"),
      orderHistory: mapEntries(authStore.orderHistory, "orderHistory"),
      catalogVariants: mapEntries(authStore.catalogVariants, "catalogVariants"),
      orderIdempotency: mapEntries(authStore.orderIdempotency, "orderIdempotency"),
    },
    web: webStoreState,
  };
}

function hydrateState(parsed) {
  if (!parsed || parsed.version !== STORAGE_VERSION || !parsed.auth || !parsed.web) {
    throw new Error("STORE_DATA_CORRUPT: unsupported or incomplete storage document");
  }
  const authStore = new InMemoryAuthStore();
  for (const key of [
    "customers", "customerIdByMobile", "addresses", "sessions", "otpRequests",
    "orders", "orderHistory", "catalogVariants", "orderIdempotency",
  ]) {
    authStore[key] = hydrateMap(parsed.auth[key], key);
  }
  const webStoreState = createWebStoreState();
  for (const key of Object.keys(webStoreState)) {
    // Backward-compatible defaults for additive customer data introduced after v1 snapshots.
    if (!(key in parsed.web)) {
      if (key === "carts" || key === "wishlists") continue;
      throw new Error(`STORE_DATA_CORRUPT: missing web state ${key}`);
    }
    webStoreState[key] = parsed.web[key];
  }
  return { authStore, webStoreState };
}

/**
 * Single-process, single-host durable snapshot storage.
 * This is a migration bridge, not a multi-instance production database.
 * Keep the file outside the public web root and protect the host disk/backups.
 */
function createPersistentState({ filePath = process.env.STORE_DATA_FILE || DEFAULT_FILE } = {}) {
  const resolvedPath = path.resolve(filePath);
  let authStore = new InMemoryAuthStore();
  let webStoreState = createWebStoreState();

  if (fs.existsSync(resolvedPath)) {
    let parsed;
    try {
      parsed = JSON.parse(fs.readFileSync(resolvedPath, "utf8"));
    } catch (error) {
      throw new Error(`STORE_DATA_CORRUPT: unable to read persisted data: ${error.message}`);
    }
    ({ authStore, webStoreState } = hydrateState(parsed));
  }

  function save() {
    const directory = path.dirname(resolvedPath);
    fs.mkdirSync(directory, { recursive: true, mode: 0o700 });
    try { fs.chmodSync(directory, 0o700); } catch {}
    const tempPath = `${resolvedPath}.${process.pid}.${crypto.randomBytes(6).toString("hex")}.tmp`;
    const content = JSON.stringify(serializeState(authStore, webStoreState));
    let fd;
    try {
      fd = fs.openSync(tempPath, "wx", 0o600);
      fs.writeFileSync(fd, content, "utf8");
      fs.fsyncSync(fd);
      fs.closeSync(fd);
      fd = undefined;
      fs.renameSync(tempPath, resolvedPath);
      try { fs.chmodSync(resolvedPath, 0o600); } catch {}
      try {
        const dirFd = fs.openSync(directory, "r");
        fs.fsyncSync(dirFd);
        fs.closeSync(dirFd);
      } catch {}
    } catch (error) {
      if (fd !== undefined) {
        try { fs.closeSync(fd); } catch {}
      }
      try { fs.unlinkSync(tempPath); } catch {}
      throw error;
    }
  }

  return {
    get authStore() { return authStore; },
    get webStoreState() { return webStoreState; },
    save,
    createService(options = {}) {
      return new CustomerAuthService({ ...options, store: authStore });
    },
    filePath: resolvedPath,
  };
}

module.exports = { STORAGE_VERSION, createPersistentState, serializeState, hydrateState };

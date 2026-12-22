"use strict";

const http = require("http");
const fs = require("fs");
const path = require("path");
const crypto = require("crypto");
const { CustomerAuthService, ORDER_STATUSES } = require("./authService");
const { createWebStoreState } = require("./storeData");
const { createPersistentState } = require("./persistence");

/**
 * Full-stack standalone Node.js server serving BOTH:
 * 1) The responsive bilingual web storefront (/web/*)
 * 2) Customer Auth (Iranian mobile + password + SMS OTP), CSRF/HttpOnly cookie sessions,
 *    addresses, catalog/settings, RFQs, sandbox IRT payments, and order tracking APIs.
 *
 * Production deployment requirements:
 * - Run behind HTTPS with NODE_ENV=production and strong OTP_HMAC_SECRET
 * - Plug in Firestore Admin SDK store adapter
 * - Plug in an authorized Iranian SMS provider adapter (sendOtp)
 * - Keep live PSP credentials strictly in server env / secret manager
 */

const WEB_ROOT = path.resolve(__dirname, "..", "web");

const MIME_TYPES = {
  ".html": "text/html; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".js": "application/javascript; charset=utf-8",
  ".json": "application/json; charset=utf-8",
  ".svg": "image/svg+xml",
  ".png": "image/png",
  ".jpg": "image/jpeg",
  ".jpeg": "image/jpeg",
  ".webp": "image/webp",
  ".ttf": "font/ttf",
  ".woff2": "font/woff2",
  ".ico": "image/x-icon",
};

function parseCookies(header) {
  const out = {};
  if (!header) return out;
  for (const part of header.split(";")) {
    const idx = part.indexOf("=");
    if (idx <= 0) continue;
    out[part.slice(0, idx).trim()] = decodeURIComponent(part.slice(idx + 1).trim());
  }
  return out;
}

function readJson(req) {
  return new Promise((resolve, reject) => {
    let body = "";
    req.on("data", (chunk) => {
      body += chunk;
      if (body.length > 256 * 1024) {
        reject(new Error("Payload too large"));
        req.destroy();
      }
    });
    req.on("end", () => {
      try {
        resolve(body ? JSON.parse(body) : {});
      } catch {
        reject(new Error("Invalid JSON"));
      }
    });
    req.on("error", reject);
  });
}

function sendJson(res, status, payload, cookies) {
  const headers = {
    "Content-Type": "application/json; charset=utf-8",
    "X-Content-Type-Options": "nosniff",
    "Referrer-Policy": "same-origin",
  };
  if (cookies && cookies.length) headers["Set-Cookie"] = cookies;
  res.writeHead(status, headers);
  res.end(JSON.stringify(payload));
}

function serveStaticFile(res, reqPathname) {
  let decoded;
  try {
    decoded = decodeURIComponent(reqPathname);
  } catch {
    res.writeHead(400, { "Content-Type": "text/plain; charset=utf-8" });
    res.end("Bad Request");
    return true;
  }
  if (decoded.includes("\0") || decoded.includes("..") || decoded.includes("\\")) {
    res.writeHead(403, { "Content-Type": "text/plain; charset=utf-8" });
    res.end("Forbidden");
    return true;
  }
  const cleanPath = decoded === "/" ? "/index.html" : decoded;
  const fullPath = path.resolve(WEB_ROOT, "." + (cleanPath.startsWith("/") ? cleanPath : "/" + cleanPath));
  if (fullPath !== WEB_ROOT && !fullPath.startsWith(WEB_ROOT + path.sep)) {
    res.writeHead(403, { "Content-Type": "text/plain; charset=utf-8" });
    res.end("Forbidden");
    return true;
  }
  if (fs.existsSync(fullPath) && fs.statSync(fullPath).isFile()) {
    const ext = path.extname(fullPath).toLowerCase();
    res.writeHead(200, {
      "Content-Type": MIME_TYPES[ext] || "application/octet-stream",
      "X-Content-Type-Options": "nosniff",
      "Cache-Control": ext === ".html" ? "no-cache" : "public, max-age=3600",
    });
    fs.createReadStream(fullPath).pipe(res);
    return true;
  }
  return false;
}

function hasForbiddenSecretKey(obj) {
  if (!obj || typeof obj !== "object") return false;
  const forbidden = new Set([
    "secret", "apiKey", "api_key", "merchantSecret", "merchant_secret",
    "privateKey", "private_key", "password", "token", "cvv", "cvv2", "pan", "cardNumber",
  ]);
  return Object.keys(obj).some((k) => forbidden.has(k));
}

function createAppServer(service = new CustomerAuthService(), storeState = createWebStoreState(), persistence = null) {
  const server = http.createServer(async (req, res) => {
    const url = new URL(req.url || "/", "http://localhost");
    const method = (req.method || "GET").toUpperCase();
    const cookies = parseCookies(req.headers.cookie);
    const sessionCtx = service.validateSession(cookies.aw_session);
    const ipKey = req.socket.remoteAddress || "local";

    // Durably commit state-changing API requests before sending a success response.
    // If the snapshot cannot be committed, fail the request rather than acknowledging lost data.
    if (persistence && !["GET", "HEAD", "OPTIONS"].includes(method) && url.pathname.startsWith("/api/")) {
      let persistenceError = null;
      let persistenceAttempted = false;
      const originalWriteHead = res.writeHead.bind(res);
      const originalEnd = res.end.bind(res);

      res.writeHead = (statusCode, statusMessageOrHeaders, headers) => {
        if (!persistenceAttempted) {
          persistenceAttempted = true;
          try {
            persistence.save();
          } catch (error) {
            persistenceError = error;
            console.error("PERSISTENCE_WRITE_FAILED:", error.message);
          }
        }
        if (persistenceError) {
          statusCode = 500;
          if (typeof statusMessageOrHeaders === "string") {
            headers = { ...(headers || {}), "Content-Type": "application/json; charset=utf-8" };
          } else {
            statusMessageOrHeaders = {
              ...(statusMessageOrHeaders || {}),
              "Content-Type": "application/json; charset=utf-8",
            };
          }
        }
        return originalWriteHead(statusCode, statusMessageOrHeaders, headers);
      };

      res.end = (chunk, encoding, callback) => {
        if (persistenceError) {
          chunk = JSON.stringify({ ok: false, error: "PERSISTENCE_WRITE_FAILED" });
          if (typeof encoding === "function") callback = encoding;
          encoding = "utf8";
        }
        return originalEnd(chunk, encoding, callback);
      };
    }

    try {
      // ---------- Static Website Routes ----------
      if (method === "GET" && !url.pathname.startsWith("/api/")) {
        if (serveStaticFile(res, url.pathname)) return;
        // SPA fallback to index.html for clean routes
        if (!path.extname(url.pathname) && serveStaticFile(res, "/index.html")) return;
        res.writeHead(404, { "Content-Type": "text/plain; charset=utf-8" });
        res.end("Not found");
        return;
      }

      // ---------- Public Storefront APIs (No login required) ----------
      if (method === "GET" && url.pathname === "/api/storefront") {
        return sendJson(res, 200, {
          ok: true,
          settings: storeState.settings,
          categories: storeState.categories,
          manufacturers: storeState.manufacturers,
          products: storeState.products,
          vehicles: storeState.vehicles,
          compatibilities: storeState.compatibilities,
          currencies: storeState.currencies,
          orderStatuses: ORDER_STATUSES,
          paymentProviders: storeState.paymentProviders.filter((p) => p.enabled && p.environment === "SANDBOX"),
        });
      }

      // ---------- Public Customer Auth Endpoints ----------
      if (method === "POST" && url.pathname === "/api/auth/register") {
        const body = await readJson(req);
        const result = await service.register({ ...body, ipKey });
        return sendJson(res, result.status, result);
      }

      if (method === "POST" && url.pathname === "/api/auth/verify-otp") {
        const body = await readJson(req);
        const result = service.verifyMobileOtp(body);
        if (!result.ok) return sendJson(res, result.status, result);
        return sendJson(
          res,
          result.status,
          { ok: true, customer: result.customer, csrfToken: result.csrfToken },
          result.cookies
        );
      }

      if (method === "POST" && url.pathname === "/api/auth/login") {
        const body = await readJson(req);
        const result = service.login({ ...body, ipKey });
        if (!result.ok) return sendJson(res, result.status, result);
        return sendJson(
          res,
          result.status,
          { ok: true, customer: result.customer, csrfToken: result.csrfToken },
          result.cookies
        );
      }

      if (method === "POST" && url.pathname === "/api/auth/forgot-password") {
        const body = await readJson(req);
        const result = await service.requestPasswordReset({ ...body, ipKey });
        return sendJson(res, result.status, result);
      }

      if (method === "POST" && url.pathname === "/api/auth/reset-password") {
        const body = await readJson(req);
        const result = service.resetPassword(body);
        return sendJson(res, result.status, result, result.ok ? service.buildClearCookies() : undefined);
      }

      // ---------- Authenticated Routes (HttpOnly Session + CSRF on Mutations) ----------
      if (!sessionCtx) {
        return sendJson(res, 401, { ok: false, error: "UNAUTHORIZED" });
      }
      if (method !== "GET" && !service.verifyCsrf(sessionCtx.session, req.headers["x-csrf-token"])) {
        return sendJson(res, 403, { ok: false, error: "CSRF_INVALID" });
      }

      const customer = sessionCtx.customer;
      const isAdmin = customer.role === "ADMIN";

      if (method === "GET" && url.pathname === "/api/auth/me") {
        return sendJson(res, 200, {
          ok: true,
          customer: service._publicCustomer(customer),
          csrfToken: sessionCtx.session.csrfToken,
        });
      }

      if (method === "POST" && url.pathname === "/api/auth/profile") {
        const body = await readJson(req);
        const result = service.updateCustomerProfile({ customer, ...body });
        return sendJson(res, result.status, result);
      }

      if (method === "POST" && url.pathname === "/api/auth/logout") {
        service.revokeSession(cookies.aw_session);
        return sendJson(res, 200, { ok: true }, service.buildClearCookies());
      }

      if (method === "POST" && url.pathname === "/api/auth/change-password") {
        const body = await readJson(req);
        const result = service.changePassword({ session: sessionCtx.session, ...body });
        return sendJson(res, result.status, result, result.ok ? service.buildClearCookies() : undefined);
      }

      // ---------- Saved Shipping Addresses ----------
      if (method === "GET" && url.pathname === "/api/addresses") {
        return sendJson(res, 200, { ok: true, addresses: service.listAddresses(customer.customerId) });
      }

      if (method === "POST" && url.pathname === "/api/addresses") {
        const body = await readJson(req);
        const result = service.saveAddress({ customerId: customer.customerId, ...body });
        return sendJson(res, result.status, result);
      }

      if (method === "DELETE" && url.pathname.startsWith("/api/addresses/")) {
        const addressId = url.pathname.slice("/api/addresses/".length);
        const result = service.deleteAddress({ customerId: customer.customerId, addressId });
        return sendJson(res, result.status, result);
      }

      // ---------- Customer Cart (server-authoritative pricing and stock) ----------
      if (method === "GET" && url.pathname === "/api/cart") {
        const items = storeState.carts[customer.customerId] || [];
        return sendJson(res, 200, { ok: true, items });
      }

      if (method === "POST" && url.pathname === "/api/cart") {
        const body = await readJson(req);
        const variantId = String(body.variantId || "").trim();
        const quantity = Number(body.quantity);
        if (!variantId || !Number.isSafeInteger(quantity) || quantity < 1 || quantity > 100000) {
          return sendJson(res, 400, { ok: false, error: "INVALID_CART_ITEM" });
        }
        const product = storeState.products.find((p) => p.variantId === variantId && !p.archived);
        const variant = service.store.catalogVariants.get(variantId);
        if (!product || !variant) return sendJson(res, 404, { ok: false, error: "VARIANT_NOT_FOUND" });
        const moq = Math.max(1, Number(variant.moq || product.moq || 1));
        const stock = Math.max(0, Number(variant.stock || 0));
        if (quantity < moq) return sendJson(res, 400, { ok: false, error: "MINIMUM_ORDER_QUANTITY", moq });
        if (quantity > stock) return sendJson(res, 409, { ok: false, error: "INSUFFICIENT_STOCK", available: stock });
        const list = storeState.carts[customer.customerId] || (storeState.carts[customer.customerId] = []);
        const item = {
          variantId,
          productId: product.id,
          productNameFa: product.nameFa,
          productNameEn: product.nameEn,
          sku: variant.sku || product.sku,
          mpn: product.mpn || null,
          unitOfSale: variant.unitOfSale || product.unitOfSale || "METER",
          quantity,
          unitPriceIrt: Number(variant.priceIrt),
          moq,
          image: product.image || product.imageUrl || null,
          updatedAt: Date.now(),
        };
        const index = list.findIndex((entry) => entry.variantId === variantId);
        if (index >= 0) list[index] = item;
        else list.push({ ...item, createdAt: Date.now() });
        return sendJson(res, 200, { ok: true, item, items: list });
      }

      if (method === "DELETE" && url.pathname.startsWith("/api/cart/")) {
        const variantId = decodeURIComponent(url.pathname.slice("/api/cart/".length));
        const list = storeState.carts[customer.customerId] || [];
        storeState.carts[customer.customerId] = list.filter((entry) => entry.variantId !== variantId);
        return sendJson(res, 200, { ok: true, items: storeState.carts[customer.customerId] });
      }

      // ---------- Customer Wishlist ----------
      if (method === "GET" && url.pathname === "/api/wishlist") {
        return sendJson(res, 200, { ok: true, items: storeState.wishlists[customer.customerId] || [] });
      }

      if (method === "POST" && url.pathname === "/api/wishlist") {
        const body = await readJson(req);
        const productId = String(body.productId || "").trim();
        const product = storeState.products.find((p) => p.id === productId && !p.archived);
        if (!product) return sendJson(res, 404, { ok: false, error: "PRODUCT_NOT_FOUND" });
        const list = storeState.wishlists[customer.customerId] || (storeState.wishlists[customer.customerId] = []);
        if (!list.some((entry) => entry.productId === productId)) {
          list.unshift({ productId, createdAt: Date.now() });
        }
        return sendJson(res, 200, { ok: true, items: list });
      }

      if (method === "DELETE" && url.pathname.startsWith("/api/wishlist/")) {
        const productId = decodeURIComponent(url.pathname.slice("/api/wishlist/".length));
        const list = storeState.wishlists[customer.customerId] || [];
        storeState.wishlists[customer.customerId] = list.filter((entry) => entry.productId !== productId);
        return sendJson(res, 200, { ok: true, items: storeState.wishlists[customer.customerId] });
      }

      // ---------- RFQs ----------
      if (method === "POST" && url.pathname === "/api/quotations") {
        const body = await readJson(req);
        const rfq = {
          quoteId: `rfq_${crypto.randomBytes(5).toString("hex")}`,
          quoteNumber: `RFQ-${String(Date.now()).slice(-6)}`,
          customerId: customer.customerId,
          contactName: String(body.contactName || `${customer.firstName} ${customer.lastName}`).slice(0, 120),
          companyName: String(body.companyName || "").slice(0, 160),
          phone: String(body.phone || customer.mobile).slice(0, 30),
          productSummary: String(body.productSummary || "").slice(0, 2000),
          requestedQty: Math.max(1, Number(body.requestedQty || 1)),
          status: "SUBMITTED",
          createdAt: Date.now(),
        };
        storeState.quotations.unshift(rfq);
        return sendJson(res, 201, { ok: true, quotation: rfq });
      }

      if (method === "GET" && url.pathname === "/api/quotations") {
        const list = isAdmin
          ? storeState.quotations
          : storeState.quotations.filter((q) => q.customerId === customer.customerId);
        return sendJson(res, 200, { ok: true, quotations: list });
      }

      // ---------- Orders & Tracking ----------
      if (method === "GET" && url.pathname === "/api/orders") {
        return sendJson(res, 200, {
          ok: true,
          orders: service.listOrdersForCustomer(customer.customerId),
          payments: storeState.payments.filter((p) => p.customerId === customer.customerId),
        });
      }

      if (method === "POST" && url.pathname === "/api/orders") {
        const body = await readJson(req);
        const result = service.createOrderForAuthenticatedCustomer({
          customer,
          items: body.items,
          shipping: body.shipping,
          taxPercent: storeState.settings.taxPercent,
          flatShippingIrt: storeState.settings.flatShippingIrt,
          idempotencyKey: req.headers["idempotency-key"],
        });
        return sendJson(res, result.status, result);
      }

      if (method === "GET" && url.pathname.startsWith("/api/orders/")) {
        const orderId = url.pathname.slice("/api/orders/".length);
        const result = service.getOrderForCustomer({ customer, orderId });
        return sendJson(res, result.status, result);
      }

      // ---------- Sandbox IRT Payment Lifecycle ----------
      if (method === "POST" && url.pathname === "/api/payments/sandbox/initiate") {
        const body = await readJson(req);
        const order = service.store.orders.get(body.orderId);
        if (!order || order.customerId !== customer.customerId) {
          return sendJson(res, 404, { ok: false, error: "ORDER_NOT_FOUND" });
        }
        if (order.paymentStatus === "PAID" || order.status === "PAID" || order.status === "CANCELLED" || order.status === "DELIVERED") {
          return sendJson(res, 409, { ok: false, error: "ORDER_NOT_PAYABLE" });
        }
        const provider = storeState.paymentProviders.find((p) => p.providerKey === (body.providerKey || "sandbox_irt") && p.environment === "SANDBOX" && p.enabled);
        if (!provider) return sendJson(res, 400, { ok: false, error: "SANDBOX_PROVIDER_DISABLED" });
        const amountIrt = Math.round(order.totalIrt);
        const providerAmount = amountIrt * provider.irtMultiplier;
        const payment = {
          paymentId: `pay_${crypto.randomBytes(6).toString("hex")}`,
          orderId: order.orderId,
          orderNumber: order.orderNumber,
          customerId: customer.customerId,
          transactionId: `TXN-${crypto.randomBytes(5).toString("hex").toUpperCase()}`,
          providerKey: provider.providerKey,
          environment: "SANDBOX",
          currencyUnit: provider.currencyUnit,
          irtMultiplier: provider.irtMultiplier,
          amountIrt,
          providerAmount,
          status: "PENDING_REDIRECT",
          verificationStatus: "PENDING",
          stockDeducted: false,
          createdAt: Date.now(),
        };
        storeState.payments.unshift(payment);
        storeState.paymentEvents.unshift({
          eventId: `evt_${crypto.randomBytes(5).toString("hex")}`,
          paymentId: payment.paymentId,
          transactionId: payment.transactionId,
          eventType: "INITIATED",
          status: "PENDING_REDIRECT",
          createdAt: Date.now(),
        });
        return sendJson(res, 201, { ok: true, payment });
      }

      if (method === "POST" && url.pathname === "/api/payments/sandbox/verify") {
        const body = await readJson(req);
        const payment = storeState.payments.find((p) => p.paymentId === body.paymentId && p.customerId === customer.customerId);
        if (!payment) return sendJson(res, 404, { ok: false, error: "PAYMENT_NOT_FOUND" });
        if (payment.status === "VERIFIED") {
          return sendJson(res, 200, { ok: true, duplicateIgnored: true, payment });
        }
        const order = service.store.orders.get(payment.orderId);
        if (!order) return sendJson(res, 404, { ok: false, error: "ORDER_NOT_FOUND" });
        const outcome = String(body.outcome || "SUCCESS").toUpperCase();
        if (outcome === "SUCCESS") {
          payment.status = "VERIFIED";
          payment.verificationStatus = "VERIFIED";
          if (!payment.stockDeducted) {
            for (const item of order.items || []) {
              const v = service.store.catalogVariants.get(item.variantId);
              if (v) v.stock = Math.max(0, v.stock - item.quantity);
              const prd = storeState.products.find((p) => p.variantId === item.variantId);
              if (prd) prd.stock = v ? v.stock : Math.max(0, prd.stock - item.quantity);
            }
            payment.stockDeducted = true;
          }
          order.paymentStatus = "PAID";
          service.adminUpdateOrderStatus({
            adminActorId: "SANDBOX_VERIFIER",
            orderId: order.orderId,
            newStatus: "PAID",
            note: `Sandbox payment verified (${payment.transactionId})`,
          });
        } else if (outcome === "AMOUNT_MISMATCH") {
          payment.status = "FAILED";
          payment.verificationStatus = "MISMATCH";
          order.paymentStatus = "UNPAID_AWAITING_GATEWAY";
          service.adminUpdateOrderStatus({
            adminActorId: "SANDBOX_VERIFIER",
            orderId: order.orderId,
            newStatus: "PAYMENT_FAILED",
            note: "Amount mismatch rejected",
          });
        } else {
          payment.status = outcome === "CANCELLED" ? "CANCELLED" : "FAILED";
          payment.verificationStatus = outcome;
          service.adminUpdateOrderStatus({
            adminActorId: "SANDBOX_VERIFIER",
            orderId: order.orderId,
            newStatus: "PAYMENT_FAILED",
            note: `Sandbox outcome: ${outcome}`,
          });
        }
        storeState.paymentEvents.unshift({
          eventId: `evt_${crypto.randomBytes(5).toString("hex")}`,
          paymentId: payment.paymentId,
          transactionId: payment.transactionId,
          eventType: `VERIFY_${outcome}`,
          status: payment.status,
          createdAt: Date.now(),
        });
        return sendJson(res, 200, { ok: true, payment, order });
      }

      // ---------- Admin Routes (strictly role === ADMIN) ----------
      if (url.pathname.startsWith("/api/admin/")) {
        if (!isAdmin) return sendJson(res, 403, { ok: false, error: "ADMIN_REQUIRED" });

        if (method === "GET" && url.pathname === "/api/admin/overview") {
          return sendJson(res, 200, {
            ok: true,
            orders: service.listAllOrders(),
            quotations: storeState.quotations,
            payments: storeState.payments,
            paymentEvents: storeState.paymentEvents,
            paymentProviders: storeState.paymentProviders,
            settings: storeState.settings,
          });
        }

        if (method === "POST" && url.pathname === "/api/admin/settings") {
          const body = await readJson(req);
          if (hasForbiddenSecretKey(body)) {
            return sendJson(res, 400, { ok: false, error: "SECRET_FIELDS_FORBIDDEN" });
          }
          const allowed = [
            "storeNameFa", "storeNameEn", "taglineFa", "taglineEn",
            "logoVariant", "customLogoUrl", "defaultLanguage", "taxPercent",
            "flatShippingIrt", "freeShippingThresholdIrt", "supportEmail", "supportPhone",
            "aboutFa", "aboutEn", "shippingPolicyFa", "shippingPolicyEn", "termsFa", "termsEn",
          ];
          for (const k of allowed) {
            if (body[k] !== undefined) storeState.settings[k] = body[k];
          }
          return sendJson(res, 200, { ok: true, settings: storeState.settings });
        }

        if (method === "POST" && url.pathname === "/api/admin/products") {
          const body = await readJson(req);
          const id = `prd_${crypto.randomBytes(5).toString("hex")}`;
          const varId = `var_${crypto.randomBytes(5).toString("hex")}`;
          const priceIrt = Number(body.priceIrt);
          const stock = Number(body.stock);
          const moq = body.moq === undefined ? 1 : Number(body.moq);
          const product = {
            id,
            sku: String(body.sku || "").trim(),
            mpn: String(body.mpn || "").trim(),
            nameFa: String(body.nameFa || "").trim(),
            nameEn: String(body.nameEn || body.nameFa || "").trim(),
            categoryId: String(body.categoryId || "cat_electrical_wires"),
            manufacturerName: String(body.manufacturerName || "").trim(),
            wireGaugeMm2: String(body.wireGaugeMm2 || "").trim(),
            voltageRating: String(body.voltageRating || "").trim(),
            temperatureRange: String(body.temperatureRange || "").trim(),
            fusibleLink: Boolean(body.fusibleLink),
            featured: Boolean(body.featured),
            unitOfSale: String(body.unitOfSale || "METER"),
            moq,
            image: String(body.image || (body.fusibleLink ? "/assets/images/fuse-wire.jpg" : "/assets/images/hero-wire.jpg")),
            variantId: varId,
            priceIrt,
            stock,
            specs: body.specs && typeof body.specs === "object" ? body.specs : {},
          };
          if (!product.sku || !product.nameFa ||
              !Number.isSafeInteger(priceIrt) || priceIrt <= 0 ||
              !Number.isSafeInteger(stock) || stock < 0 ||
              !Number.isSafeInteger(moq) || moq <= 0) {
            return sendJson(res, 400, { ok: false, error: "INVALID_PRODUCT" });
          }
          storeState.products.unshift(product);
          service.store.catalogVariants.set(varId, {
            sku: product.sku,
            name: product.nameFa,
            priceIrt,
            stock,
            moq,
            unitOfSale: product.unitOfSale,
          });
          return sendJson(res, 201, { ok: true, product });
        }

        if (method === "POST" && url.pathname === "/api/admin/orders/status") {
          const body = await readJson(req);
          const result = service.adminUpdateOrderStatus({
            adminActorId: customer.customerId,
            orderId: body.orderId,
            newStatus: body.newStatus,
            shippingCompany: body.shippingCompany,
            trackingNumber: body.trackingNumber,
            note: body.note,
          });
          return sendJson(res, result.status, result);
        }

        if (method === "POST" && url.pathname === "/api/admin/payment-providers") {
          const body = await readJson(req);
          if (hasForbiddenSecretKey(body)) {
            return sendJson(res, 400, { ok: false, error: "SECRET_FIELDS_FORBIDDEN" });
          }
          if (body.environment === "PRODUCTION" && body.enabled === true && body.verifiedForProduction !== true) {
            return sendJson(res, 400, { ok: false, error: "PRODUCTION_LOCKED_UNVERIFIED" });
          }
          const idx = storeState.paymentProviders.findIndex((p) => p.providerKey === body.providerKey);
          const record = {
            providerKey: String(body.providerKey || "").trim(),
            displayNameFa: String(body.displayNameFa || "").trim(),
            displayNameEn: String(body.displayNameEn || "").trim(),
            merchantIdRef: String(body.merchantIdRef || "").trim(),
            callbackUrl: String(body.callbackUrl || "").trim(),
            environment: body.environment === "PRODUCTION" ? "PRODUCTION" : "SANDBOX",
            currencyUnit: body.currencyUnit === "IRR" ? "IRR" : "IRT",
            irtMultiplier: body.currencyUnit === "IRR" ? 10 : 1,
            enabled: Boolean(body.enabled),
            verifiedForProduction: Boolean(body.verifiedForProduction),
          };
          if (idx >= 0) storeState.paymentProviders[idx] = record;
          else storeState.paymentProviders.push(record);
          return sendJson(res, 200, { ok: true, provider: record });
        }
      }

      return sendJson(res, 404, { ok: false, error: "NOT_FOUND" });
    } catch (err) {
      const msg = err && err.message ? err.message : "INTERNAL_ERROR";
      const status = msg.startsWith("SMS_PROVIDER_NOT_CONFIGURED") ? 503 : 400;
      return sendJson(res, status, { ok: false, error: msg });
    }
  });
  return server;
}

if (require.main === module) {
  const port = Number(process.env.PORT || 3000);
  const persistence = createPersistentState();
  const service = persistence.createService();
  const server = createAppServer(service, persistence.webStoreState, persistence);
  server.on("close", () => {
    try { persistence.save(); } catch (error) {
      console.error("PERSISTENCE_FINAL_SAVE_FAILED:", error.message);
    }
  });
  server.listen(port, () => {
    console.log(`Automotive Wire & Cable Web Storefront + Backend running at http://localhost:${port}`);
    console.log(`Persistent store file: ${persistence.filePath}`);
  });
}

module.exports = { createAppServer };

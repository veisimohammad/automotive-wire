(function () {
  "use strict";

  const { FA, EN, formatMoney, toPersianDigits } = window.AW_I18N;

  const state = {
    lang: localStorage.getItem("aw_lang") || "FA",
    currencyCode: localStorage.getItem("aw_currency") || "IRT",
    page: "home",
    filterQuery: "",
    filterCategoryId: "",
    filterFusibleOnly: false,
    settings: { storeNameFa: "فروشگاه تخصصی سیم و کابل خودرو", storeNameEn: "Automotive Wire & Cable Supply", logoVariant: "HORIZONTAL", customLogoUrl: "", taxPercent: 0, flatShippingIrt: 0 },
    categories: [],
    products: [],
    vehicles: [],
    compatibilities: [],
    currencies: [],
    orderStatuses: [],
    paymentProviders: [],
    guestCart: JSON.parse(localStorage.getItem("aw_guest_cart") || "[]"),
    draftCheckout: JSON.parse(localStorage.getItem("aw_draft_checkout") || '{"recipientName":"","province":"","city":"","postalCode":"","streetAddress":"","recipientPhone":"","notes":""}'),
    customer: null,
    csrfToken: null,
    orders: [],
    payments: [],
    addresses: [],
    adminOverview: null,
    pendingAuthReturnToCheckout: false,
  };

  function t() {
    return state.lang === "FA" ? FA : EN;
  }

  function esc(val) {
    return String(val == null ? "" : val)
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;")
      .replace(/'/g, "&#39;");
  }

  function activeCurrency() {
    return state.currencies.find((c) => c.code === state.currencyCode) || state.currencies[0] || { code: "IRT", symbol: "تومان", irtPerUnit: 1, decimals: 0 };
  }

  function money(irt) {
    return formatMoney(irt, activeCurrency(), state.lang);
  }

  function statusLabel(code) {
    return (t().statuses && t().statuses[code]) || code;
  }

  function statusTone(code) {
    if (code === "DELIVERED" || code === "VERIFIED" || code === "PAID") return "success";
    if (code === "CANCELLED" || code === "PAYMENT_FAILED" || code === "FAILED") return "error";
    if (code === "PENDING_PAYMENT" || code === "REFUND_PENDING") return "warning";
    return "info";
  }

  function showToast(msg) {
    const root = document.getElementById("toast-root");
    const el = document.createElement("div");
    el.className = "toast";
    el.textContent = msg;
    root.appendChild(el);
    setTimeout(() => el.remove(), 4000);
  }

  function persistCart() {
    // Customer carts belong to the backend; localStorage is guest-only.
    if (state.customer) return;
    localStorage.setItem("aw_guest_cart", JSON.stringify(state.guestCart));
  }

  function mapServerCartItem(item) {
    return {
      variantId: item.variantId,
      sku: item.sku || "",
      nameFa: item.productNameFa || "",
      nameEn: item.productNameEn || "",
      priceIrt: Number(item.unitPriceIrt || 0),
      quantity: Number(item.quantity || 1),
      moq: Number(item.moq || 1),
      unitOfSale: item.unitOfSale || "METER",
      image: item.image || null,
    };
  }

  async function loadCustomerCart() {
    if (!state.customer) return false;
    const res = await api("/api/cart");
    if (!res.data || !res.data.ok) return false;
    state.guestCart = (res.data.items || []).map(mapServerCartItem);
    return true;
  }

  async function syncGuestCartToCustomer() {
    if (!state.customer || state.guestCart.length === 0) {
      return loadCustomerCart();
    }
    const guestItems = state.guestCart.map((item) => ({ ...item }));
    const currentRes = await api("/api/cart");
    if (!currentRes.data || !currentRes.data.ok) return false;
    const current = new Map((currentRes.data.items || []).map((item) => [item.variantId, Number(item.quantity || 0)]));
    const failed = [];
    for (const item of guestItems) {
      const quantity = (current.get(item.variantId) || 0) + Number(item.quantity || 1);
      const result = await api("/api/cart", {
        method: "POST",
        body: { variantId: item.variantId, quantity },
      });
      if (result.data && result.data.ok) current.set(item.variantId, quantity);
      else failed.push(item);
    }
    const loaded = await loadCustomerCart();
    if (loaded && failed.length === 0) {
      state.guestCart = (currentRes.data.items || []).map(mapServerCartItem);
      await loadCustomerCart();
      localStorage.removeItem("aw_guest_cart");
      return true;
    }
    if (loaded) {
      const serverItems = state.guestCart;
      const failedIds = new Set(failed.map((item) => item.variantId));
      state.guestCart = serverItems.filter((item) => !failedIds.has(item.variantId)).concat(failed);
      // Retain only failed guest lines so logout/retry cannot duplicate successful merges.
      localStorage.setItem("aw_guest_cart", JSON.stringify(failed));
    }
    return false;
  }

  async function saveCartQuantity(variantId, quantity) {
    if (!state.customer) return { ok: false, error: "NOT_SIGNED_IN" };
    const res = await api("/api/cart", { method: "POST", body: { variantId, quantity } });
    return res.data || { ok: false, error: "CART_UPDATE_FAILED" };
  }

  async function removeCustomerCartItem(variantId) {
    const res = await api("/api/cart/" + encodeURIComponent(variantId), { method: "DELETE" });
    return !!(res.data && res.data.ok);
  }

  function persistDraft() {
    localStorage.setItem("aw_draft_checkout", JSON.stringify(state.draftCheckout));
  }

  function brandLogoSvg(variant, darkBg) {
    const strokeMain = variant === "MONOCHROME" ? (darkBg ? "#FFFFFF" : "#102A43") : "#20B8C5";
    const strokeAlt = darkBg ? "#FFFFFF" : "#102A43";
    return `<svg class="brand-logo-svg" viewBox="0 0 64 64" fill="none" aria-hidden="true">
      <rect width="64" height="64" rx="14" fill="${darkBg ? "rgba(255,255,255,0.08)" : "#102A43"}"/>
      <path d="M14 42L24 22H36L46 42" stroke="${strokeMain}" stroke-width="4" stroke-linecap="round" stroke-linejoin="round"/>
      <path d="M18 32H46" stroke="${strokeAlt}" stroke-width="3.5" stroke-linecap="round"/>
      <circle cx="14" cy="42" r="4" fill="${strokeAlt}"/>
      <circle cx="46" cy="42" r="4" fill="${strokeMain}"/>
      <circle cx="30" cy="22" r="4" fill="${strokeMain}"/>
    </svg>`;
  }

  async function api(path, opts = {}) {
    const headers = Object.assign({}, opts.headers || {});
    if (opts.body && !headers["Content-Type"]) {
      headers["Content-Type"] = "application/json";
    }
    if (state.csrfToken && opts.method && opts.method !== "GET") {
      headers["X-CSRF-Token"] = state.csrfToken;
    }
    const res = await fetch(path, {
      credentials: "same-origin",
      ...opts,
      headers,
      body: opts.body ? JSON.stringify(opts.body) : undefined,
    });
    const data = await res.json().catch(() => ({ ok: false, error: `HTTP_${res.status}` }));
    return { status: res.status, data };
  }

  async function loadStorefront() {
    const { data } = await api("/api/storefront");
    if (data && data.ok) {
      state.settings = data.settings;
      state.categories = data.categories || [];
      state.products = data.products || [];
      state.vehicles = data.vehicles || [];
      state.compatibilities = data.compatibilities || [];
      state.currencies = data.currencies || [];
      state.orderStatuses = data.orderStatuses || [];
      state.paymentProviders = data.paymentProviders || [];
    }
  }

  async function loadSession() {
    const { data } = await api("/api/auth/me");
    if (data && data.ok) {
      state.customer = data.customer;
      state.csrfToken = data.csrfToken;
      await syncGuestCartToCustomer();
      await Promise.all([loadAccountData()]);
    } else {
      state.customer = null;
      state.csrfToken = null;
    }
  }

  async function loadAccountData() {
    if (!state.customer) return;
    const [ordRes, addrRes] = await Promise.all([api("/api/orders"), api("/api/addresses")]);
    if (ordRes.data && ordRes.data.ok) {
      state.orders = ordRes.data.orders || [];
      state.payments = ordRes.data.payments || [];
    }
    if (addrRes.data && addrRes.data.ok) {
      state.addresses = addrRes.data.addresses || [];
    }
    if (state.customer.role === "ADMIN") {
      const ov = await api("/api/admin/overview");
      if (ov.data && ov.data.ok) state.adminOverview = ov.data;
    }
  }

  function applyDirection() {
    document.documentElement.lang = state.lang === "FA" ? "fa" : "en";
    document.documentElement.dir = state.lang === "FA" ? "rtl" : "ltr";
    document.title = state.lang === "FA" ? state.settings.storeNameFa : state.settings.storeNameEn;
  }

  function renderHeader() {
    const s = t();
    const storeName = state.lang === "FA" ? state.settings.storeNameFa : state.settings.storeNameEn;
    const tagline = state.lang === "FA" ? state.settings.taglineFa : state.settings.taglineEn;
    const logoHtml = state.settings.customLogoUrl
      ? `<img src="${esc(state.settings.customLogoUrl)}" alt="${esc(storeName)}" class="brand-logo-custom" />`
      : brandLogoSvg(state.settings.logoVariant, true);
    const showText = state.settings.logoVariant !== "COMPACT";
    const cartCount = state.guestCart.reduce((acc, i) => acc + Number(i.quantity || 1), 0);
    const navItems = [
      ["home", s.navHome],
      ["catalog", s.navCatalog],
      ["vehicles", s.navVehicles],
      ["rfq", s.navRfq],
      ["cart", `${s.navCart}${cartCount ? ` <span class="badge-count">${state.lang === "FA" ? toPersianDigits(cartCount) : cartCount}</span>` : ""}`],
      ["account", s.navAccount],
    ];
    if (state.customer && state.customer.role === "ADMIN") {
      navItems.push(["admin", s.navAdmin]);
    }

    document.getElementById("site-header").innerHTML = `
      <div class="topbar">
        <div class="container topbar-inner">
          <span>${esc(s.currencyNote)}</span>
          <div style="display:flex;gap:8px;align-items:center;">
            <select id="currency-select" class="select" style="width:auto;padding:3px 8px;min-height:28px;font-size:0.78rem;">
              ${state.currencies.map((c) => `<option value="${esc(c.code)}" ${c.code === state.currencyCode ? "selected" : ""}>${esc(c.code)} (${esc(c.symbol)})</option>`).join("")}
            </select>
            <button id="lang-toggle" class="btn btn-sm btn-ghost-light" style="min-height:28px;padding:2px 10px;">
              ${state.lang === "FA" ? "EN" : "فارسی"}
            </button>
          </div>
        </div>
      </div>
      <div class="container">
        <div class="header-main">
          <button class="brand-btn" data-nav="home" aria-label="${esc(storeName)}">
            ${logoHtml}
            ${showText ? `<span><div class="brand-title">${esc(storeName)}</div><div class="brand-sub">${esc(tagline || "")}</div></span>` : ""}
          </button>
          <form class="search-form" id="global-search-form">
            <input class="search-input" id="global-search-input" type="search" value="${esc(state.filterQuery)}" placeholder="${esc(s.searchPlaceholder)}" />
            <button class="btn btn-cyan btn-sm" type="submit">${esc(s.searchBtn)}</button>
          </form>
          <div class="header-actions">
            ${state.customer
              ? `<button class="btn btn-ghost-light btn-sm" data-nav="account">${esc(state.customer.firstName)} (${esc(state.customer.mobile)})</button>`
              : `<button class="btn btn-cyan btn-sm" id="header-signin-btn">${esc(s.signIn)}</button>`}
          </div>
        </div>
        <nav class="nav-strip" aria-label="Main navigation">
          ${navItems.map(([key, label]) => `<button class="nav-btn ${state.page === key ? "active" : ""}" data-nav="${key}">${label}</button>`).join("")}
        </nav>
        <div class="category-quickbar" aria-label="Quick product categories">
          <span class="quickbar-label">${state.lang === "FA" ? "دسته‌بندی‌ها" : "Categories"}</span>
          ${state.categories.slice(0, 8).map((c) => `<button type="button" data-cat="${esc(c.id)}">${esc(state.lang === "FA" ? c.nameFa : c.nameEn)}</button>`).join("")}
          <button type="button" class="quickbar-all" data-nav="catalog">${state.lang === "FA" ? "همه دسته‌ها" : "All categories"} ←</button>
        </div>
      </div>`;

    document.getElementById("lang-toggle").onclick = () => {
      state.lang = state.lang === "FA" ? "EN" : "FA";
      localStorage.setItem("aw_lang", state.lang);
      render();
    };
    document.getElementById("currency-select").onchange = (e) => {
      state.currencyCode = e.target.value;
      localStorage.setItem("aw_currency", state.currencyCode);
      render();
    };
    document.getElementById("global-search-form").onsubmit = (e) => {
      e.preventDefault();
      state.filterQuery = document.getElementById("global-search-input").value.trim();
      state.page = "catalog";
      render();
    };
    const signBtn = document.getElementById("header-signin-btn");
    if (signBtn) signBtn.onclick = () => openAuthModal("login");
  }

  function renderFooter() {
    const s = t();
    const storeName = state.lang === "FA" ? state.settings.storeNameFa : state.settings.storeNameEn;
    document.getElementById("site-footer").innerHTML = `
      <div class="container">
        <div class="footer-grid">
          <div>
            <div style="display:flex;align-items:center;gap:10px;margin-bottom:8px;">
              ${brandLogoSvg(state.settings.logoVariant, true)}
              <strong style="color:#fff;">${esc(storeName)}</strong>
            </div>
            <p style="font-size:0.86rem;margin:0;">${esc(state.lang === "FA" ? state.settings.taglineFa : state.settings.taglineEn)}</p>
          </div>
          <div class="footer-links">
            <strong style="color:#fff;margin-bottom:4px;">${esc(s.navCatalog)}</strong>
            <button class="footer-link" data-nav="catalog">${esc(s.navCatalog)}</button>
            <button class="footer-link" data-nav="vehicles">${esc(s.navVehicles)}</button>
            <button class="footer-link" data-nav="rfq">${esc(s.navRfq)}</button>
          </div>
          <div class="footer-links">
            <strong style="color:#fff;margin-bottom:4px;">${esc(s.about)}</strong>
            <button class="footer-link" data-info="about">${esc(s.about)}</button>
            <button class="footer-link" data-info="shipping">${esc(s.shippingPolicy)}</button>
            <button class="footer-link" data-info="privacy">${esc(s.privacyPolicy)}</button>
            <button class="footer-link" data-info="terms">${esc(s.terms)}</button>
          </div>
        </div>
        <div class="footer-bottom">
          <span>© ${new Date().getFullYear()} ${esc(storeName)}</span>
          <span>IRT (تومان) • ${esc(s.noGoogleAuth)}</span>
        </div>
      </div>`;
  }

  function filteredProducts() {
    const q = state.filterQuery.trim().toLowerCase();
    const list = state.products.filter((p) => {
      if (state.filterCategoryId && p.categoryId !== state.filterCategoryId) return false;
      if (state.filterFusibleOnly && !p.fusibleLink) return false;
      if (!q) return true;
      return (
        (p.sku || "").toLowerCase().includes(q) ||
        (p.mpn || "").toLowerCase().includes(q) ||
        (p.nameFa || "").toLowerCase().includes(q) ||
        (p.nameEn || "").toLowerCase().includes(q) ||
        (p.manufacturerName || "").toLowerCase().includes(q)
      );
    });
    if (!q) return list;
    return list.sort((a, b) => {
      const aExact = (a.sku || "").toLowerCase() === q || (a.mpn || "").toLowerCase() === q ? 1 : 0;
      const bExact = (b.sku || "").toLowerCase() === q || (b.mpn || "").toLowerCase() === q ? 1 : 0;
      return bExact - aExact;
    });
  }

  function productCardHtml(p) {
    const s = t();
    const name = state.lang === "FA" ? p.nameFa : p.nameEn;
    return `<article class="cat-card" style="cursor:default;">
      <img src="${esc(p.image || "/assets/images/hero-wire.jpg")}" alt="${esc(name)}" />
      <div class="cat-card-body">
        ${p.fusibleLink ? `<span class="pill pill-warning">${esc(s.fusibleBadge)}</span>` : ""}
        <div class="cat-card-title">${esc(name)}</div>
        <div class="mono" style="font-size:0.78rem;color:var(--muted);">SKU: ${esc(p.sku)}${p.mpn ? ` • MPN: ${esc(p.mpn)}` : ""}</div>
        <div style="font-weight:800;color:var(--navy);margin:4px 0;">${esc(money(p.priceIrt))} / ${esc(p.unitOfSale)}</div>
        <div style="display:flex;gap:8px;margin-top:auto;">
          <button class="btn btn-primary btn-sm" style="flex:1;" data-add-cart="${esc(p.id)}">${esc(s.addToCart)}</button>
          <button class="btn btn-outline btn-sm" data-view-product="${esc(p.id)}">ℹ</button>
        </div>
      </div>
    </article>`;
  }

  function renderHome() {
    const s = t();
    const fa = state.lang === "FA";
    const categoryTiles = state.categories.slice(0, 10);
    return `
      <div class="container storefront-home">
        <section class="storefront-hero">
          <div class="storefront-hero-copy">
            <span class="storefront-kicker">${fa ? "مرجع تخصصی تأمین برق خودرو" : "Automotive Electrical Supply"}</span>
            <h1>${fa ? "سیم و کابل خودرو؛ انتخاب دقیق، تأمین مطمئن" : "Automotive Wires & Cables, Sourced with Precision"}</h1>
            <p>${fa ? "جستجو و بررسی تخصصی سیم، کابل، سیم فیوز و دسته‌سیم خودرو؛ برای خرید تکی و تأمین عمده." : "Explore automotive wires, cables, fusible link wires and harnesses for retail and wholesale purchasing."}</p>
            <div class="storefront-hero-actions">
              <button class="btn btn-cyan" data-nav="catalog">${esc(s.browseCatalog)}</button>
              <button class="btn btn-ghost-light" data-nav="rfq">${esc(s.requestQuote)}</button>
            </div>
            <div class="storefront-hero-note">${fa ? "قیمت‌گذاری و موجودی محصولات پس از ثبت اطلاعات واقعی در کاتالوگ نمایش داده می‌شود." : "Prices and stock appear once verified product data is added to the catalog."}</div>
          </div>
          <div class="storefront-hero-visual">
            <img src="/assets/images/hero-wire.jpg" alt="${fa ? "سیم و کابل خودرو" : "Automotive wire and cable"}" />
            <div class="storefront-visual-label">${fa ? "تأمین سیم و کابل خودرو" : "Automotive Wire & Cable Supply"}</div>
          </div>
        </section>

        <section class="service-ribbon" aria-label="Store capabilities">
          <article><span class="service-icon">01</span><div><strong>${fa ? "جستجوی فنی" : "Technical Search"}</strong><small>${fa ? "بر اساس نام، SKU و MPN" : "By name, SKU and MPN"}</small></div></article>
          <article><span class="service-icon">02</span><div><strong>${fa ? "خرید تکی و عمده" : "Retail & Wholesale"}</strong><small>${fa ? "ثبت درخواست تأمین و پیش‌فاکتور" : "Supply and quotation requests"}</small></div></article>
          <article><span class="service-icon">03</span><div><strong>${fa ? "اطلاعات فنی شفاف" : "Clear Specifications"}</strong><small>${fa ? "بدون مشخصات یا موجودی ساختگی" : "No fabricated specs or stock"}</small></div></article>
          <article><span class="service-icon">04</span><div><strong>${fa ? "پرداخت کنترل‌شده" : "Controlled Checkout"}</strong><small>${fa ? "محاسبه قیمت در سمت سرور" : "Server-side price validation"}</small></div></article>
        </section>

        <section class="storefront-section">
          <div class="storefront-section-head">
            <div><span class="storefront-overline">${fa ? "دسته‌بندی محصولات" : "PRODUCT CATEGORIES"}</span><h2>${esc(s.categoriesTitle)}</h2></div>
            <button class="btn btn-outline btn-sm" data-nav="catalog">${esc(s.navCatalog)} ←</button>
          </div>
          <div class="storefront-category-grid">
            ${categoryTiles.map((c, i) => `
              <button class="storefront-category" type="button" data-cat="${esc(c.id)}">
                <span class="category-index">${String(i+1).padStart(2,"0")}</span>
                <span class="category-thumb"><img src="${esc(c.image || "/assets/images/hero-wire.jpg")}" alt="" loading="lazy" /></span>
                <span class="category-name">${esc(fa ? c.nameFa : c.nameEn)}</span>
                ${c.fusibleLinkCategory ? `<span class="pill pill-warning">${esc(s.fusibleBadge)}</span>` : ""}
                <span class="category-arrow">←</span>
              </button>`).join("")}
          </div>
        </section>

        <section class="wholesale-panel">
          <div class="wholesale-mark">B2B</div>
          <div class="wholesale-copy">
            <span class="storefront-overline">${fa ? "برای فروشگاه‌ها و مجموعه‌های تأمین" : "FOR BUSINESSES & PROCUREMENT"}</span>
            <h2>${fa ? "خرید عمده یا کالای موردنیازتان را استعلام کنید" : "Request a bulk quote or source a specific item"}</h2>
            <p>${fa ? "مشخصات فنی، کد قطعه و مقدار موردنیاز را ارسال کنید تا درخواست شما در مسیر بررسی و پیش‌فاکتور قرار بگیرد." : "Share the part code, technical details and required quantity to submit a procurement quotation request."}</p>
          </div>
          <button class="btn btn-cyan" data-nav="rfq">${esc(s.requestQuote)}</button>
        </section>

        <section class="storefront-section">
          <div class="storefront-section-head">
            <div><span class="storefront-overline">${fa ? "راهنمای انتخاب" : "BUYING GUIDE"}</span><h2>${fa ? "پیش از انتخاب سیم و کابل به چه نکاتی توجه کنیم؟" : "What to check before selecting a wire or cable"}</h2></div>
          </div>
          <div class="guide-grid">
            <article class="guide-card"><span>01</span><h3>${fa ? "کاربرد و محل نصب" : "Application & installation"}</h3><p>${fa ? "نوع خودرو، مدار مصرف‌کننده و شرایط محیط نصب را مشخص کنید." : "Identify the vehicle, circuit application and installation environment."}</p></article>
            <article class="guide-card"><span>02</span><h3>${fa ? "سطح مقطع و ساختار" : "Cross-section & construction"}</h3><p>${fa ? "سطح مقطع، جنس هادی و ساختار کابل را از دیتاشیت سازنده بررسی کنید." : "Check conductor area, material and cable construction against manufacturer data."}</p></article>
            <article class="guide-card"><span>03</span><h3>${fa ? "استاندارد و دمای کاری" : "Standard & temperature"}</h3><p>${fa ? "استاندارد مرجع و محدوده دمای کاری باید با کاربرد واقعی سازگار باشد." : "Confirm the applicable standard and operating-temperature range."}</p></article>
            <article class="guide-card"><span>04</span><h3>${fa ? "سیم فیوز را جدا بررسی کنید" : "Treat fusible link separately"}</h3><p>${fa ? "سیم فیوز (Fusible Link) قطعه‌ای تخصصی است و نباید با سیم معمولی یکسان در نظر گرفته شود." : "Fusible link wire is a dedicated component and must not be treated as ordinary wire."}</p></article>
          </div>
        </section>

        <section class="storefront-section">
          <div class="storefront-section-head">
            <div><span class="storefront-overline">${fa ? "موجودی فروشگاه" : "STORE INVENTORY"}</span><h2>${esc(s.featuredTitle)}</h2></div>
            <button class="btn btn-outline btn-sm" data-nav="catalog">${esc(s.browseCatalog)}</button>
          </div>
          ${state.products.length === 0
            ? `<div class="empty-state inventory-empty"><h3>${esc(s.emptyCatalogTitle)}</h3><p>${esc(s.emptyCatalogBody)}</p><button class="btn btn-outline" data-nav="rfq">${esc(s.requestQuote)}</button></div>`
            : `<div class="grid-4">${state.products.slice(0, 8).map(productCardHtml).join("")}</div>`}
        </section>

        <section class="engineering-strip">
          <div><span class="storefront-overline">${fa ? "تعهد اطلاعاتی آکو پورت" : "ACO PORT DATA PRINCIPLES"}</span><h2>${esc(s.standardsTitle)}</h2></div>
          <div class="engineering-points">${s.standards.map(([title, desc]) => `<article><strong>${esc(title)}</strong><p>${esc(desc)}</p></article>`).join("")}</div>
        </section>
      </div>`;
  }

  function renderCatalog() {
    const s = t();
    const list = filteredProducts();
    return `
      <div class="container">
        <div class="section-head">
          <h2>${esc(s.navCatalog)}</h2>
          <button class="btn btn-outline btn-sm" id="clear-filters-btn">${esc(s.close)} / Reset</button>
        </div>
        <div class="card" style="margin-bottom:18px;display:flex;gap:12px;flex-wrap:wrap;align-items:center;">
          <select id="cat-filter" class="select" style="max-width:260px;">
            <option value="">${esc(s.categoriesTitle)}</option>
            ${state.categories.map((c) => `<option value="${esc(c.id)}" ${state.filterCategoryId === c.id ? "selected" : ""}>${esc(state.lang === "FA" ? c.nameFa : c.nameEn)}</option>`).join("")}
          </select>
          <label style="display:flex;align-items:center;gap:6px;cursor:pointer;font-weight:700;color:var(--navy);">
            <input type="checkbox" id="fusible-filter" ${state.filterFusibleOnly ? "checked" : ""} />
            ${esc(s.fusibleBadge)}
          </label>
        </div>
        ${list.length === 0
          ? `<div class="empty-state"><h3>${esc(s.emptyCatalogTitle)}</h3><p>${esc(s.emptyCatalogBody)}</p></div>`
          : `<div class="grid-4">${list.map(productCardHtml).join("")}</div>`}
      </div>`;
  }

  function renderVehicles() {
    const s = t();
    return `<div class="container">
      <div class="section-head"><h2>${esc(s.navVehicles)}</h2></div>
      <div class="empty-state">
        <h3>${state.lang === "FA" ? "جستجوی سازگاری خودرویی تأیید شده" : "Verified Vehicle Compatibility"}</h3>
        <p>${state.lang === "FA" ? "فقط ارتباطات تأیید شده میان خودرو (برند، مدل، سال، موتور) و کد قطعه نمایش داده می‌شوند." : "Only verified relationships between vehicle (make, model, year, engine) and part SKU are shown."}</p>
      </div>
    </div>`;
  }

  function renderRfq() {
    const s = t();
    return `<div class="container" style="max-width:720px;">
      <div class="section-head"><h2>${esc(s.navRfq)}</h2></div>
      <form class="card" id="rfq-form">
        <div class="field"><label>${esc(s.firstName)} / ${esc(s.lastName)}</label><input class="input" name="contactName" required value="${esc(state.customer ? `${state.customer.firstName} ${state.customer.lastName}` : "")}" /></div>
        <div class="field"><label>${esc(s.mobile)}</label><input class="input" name="phone" required value="${esc(state.customer ? state.customer.mobile : "")}" placeholder="09123456789" /></div>
        <div class="field"><label>Company (optional)</label><input class="input" name="companyName" /></div>
        <div class="field"><label>SKU / MPN / Specifications</label><textarea class="textarea" name="productSummary" rows="4" required></textarea></div>
        <div class="field"><label>Quantity</label><input class="input" type="number" min="1" name="requestedQty" value="100" required /></div>
        <button class="btn btn-primary" type="submit">${esc(s.save)}</button>
      </form>
    </div>`;
  }

  function renderCart() {
    const s = t();
    const d = state.draftCheckout;
    const subtotal = state.guestCart.reduce((acc, i) => acc + Number(i.priceIrt || 0) * Number(i.quantity || 1), 0);
    const tax = Math.round(subtotal * (Number(state.settings.taxPercent || 0) / 100));
    const shipping = state.guestCart.length ? Number(state.settings.flatShippingIrt || 0) : 0;
    const total = subtotal + tax + shipping;

    if (state.guestCart.length === 0) {
      return `<div class="container">
        <div class="section-head"><h2>${esc(s.cartTitle)}</h2></div>
        <div class="empty-state">
          <h3>${esc(s.emptyCartTitle)}</h3>
          <p>${esc(s.emptyCartBody)}</p>
          <button class="btn btn-primary" data-nav="catalog">${esc(s.browseCatalog)}</button>
        </div>
      </div>`;
    }

    return `<div class="container">
      <div class="section-head"><h2>${esc(s.cartTitle)}</h2></div>
      <div class="grid-2" style="align-items:start;">
        <div style="display:flex;flex-direction:column;gap:12px;">
          ${state.guestCart.map((item) => `
            <div class="card" style="display:flex;justify-content:space-between;align-items:center;gap:12px;">
              <div>
                <div style="font-weight:700;color:var(--navy);">${esc(state.lang === "FA" ? item.nameFa : item.nameEn)}</div>
                <div class="mono" style="font-size:0.78rem;color:var(--muted);">SKU: ${esc(item.sku)} • ${esc(money(item.priceIrt))}</div>
              </div>
              <div style="display:flex;align-items:center;gap:8px;">
                <input class="input" type="number" min="1" style="width:76px;padding:6px 8px;" value="${esc(item.quantity)}" data-qty-id="${esc(item.variantId)}" />
                <button class="btn btn-danger btn-sm" data-remove-cart="${esc(item.variantId)}">${esc(s.delete)}</button>
              </div>
            </div>`).join("")}
        </div>
        <div class="card">
          ${!state.customer ? `<div class="notice" style="margin-bottom:14px;">${esc(s.guestCheckoutNotice)}</div>` : `<div class="notice notice-info" style="margin-bottom:14px;">${esc(s.sandboxPayNotice)}</div>`}
          <h3 style="margin-top:0;color:var(--navy);">${esc(s.shippingTitle)}</h3>
          <div class="field"><label>${esc(s.recipientName)}</label><input class="input draft-field" data-k="recipientName" value="${esc(d.recipientName)}" /></div>
          <div class="grid-2">
            <div class="field"><label>${esc(s.province)}</label><input class="input draft-field" data-k="province" value="${esc(d.province)}" /></div>
            <div class="field"><label>${esc(s.city)}</label><input class="input draft-field" data-k="city" value="${esc(d.city)}" /></div>
          </div>
          <div class="field"><label>${esc(s.streetAddress)}</label><textarea class="textarea draft-field" data-k="streetAddress" rows="2">${esc(d.streetAddress)}</textarea></div>
          <div class="grid-2">
            <div class="field"><label>${esc(s.postalCode)}</label><input class="input draft-field" data-k="postalCode" value="${esc(d.postalCode)}" /></div>
            <div class="field"><label>${esc(s.recipientPhone)}</label><input class="input draft-field" data-k="recipientPhone" placeholder="09123456789" value="${esc(d.recipientPhone)}" /></div>
          </div>
          <table class="spec-table" style="margin:12px 0;">
            <tr><th>${esc(s.subtotal)}</th><td>${esc(money(subtotal))}</td></tr>
            <tr><th>${esc(s.tax)}</th><td>${esc(money(tax))}</td></tr>
            <tr><th>${esc(s.shipping)}</th><td>${shipping === 0 ? esc(s.free) : esc(money(shipping))}</td></tr>
            <tr><th>${esc(s.total)}</th><td style="font-weight:800;color:var(--navy);">${esc(money(total))}</td></tr>
          </table>
          ${!state.customer
            ? `<button class="btn btn-primary" style="width:100%;" id="checkout-signin-btn">${esc(s.signInToCheckout)}</button>`
            : `<button class="btn btn-cyan" style="width:100%;" id="place-order-btn">${esc(s.submitOrder)}</button>`}
        </div>
      </div>
    </div>`;
  }

  function renderAccount() {
    const s = t();
    if (!state.customer) {
      return `<div class="container" style="max-width:640px;">
        <div class="empty-state">
          <h3>${esc(s.accountTitle)}</h3>
          <p>${esc(s.noGoogleAuth)}</p>
          <button class="btn btn-primary" id="account-open-auth">${esc(s.signIn)}</button>
        </div>
      </div>`;
    }
    const c = state.customer;
    return `<div class="container">
      <div class="section-head">
        <h2>${esc(s.accountTitle)} — ${esc(c.firstName)} ${esc(c.lastName)}</h2>
        <div style="display:flex;gap:8px;flex-wrap:wrap;">
          <button class="btn btn-outline btn-sm" id="btn-change-pwd">${esc(s.changePassword)}</button>
          <button class="btn btn-danger btn-sm" id="btn-logout">${esc(s.signOut)}</button>
        </div>
      </div>
      <div class="grid-2" style="align-items:start;">
        <div class="card">
          <h3 style="margin-top:0;color:var(--navy);">${esc(s.editProfile)}</h3>
          <form id="profile-form">
            <div class="field"><label>${esc(s.firstName)}</label><input class="input" name="firstName" value="${esc(c.firstName)}" required /></div>
            <div class="field"><label>${esc(s.lastName)}</label><input class="input" name="lastName" value="${esc(c.lastName)}" required /></div>
            <div class="field"><label>${esc(s.mobile)}</label><input class="input" value="${esc(c.mobile)}" disabled /></div>
            <div class="field"><label>${esc(s.emailOpt)}</label><input class="input" name="email" value="${esc(c.email || "")}" /></div>
            <button class="btn btn-primary btn-sm" type="submit">${esc(s.save)}</button>
          </form>
        </div>
        <div class="card">
          <h3 style="margin-top:0;color:var(--navy);">${esc(s.savedAddresses)}</h3>
          ${state.addresses.map((a) => `
            <div style="display:flex;justify-content:space-between;border-bottom:1px solid var(--border);padding:8px 0;">
              <div>
                <strong>${esc(a.label)}</strong> — ${esc(a.recipientName)} (${esc(a.phone)})
                <div style="font-size:0.84rem;color:var(--muted);">${esc(a.province)}، ${esc(a.city)}، ${esc(a.streetAddress)} (${esc(a.postalCode)})</div>
              </div>
              <button class="btn btn-danger btn-sm" data-del-addr="${esc(a.addressId)}">${esc(s.delete)}</button>
            </div>`).join("") || `<p style="color:var(--muted);font-size:0.88rem;">—</p>`}
          <button class="btn btn-outline btn-sm" style="margin-top:10px;" id="btn-add-addr">+ ${esc(s.savedAddresses)}</button>
        </div>
      </div>

      <div class="section-head"><h2>${esc(s.orderHistory)}</h2></div>
      ${state.orders.length === 0
        ? `<div class="card" style="color:var(--muted);">—</div>`
        : state.orders.map((o) => `
          <div class="card" style="margin-bottom:12px;">
            <div style="display:flex;justify-content:space-between;align-items:center;flex-wrap:wrap;gap:8px;">
              <strong>${esc(o.orderNumber)}</strong>
              <span class="pill pill-${statusTone(o.status)}">${esc(statusLabel(o.status))}</span>
            </div>
            <div style="font-size:0.9rem;margin-top:6px;">${esc(s.total)}: <strong>${esc(money(o.totalIrt))}</strong> • ${esc(o.paymentStatus)}</div>
            ${o.shippingCompany || o.trackingNumber ? `<div style="font-size:0.85rem;color:var(--blue);">${esc(s.shippingCompany)}: ${esc(o.shippingCompany || "—")} | ${esc(s.trackingNumber)}: ${esc(o.trackingNumber || "—")}</div>` : ""}
            ${(o.status === "PENDING_PAYMENT" || o.status === "PAYMENT_FAILED") ? `<div style="margin-top:10px;"><button class="btn btn-cyan btn-sm" data-pay-order="${esc(o.orderId)}">${state.lang === "FA" ? "پرداخت آزمایشی (Sandbox IRT)" : "Pay (Sandbox IRT)"}</button></div>` : ""}
            <div class="timeline">
              ${(o.history || []).map((h) => `<div class="timeline-item"><strong>${esc(statusLabel(h.newStatus))}</strong> — <span style="font-size:0.8rem;color:var(--muted);">${esc(new Date(h.createdAt).toLocaleString(state.lang === "FA" ? "fa-IR" : "en-US"))}</span>${h.note ? `<div style="font-size:0.84rem;">${esc(h.note)}</div>` : ""}</div>`).join("")}
            </div>
          </div>`).join("")}

      <div class="section-head"><h2>${esc(s.paymentHistory)}</h2></div>
      ${state.payments.length === 0
        ? `<div class="card" style="color:var(--muted);">—</div>`
        : `<div class="card" style="overflow-x:auto;">
            <table class="spec-table">
              <thead>
                <tr>
                  <th>TXN</th>
                  <th>Order</th>
                  <th>Amount (IRT)</th>
                  <th>Provider</th>
                  <th>Status</th>
                  <th>Verification</th>
                </tr>
              </thead>
              <tbody>
                ${state.payments.map((p) => `
                  <tr>
                    <td class="mono">${esc(p.transactionId)}</td>
                    <td class="mono">${esc(p.orderNumber)}</td>
                    <td>${esc(money(p.amountIrt))}</td>
                    <td class="mono">${esc(p.providerKey)} (${esc(p.currencyUnit)})</td>
                    <td><span class="pill pill-${statusTone(p.status)}">${esc(p.status)}</span></td>
                    <td>${esc(p.verificationStatus)}</td>
                  </tr>`).join("")}
              </tbody>
            </table>
          </div>`}
    </div>`;
  }

  function renderAdmin() {
    const s = t();
    if (!state.customer || state.customer.role !== "ADMIN") {
      return `<div class="container"><div class="notice">Admin access required.</div></div>`;
    }
    const st = state.settings;
    const ov = state.adminOverview || { orders: [], payments: [], paymentProviders: [] };
    return `<div class="container">
      <div class="section-head"><h2>${esc(s.adminTitle)}</h2></div>
      <div class="grid-2" style="align-items:start;">
        <form class="card" id="admin-settings-form">
          <h3 style="margin-top:0;color:var(--navy);">Brand &amp; Logo Settings</h3>
          <div class="field"><label>Store Name (FA)</label><input class="input" name="storeNameFa" value="${esc(st.storeNameFa)}" /></div>
          <div class="field"><label>Store Name (EN)</label><input class="input" name="storeNameEn" value="${esc(st.storeNameEn)}" /></div>
          <div class="field"><label>Logo Variant</label>
            <select class="select" name="logoVariant">
              <option value="HORIZONTAL" ${st.logoVariant === "HORIZONTAL" ? "selected" : ""}>HORIZONTAL</option>
              <option value="COMPACT" ${st.logoVariant === "COMPACT" ? "selected" : ""}>COMPACT</option>
              <option value="MONOCHROME" ${st.logoVariant === "MONOCHROME" ? "selected" : ""}>MONOCHROME</option>
            </select>
          </div>
          <div class="field"><label>Custom Logo URL (optional)</label><input class="input" name="customLogoUrl" value="${esc(st.customLogoUrl || "")}" /></div>
          <div class="grid-2">
            <div class="field"><label>Tax %</label><input class="input" type="number" step="0.1" name="taxPercent" value="${esc(st.taxPercent)}" /></div>
            <div class="field"><label>Flat Shipping (IRT)</label><input class="input" type="number" name="flatShippingIrt" value="${esc(st.flatShippingIrt)}" /></div>
          </div>
          <button class="btn btn-primary" type="submit">${esc(s.save)}</button>
        </form>

        <form class="card" id="admin-product-form">
          <h3 style="margin-top:0;color:var(--navy);">Add Verified Product</h3>
          <div class="grid-2">
            <div class="field"><label>SKU *</label><input class="input" name="sku" required /></div>
            <div class="field"><label>MPN</label><input class="input" name="mpn" /></div>
          </div>
          <div class="field"><label>Name (FA) *</label><input class="input" name="nameFa" required /></div>
          <div class="field"><label>Name (EN)</label><input class="input" name="nameEn" /></div>
          <div class="field"><label>Category</label>
            <select class="select" name="categoryId">${state.categories.map((c) => `<option value="${esc(c.id)}">${esc(c.nameFa)}</option>`).join("")}</select>
          </div>
          <div class="grid-2">
            <div class="field"><label>Price (IRT) *</label><input class="input" type="number" name="priceIrt" required /></div>
            <div class="field"><label>Stock *</label><input class="input" type="number" name="stock" value="10" required /></div>
          </div>
          <label style="display:flex;gap:8px;align-items:center;margin-bottom:12px;"><input type="checkbox" name="fusibleLink" /> ${esc(s.fusibleBadge)}</label>
          <button class="btn btn-cyan" type="submit">+ Add Product</button>
        </form>
      </div>

      <div class="section-head"><h2>Orders (${ov.orders.length})</h2></div>
      ${ov.orders.map((o) => `
        <form class="card admin-order-form" data-oid="${esc(o.orderId)}" style="margin-bottom:10px;display:grid;grid-template-columns:repeat(auto-fit,minmax(160px,1fr));gap:10px;align-items:end;">
          <div><strong>${esc(o.orderNumber)}</strong><div style="font-size:0.82rem;color:var(--muted);">${esc(money(o.totalIrt))}</div></div>
          <div class="field" style="margin:0;"><label>Status</label><select class="select" name="newStatus">${state.orderStatuses.map((stCode) => `<option value="${esc(stCode)}" ${o.status === stCode ? "selected" : ""}>${esc(statusLabel(stCode))}</option>`).join("")}</select></div>
          <div class="field" style="margin:0;"><label>${esc(s.shippingCompany)}</label><input class="input" name="shippingCompany" value="${esc(o.shippingCompany || "")}" /></div>
          <div class="field" style="margin:0;"><label>${esc(s.trackingNumber)}</label><input class="input" name="trackingNumber" value="${esc(o.trackingNumber || "")}" /></div>
          <button class="btn btn-primary btn-sm" type="submit">${esc(s.save)}</button>
        </form>`).join("") || `<div class="card" style="color:var(--muted);">No orders yet.</div>`}

      <div class="section-head"><h2>Payment Providers (No Secrets Stored)</h2></div>
      <div class="notice" style="margin-bottom:12px;">Live production gateways remain locked until verified merchant credentials are configured in server environment variables.</div>
      ${(ov.paymentProviders || []).map((p) => `
        <form class="card admin-provider-form" style="margin-bottom:10px;">
          <input type="hidden" name="providerKey" value="${esc(p.providerKey)}" />
          <div class="grid-2">
            <div class="field"><label>Provider Key</label><input class="input mono" value="${esc(p.providerKey)}" disabled /></div>
            <div class="field"><label>Merchant Ref (env pointer only)</label><input class="input mono" name="merchantIdRef" value="${esc(p.merchantIdRef || "")}" /></div>
          </div>
          <div class="grid-2">
            <div class="field"><label>Name (FA)</label><input class="input" name="displayNameFa" value="${esc(p.displayNameFa || "")}" /></div>
            <div class="field"><label>Name (EN)</label><input class="input" name="displayNameEn" value="${esc(p.displayNameEn || "")}" /></div>
          </div>
          <div class="grid-2">
            <div class="field"><label>Callback URL</label><input class="input mono" name="callbackUrl" value="${esc(p.callbackUrl || "")}" /></div>
            <div class="field"><label>Currency Unit</label>
              <select class="select" name="currencyUnit">
                <option value="IRR" ${p.currencyUnit === "IRR" ? "selected" : ""}>IRR (1 IRT = 10 IRR)</option>
                <option value="IRT" ${p.currencyUnit === "IRT" ? "selected" : ""}>IRT (1:1)</option>
              </select>
            </div>
          </div>
          <div style="display:flex;gap:14px;align-items:center;flex-wrap:wrap;margin-bottom:10px;">
            <span class="pill pill-info">${esc(p.environment)}</span>
            <label style="display:flex;gap:6px;align-items:center;"><input type="checkbox" name="enabled" ${p.enabled ? "checked" : ""} /> Enabled</label>
          </div>
          <button class="btn btn-primary btn-sm" type="submit">${esc(s.save)}</button>
        </form>`).join("") || `<div class="card" style="color:var(--muted);">No providers.</div>`}

      <div class="section-head"><h2>Payment Events (${(ov.paymentEvents || []).length})</h2></div>
      <div class="card" style="overflow-x:auto;">
        ${(ov.paymentEvents || []).length === 0
          ? `<span style="color:var(--muted);">No payment events recorded yet.</span>`
          : `<table class="spec-table">
              <thead><tr><th>Event</th><th>TXN</th><th>Status</th><th>Time</th></tr></thead>
              <tbody>
                ${(ov.paymentEvents || []).slice(0, 25).map((ev) => `
                  <tr>
                    <td class="mono">${esc(ev.eventType)}</td>
                    <td class="mono">${esc(ev.transactionId)}</td>
                    <td>${esc(ev.status)}</td>
                    <td>${esc(new Date(ev.createdAt).toLocaleString(state.lang === "FA" ? "fa-IR" : "en-US"))}</td>
                  </tr>`).join("")}
              </tbody>
            </table>`}
      </div>
    </div>`;
  }

  function openAuthModal(initialMode) {
    const s = t();
    let mode = initialMode || "login";
    let otpRequestId = "";
    let mobileKeep = "";

    const renderModal = () => {
      const root = document.getElementById("modal-root");
      root.innerHTML = `<div class="modal-backdrop" id="auth-backdrop">
        <div class="modal-card">
          <div class="modal-head">
            <h3>${esc(mode === "register" ? s.registerTitle : mode === "otp" ? s.otpTitle : mode === "forgot" || mode === "reset" ? s.forgotTitle : s.loginTitle)}</h3>
            <button class="btn btn-outline btn-sm" id="modal-close">${esc(s.close)}</button>
          </div>
          <div class="notice notice-info" style="margin-bottom:12px;">${esc(s.noGoogleAuth)}</div>
          ${(mode === "login" || mode === "register") ? `
            <div class="tabs-row">
              <button class="tab-chip ${mode === "login" ? "active" : ""}" id="tab-login">${esc(s.loginTitle)}</button>
              <button class="tab-chip ${mode === "register" ? "active" : ""}" id="tab-reg">${esc(s.registerTitle)}</button>
            </div>` : ""}
          <form id="auth-form">
            ${mode === "register" ? `
              <div class="grid-2">
                <div class="field"><label>${esc(s.firstName)}</label><input class="input" name="firstName" required /></div>
                <div class="field"><label>${esc(s.lastName)}</label><input class="input" name="lastName" required /></div>
              </div>` : ""}
            ${(mode !== "otp" && mode !== "reset") ? `<div class="field"><label>${esc(s.mobile)}</label><input class="input" name="mobile" value="${esc(mobileKeep)}" placeholder="09123456789" required /></div>` : ""}
            ${(mode === "login" || mode === "register") ? `<div class="field"><label>${esc(s.password)}</label><input class="input" type="password" name="password" minlength="8" required /></div>` : ""}
            ${mode === "register" ? `<div class="field"><label>${esc(s.emailOpt)}</label><input class="input" type="email" name="email" /><small style="color:var(--muted);">${esc(s.noNationalId)}</small></div>` : ""}
            ${mode === "otp" ? `<div class="field"><label>${esc(s.otpCode)}</label><input class="input" name="otpCode" maxlength="6" required /></div>` : ""}
            ${mode === "reset" ? `
              <div class="field"><label>${esc(s.otpCode)}</label><input class="input" name="otpCode" maxlength="6" required /></div>
              <div class="field"><label>${esc(s.newPassword)}</label><input class="input" type="password" name="newPassword" minlength="8" required /></div>` : ""}
            <div id="auth-err" style="color:var(--error);font-size:0.86rem;margin-bottom:10px;"></div>
            <button class="btn btn-primary" style="width:100%;" type="submit">${esc(mode === "login" ? s.loginTitle : mode === "otp" ? s.otpTitle : mode === "reset" ? s.changePassword : s.save)}</button>
            ${mode === "login" ? `<button type="button" class="btn btn-outline btn-sm" style="width:100%;margin-top:8px;" id="btn-forgot">${esc(s.forgotTitle)}</button>` : ""}
            ${(mode === "forgot" || mode === "reset") ? `<button type="button" class="btn btn-outline btn-sm" style="width:100%;margin-top:8px;" id="btn-back-login">${esc(s.loginTitle)}</button>` : ""}
          </form>
        </div>
      </div>`;

      document.getElementById("modal-close").onclick = () => { root.innerHTML = ""; };
      const tl = document.getElementById("tab-login"); if (tl) tl.onclick = () => { mode = "login"; renderModal(); };
      const tr = document.getElementById("tab-reg"); if (tr) tr.onclick = () => { mode = "register"; renderModal(); };
      const bf = document.getElementById("btn-forgot"); if (bf) bf.onclick = () => { mode = "forgot"; renderModal(); };
      const bl = document.getElementById("btn-back-login"); if (bl) bl.onclick = () => { mode = "login"; renderModal(); };

      document.getElementById("auth-form").onsubmit = async (e) => {
        e.preventDefault();
        const fd = Object.fromEntries(new FormData(e.target).entries());
        const errBox = document.getElementById("auth-err");
        errBox.textContent = "";
        if (fd.mobile) mobileKeep = fd.mobile;
        let res;
        if (mode === "login") res = await api("/api/auth/login", { method: "POST", body: fd });
        else if (mode === "register") res = await api("/api/auth/register", { method: "POST", body: fd });
        else if (mode === "otp") res = await api("/api/auth/verify-otp", { method: "POST", body: { mobile: mobileKeep, otpRequestId, otpCode: fd.otpCode } });
        else if (mode === "forgot") res = await api("/api/auth/forgot-password", { method: "POST", body: fd });
        else if (mode === "reset") res = await api("/api/auth/reset-password", { method: "POST", body: { mobile: mobileKeep, otpRequestId, otpCode: fd.otpCode, newPassword: fd.newPassword } });

        if (!res.data || !res.data.ok) {
          errBox.textContent = (res.data && res.data.error) || "Request failed";
          return;
        }
        if (mode === "register") {
          otpRequestId = res.data.otpRequestId || "";
          showToast(res.data.message || "OTP sent");
          mode = "otp";
          renderModal();
          return;
        }
        if (mode === "forgot") {
          otpRequestId = res.data.otpRequestId || "";
          showToast(res.data.message || "OTP sent");
          mode = "reset";
          renderModal();
          return;
        }
        if (mode === "reset") {
          showToast(state.lang === "FA" ? "رمز عبور با موفقیت تغییر یافت. لطفاً دوباره وارد شوید." : "Password reset successfully. Please sign in.");
          mode = "login";
          renderModal();
          return;
        }
        state.customer = res.data.customer;
        state.csrfToken = res.data.csrfToken;
        root.innerHTML = "";
        await syncGuestCartToCustomer();
        await loadAccountData();
        showToast(`${s.accountTitle}: ${state.customer.firstName}`);
        if (state.pendingAuthReturnToCheckout) {
          state.pendingAuthReturnToCheckout = false;
          state.page = "cart";
        }
        render();
      };
    };
    renderModal();
  }

  function openInfoModal(key) {
    const s = t();
    const map = {
      about: [s.about, state.lang === "FA" ? state.settings.aboutFa : state.settings.aboutEn],
      shipping: [s.shippingPolicy, state.lang === "FA" ? state.settings.shippingPolicyFa : state.settings.shippingPolicyEn],
      privacy: [s.privacyPolicy, state.lang === "FA" ? state.settings.privacyPolicyFa : state.settings.privacyPolicyEn],
      terms: [s.terms, state.lang === "FA" ? state.settings.termsFa : state.settings.termsEn],
    };
    const [title, body] = map[key] || [key, ""];
    const root = document.getElementById("modal-root");
    root.innerHTML = `<div class="modal-backdrop"><div class="modal-card"><div class="modal-head"><h3>${esc(title)}</h3><button class="btn btn-outline btn-sm" id="info-close">${esc(s.close)}</button></div><p style="white-space:pre-line;">${esc(body)}</p></div></div>`;
    document.getElementById("info-close").onclick = () => { root.innerHTML = ""; };
  }

  function openProductDetailModal(productId) {
    const s = t();
    const p = state.products.find((x) => x.id === productId);
    if (!p) return;
    const name = state.lang === "FA" ? p.nameFa : p.nameEn;
    const cat = state.categories.find((c) => c.id === p.categoryId);
    const root = document.getElementById("modal-root");
    root.innerHTML = `<div class="modal-backdrop"><div class="modal-card">
      <div class="modal-head">
        <h3>${esc(name)}</h3>
        <button class="btn btn-outline btn-sm" id="prd-close">${esc(s.close)}</button>
      </div>
      <img src="${esc(p.image || "/assets/images/hero-wire.jpg")}" alt="${esc(name)}" style="width:100%;max-height:220px;object-fit:cover;border-radius:10px;margin-bottom:12px;" />
      ${p.fusibleLink ? `<div class="notice" style="margin-bottom:10px;"><strong>${esc(s.fusibleBadge)}:</strong> ${state.lang === "FA" ? "این محصول یک سیم فیوز حفاظتی (Fusible Link) است و نباید به‌عنوان سیم معمولی جایگزین شود." : "Dedicated fusible link protection wire. Do not substitute with standard automotive wire."}</div>` : ""}
      <table class="spec-table" style="margin-bottom:12px;">
        <tr><th>SKU</th><td class="mono">${esc(p.sku)}</td></tr>
        ${p.mpn ? `<tr><th>MPN</th><td class="mono">${esc(p.mpn)}</td></tr>` : ""}
        ${cat ? `<tr><th>Category</th><td>${esc(state.lang === "FA" ? cat.nameFa : cat.nameEn)}</td></tr>` : ""}
        ${p.manufacturerName ? `<tr><th>Manufacturer</th><td>${esc(p.manufacturerName)}</td></tr>` : ""}
        ${p.wireGaugeMm2 ? `<tr><th>Gauge (mm²)</th><td>${esc(p.wireGaugeMm2)}</td></tr>` : ""}
        ${p.voltageRating ? `<tr><th>Voltage</th><td>${esc(p.voltageRating)}</td></tr>` : ""}
        ${p.temperatureRange ? `<tr><th>Temperature</th><td>${esc(p.temperatureRange)}</td></tr>` : ""}
        <tr><th>Price</th><td style="font-weight:800;color:var(--navy);">${esc(money(p.priceIrt))} / ${esc(p.unitOfSale)}</td></tr>
        <tr><th>Stock</th><td>${esc(p.stock)}</td></tr>
      </table>
      <div style="display:flex;gap:8px;flex-wrap:wrap;">
        <button class="btn btn-primary" style="flex:1;" id="prd-add-cart">${esc(s.addToCart)}</button>
        <button class="btn btn-outline" id="prd-rfq">${esc(s.navRfq)}</button>
      </div>
    </div></div>`;
    document.getElementById("prd-close").onclick = () => { root.innerHTML = ""; };
    document.getElementById("prd-add-cart").onclick = () => {
      const ex = state.guestCart.find((i) => i.variantId === p.variantId);
      if (ex) ex.quantity += 1;
      else state.guestCart.push({ variantId: p.variantId, sku: p.sku, nameFa: p.nameFa, nameEn: p.nameEn, priceIrt: p.priceIrt, quantity: p.moq || 1 });
      persistCart();
      root.innerHTML = "";
      showToast(name);
      render();
    };
    document.getElementById("prd-rfq").onclick = () => {
      root.innerHTML = "";
      state.page = "rfq";
      render();
    };
  }

  function openChangePasswordModal() {
    const s = t();
    const root = document.getElementById("modal-root");
    root.innerHTML = `<div class="modal-backdrop"><div class="modal-card">
      <div class="modal-head"><h3>${esc(s.changePassword)}</h3><button class="btn btn-outline btn-sm" id="cp-close">${esc(s.close)}</button></div>
      <form id="cp-form">
        <div class="field"><label>${esc(s.currentPassword)}</label><input class="input" type="password" name="currentPassword" required /></div>
        <div class="field"><label>${esc(s.newPassword)}</label><input class="input" type="password" name="newPassword" minlength="8" required /></div>
        <div id="cp-err" style="color:var(--error);font-size:0.86rem;margin-bottom:10px;"></div>
        <button class="btn btn-primary" style="width:100%;" type="submit">${esc(s.save)}</button>
      </form>
    </div></div>`;
    document.getElementById("cp-close").onclick = () => { root.innerHTML = ""; };
    document.getElementById("cp-form").onsubmit = async (e) => {
      e.preventDefault();
      const body = Object.fromEntries(new FormData(e.target).entries());
      const res = await api("/api/auth/change-password", { method: "POST", body });
      if (!res.data || !res.data.ok) {
        document.getElementById("cp-err").textContent = (res.data && res.data.error) || "Error";
        return;
      }
      state.customer = null;
      state.csrfToken = null;
      state.orders = [];
      state.payments = [];
      state.addresses = [];
      root.innerHTML = "";
      showToast(state.lang === "FA" ? "رمز عبور تغییر یافت. لطفاً دوباره وارد شوید." : "Password changed. Please sign in again.");
      render();
      openAuthModal("login");
    };
  }

  function openAddAddressModal() {
    const s = t();
    const root = document.getElementById("modal-root");
    root.innerHTML = `<div class="modal-backdrop"><div class="modal-card">
      <div class="modal-head"><h3>${esc(s.savedAddresses)}</h3><button class="btn btn-outline btn-sm" id="addr-close">${esc(s.close)}</button></div>
      <form id="addr-form">
        <div class="field"><label>${state.lang === "FA" ? "عنوان آدرس (مثلاً خانه / انبار)" : "Label"}</label><input class="input" name="label" required /></div>
        <div class="field"><label>${esc(s.recipientName)}</label><input class="input" name="recipientName" required /></div>
        <div class="grid-2">
          <div class="field"><label>${esc(s.province)}</label><input class="input" name="province" required /></div>
          <div class="field"><label>${esc(s.city)}</label><input class="input" name="city" required /></div>
        </div>
        <div class="field"><label>${esc(s.streetAddress)}</label><textarea class="textarea" name="streetAddress" rows="2" required></textarea></div>
        <div class="grid-2">
          <div class="field"><label>${esc(s.postalCode)}</label><input class="input" name="postalCode" required /></div>
          <div class="field"><label>${esc(s.recipientPhone)}</label><input class="input" name="phone" placeholder="09123456789" required /></div>
        </div>
        <div id="addr-err" style="color:var(--error);font-size:0.86rem;margin-bottom:10px;"></div>
        <button class="btn btn-primary" style="width:100%;" type="submit">${esc(s.save)}</button>
      </form>
    </div></div>`;
    document.getElementById("addr-close").onclick = () => { root.innerHTML = ""; };
    document.getElementById("addr-form").onsubmit = async (e) => {
      e.preventDefault();
      const body = Object.fromEntries(new FormData(e.target).entries());
      const res = await api("/api/addresses", { method: "POST", body });
      if (!res.data || !res.data.ok) {
        document.getElementById("addr-err").textContent = (res.data && res.data.error) || "Error";
        return;
      }
      root.innerHTML = "";
      await loadAccountData();
      showToast(s.save);
      render();
    };
  }

  async function openSandboxPaymentModal(orderId) {
    const s = t();
    const order = state.orders.find((o) => o.orderId === orderId);
    if (!order) return;
    const initRes = await api("/api/payments/sandbox/initiate", { method: "POST", body: { orderId, providerKey: "sandbox_irt" } });
    if (!initRes.data || !initRes.data.ok) {
      showToast((initRes.data && initRes.data.error) || "Payment initiation failed");
      return;
    }
    const payment = initRes.data.payment;
    const root = document.getElementById("modal-root");
    root.innerHTML = `<div class="modal-backdrop"><div class="modal-card">
      <div class="modal-head"><h3>${state.lang === "FA" ? "شبیه‌ساز درگاه پرداخت آزمایشی (Sandbox)" : "Sandbox Payment Gateway"}</h3><button class="btn btn-outline btn-sm" id="pay-close">${esc(s.close)}</button></div>
      <div class="notice" style="margin-bottom:12px;">${esc(s.sandboxPayNotice)}</div>
      <table class="spec-table" style="margin-bottom:12px;">
        <tr><th>Order</th><td class="mono">${esc(order.orderNumber)}</td></tr>
        <tr><th>TXN</th><td class="mono">${esc(payment.transactionId)}</td></tr>
        <tr><th>Base (IRT)</th><td>${esc(money(payment.amountIrt))}</td></tr>
        <tr><th>Provider Unit (${esc(payment.currencyUnit)})</th><td class="mono">${esc(Number(payment.providerAmount).toLocaleString("en-US"))} ${esc(payment.currencyUnit)}</td></tr>
      </table>
      <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px;">
        <button class="btn btn-cyan" data-sim-outcome="SUCCESS">${state.lang === "FA" ? "تأیید موفق" : "Verify SUCCESS"}</button>
        <button class="btn btn-outline" data-sim-outcome="AMOUNT_MISMATCH">AMOUNT_MISMATCH</button>
        <button class="btn btn-outline" data-sim-outcome="CANCELLED">${state.lang === "FA" ? "لغو توسط کاربر" : "CANCELLED"}</button>
        <button class="btn btn-danger" data-sim-outcome="FAILED">${state.lang === "FA" ? "خطای پرداخت" : "FAILED"}</button>
      </div>
      <div id="pay-result" style="margin-top:12px;font-size:0.86rem;"></div>
      <button class="btn btn-outline btn-sm" style="width:100%;margin-top:8px;display:none;" id="btn-replay-dup">Replay Duplicate Callback (Idempotency)</button>
    </div></div>`;
    document.getElementById("pay-close").onclick = async () => { root.innerHTML = ""; await loadAccountData(); render(); };
    const resultBox = document.getElementById("pay-result");
    const replayBtn = document.getElementById("btn-replay-dup");
    let lastOutcome = "SUCCESS";

    const runVerify = async (outcome) => {
      lastOutcome = outcome;
      const vRes = await api("/api/payments/sandbox/verify", { method: "POST", body: { paymentId: payment.paymentId, outcome } });
      if (!vRes.data || !vRes.data.ok) {
        resultBox.innerHTML = `<span style="color:var(--error);">${esc((vRes.data && vRes.data.error) || "Verification failed")}</span>`;
        return;
      }
      if (vRes.data.duplicateIgnored) {
        resultBox.innerHTML = `<span style="color:var(--warning);font-weight:700;">Duplicate callback ignored (idempotent).</span>`;
      } else {
        resultBox.innerHTML = `<span style="color:var(--navy);font-weight:700;">Result: ${esc(vRes.data.payment.status)} (${esc(vRes.data.payment.verificationStatus)})</span>`;
        if (vRes.data.payment.status === "VERIFIED") replayBtn.style.display = "block";
      }
      await loadAccountData();
    };

    root.querySelectorAll("[data-sim-outcome]").forEach((btn) => {
      btn.onclick = () => runVerify(btn.getAttribute("data-sim-outcome"));
    });
    replayBtn.onclick = () => runVerify(lastOutcome);
  }

  function bindGlobalClicks() {
    document.querySelectorAll("[data-nav]").forEach((btn) => {
      btn.onclick = () => {
        state.page = btn.getAttribute("data-nav");
        render();
        window.scrollTo({ top: 0, behavior: "smooth" });
      };
    });
    document.querySelectorAll("[data-info]").forEach((btn) => {
      btn.onclick = () => openInfoModal(btn.getAttribute("data-info"));
    });
    document.querySelectorAll("[data-cat]").forEach((el) => {
      el.onclick = () => {
        state.filterCategoryId = el.getAttribute("data-cat");
        state.page = "catalog";
        render();
      };
    });
    document.querySelectorAll("[data-add-cart]").forEach((btn) => {
      btn.onclick = async () => {
        const p = state.products.find((x) => x.id === btn.getAttribute("data-add-cart"));
        if (!p) return;
        const variantId = p.variantId;
        if (!variantId) { showToast(state.lang === "FA" ? "شناسه تنوع محصول معتبر نیست." : "Product variant is unavailable."); return; }
        const ex = state.guestCart.find((i) => i.variantId === variantId);
        const quantity = ex ? Number(ex.quantity || 0) + 1 : Number(p.moq || 1);
        if (state.customer) {
          const result = await saveCartQuantity(variantId, quantity);
          if (!result.ok) { showToast(result.error || "Cart update failed"); return; }
          await loadCustomerCart();
        } else {
          if (ex) ex.quantity = quantity;
          else state.guestCart.push({ variantId, sku: p.sku, nameFa: p.nameFa, nameEn: p.nameEn, priceIrt: p.priceIrt, quantity, moq: p.moq || 1 });
          persistCart();
        }
        showToast(p.nameFa);
        render();
      };
    });
    document.querySelectorAll("[data-view-product]").forEach((btn) => {
      btn.onclick = () => openProductDetailModal(btn.getAttribute("data-view-product"));
    });
  }

  function bindPageEvents() {
    const cf = document.getElementById("cat-filter");
    if (cf) cf.onchange = (e) => { state.filterCategoryId = e.target.value; render(); };
    const ff = document.getElementById("fusible-filter");
    if (ff) ff.onchange = (e) => { state.filterFusibleOnly = e.target.checked; render(); };
    const clr = document.getElementById("clear-filters-btn");
    if (clr) clr.onclick = () => { state.filterQuery = ""; state.filterCategoryId = ""; state.filterFusibleOnly = false; render(); };

    document.querySelectorAll(".draft-field").forEach((el) => {
      el.oninput = () => { state.draftCheckout[el.getAttribute("data-k")] = el.value; persistDraft(); };
    });
    document.querySelectorAll("[data-qty-id]").forEach((el) => {
      el.onchange = async () => {
        const variantId = el.getAttribute("data-qty-id");
        const item = state.guestCart.find((i) => i.variantId === variantId);
        if (!item) return;
        const quantity = Math.max(Number(item.moq || 1), Number(el.value || item.moq || 1));
        if (state.customer) {
          const result = await saveCartQuantity(variantId, quantity);
          if (!result.ok) { showToast(result.error || "Cart update failed"); render(); return; }
          await loadCustomerCart();
        } else {
          item.quantity = quantity;
          persistCart();
        }
        render();
      };
    });
    document.querySelectorAll("[data-remove-cart]").forEach((el) => {
      el.onclick = async () => {
        const variantId = el.getAttribute("data-remove-cart");
        if (state.customer) {
          if (!(await removeCustomerCartItem(variantId))) { showToast("Cart removal failed"); return; }
          await loadCustomerCart();
        } else {
          state.guestCart = state.guestCart.filter((i) => i.variantId !== variantId);
          persistCart();
        }
        render();
      };
    });

    const csBtn = document.getElementById("checkout-signin-btn");
    if (csBtn) csBtn.onclick = () => { state.pendingAuthReturnToCheckout = true; openAuthModal("login"); };
    const aoa = document.getElementById("account-open-auth");
    if (aoa) aoa.onclick = () => openAuthModal("login");

    const poBtn = document.getElementById("place-order-btn");
    if (poBtn) poBtn.onclick = async () => {
      const items = state.guestCart.map((i) => ({ variantId: i.variantId, quantity: i.quantity }));
      const res = await api("/api/orders", { method: "POST", body: { items, shipping: state.draftCheckout } });
      if (!res.data || !res.data.ok) { showToast(res.data.error || "Order failed"); return; }
      state.guestCart = [];
      persistCart();
      await loadAccountData();
      showToast(`Order ${res.data.order.orderNumber} created`);
      state.page = "account";
      render();
    };

    const lo = document.getElementById("btn-logout");
    if (lo) lo.onclick = async () => {
      await api("/api/auth/logout", { method: "POST" });
      state.customer = null; state.csrfToken = null; state.orders = []; state.addresses = []; state.payments = []; state.adminOverview = null;
      // Never show the previous customer's server cart after logout.
      state.guestCart = JSON.parse(localStorage.getItem("aw_guest_cart") || "[]");
      render();
    };

    const pf = document.getElementById("profile-form");
    if (pf) pf.onsubmit = async (e) => {
      e.preventDefault();
      const body = Object.fromEntries(new FormData(pf).entries());
      const res = await api("/api/auth/profile", { method: "POST", body });
      if (res.data.ok) { state.customer = res.data.customer; showToast(t().save); render(); }
      else showToast(res.data.error || "Error");
    };

    const bcp = document.getElementById("btn-change-pwd");
    if (bcp) bcp.onclick = () => openChangePasswordModal();
    const baa = document.getElementById("btn-add-addr");
    if (baa) baa.onclick = () => openAddAddressModal();

    document.querySelectorAll("[data-pay-order]").forEach((btn) => {
      btn.onclick = () => openSandboxPaymentModal(btn.getAttribute("data-pay-order"));
    });

    document.querySelectorAll("[data-del-addr]").forEach((btn) => {
      btn.onclick = async () => {
        await api(`/api/addresses/${btn.getAttribute("data-del-addr")}`, { method: "DELETE" });
        await loadAccountData(); render();
      };
    });

    const rfqForm = document.getElementById("rfq-form");
    if (rfqForm) rfqForm.onsubmit = async (e) => {
      e.preventDefault();
      if (!state.customer) { openAuthModal("login"); return; }
      const body = Object.fromEntries(new FormData(rfqForm).entries());
      const res = await api("/api/quotations", { method: "POST", body });
      showToast(res.data.ok ? `RFQ ${res.data.quotation.quoteNumber}` : res.data.error);
    };

    const asf = document.getElementById("admin-settings-form");
    if (asf) asf.onsubmit = async (e) => {
      e.preventDefault();
      const body = Object.fromEntries(new FormData(asf).entries());
      body.taxPercent = Number(body.taxPercent || 0);
      body.flatShippingIrt = Number(body.flatShippingIrt || 0);
      const res = await api("/api/admin/settings", { method: "POST", body });
      if (res.data.ok) { state.settings = res.data.settings; showToast("Settings saved"); render(); }
      else showToast(res.data.error);
    };

    const apf = document.getElementById("admin-product-form");
    if (apf) apf.onsubmit = async (e) => {
      e.preventDefault();
      const fd = new FormData(apf);
      const body = Object.fromEntries(fd.entries());
      body.fusibleLink = fd.get("fusibleLink") === "on";
      const res = await api("/api/admin/products", { method: "POST", body });
      if (res.data.ok) { await loadStorefront(); showToast("Product added"); render(); }
      else showToast(res.data.error);
    };

    document.querySelectorAll(".admin-order-form").forEach((form) => {
      form.onsubmit = async (e) => {
        e.preventDefault();
        const body = Object.fromEntries(new FormData(form).entries());
        body.orderId = form.getAttribute("data-oid");
        const res = await api("/api/admin/orders/status", { method: "POST", body });
        if (res.data.ok) { await loadAccountData(); showToast("Order updated"); render(); }
        else showToast(res.data.error);
      };
    });

    document.querySelectorAll(".admin-provider-form").forEach((form) => {
      form.onsubmit = async (e) => {
        e.preventDefault();
        const fd = new FormData(form);
        const body = Object.fromEntries(fd.entries());
        body.enabled = fd.get("enabled") === "on";
        body.environment = "SANDBOX";
        const res = await api("/api/admin/payment-providers", { method: "POST", body });
        if (res.data.ok) { await loadAccountData(); showToast("Provider saved"); render(); }
        else showToast(res.data.error);
      };
    });
  }

  function render() {
    applyDirection();
    renderHeader();
    const root = document.getElementById("app-root");
    if (state.page === "home") root.innerHTML = renderHome();
    else if (state.page === "catalog") root.innerHTML = renderCatalog();
    else if (state.page === "vehicles") root.innerHTML = renderVehicles();
    else if (state.page === "rfq") root.innerHTML = renderRfq();
    else if (state.page === "cart") root.innerHTML = renderCart();
    else if (state.page === "account") root.innerHTML = renderAccount();
    else if (state.page === "admin") root.innerHTML = renderAdmin();
    renderFooter();
    bindGlobalClicks();
    bindPageEvents();
  }

  async function init() {
    await Promise.all([loadStorefront(), loadSession()]);
    render();
  }

  init();
})();

"use strict";

const STANDARD_CATEGORIES = [
  { id: "cat_electrical_wires", slug: "automotive-electrical-wires", nameFa: "سیم‌های برق خودرو", nameEn: "Automotive Electrical Wires", sortOrder: 1, fusibleLinkCategory: false, image: "/assets/images/hero-wire.jpg" },
  { id: "cat_power_cables", slug: "automotive-power-cables", nameFa: "کابل‌های قدرت خودرو", nameEn: "Automotive Power Cables", sortOrder: 2, fusibleLinkCategory: false, image: "/assets/images/battery-cable.jpg" },
  { id: "cat_battery_cables", slug: "battery-cables", nameFa: "کابل‌های باتری", nameEn: "Battery Cables", sortOrder: 3, fusibleLinkCategory: false, image: "/assets/images/battery-cable.jpg" },
  { id: "cat_starter_alternator", slug: "starter-alternator-cables", nameFa: "کابل‌های استارت و دینام", nameEn: "Starter and Alternator Cables", sortOrder: 4, fusibleLinkCategory: false, image: "/assets/images/battery-cable.jpg" },
  { id: "cat_ground_wires", slug: "ground-earthing-wires", nameFa: "سیم‌های اتصال بدنه و ارت", nameEn: "Ground and Earthing Wires", sortOrder: 5, fusibleLinkCategory: false, image: "/assets/images/battery-cable.jpg" },
  { id: "cat_fuse_wire", slug: "automotive-fusible-link-wires", nameFa: "سیم فیوز خودرو (Fusible Link)", nameEn: "Automotive Fusible Link Wires", sortOrder: 6, fusibleLinkCategory: true, image: "/assets/images/fuse-wire.jpg" },
  { id: "cat_wiring_harnesses", slug: "automotive-wiring-harnesses", nameFa: "دسته سیم خودرو", nameEn: "Automotive Wiring Harnesses", sortOrder: 7, fusibleLinkCategory: false, image: "/assets/images/harness.jpg" },
  { id: "cat_engine_harnesses", slug: "engine-wiring-harnesses", nameFa: "دسته سیم موتور", nameEn: "Engine Wiring Harnesses", sortOrder: 8, fusibleLinkCategory: false, image: "/assets/images/harness.jpg" },
  { id: "cat_dashboard_harnesses", slug: "dashboard-wiring-harnesses", nameFa: "دسته سیم داشبورد", nameEn: "Dashboard Wiring Harnesses", sortOrder: 9, fusibleLinkCategory: false, image: "/assets/images/harness.jpg" },
  { id: "cat_body_harnesses", slug: "body-wiring-harnesses", nameFa: "دسته سیم بدنه", nameEn: "Body Wiring Harnesses", sortOrder: 10, fusibleLinkCategory: false, image: "/assets/images/harness.jpg" },
  { id: "cat_door_harnesses", slug: "door-wiring-harnesses", nameFa: "دسته سیم درب", nameEn: "Door Wiring Harnesses", sortOrder: 11, fusibleLinkCategory: false, image: "/assets/images/harness.jpg" },
  { id: "cat_lighting_harnesses", slug: "lighting-wiring-harnesses", nameFa: "دسته سیم روشنایی", nameEn: "Lighting Wiring Harnesses", sortOrder: 12, fusibleLinkCategory: false, image: "/assets/images/harness.jpg" },
  { id: "cat_heavy_vehicle", slug: "heavy-vehicle-wiring", nameFa: "سیم‌کشی خودروهای سنگین", nameEn: "Heavy Vehicle Wiring", sortOrder: 13, fusibleLinkCategory: false, image: "/assets/images/battery-cable.jpg" },
  { id: "cat_commercial_cables", slug: "commercial-vehicle-cables", nameFa: "کابل‌های خودروهای تجاری", nameEn: "Commercial Vehicle Cables", sortOrder: 14, fusibleLinkCategory: false, image: "/assets/images/battery-cable.jpg" },
  { id: "cat_ev_hybrid", slug: "ev-hybrid-wiring", nameFa: "سیم‌کشی خودروهای برقی و هیبریدی", nameEn: "Electric Vehicle and Hybrid Wiring", sortOrder: 15, fusibleLinkCategory: false, image: "/assets/images/hero-wire.jpg" },
  { id: "cat_connectors", slug: "automotive-connectors", nameFa: "کانکتورهای خودرو", nameEn: "Automotive Connectors", sortOrder: 16, fusibleLinkCategory: false, image: "/assets/images/harness.jpg" },
  { id: "cat_terminals", slug: "electrical-terminals", nameFa: "ترمینال‌ها و سرسیم‌های برقی", nameEn: "Electrical Terminals", sortOrder: 17, fusibleLinkCategory: false, image: "/assets/images/battery-cable.jpg" },
  { id: "cat_protection_tubes", slug: "cable-protection-corrugated-tubes", nameFa: "محافظ کابل و لوله خرطومی", nameEn: "Cable Protection & Corrugated Tubes", sortOrder: 18, fusibleLinkCategory: false, image: "/assets/images/harness.jpg" },
  { id: "cat_accessories", slug: "electrical-installation-accessories", nameFa: "لوازم نصب و تجهیزات برق خودرو", nameEn: "Electrical Installation Accessories", sortOrder: 19, fusibleLinkCategory: false, image: "/assets/images/fuse-wire.jpg" },
];

const DEFAULT_SETTINGS = {
  storeNameFa: "فروشگاه تخصصی سیم و کابل خودرو",
  storeNameEn: "Automotive Wire & Cable Supply",
  taglineFa: "تأمین بین‌المللی سیم، کابل، دسته سیم، سیم فیوز و کانکتور خودرو",
  taglineEn: "International automotive electrical wire, cable & harness supply",
  logoVariant: "HORIZONTAL",
  customLogoUrl: "",
  defaultLanguage: "FA",
  businessCountry: "Iran",
  baseCurrency: "IRT",
  taxPercent: 0,
  flatShippingIrt: 0,
  freeShippingThresholdIrt: 0,
  supportEmail: "",
  supportPhone: "",
  aboutFa: "محتوای درباره ما از پنل مدیریت قابل تنظیم است.",
  aboutEn: "Configure About Us copy from the Administration Panel.",
  shippingPolicyFa: "شرایط ارسال و مرجوعی از پنل مدیریت قابل تنظیم است.",
  shippingPolicyEn: "Configure Shipping & Returns policy from the Administration Panel.",
  privacyPolicyFa: "اطلاعات مشتری با استانداردهای امنیتی ایزوله نگهداری می‌شود. کد ملی دریافت نمی‌شود.",
  privacyPolicyEn: "Customer records are strictly isolated. No national ID is collected.",
  termsFa: "قوانین و مقررات از پنل مدیریت قابل تنظیم است.",
  termsEn: "Configure Terms & Conditions from the Administration Panel.",
};

const DEFAULT_CURRENCIES = [
  { code: "IRT", nameFa: "تومان ایران", nameEn: "Iranian Toman", symbol: "تومان", irtPerUnit: 1, decimals: 0, baseCurrency: true, visible: true },
  { code: "USD", nameFa: "دلار آمریکا (نمایشی)", nameEn: "US Dollar (Display Only)", symbol: "$", irtPerUnit: 60000, decimals: 2, baseCurrency: false, visible: true },
  { code: "EUR", nameFa: "یورو (نمایشی)", nameEn: "Euro (Display Only)", symbol: "€", irtPerUnit: 65000, decimals: 2, baseCurrency: false, visible: true },
];

const DEFAULT_PAYMENT_PROVIDERS = [
  {
    providerKey: "sandbox_irt",
    displayNameFa: "درگاه آزمایشی ایران (Sandbox)",
    displayNameEn: "Iranian Sandbox Gateway",
    merchantIdRef: "ENV:SANDBOX_MERCHANT_ID",
    secretEnvVarName: "PSP_MERCHANT_SECRET",
    callbackUrl: "/api/payments/sandbox/callback",
    environment: "SANDBOX",
    currencyUnit: "IRR",
    irtMultiplier: 10,
    minAmountProviderUnit: 10000,
    maxAmountProviderUnit: 500000000,
    enabled: true,
    verifiedForProduction: false,
  },
];

function createWebStoreState() {
  return {
    settings: { ...DEFAULT_SETTINGS },
    categories: STANDARD_CATEGORIES.map((c) => ({ ...c })),
    manufacturers: [],
    products: [], // Intentionally empty — zero fabricated inventory
    vehicles: [],
    compatibilities: [],
    currencies: DEFAULT_CURRENCIES.map((c) => ({ ...c })),
    paymentProviders: DEFAULT_PAYMENT_PROVIDERS.map((p) => ({ ...p })),
    payments: [],
    paymentEvents: [],
    refunds: [],
    quotations: [],
    carts: {},
    wishlists: {},
  };
}

module.exports = {
  STANDARD_CATEGORIES,
  DEFAULT_SETTINGS,
  DEFAULT_CURRENCIES,
  createWebStoreState,
};

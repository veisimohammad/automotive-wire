# Android ↔ Backend API Migration Contract

Status: active migration on `backend-foundation`.
The web signed-in cart now uses the shared backend cart API; Android remains Firebase-backed and is not yet migrated or production-ready.

## Architecture rules

- The Node.js backend is the single authentication authority for Android and web.
- Customer identity is the backend `customerId`, not a Firebase UID.
- Android must not initialize Firebase Auth or Firestore as a fallback.
- Public storefront reads may work without login. Customer and admin operations require the backend session.
- The backend currently issues an HttpOnly `aw_session` cookie and a CSRF token. Android must retain the session cookie securely and send `X-CSRF-Token` on mutations.
- Never store passwords, OTP codes, session cookies, PSP secrets, or raw payment credentials in logs or ordinary preferences.
- Keep payment in sandbox until an authorized Iranian PSP account and production callback configuration are explicitly supplied.
- Do not seed invented product inventory. The current backend product list is intentionally empty.

## Routes currently implemented in backend/server.js

| Method | Route | Access | Purpose |
|---|---|---|---|
| GET | `/api/storefront` | Public | Settings, categories, manufacturers, products, vehicles, compatibility, currencies, order statuses, enabled sandbox providers |
| POST | `/api/auth/register` | Public | Create registration request and issue mobile OTP |
| POST | `/api/auth/verify-otp` | Public | Verify registration OTP and create session |
| POST | `/api/auth/login` | Public | Mobile + password login |
| POST | `/api/auth/forgot-password` | Public | Request password-reset OTP |
| POST | `/api/auth/reset-password` | Public | Verify reset OTP and change password |
| GET | `/api/auth/me` | Session | Restore current customer profile and CSRF token |
| POST | `/api/auth/profile` | Session + CSRF | Update customer profile |
| POST | `/api/auth/logout` | Session + CSRF | Revoke current session |
| POST | `/api/auth/change-password` | Session + CSRF | Change password |
| GET | `/api/addresses` | Session | List current customer's addresses |
| POST | `/api/addresses` | Session + CSRF | Save an address |
| DELETE | `/api/addresses/:id` | Session + CSRF | Delete an address |
| GET | `/api/cart` | Session | List current customer cart |
| POST | `/api/cart` | Session + CSRF | Add or replace a cart variant; backend validates price, MOQ and stock |
| DELETE | `/api/cart/:variantId` | Session + CSRF | Remove a cart variant |
| GET | `/api/wishlist` | Session | List current customer wishlist |
| POST | `/api/wishlist` | Session + CSRF | Add an existing active product to wishlist |
| DELETE | `/api/wishlist/:productId` | Session + CSRF | Remove a product from wishlist |
| POST | `/api/quotations` | Session + CSRF | Submit an RFQ |
| GET | `/api/quotations` | Session | List current customer's RFQs; admin sees all |
| GET | `/api/orders` | Session | List current customer's orders and payments |
| POST | `/api/orders` | Session + CSRF | Create order; backend calculates totals and uses idempotency key |
| GET | `/api/orders/:id` | Session | Read an owned order |
| POST | `/api/payments/sandbox/initiate` | Session + CSRF | Create sandbox payment |
| POST | `/api/payments/sandbox/verify` | Session + CSRF | Verify sandbox payment |
| GET | `/api/admin/overview` | Admin session | Admin overview |
| POST | `/api/admin/settings` | Admin session + CSRF | Update store settings |
| POST | `/api/admin/products` | Admin session + CSRF | Backend's current product mutation route |
| POST | `/api/admin/orders/status` | Admin session + CSRF | Change order status |
| POST | `/api/admin/payment-providers` | Admin session + CSRF | Update payment-provider configuration |

## Android migration inventory

| Android area | Current dependency | Backend coverage | Migration decision |
|---|---|---|---|
| `MainActivity.kt` | Firebase Auth state + Firestore construction | Auth client exists; storefront route exists | Replace Firebase entry point only after repositories are backend-backed; restore session through `GET /api/auth/me` |
| `CustomerAuthBackend.kt` | Direct HTTP auth client | Register/login/OTP/reset/logout calls exist | Extend with session restore, profile retrieval, secure cookie persistence, and consistent CSRF handling |
| `CatalogRepository.kt` | Firestore realtime collections and admin CRUD | Only public storefront aggregate and limited admin routes exist | Add typed DTO parsing and a backend-backed refresh/StateFlow layer; implement missing admin endpoints before enabling those controls |
| `CustomerRepository.kt` | Firestore profile, cart, wishlist, addresses, orders, history, RFQs | Profile, addresses, RFQs, and basic orders exist; cart/wishlist backend APIs now exist but Android does not call them | Migrate each customer feature to backend APIs; keep Firestore code until equivalent coverage and tests exist |
| `PaymentRepository.kt` | Firestore payment records, events, refunds, transactional checkout | Sandbox initiate/verify and customer order/payment list exist; refund and full admin payment/event feeds are absent | Rebuild around backend order + sandbox payment lifecycle; keep refund/admin features disabled until endpoints exist |
| `Models.kt` | Firebase `Timestamp`, `DocumentId`, Firestore annotations | JSON API uses ordinary JSON timestamps and identifiers | Remove Firebase model annotations only alongside explicit DTO/date conversion tests |
| `AppViewModel.kt` | Firestore exception handling and Firebase-backed repositories | No drop-in replacement yet | Replace Firebase-specific error handling with typed HTTP/API errors during repository migration |

## Required backend work before enabling all Android features

1. Customer cart and wishlist APIs: implemented with session enforcement, per-customer isolation, CSRF protection, backend-owned prices, MOQ and stock validation. The web signed-in cart now loads, updates, removes and merges guest cart lines through `/api/cart`; guest-only carts remain in localStorage. Android still needs migration to these routes.
2. Customer order history: endpoint and response contract for status history.
3. RFQ administration: admin list/detail/update routes and safe status transitions.
4. Catalog administration: category, manufacturer, variant, vehicle, compatibility and currency CRUD; audit log reads/writes. The current single products route is not a full replacement for Firestore CRUD.
5. Payment administration: payment/event/refund list routes and refund lifecycle. No live refund or PSP integration is implied.
6. Contract tests: request validation, auth/role enforcement, CSRF, ownership isolation, pagination, and JSON date/number formats.

## Session and transport requirements

- Android auth now supports an injected `SecureSessionStore`; `AndroidKeystoreSessionStore` encrypts the cookie and CSRF token with AES-GCM using a non-exportable Android Keystore key. SharedPreferences contains ciphertext only.
- `CustomerAuthBackendClient` now exposes session restoration (`GET /api/auth/me`) and authenticated GET/POST/DELETE transport helpers. HTTP 401 clears the stored session.
- The secure store is wired into `MainActivity`'s auth client, but automatic session restoration is not yet connected to app identity because the app shell and repositories still use Firebase. Do not treat this as a completed auth migration.
- On startup, restore the cookie and call `GET /api/auth/me`; clear local session state on 401 or explicit logout.
- The backend currently sets `HttpOnly; SameSite=Lax` cookies. Production must use HTTPS and Secure cookies.
- Restrict configured base URLs to trusted HTTPS endpoints for production. Local cleartext endpoints must remain development-only.
- The backend currently has in-memory rate-limiter buckets; persistent snapshot storage does not make those limits distributed or multi-instance safe.

## Safe implementation order

1. Add backend contract tests and missing customer cart/wishlist/history/RFQ routes.
2. Shared Android auth transport and Keystore-encrypted session persistence: foundation implemented; app-level session restoration and repository adoption remain.
3. Migrate public catalog reads and verify storefront renders with an empty product catalog.
4. Migrate customer profile, addresses, cart, wishlist, RFQ and order flows.
5. Migrate sandbox payment flow and verify idempotency/stock handling.
6. Migrate admin features only after their corresponding backend routes and role tests exist.
7. Remove Firebase dependencies and Firebase configuration only after a repository-wide search confirms no remaining runtime references.
8. Build and test the APK; then perform real-device smoke tests against a deployed HTTPS backend.

## Current release blockers

- Backend deployment URL and production host are not configured.
- Real SMS delivery provider is not configured; registration/reset OTP cannot be treated as production-ready.
- Production database is not configured. The JSON snapshot is an interim single-process persistence layer, not a production multi-instance database.
- Real Iranian PSP is not connected; payment remains sandbox.
- Android still uses Firebase Auth/Firestore in its app entry point and repositories; the current `MainActivity` still blocks startup when Firebase is not configured. The new secure backend session store does not yet replace Firebase identity or repository dependencies. Do not remove that guard until a backend-only app entry point and backend-backed repositories are in place.
- Web guest cart is still localStorage by design before sign-in; signed-in customer cart is backend-backed.
- The empty catalog is intentional until real product data is supplied.

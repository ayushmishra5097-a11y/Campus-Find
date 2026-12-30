# CampusFind — Codebase & Live Application Audit Report

**Audit Date:** 2026-12-30  
**Runtime Audited:** Oracle JDK `26.0.2` (zero-dependency pure Core Java using `com.sun.net.httpserver.HttpServer`, custom `SimpleJson`, and atomic JSON file persistence — **not** Spring Boot / Maven / Gradle / SQL).  
**Live URL Audited:** `http://localhost:8080`  
**Existing Persisted Data Verified (Preserved, NOT Deleted):**
- `data/users.json`: **3** users (`USR-1000` Admin, `USR-1001` Demo Student, `USR-1011` real registered student `Ayush Kumar Mishra` with uploaded ID photo `/uploads/7eb3fbfe9aa640dd87b72b3e02293ca0.png`)
- `data/items.json`: **6** items (`LST-101`, `FND-102`, `FND-103`, `LST-104`, `FND-105`, `FND-106`)
- `data/claims.json`: **1** claim (`CLM-501` on `FND-103`)

> **Important Architectural Note:** Because the existing application is already cleanly built in **pure Core Java** (zero external dependencies) with all features working locally, we preserved that architecture rather than rewriting it in Spring Boot. Production interfaces (`StorageService`, `EmailService`, `Repository<T>`) are introduced so cloud services (PostgreSQL/JDBC, Cloudflare R2, HTTPS transactional email) plug in cleanly without changing business logic.

---

## Findings Summary (Actual Verified Issues)

### 1. Security & Privacy (High Priority)
| # | File | Actual Finding | Resolution |
|---|---|---|---|
| S1 | `src/com/campusfind/util/SecurityUtil.java` | Hardcoded `DEMO_ADMIN_PASSKEY = "admin123"` and static salt compiled into source code. | Remove hardcoded admin passkey fallback; rely strictly on hashed `ADMIN` user accounts (seeded only in `dev` mode or via env vars `ADMIN_EMAIL` / `ADMIN_PASSWORD` in `prod`). |
| S2 | `src/com/campusfind/service/AuthService.java` | Demo accounts (`student@campus.edu` / `admin@campus.edu`) and `demoOtp` returned unconditionally regardless of environment. | Gate demo seeding and `demoOtp` behind `APP_ENV=dev` (`AppConfig`). In `prod`, require real HTTPS email provider or explicit admin env vars. |
| S3 | `src/com/campusfind/model/LostItem.java` | `toPublicMap()` called `super.toPublicMap(true)`, exposing reporter email & phone number to every logged-in student even before any contact/match. | Change to `super.toPublicMap(includePrivateContact)` so personal contact stays hidden until ownership/match/claim authorization. |
| S4 | `src/com/campusfind/server/StaticFileHandler.java` | `/uploads/*` served **all** files publicly without auth — exposing student ID card photos and private ownership proof photos to anyone with the filename. | Split uploads into public item photos (`/media/items/*`) vs. **authorized private files** (`/api/files/private/{name}` requiring owner or `ADMIN` auth!). Block direct public serving of ID cards and proof evidence. |
| S5 | `src/com/campusfind/service/ImageStorageService.java` | Validated only Base64 Data URL prefix and MIME text, not real file magic bytes (allows disguised non-image payloads). | Add binary **magic-byte verification** for PNG, JPEG, GIF, and WebP plus filename sanitization. |
| S6 | `src/com/campusfind/service/AuthService.java` | No login rate limiting, no OTP retry lockout, and no session cookie security flags (`HttpOnly`, `SameSite`, `Secure`). | Add sliding-window login rate limiter (per email/IP), OTP max-attempt lockout (5 tries), and optional `HttpOnly; SameSite=Lax; Secure` cookies alongside Bearer tokens. |
| S7 | `src/com/campusfind/server/ApiHandler.java` | Missing security headers (`X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`, `X-Robots-Tag: noindex` on `/api/*`) and Origin/CSRF validation for cookie-authenticated mutations. | Add standard security headers on every response and Origin validation on state-changing requests. |
| S8 | `src/com/campusfind/model/Item.java` | Password hashing uses fast single-round SHA-256 instead of adaptive password hashing (or PBKDF2 in pure JDK). | Upgrade new passwords to JDK built-in **`PBKDF2WithHmacSHA256`** (120,000 iterations) while staying backward-compatible with existing SHA-256 hashes in `data/users.json` (auto-upgraded on next login!). |

### 2. Workflows & Usability (High Priority)
| # | File | Actual Finding | Resolution |
|---|---|---|---|
| U1 | `public/index.html` | Dashboard organized into `Browse Items`, `Smart Matches`, `My Activity`, `Admin Review` rather than the simpler 4-section student flow (`Home`, `Browse Items`, `My Reports`, `Profile`) + notifications bell. | Reorganize dashboard around **Home**, **Browse Items**, **My Reports**, and **Profile** (+ **Notifications** panel & **Admin** tab only for admins). Keep Smart Matches accessible right inside Home & Browse Items. |
| U2 | `public/index.html` | Found item form forced a `verificationQuestion` upfront; lacked expandable Optional section (`brand`, `color`, `privateDetails`), `datalist` suggestions, and clear inline validation preserving entered text. | Keep only 5 required fields (Item name, Category, Campus location, Date defaulted to today, Short description) + optional photo, and move Brand, Colour, Verification Question, Pickup Spot, Reward, and Private Identifying Details into an expandable `<details>` **Optional Details** section. |
| U3 | `src/com/campusfind/service/ClaimService.java` | Missing: (a) duplicate active claim prevention, (b) `REQUEST_INFO` status ("request more evidence"), (c) **two-step handover confirmation code** (items were marked `RETURNED` immediately on approve before physical handover). | Add `MORE_INFO_REQUESTED` & `AWAITING_HANDOVER` states, 6-digit handover confirmation code generated on approval (must be confirmed before item becomes `RETURNED`), and duplicate active claim check. |
| U4 | `src/com/campusfind/model/User.java` | Email verification immediately granted full student verification with no separate college ID approval status. | Separate `emailVerified` from `identityStatus` (`PENDING_REVIEW`, `VERIFIED`, `REJECTED`), auto-verifying institutional emails matching configured domains (e.g., `.edu`, `.ac.in`) or allowing Admin approval for personal emails with ID proof. |
| U5 | Missing modules | No Notifications system, no Report Abuse flow, no Privacy Policy page/modal, and no `/health` endpoint. | Add `Notification`, `AbuseReport`, Privacy Policy modal, Report Abuse modal/button, and lightweight `GET /health` endpoint returning `{"status":"ok"}`. |

### 3. Code Quality, Performance & Database Readiness (Medium Priority)
| # | File | Actual Finding | Resolution |
|---|---|---|---|
| C1 | `FileUserRepository`, `FileItemRepository`, `FileClaimRepository` | Atomic disk-write (`persistToDisk`) and `extractNumericSuffix` logic duplicated 3 times verbatim. | Extract shared `JsonFileStore` utility for atomic temp-file writes and ID suffix parsing. |
| C2 | `src/com/campusfind/server/ApiHandler.java` | `GET /api/items` returned all items unpaginated with no sorting parameter. | Add `page`, `size`, `sort` (`newest` / `oldest` / `date_desc` / `date_asc`), returning `{ items, page, size, total, totalPages }`. |
| C3 | `src/com/campusfind/service/ClaimService.java` | `getClaimsOnItemsOwnedBy()` called `itemRepo.findById()` per claim inside a stream filter (N+1 pattern). | Pre-build a `Set<String>` of owned item IDs in one pass (`O(N + M)`). |
| C4 | `src/com/campusfind/model/Item.java` | Unused legacy fields `passkeyHash`/`passkeySalt` remained from v1. | Remove dead `SecurityUtil.isAdminPasskey()` usage and leave backward-compatible parsing only if legacy records have those keys. |
| C5 | `public/index.html` | Two `<main>` landmark elements existed in DOM simultaneously (one hidden). | Use a single `<main>` wrapper containing `<section id="landingView">` and `<section id="appView">`. |
| C6 | `public/styles.css` | Desktop-only horizontal tabs overflow on small screens without a dedicated mobile navigation bar. | Add responsive mobile bottom navigation bar (`Home`, `Browse`, `Reports`, `Profile`) + touch-friendly tap targets (≥44px) for Android/iPhone. |
| C7 | Deployment files | Missing `Dockerfile`, `.dockerignore`, `.gitignore`, `.env.example`, `application-dev.properties`, `application-prod.properties`, and `docs/` directory. | Create all deployment configs (`0.0.0.0` + `$PORT`), env loader (`AppConfig`), and all 15 academic docs in `docs/`. |
| C8 | `public/robots.txt`, `sitemap.xml`, `index.html` | Hardcoded `http://localhost:8080` URLs for SEO metadata. | Dynamically inject `PUBLIC_BASE_URL` on serve (or document cleanly) and add `X-Robots-Tag: noindex, nofollow` on `/api/*` and private uploads. |
| C9 | `src/com/campusfind/service/AuthService.java` | Sessions lived only in RAM (wiped on server restart). | Persist active sessions optionally in `data/sessions.json` in local/file mode so restarts keep users logged in, while expiring stale sessions automatically. |
| C10 | `src/com/campusfind/server/StaticFileHandler.java` | Static assets read from disk on every request with no `Cache-Control` headers. | Add lightweight in-memory cache headers (`Cache-Control: public, max-age=3600` for CSS/JS/SVGs in prod, `no-cache` for HTML) and gzip compression for text responses in `ApiHandler`/`StaticFileHandler`. |

---

## Verified Existing Strengths (Preserved)
- Zero external dependencies — compiles cleanly with `javac` on JDK 26.0.2 in <2 seconds.
- Clean layered package separation (`model`, `exception`, `repository`, `service`, `server`, `util`).
- Polymorphic OOP hierarchy (`abstract class Item` → `LostItem` / `FoundItem`).
- Generic `Repository<T>` interface enabling drop-in replacement with PostgreSQL/JDBC later.
- Working Smart Matching algorithm (`MatchingService`) with category, location, and keyword intersection.
- Real image upload decoding and disk storage (`ImageStorageService`).
- Atomic file writes preventing JSON corruption on crash.

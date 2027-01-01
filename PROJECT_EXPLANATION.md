# CampusFind Project Explanation

## 1. Overview

CampusFind is a single-process web application for campus lost-and-found reports. Its backend is written in Core Java and uses the JDK's embedded HTTP server. The browser UI is plain HTML, CSS, and JavaScript. The same Java process serves both the static frontend and the JSON API.

The application separates HTTP routing, business rules, domain data, persistence, and external services. It does not use Spring, JPA/Hibernate, or a frontend framework.

## 2. Architecture

```text
Browser: public/index.html + styles.css + app.js
                 |
                 | HTTP: static files and /api/* JSON requests
                 v
CampusFindServer (JDK HttpServer + fixed request thread pool)
        |                              |
        | static contexts              | API context
        v                              v
StaticFileHandler                  ApiHandler
                                       |
                   +-------------------+-------------------+
                   v                   v                   v
             AuthService          ItemService          ClaimService
                   |                   |                   |
                   +--------- MatchingService,             |
                             NotificationService,           |
                             AbuseReportService              |
                                       |
                                       v
                    File*Repository + JsonFileStore
                            |                 |
                     local JSON files   PostgresJsonStore
                                               |
                                     Neon PostgreSQL (JDBC)

Image flow: StorageService -> local files or Cloudinary for public
listing photos; private identity/claim evidence is handled through
authorized routes and the PostgreSQL private-image table.
```

### Request and data flow

1. `public/app.js` handles forms, navigation, rendering, and `fetch()` calls to the same-origin `/api/...` endpoints.
2. `CampusFindServer` dispatches the request to `ApiHandler`. Static pages and media use separate contexts and `StaticFileHandler`.
3. `ApiHandler` reads JSON and query parameters, extracts the session from the `cf_session` cookie (or a supported Bearer header), checks authorization, and calls the relevant service.
4. A service validates input and applies business rules, then calls the relevant repository or storage/email interface.
5. A file repository holds records in a concurrent in-memory map and persists JSON snapshots through `JsonFileStore`.
6. With `DATABASE_URL` configured, `JsonFileStore` uses `PostgresJsonStore` to read/write the named JSONB snapshot in PostgreSQL and also maintains local JSON files for fallback. The adapter creates its runtime snapshot table as needed.
7. The service returns a domain object or result map. `ApiHandler` serializes JSON through `SimpleJson`; the browser updates the visible page.

## 3. Application startup from `Main.java`

`src/com/campusfind/Main.java` is the entry point:

1. `AppConfig.load()` reads application configuration.
2. In production, `Main` requires a non-empty `DATABASE_URL` and calls `PostgresJsonStore.testConnection()` before starting. The separate `--migrate-data` mode checks database connectivity, verifies the five record collections, and migrates legacy private images; it is not the normal server start command.
3. `Main` constructs `FileUserRepository`, `FileItemRepository`, `FileClaimRepository`, `FileNotificationRepository`, and `FileAbuseReportRepository` using files under `DATA_DIR`.
4. Seed records are loaded only when `AppConfig.shouldSeedDemoData()` allows it.
5. `Main` chooses `CloudinaryStorageService` or `LocalStorageService`, and `HttpsEmailService` or `DevEmailService`, from configuration.
6. It creates the business services, passes them to `CampusFindServer`, and starts the server.
7. A JVM shutdown hook calls `CampusFindServer.stop()` to stop the HTTP server and executor.

This is manual dependency wiring: constructors receive the dependencies they need; there is no dependency-injection framework.

## 4. Folders and file responsibilities

| Path | Responsibility |
|---|---|
| `src/com/campusfind/Main.java` | Application entry point, dependency wiring, production database preflight, and migration verification. |
| `src/com/campusfind/config/` | `AppConfig` reads environment/property settings and exposes typed values such as port, storage provider, and environment flags. |
| `src/com/campusfind/model/` | User, item, claim, notification, report, match-result domain objects, and status/category/location enums. |
| `src/com/campusfind/repository/` | Generic CRUD contract and five concrete JSON-backed repositories. |
| `src/com/campusfind/service/` | Authentication, item, claim, notification, abuse-report, matching, email, and image-storage rules/adapters. |
| `src/com/campusfind/server/` | JDK HTTP server setup, API routing, authentication checks, and static-file handling. |
| `src/com/campusfind/exception/` | Domain exceptions carrying HTTP status codes. |
| `src/com/campusfind/util/` | JSON serialization, file/SQL persistence, password/token utilities, and development seed data. |
| `public/` | `index.html`, `styles.css`, `app.js`, and static public assets such as `robots.txt` and `sitemap.xml`. |
| `db/schema.sql` | Relational domain schema and indexes; see the runtime-persistence distinction in `DATABASE_SCHEMA.md`. |
| `test/` | Standalone regression test entry point and PostgreSQL connection-string parsing checks. |
| `data/`, `uploads/` | Local runtime paths, not application source. These directories and records must not be committed. |

## 5. Important Java classes and methods

### Entry point, configuration, and HTTP server

- **`Main`** — `main(String[])` validates production database configuration, constructs repositories/services, and starts the server. `verifyDataMigration(AppConfig)` checks the five JSON collections. `migrateLegacyPrivateImages(...)` transfers supported private images and verifies the stored bytes.
- **`AppConfig`** — `load()` builds configuration; `get`, `getInt`, and `getBool` provide typed settings. `getEnv`, `isProd`, `getHost`, `getPort`, `getThreadPoolSize`, `getDataDir`, `getUploadsDir`, and provider getters expose the settings used by the application. `shouldSeedDemoData`, `allowDemoOtp`, and `isCookieSecure` gate development/production behavior.
- **`CampusFindServer`** — constructor creates `HttpServer`, a fixed thread pool, and contexts for health, API, frontend, and media. `start()` begins listening; `stop()` shuts down server resources.
- **`ApiHandler`** — `handle(HttpExchange)` routes API requests. Route groups cover metadata/statistics; authentication and profile; items/search; claims; notifications; matches/activity; private files; and admin student, claim, and abuse-report review. `extractSessionToken`, cookie helpers, and response helpers support authentication and JSON responses.
- **`StaticFileHandler`** — `handle(HttpExchange)` resolves and serves files beneath its configured root, applies MIME/cache/security headers, and supports the configured SPA fallback.

### Services

- **`AuthService`** — `sendEmailOtp`, `verifyEmailOtp`, and `registerStudent` implement registration verification. `login`, `logout`, `getUserFromToken`, `requireUser`, and `requireAdmin` implement sessions and role checks. `updateProfile`, student-list/review methods, and `countRegisteredStudents` support profile and administration.
- **`ItemService`** — `createItem` and `updateItem` validate and persist reports; `searchItemsPaginated` filters, sorts, and paginates results; `getById`, `deleteItem`, `findByOwner`, and `getStats` support item views and dashboards. `isOwnerOrAdmin` and `verifyAuthorized` enforce ownership rules at the service layer.
- **`MatchingService`** — `findTopMatches` compares open lost and found items; `findMatchesForItem` returns up to five suggestions for one item. Its private scoring method assigns category, location, and keyword points.
- **`ClaimService`** — `submitClaim` and `addMoreEvidence` record claims; `reviewClaim` handles request-more-information, approval, and rejection; `confirmHandover` verifies the handover code and completes the return. Query methods scope claims to an item, claimant, owner, or admin. `canUserAccessPrivateFile` checks access to private evidence.
- **`NotificationService`** — creates notifications, lists them for a user, counts unread entries, and marks one or all as read.
- **`AbuseReportService`** — submits reports against items, lists reports for review, and changes their status.
- **`StorageService`** — interface for public listing images, private evidence, path privacy checks, and local-file resolution. `LocalStorageService` writes local files; `CloudinaryStorageService` integrates public item-photo uploads with Cloudinary and handles private-image storage paths.
- **`EmailService`** — interface implemented by `DevEmailService` and `HttpsEmailService` for OTP and notification email behavior.
- **`ImageStorageService`** — local data-URL image helper; the main startup wiring selects the `StorageService` implementations above.

### Repositories, models, and utilities

- **`Repository<T>`** — generic `save`, `findById`, `findAll`, and `deleteById` contract. `FileUserRepository`, `FileItemRepository`, `FileClaimRepository`, `FileNotificationRepository`, and `FileAbuseReportRepository` implement persistence and add lookups such as find-by-email, find-by-owner, or find-by-item.
- **Domain models** — `User`, abstract `Item`, `LostItem`, `FoundItem`, `Claim`, `Notification`, `AbuseReport`, and `MatchSuggestion`. Public/storage map methods separate browser-facing data from persisted data where implemented. `LostItem` and `FoundItem` override type/date behavior and provide their own type-specific fields.
- **Enums** — `CampusLocation`, `ItemCategory`, `ItemStatus`, `ClaimStatus`, and `IdentityStatus` convert string values to controlled domain values and supply labels or state behavior.
- **Exceptions** — `CampusFindException` carries a status code; `ValidationException`, `UnauthorizedException`, `ItemNotFoundException`, and `InvalidClaimException` specialize application errors.
- **`JsonFileStore`** — `readOrEmpty`, `writeListAtomic`, and `writeObjectAtomic` bridge repository JSON and local files. Writes use a temporary file and atomic replacement where supported.
- **`PostgresJsonStore`** — `toJdbcUrl`, `testConnection`, `ensureSchema`, `read`, `write`, and `writeIfAbsent` implement JDBC connection setup and JSONB snapshot persistence. Private-image methods read/write `BYTEA`.
- **`SimpleJson`** — parsing/stringifying helpers used for request and stored JSON.
- **`SecurityUtil`** — salts, session tokens, numeric codes, password hashing/verification, and legacy-hash detection.
- **`SeedDataLoader`** — development-only seed-data entry point.

Getter/setter methods on domain objects are omitted from this list; they expose the corresponding model fields.

## 6. Frontend and API

`public/index.html` contains the page structure and forms. `public/styles.css` controls layout, responsive behavior, and hidden/loading states. `public/app.js` binds events and calls the API.

Representative browser functions include `apiFetch`, `restoreSession`, `performLogin`, `sendOtp`, `verifyOtp`, `completeRegistration`, `logout`, `loadItems`, `loadMatches`, `loadMyActivity`, `submitReport`, and profile/admin/claim renderers. The browser uses same-origin requests; session authentication is primarily carried in an HttpOnly `cf_session` cookie. The backend also accepts a Bearer token for supported clients.

The API groups implemented in `ApiHandler` include:

- `/api/meta` and `/api/stats`
- `/api/auth/send-otp`, `/api/auth/verify-otp`, `/api/auth/register`, `/api/auth/login`, `/api/auth/logout`, and `/api/auth/me`
- `/api/profile`, `/api/items`, `/api/items/{id}`, item claims and abuse-report actions
- `/api/claims/...` claim evidence/review/handover actions
- `/api/notifications`, `/api/matches`, and `/api/my/activity`
- `/api/admin/...` review operations and `/api/files/private/...` authorized file access

The server validates authenticated access to protected operations; hiding a page section in JavaScript is not the authorization boundary.

## 7. Persistence, SQL, and images

The concrete repositories keep their domain records in memory and use `JsonFileStore` to read/write JSON. If `DATABASE_URL` is set, the helper mirrors each named collection as a JSONB value in the runtime-created `campusfind_json_store` table. It uses JDBC `PreparedStatement`s and an `ON CONFLICT` upsert. If PostgreSQL is unavailable during an individual file-store operation, the helper logs a warning and can use local JSON; production startup still performs a database connectivity preflight.

`db/schema.sql` separately defines normalized tables for the domain. The current repository adapter does not issue ordinary record CRUD against those normalized `users`, `items`, `claims`, `notifications`, or `abuse_reports` tables. That distinction and the exact columns/constraints are documented in [DATABASE_SCHEMA.md](DATABASE_SCHEMA.md).

Public item photos are handled by the configured storage provider (Cloudinary in the Render configuration). Private identity/claim images are not public media: access is checked through the application, and production stores their bytes in PostgreSQL `BYTEA`.

## 8. Security and concurrency concepts

- Passwords are stored as PBKDF2-HMAC-SHA256 hashes with random salts; legacy SHA-256 hashes are recognized and upgraded on successful login.
- Session tokens are random, expire, and are persisted for restoration. Browser cookies are HttpOnly and SameSite=Lax; Secure is controlled by production configuration.
- Role and ownership checks are performed in Java services/API routes. Private-image routes also check the caller's access.
- The HTTP server uses a fixed executor. Repository mutations use synchronization and concurrent maps for shared in-memory state.
- The PostgreSQL adapter uses parameterized SQL for values, and the static file handler restricts requests to its configured static roots.

## 9. Build and tests

`pom.xml` targets Java 21 and declares PostgreSQL JDBC 42.7.4. `Dockerfile` builds the application with Maven and runs it on Eclipse Temurin 21. On Windows, `run.bat` compiles and starts the local development server; `run-tests.bat` runs the standalone assertion suite. The suite covers password behavior, item matching, JSON round-tripping, image validation, PostgreSQL URL normalization, and static asset delivery. It does not require production credentials or connect to a live Neon database.

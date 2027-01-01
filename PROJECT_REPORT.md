# CampusFind Project Report

## Title

**CampusFind: A Core Java Campus Lost-and-Found Web Application**

## Abstract

CampusFind is a web application for managing lost and found property reports within a college community. Students can report an item, search reports, receive rule-based match suggestions, submit ownership claims, and follow notifications. An item owner or administrator reviews claims, with a separate handover confirmation step before an item is marked returned. Administrative tools support student identity review and abuse-report moderation.

The application uses a Core Java backend with the JDK embedded HTTP server and a plain HTML, CSS, and JavaScript frontend. Its code is divided into server handlers, services, repositories, domain models, and utilities. The project keeps JSON-file persistence for local development and provides a JDBC adapter that stores collection snapshots as JSONB in PostgreSQL. Private image bytes are stored separately; public listing images use the configured image-storage provider. The project is packaged as one Docker web service.

## 1. Introduction

Lost property is common in colleges, where students use shared classrooms, libraries, labs, cafeterias, and outdoor areas. A report that is easy to publish and search can help reconnect an item with its owner. CampusFind provides a single interface for item reports and a claim process that keeps ownership evidence private until it is reviewed.

The application is intended for a campus community rather than a general public marketplace. It includes student account flows, item ownership, claim review, notifications, and administrative review. The live application URL is documented in `README.md`.

## 2. Problem statement

Informal lost-and-found processes can make reports difficult to locate, compare, and track. A finder may not know who to contact, and an item description alone may not prove ownership. CampusFind addresses these issues with searchable reports, possible-match suggestions, private claim evidence, role-checked review, and a handover confirmation stage.

## 3. Objectives

1. Provide a browser interface for lost and found reports.
2. Let students filter and search item listings.
3. Rank possible lost/found pairs using understandable criteria.
4. Support an evidence-based claim and review workflow.
5. Separate public listing data from private user and claim information.
6. Keep application rules in Core Java services and expose them through an HTTP API.
7. Support local JSON persistence and production PostgreSQL connectivity.
8. Package the frontend and backend together for deployment.

## 4. Scope

The current application includes registration/login, profile handling, item reporting and search, match suggestions, claims, notifications, student identity review, abuse reports, and static website delivery. It is a single Java application with browser-based pages.

It does not implement a machine-learning recommender, a distributed service architecture, an ORM, real-time WebSocket notifications, or row-by-row relational persistence for all domain entities. These are not claimed as current features.

## 5. Methodology

The implementation follows a layered approach:

1. **Configuration:** `AppConfig` reads environment/property settings.
2. **Domain modeling:** model classes represent users, items, claims, reports, and states.
3. **Persistence:** concrete repositories provide record access, with JSON file storage and an optional PostgreSQL snapshot adapter.
4. **Business services:** services validate requests and implement authentication, search, matching, claims, notifications, and moderation.
5. **HTTP/API:** the JDK server routes static files and JSON API requests to the appropriate handlers.
6. **Browser interface:** vanilla JavaScript sends same-origin requests and updates the page.
7. **Verification:** standalone Java regression checks cover important utilities, business rules, URL parsing, image validation, and static asset behavior.
8. **Packaging:** the Docker build compiles and packages the application for a single web service.

## 6. Architecture

```mermaid
flowchart TD
    Browser[Browser: HTML, CSS, JavaScript]
    Server[CampusFindServer: JDK HttpServer]
    Static[StaticFileHandler]
    API[ApiHandler]
    Services[Auth, Item, Claim, Match, Notification, Abuse services]
    Repos[File repositories]
    JSON[JsonFileStore]
    PG[PostgresJsonStore: JDBC / JSONB snapshots]
    Local[Local JSON files]
    Images[StorageService]
    Cloud[Cloudinary public photos]
    Private[PostgreSQL private image bytes]

    Browser --> Server
    Server --> Static
    Server --> API
    API --> Services
    Services --> Repos
    Repos --> JSON
    JSON --> Local
    JSON --> PG
    Services --> Images
    Images --> Cloud
    Images --> Private
```

`Main.main()` is the composition point. It loads configuration, checks the database in production, constructs repositories and services, selects storage/email implementations, and starts the server. `CampusFindServer` uses a fixed request executor. `ApiHandler` performs request routing and calls services; `StaticFileHandler` serves the website.

## 7. Implementation

### 7.1 Frontend

`public/index.html` defines the UI structure and forms. `public/styles.css` provides layout, responsive styling, and component visibility states. `public/app.js` binds events, restores the session, submits forms, requests listings and activity, and renders matches, claims, notifications, and admin views.

### 7.2 Backend

The backend uses packages under `src/com/campusfind/`:

- `server` contains the HTTP server and handlers.
- `service` contains domain operations and storage/email adapters.
- `repository` contains the generic repository contract and JSON-backed repositories.
- `model` contains domain classes and enums.
- `config` contains environment/property access.
- `exception` contains application errors mapped to HTTP status codes.
- `util` contains JSON, file/JDBC persistence, security, and seed helpers.

The project demonstrates abstraction through interfaces, inheritance through `Item` subclasses, and manual dependency wiring through constructors. It uses collection types and Java streams for lookup, filtering, sorting, and matching.

### 7.3 Matching algorithm

`MatchingService` compares active lost and found reports. A candidate receives 35 points for the same category, 25 for the same campus location, and up to 40 for shared meaningful words drawn from title, description, and location detail. The service removes short and generic tokens, uses set intersection, and sorts suggestions by descending score. It is a deterministic rule-based algorithm, not machine learning.

### 7.4 Claim workflow

An authenticated student submits a claim and evidence. The owner or an administrator can request more information, approve, or reject it. Approval creates a handover code and leaves the item in the awaiting-handover state. On confirmation, the service verifies the code, marks the claim complete, rejects other active claims on that item, and marks the item returned.

### 7.5 Database and files

The relational DDL in `db/schema.sql` describes users, items, claims, notifications, abuse reports, private images, their foreign keys, and indexes. The active `File*Repository`/`PostgresJsonStore` path stores named JSON collection snapshots in a runtime-created JSONB table called `campusfind_json_store`; it does not use ordinary row-level CRUD against the five normalized domain tables. Private image bytes use a separate PostgreSQL `BYTEA` table. This distinction is explained in `DATABASE_SCHEMA.md`.

Locally, JSON data is read and written under the configured data directory. `JsonFileStore` writes through a temporary file and uses atomic replacement when supported. Public listing photos use the configured `StorageService`; in the Render configuration this is Cloudinary. Private evidence is accessed through server-side authorization checks.

## 8. Security and privacy

- Passwords use salted PBKDF2-HMAC-SHA256; the code can recognize and upgrade legacy password hashes after a successful login.
- OTP and session values are generated through `SecureRandom` and have expiry/attempt checks.
- Session identity is checked in backend routes. Admin actions use `requireAdmin`; ownership and private-file access are also checked in Java.
- Public model responses are created separately from storage maps where the model provides both forms.
- Private image endpoints do not treat private proof as public static media.
- Database values are bound using JDBC prepared statements; production configuration is supplied through environment settings, not documentation or source control.

## 9. Database design summary

The normalized domain schema uses primary keys on each entity table, unique email and roll-number constraints for users, foreign keys from claims to items/users, notifications to users, and abuse reports to items/users. It defines indexes for common item, claim, and notification lookups.

The runtime JSONB table has one row per named collection, keyed by `store_key`, with a `JSONB` payload and update timestamp. The private-image table stores an image key, content type, bytes, and update timestamp. See `DATABASE_SCHEMA.md` for every column, constraint, relationship, index, and SQL operation.

## 10. Testing and verification

The Windows test entry point is `run-tests.bat`. It compiles the source and tests, then runs `com.campusfind.CampusFindTestMain`. Current checks cover:

- password hash behavior;
- lost/found matching;
- JSON serialization round-trip;
- image content validation;
- PostgreSQL connection-string normalization using test values; and
- static asset delivery/version expectations.

The PostgreSQL URL parsing helper also has focused checks in `test/com/campusfind/util/PostgresJsonStoreParsingTest.java`. These checks do not contact a production database. The suite is not a substitute for live email-provider verification, full browser end-to-end testing, load testing, or a usability study.

## 11. Deployment

The existing `Dockerfile` uses a Maven build stage with Eclipse Temurin 21, copies compiled application classes, dependencies, and public assets into a Java 21 runtime image, and starts `com.campusfind.Main`. `render.yaml` configures one Docker web service, its health endpoint, environment-variable names, and automatic deployment behavior.

Production configuration is external to source control. It includes database, email, administrator, and image-storage settings. The frontend and backend are packaged and served by the same application service.

## 12. Limitations

1. Collection snapshots are written as whole JSONB documents rather than normalized row-level updates. Large collections and concurrent multi-instance writes may need a transactional repository design.
2. The supplied test runner is a standalone assertion suite, not a complete browser automation or production load-test framework.
3. Live email delivery depends on an external provider and its configuration.
4. Public image uploads depend on the configured image service; local paths are not a durable public-storage substitute for a production deployment.
5. The matching algorithm uses fixed weights and token overlap. It may miss semantic similarity, spelling variations, or ambiguous descriptions.
6. The current schema file and snapshot-backed repository path have different persistence shapes; maintainers should keep that distinction explicit when changing database behavior.

## 13. Future scope

- Replace snapshot persistence with tested relational repositories and transactions while preserving existing records.
- Add end-to-end browser tests for registration, reporting, claims, and authorization.
- Add audit history for administrator review decisions.
- Improve matching with normalized text, configurable synonym handling, and measured evaluation data.
- Add operational monitoring for email/image/database integrations without exposing personal data.

## 14. Conclusion

CampusFind combines a Core Java HTTP backend with a lightweight browser frontend to manage a campus lost-and-found workflow. Its layered design separates request handling, domain services, repositories, and provider interfaces. The project demonstrates Java OOP, collections, file I/O, JDBC, security utilities, and concurrent request handling while keeping the deployment as one web service. The principal technical tradeoff is the current JSONB snapshot persistence approach, which is simple to operate but may need replacement as data volume or concurrency grows.

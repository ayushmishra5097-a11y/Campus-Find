# CampusFind Project Explanation

CampusFind is a college lost-and-found application built with Core Java's embedded HTTP server and a vanilla HTML/CSS/JavaScript frontend. It has no Spring framework. The same Java process serves the browser assets and REST API.

## Application structure

```text
Browser
  -> CampusFindServer
       -> StaticFileHandler (HTML, CSS, JS, SEO files, public images)
       -> ApiHandler (HTTP routes and JSON)
            -> AuthService, ItemService, ClaimService, MatchingService, ...
                 -> File*Repository
                      -> JsonFileStore -> local JSON and optional PostgreSQL
                 -> StorageService -> local files or Cloudinary + PostgreSQL
```

- `Main` loads configuration, constructs repositories and services, then starts the HTTP server.
- `AppConfig` reads environment variables such as `APP_ENV`, `PORT`, `DATABASE_URL`, and storage settings.
- `CampusFindServer` registers routes and uses a fixed `ExecutorService` to handle requests concurrently.
- `ApiHandler` validates requests, applies authorization and origin checks, and serializes responses with `SimpleJson`.
- `StaticFileHandler` serves the frontend, SEO files, and public item images with security and cache headers.

## Java classes and OOP

- `Item` is an abstract class. `LostItem` and `FoundItem` inherit its common fields and implement type-specific behavior.
- `User`, `Item`, and `Claim` encapsulate data; their public-map methods control what is returned to the browser.
- `Repository<T>` is a generic CRUD interface implemented by the file repositories.
- `StorageService` is an interface. `LocalStorageService` stores validated images on disk; `CloudinaryStorageService` stores public listing photos in Cloudinary and private evidence in PostgreSQL.
- `AuthService`, `ItemService`, `ClaimService`, and `MatchingService` keep business rules separate from HTTP routing.
- Enums such as `ItemCategory`, `ItemStatus`, `ClaimStatus`, and `CampusLocation` constrain valid values.

## Registration, security, and claims

Registration requires an email OTP, then saves the student profile. Development OTPs are available locally; production signup requires a configured live email API. New passwords use PBKDF2-HMAC-SHA256 with a random 16-byte salt and 120,000 iterations. Existing legacy SHA-256 passwords are upgraded after a successful login. Sessions use random 32-byte tokens; the browser receives an HttpOnly cookie, marked Secure in production.

Students can report lost and found items, search listings, and submit ownership proof. The owner or an administrator reviews a claim. Approval creates a handover code; the item becomes returned only after the authorized owner confirms the physical handover.

## Algorithms and data structures

`MatchingService` compares each open lost report with open found reports. It adds 35 points for the same category, 25 for the same campus location, and up to 40 for shared meaningful words, then sorts by score. `ItemService.searchItemsPaginated` applies type/status/category/location and keyword filters, sorts results, and caps page size at 50.

Repositories use `ConcurrentHashMap` for in-memory lookups, `AtomicInteger` for generated IDs, and synchronized atomic JSON-file replacement. Services use lists, sets, maps, streams, and domain exceptions.

## JDBC and persistence

`PostgresJsonStore` parses the Neon URL, creates a PostgreSQL JDBC connection with the credentials passed separately, and requires TLS. It stores repository snapshots as JSONB in `campusfind_json_store` using prepared statements and `ON CONFLICT` upserts. Private image bytes are stored in `campusfind_private_images` as BYTEA. Private images are served only after the API authorization check. Local JSON remains the file-backed option and fallback.

In production, `Main` requires `DATABASE_URL` and runs a `SELECT 1` connectivity check before starting the server. The previous Neon migration is complete; the migration command is not part of normal application startup.

## Running and deployment

`run-tests.bat` compiles the Java source and runs the project's assertions. Render uses the existing Dockerfile to build the Java 21 application and start one web service on Render's `PORT`. `render.yaml` selects the free plan and prompts for environment values. Production also needs the Neon URL, admin credentials, live email settings, and Cloudinary credentials for public image uploads. Do not commit credentials, local `data/`, or uploaded files.

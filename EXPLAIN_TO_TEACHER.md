# CampusFind — Teacher Presentation Notes

## Short introduction

CampusFind is a college lost-and-found web application. Its backend is Core Java using the JDK `HttpServer`; its frontend is plain HTML, CSS, and JavaScript. It does not use Spring Boot. Students can register, report lost or found items, search listings, and submit ownership claims.

## Execution flow

1. `Main.main()` loads `AppConfig`, creates the file repositories and services, and starts `CampusFindServer`.
2. `CampusFindServer` routes `/api/*` requests to `ApiHandler` and static files to `StaticFileHandler`.
3. `ApiHandler` parses JSON, checks the session and authorization, and calls the appropriate service.
4. Services apply business rules and save through repository or storage interfaces.
5. `JsonFileStore` persists repository snapshots locally and, when `DATABASE_URL` is configured, through `PostgresJsonStore`.

In production, `Main` requires `DATABASE_URL` and tests the PostgreSQL connection before opening the HTTP server.

## Classes and object-oriented concepts

- **Abstraction:** `Item` is abstract; `LostItem` and `FoundItem` supply their own item type and date label.
- **Encapsulation:** models keep fields private. `User.toPublicMap()` omits password hash and salt.
- **Inheritance and polymorphism:** lost and found reports share `Item` fields but serialize type-specific details differently.
- **Interface and generics:** `Repository<T>` defines common CRUD operations. `StorageService` allows local or deployment storage without changing item and claim business rules.
- **Dependency injection:** `Main` constructs the repositories and services and passes their dependencies through constructors.
- **Collections and concurrency:** repositories use `ConcurrentHashMap`; IDs use `AtomicInteger`; API data uses `Map` and `List`; stream operations filter and sort results.
- **Enums and exceptions:** enums constrain item/category/status values; domain exceptions become appropriate HTTP error responses.

## Algorithms and data structures

`MatchingService` compares open lost and found reports. Matching category adds 35 points, matching campus location adds 25, and shared meaningful keywords add up to 40. It sorts matches by score.

`ItemService.searchItemsPaginated()` filters by item type, status, category, location, and keyword, sorts the results, then returns one page with a maximum size of 50.

## JDBC, SQL, and images

`PostgresJsonStore` uses the PostgreSQL JDBC driver and prepared statements. Repository data is stored as JSONB in `campusfind_json_store`; `ON CONFLICT` updates an existing snapshot instead of duplicating it. Private image bytes use the `BYTEA` column in `campusfind_private_images`. The API checks authorization before serving private evidence.

`LocalStorageService` validates Base64 image uploads, checks file signatures and the 5 MB limit, and separates public photos from private evidence. In deployment mode, `CloudinaryStorageService` sends public listing photos to Cloudinary and keeps private evidence in PostgreSQL.

## Security and application behavior

- Registration uses a time-limited OTP. Development can show a demo OTP; production signup requires a live email provider.
- New passwords use PBKDF2-HMAC-SHA256 with a random salt. Legacy password hashes are upgraded at login.
- Browser sessions use an HttpOnly cookie; production cookies also use Secure. API routes enforce student/admin permissions and same-origin checks for cookie-authenticated changes.
- Claim review and item handover are separate: a reviewer approves proof first, then an authorized owner confirms the handover code.

## Demonstration outline

1. Open `http://localhost:8080` and show the landing page and live item summary.
2. In development, register a test student using the displayed OTP, then log in and log out.
3. Report a found item with a photo; search for it and show a matching lost/found report.
4. Log in as a different student and submit an ownership claim.
5. Review the claim as the item owner or administrator and explain the separate handover confirmation step.

For production, Render runs the existing Docker image as one free web service. Neon provides PostgreSQL persistence; production email and Cloudinary credentials must be configured before signup and public photo uploads can work. The completed Neon migration should not be run again.

# Project Explanation

CampusFind is a Core Java college Lost and Found application. It uses the JDK's built-in `HttpServer`, a vanilla JavaScript/HTML/CSS frontend, and atomic JSON repositories. The browser and REST API are deployed on one origin.

## Architecture

Browser -> `ApiHandler` / `StaticFileHandler` -> services -> repository -> JSON files and optional Neon PostgreSQL snapshot storage.

- `Main.java` wires repositories, services, email, storage, and HTTP server.
- `ApiHandler` handles HTTP methods and JSON responses.
- `StaticFileHandler` serves the frontend and public item images.
- Services implement authentication, matching, claims, items, notifications, abuse reports, and uploads.
- Repository classes implement `Repository<T>` and use atomic file writes.

## Important Java concepts

The app demonstrates classes, encapsulation, inheritance, polymorphism, interfaces, generics, enums, collections, streams, exceptions, cryptography, multithreading, dependency injection, and immutable/session data records.

`Item` is abstract. `LostItem` and `FoundItem` implement polymorphic type and date behavior.

## Authentication

Registration requires OTP verification. Passwords use PBKDF2WithHmacSHA256 with random salts. Sessions are random 32-byte tokens persisted in `data/sessions.json`. Bearer tokens and HttpOnly SameSite cookies are supported.

## Item matching

`MatchingService` assigns 35 points for category, 25 for location, and up to 40 for shared meaningful title/description/location keywords. The final score is capped at 100.

## Claim workflow

1. Claimant submits proof.
2. Finder/admin approves, rejects, or requests more evidence.
3. Approval creates a six-digit handover code.
4. Finder enters the code after physical handover.
5. Claim is approved and item becomes returned.

## Database behavior

The default storage is the existing JSON files. When `DATABASE_URL` points to Neon/PostgreSQL, `JsonFileStore` mirrors JSON snapshots into `campusfind_json_store` and can read them back. The included `db/schema.sql` documents normalized target tables and indexes.

In the production `cloudinary` storage mode, public item photos are sent to Cloudinary with a signed upload request. Private ID and claim evidence is stored in the `campusfind_private_images` PostgreSQL table and is fetched only through the authenticated private-file route.

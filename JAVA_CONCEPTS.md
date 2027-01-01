# Java Concepts in CampusFind

This guide describes concepts visible in the current source, not a list of Java features that could be added later. Paths are relative to the project root.

## 1. Packages and classes

The code is organized under the `com.campusfind` package:

- `config` — application configuration
- `model` — domain objects and enums
- `repository` — record lookup and persistence
- `service` — application rules and integrations
- `server` — HTTP request handling
- `exception` — application-specific errors
- `util` — JSON, persistence, and security helpers

For example, `src/com/campusfind/service/ItemService.java` declares `com.campusfind.service.ItemService`. A class groups related state and behavior; objects are created with `new` and passed to collaborators.

## 2. Encapsulation

Domain objects such as `User`, `Item`, and `Claim` hold their fields privately and expose methods such as getters, setters, and map-conversion methods. The conversion methods are important because a public response should not be identical to a stored record: `toPublicMap()` and `toStorageMap()` let the model choose which data is exposed or persisted.

Example locations:

- `src/com/campusfind/model/User.java`
- `src/com/campusfind/model/Item.java`
- `src/com/campusfind/model/Claim.java`

Services also keep collaborators in private fields rather than exposing their internal wiring.

## 3. Abstraction and inheritance

`Item` is an abstract class in `src/com/campusfind/model/Item.java`. It represents data common to both report types and declares type-specific behavior:

```java
public abstract class Item {
    public abstract String getItemType();
    public abstract String getDateLabel();
}
```

`LostItem` and `FoundItem` extend `Item` and provide their own type-specific behavior and fields. Code such as `ItemService` can work with an `Item` reference without duplicating all common listing logic.

## 4. Interfaces and polymorphism

`Repository<T>` (`src/com/campusfind/repository/Repository.java`) describes generic CRUD operations. The five `File*Repository` classes implement it for users, items, claims, notifications, and abuse reports.

`StorageService` and `EmailService` are service interfaces. `Main` selects concrete implementations based on configuration:

```java
StorageService storageService = "cloudinary".equals(config.getStorageProvider())
        ? new CloudinaryStorageService(config)
        : new LocalStorageService(config.getUploadsDir());
```

This is runtime polymorphism: code receives a `StorageService` reference and calls the selected implementation through the common contract. The same pattern is used to select the email implementation.

One implementation detail: although `Repository<T>` exists, current business services are wired to concrete `File*Repository` types. The interface is implemented by those repositories, but the services are not all injected solely against the interface.

## 5. Constructors and dependency wiring

Constructors initialize service dependencies and configuration. `Main.main()` creates repositories, then services, then passes those objects into `CampusFindServer`. This is manual dependency injection using constructors; no dependency-injection framework performs the wiring.

`AuthService`, for example, receives `AppConfig`, a user repository, storage, email, and notification services. Its methods can use those collaborators without constructing them internally.

## 6. Enums and records

Enums constrain domain values and provide conversion/display helpers:

- `ItemCategory`
- `ItemStatus`
- `ClaimStatus`
- `IdentityStatus`
- `CampusLocation`

`AuthService` also declares private Java `record` types for OTP and session entries. Those compact data carriers keep related values together.

## 7. Collections and generics

The source uses Java Collections Framework types in their concrete roles:

- `List` for query results and ordered collections.
- `Map` for JSON objects, profiles, counters, and lookup structures.
- `Set` and `HashSet` for keyword tokens and intersections in matching.
- `Deque` for recent login-failure tracking.
- `Optional<T>` for lookups that may have no result.
- `ConcurrentHashMap` for shared session/OTP and repository lookup state.
- `Repository<T>` and `Optional<T>` demonstrate generic types.

`MatchingService` builds token sets and intersects them; `AuthService` uses concurrent maps for in-memory OTP/session state. Repository methods return `Optional` for a missing ID instead of using a `null` return value.

## 8. Algorithms and Java streams

### Lost/found matching

`MatchingService` compares non-returned lost reports with non-returned found reports. A candidate receives:

- 35 points for the same category
- 25 points for the same campus location
- Up to 40 points for shared meaningful words

It lowercases and tokenizes title, description, and location detail; discards short and generic words; intersects the two `HashSet`s; and sorts candidates by descending score. The maximum is 100. This is a deterministic rules-based algorithm, not machine learning.

### Search and pagination

`ItemService.searchItemsPaginated()` filters by the requested report type, status, category, location, and search text; it sorts using a selected comparator, computes a page slice, and returns result metadata. Java streams are used for filtering, mapping, sorting, and collection.

## 9. Exception handling

`CampusFindException` extends `RuntimeException` and carries an HTTP status code. `ValidationException`, `UnauthorizedException`, `ItemNotFoundException`, and `InvalidClaimException` specialize application failures. `ApiHandler` converts application failures into HTTP responses instead of exposing arbitrary internal errors as normal results.

Utilities also handle expected I/O and SQL failures explicitly. For example, `JsonFileStore` reports failed PostgreSQL fallback writes and throws when local persistence cannot complete.

## 10. File handling and resource management

`JsonFileStore` uses Java NIO (`Path`, `Files`) to read and write UTF-8 JSON. For writes, it writes a sibling temporary file and moves it into place, requesting an atomic move when the filesystem supports one. This reduces the chance of leaving a partially written collection file.

`PostgresJsonStore` uses try-with-resources for JDBC connections, statements, and result sets. Resources are closed automatically when the block exits, including when an exception occurs. `Main` also uses try-with-resources while listing legacy image files.

## 11. JDBC and SQL

`PostgresJsonStore` converts the configured PostgreSQL URI into a JDBC URL, keeps username and password in connection properties, and connects through `DriverManager`. It uses `PreparedStatement` parameters for collection keys and JSON payloads, and PostgreSQL JSONB upserts for snapshots. It uses `BYTEA` for private image bytes and `SELECT 1` for the connectivity check.

The current Java repository adapter stores collection snapshots in `campusfind_json_store`; it does not use JDBC CRUD against each normalized table in `db/schema.sql`. See [DATABASE_SCHEMA.md](DATABASE_SCHEMA.md).

## 12. Multithreading and shared state

`CampusFindServer` creates a fixed-size executor for HTTP requests. Multiple requests can therefore be handled concurrently. Repository maps and authentication state use concurrent collections, and repository writes that update shared maps/files are synchronized where appropriate.

This is a threaded single-process server. The code does not implement a distributed job queue or a separate worker service.

## 13. Security-related Java APIs

`SecurityUtil` uses `SecureRandom` for random salts, session tokens, and numeric codes. New passwords are hashed with `PBKDF2WithHmacSHA256`; verification supports existing SHA-256 hashes so they can be upgraded after a successful login. `AuthService` applies expiration and attempt limits to OTP/session flows. `ApiHandler` and the services enforce session, role, ownership, and private-file access checks on the backend.

## 14. Concepts and technologies not implemented

The current source does **not** implement Spring, JPA/Hibernate, an ORM, a servlet container, a JavaScript framework, machine-learning matching, WebSockets, a message broker, or a microservice deployment. The matching algorithm uses fixed Java rules and token overlap. The application uses an embedded JDK HTTP server and a single service process.

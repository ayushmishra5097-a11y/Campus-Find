# CampusFind Viva Preparation

## Two-minute project introduction

Good morning. My project is CampusFind, a college lost-and-found application that helps students report missing or found property and follow ownership claims. A user can create a lost or found report, add a description and photo, search campus listings, and receive possible matches. A claimant can provide evidence, while the item owner or an administrator reviews the claim. The application uses a handover confirmation step before marking an item returned.

The backend is written in Core Java. It uses the JDK's embedded `HttpServer`, so the Java process serves both the website files and the JSON API. The frontend is HTML, CSS, and vanilla JavaScript. Java code is organized into models, repositories, services, server handlers, configuration, exceptions, and utilities.

For persistence, the application retains JSON-file repositories. When configured, the PostgreSQL JDBC adapter stores each collection snapshot as JSONB in Neon PostgreSQL. Private image evidence is stored separately as binary data, and public listing photos use the configured image-storage provider. The project also includes a relational schema file, which documents domain relationships; the active repository adapter currently uses the JSONB snapshot table rather than row-by-row CRUD against those relational tables.

The matching feature is a deterministic scoring algorithm: it awards points for matching category and campus location, then adds points for shared meaningful words. The project demonstrates object-oriented programming, interfaces, inheritance, collections, file I/O, JDBC, exception handling, and multithreaded request handling. It is built as one Docker web service and is deployed at the project URL in the README.

## 50 project-specific questions and answers

### Beginner

1. **What is CampusFind?**<br>
   It is a campus lost-and-found web application for reporting, searching, matching, and claiming lost or found items.

2. **What problem does it address?**<br>
   It provides one place for students to publish and search campus item reports instead of relying only on informal messages or notice boards.

3. **What technologies are used?**<br>
   Core Java, the JDK HTTP server, HTML, CSS, vanilla JavaScript, PostgreSQL JDBC, Neon, Cloudinary for configured public photos, Docker, and Render.

4. **Where does the frontend live?**<br>
   The static browser application is in `public/`; its main files are `index.html`, `styles.css`, and `app.js`.

5. **What is the backend entry point?**<br>
   `src/com/campusfind/Main.java`. Its `main()` method loads configuration, creates repositories and services, then starts the HTTP server.

6. **Does the project use Spring?**<br>
   No. It uses the JDK's embedded `com.sun.net.httpserver.HttpServer` and manually wires the application objects.

7. **What does `AppConfig` do?**<br>
   It reads environment/property settings and exposes typed values such as the environment, host, port, data directories, and provider choices.

8. **What is the difference between `ApiHandler` and `StaticFileHandler`?**<br>
   `ApiHandler` processes API routes and JSON. `StaticFileHandler` serves the website and other static files.

9. **How does the browser communicate with Java?**<br>
   `app.js` calls same-origin `/api/...` endpoints with `fetch()`. The Java handler processes each request and returns JSON.

10. **Where is the application health route?**<br>
    `CampusFindServer` registers `/health`, which returns a small JSON status response.<br>
    **Follow-up:** Does it return student data? **Answer:** No; the health response is designed not to include sensitive application data.

### Intermediate

11. **How is a session sent from the browser?**<br>
    The application uses the `cf_session` cookie. The cookie is HttpOnly and SameSite=Lax; Secure is controlled by configuration. The API also supports a Bearer token header for supported clients.

12. **Where are session checks performed?**<br>
    In backend code, principally through `AuthService` methods such as `getUserFromToken`, `requireUser`, and `requireAdmin`, called from API routes and services.

13. **How does student email verification work?**<br>
    `AuthService.sendEmailOtp()` creates a time-limited code and sends it through the selected `EmailService`; `verifyEmailOtp()` checks the code and attempt/expiry state.

14. **How are new passwords stored?**<br>
    `SecurityUtil` derives a PBKDF2-HMAC-SHA256 hash using a random salt. The application stores the hash and salt, not the submitted password.<br>
    **Follow-up:** Why use a salt? **Answer:** It makes identical passwords hash differently and prevents reuse of precomputed hash tables across users.

15. **What happens to accounts using the old hash format?**<br>
    `SecurityUtil.needsRehash()` identifies legacy SHA-256 hashes. After a successful login, `AuthService` can replace the old hash with the current PBKDF2 format.

16. **What are the main model classes?**<br>
    `User`, `Item`, `LostItem`, `FoundItem`, `Claim`, `Notification`, `AbuseReport`, and `MatchSuggestion`, plus enums describing states and categories.

17. **How does inheritance appear in the model?**<br>
    `LostItem` and `FoundItem` extend abstract `Item`; they share common report fields and implement type-specific behavior.

18. **What is an interface used for?**<br>
    `Repository<T>`, `StorageService`, and `EmailService` define operations that concrete classes implement.

19. **What does polymorphism do in the storage wiring?**<br>
    `Main` selects a local or Cloudinary `StorageService` implementation and stores it in a variable typed to the interface. Service code can call the contract without using a concrete class name.

20. **What does `Repository<T>` mean?**<br>
    It is a generic CRUD contract: `T` represents the stored domain type, such as `User` or `Item`.

21. **What collections are used?**<br>
    Lists hold result collections, maps hold JSON/key-value data, sets hold matching tokens, and concurrent maps hold shared in-memory state.

22. **Why does a lookup return `Optional<T>`?**<br>
    It explicitly represents that a lookup may have no result, which helps callers handle missing records without assuming a non-null value.

23. **How are local JSON writes protected from partial writes?**<br>
    `JsonFileStore` writes to a temporary file and then replaces the target, requesting an atomic move when supported by the filesystem.

24. **What does a file repository do?**<br>
    It provides domain lookups and CRUD operations, keeps records in memory, and persists the collection through `JsonFileStore`.

25. **How does Neon persistence work in the current code?**<br>
    `PostgresJsonStore` uses JDBC to store each collection snapshot as JSONB in `campusfind_json_store`.<br>
    **Follow-up:** Does each `User` become a row in the normalized `users` table through this adapter? **Answer:** No; the current adapter writes a JSONB collection snapshot. The relational tables are defined separately in `db/schema.sql`.

26. **Why use a `PreparedStatement`?**<br>
    It binds values separately from SQL text, which avoids building SQL by concatenating data and supports safe parameter handling.

27. **What does the database connectivity test do?**<br>
    It opens a JDBC connection and runs `SELECT 1` before production server startup or a migration check.

28. **What constraints are in `db/schema.sql`?**<br>
    It declares primary keys, unique email and roll-number constraints, not-null fields, defaults, foreign keys, and indexes.

29. **What is one foreign-key relationship?**<br>
    `claims.item_id` references `items.id`; deleting the item cascades to its claims according to the SQL DDL.

30. **What are the main indexes for?**<br>
    The SQL file indexes item status/category/location/owner, claim item/status, and notification user/read state to support common lookup patterns in the relational design.

### Advanced and code-based

31. **How does `MatchingService` score a pair?**<br>
    It adds 35 points for equal categories, 25 for equal campus locations, and up to 40 for shared meaningful tokens.<br>
    **Follow-up:** Is it AI or machine learning? **Answer:** No. It is a deterministic rules-based algorithm using tokenization and set intersection.

32. **How are matching tokens created?**<br>
    The service lowercases title, description, and location-detail text, splits on non-alphanumeric characters, drops short and generic words, and compares the resulting sets.

33. **How are match results ordered?**<br>
    The service sorts suggestions in descending score order. For an individual item, it filters to the opposite report type and limits the returned list to five.

34. **How does item search work?**<br>
    `ItemService.searchItemsPaginated()` applies requested type/status/category/location and text filters, sorts the results, then returns the requested page and metadata.

35. **What is the ownership-claim workflow?**<br>
    A student submits evidence; the owner or administrator reviews it. Approval creates a handover code, and `confirmHandover()` verifies that code before marking the item returned.

36. **Why is handover a separate step?**<br>
    Approval means the claim is accepted, but the code confirmation records the physical exchange before the report is marked returned.<br>
    **Follow-up:** What happens to other active claims on that item? **Answer:** The service rejects them when a handover is confirmed.

37. **How is private image access controlled?**<br>
    The private-file API checks the authenticated user and claim/item access before returning a file. Private image paths are not intended to be public listing media.

38. **What role does `toPublicMap()` play?**<br>
    It creates a browser-facing representation of a model. This allows public output to omit fields that belong only in stored records or private workflows.

39. **How does the application enforce administrator actions?**<br>
    `ApiHandler` calls `AuthService.requireAdmin()` for admin routes, so access is enforced by Java on the server and not only by hiding interface elements.

40. **What is the difference between `StorageService` implementations?**<br>
    `LocalStorageService` writes to local paths. `CloudinaryStorageService` integrates public item-photo uploads with Cloudinary and handles private-image storage paths using configured persistence.

41. **How are notifications used?**<br>
    `NotificationService` creates and retrieves user notifications, counts unread entries, and marks one or all as read. Other services call it when relevant events occur.

42. **How are exceptions converted into API errors?**<br>
    Domain exceptions derive from `CampusFindException`, which carries an HTTP status code. The API handler maps application failures to responses rather than treating them as successful results.

43. **How does the server handle concurrent requests?**<br>
    `CampusFindServer` uses a fixed executor. Concurrent collections and synchronized repository mutations protect shared in-process state.<br>
    **Follow-up:** Is that distributed locking? **Answer:** No. It coordinates work only inside this Java process.

44. **Why are enums useful here?**<br>
    Enums represent controlled values such as claim status, item status, category, and campus location, and provide conversion/display helpers.

45. **What does the migration mode do?**<br>
    `Main` recognizes `--migrate-data`, checks the database, verifies the five record collections, and copies/compares eligible legacy private-image bytes. It is separate from ordinary server startup.

46. **What does the regression suite test?**<br>
    `run-tests.bat` compiles the test sources and runs `CampusFindTestMain`, covering password behavior, matching, JSON round-trip, image validation, database URL normalization, and static asset delivery.

47. **What does the test suite not prove?**<br>
    It does not replace live Neon connectivity tests, full browser end-to-end testing, production email delivery checks, load testing, or user acceptance testing.

48. **How is the application packaged for deployment?**<br>
    The Dockerfile uses Maven and Eclipse Temurin 21, copies compiled classes, dependencies, and static assets into a runtime image, then starts `com.campusfind.Main`.

49. **What is a current architectural limitation?**<br>
    The active database adapter serializes entire collections as JSONB snapshots rather than doing normalized row-level CRUD. This is simpler but can become limiting for large collections and concurrent multi-instance writes.

50. **What is a reasonable future improvement?**<br>
    A focused next step could be replacing snapshot persistence with tested row-level repositories and transactions, while preserving the existing service contracts and migrated data.

## Five-minute live demonstration script

Use a prepared test environment and non-personal sample data. Do not display passwords, real student records, private evidence, or secret environment values. Avoid creating test records in production unless that is explicitly permitted.

| Time | Demonstration |
|---|---|
| 0:00–0:35 | Open the site, identify the lost-and-found purpose, and show that the landing page is responsive. Point out the public lost/found search entry points. |
| 0:35–1:10 | Sign in with an instructor-approved test account, or briefly show the registration and email-code steps using a test mailbox. Explain that production email settings are external configuration. |
| 1:10–2:00 | In a permitted test environment, create one sample lost or found report with a fictional title, category, location, and description. Show the optional image field without uploading private data. |
| 2:00–2:45 | Search using a category/location or keyword filter. Open a sample listing and explain the result details and public/private information boundary. |
| 2:45–3:35 | Show a possible match and explain category, location, and shared-word scoring. If test data is available, show the displayed suggestion rather than manufacturing production records. |
| 3:35–4:25 | Demonstrate a claim and explain that evidence is private and a claim is not complete until the handover step. If a second test account is available, show the owner/admin review screen. |
| 4:25–5:00 | Show notifications or activity, then summarize the backend flow: browser request → `ApiHandler` → service → repository/JDBC. Close with the database and storage distinction. |

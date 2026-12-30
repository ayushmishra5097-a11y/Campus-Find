# CampusFind — Complete Guide to Explain to Your Teacher (Viva Prep)

This guide explains **every layer, security feature, SEO piece, and Core Java concept** used in **CampusFind** so you can present confidently and answer every viva question.

---

## 1. One-Minute Elevator Pitch

> *"CampusFind is a **pure Core Java** college Lost & Found **website** built with **zero external frameworks** (no Spring Boot, no Maven, no external database). It runs on the built-in JDK `HttpServer` with a multithreaded `ExecutorService`. First-time visitors see a clean SEO-ready landing website; to report or claim any item, students must **register using Email OTP verification + college ID details** (name, registration number, branch, semester, college) or log in to an existing account. Once verified, they can report lost items, upload photos of found items with a hidden verification question, view automatic Lost ↔ Found matches, submit ownership proof claims, and approve/reject handovers safely with role-based access control."*

---

## 2. Layered Architecture

```
Browser (Landing Website + Login/OTP Modal + Student Dashboard)
         │  HTTP + JSON + Bearer Session Token
         ▼
┌────────────────────────────────────┐
│  server/                           │  CampusFindServer (HttpServer + Thread Pool of 10)
│  ApiHandler, StaticFileHandler     │  Routes /api/*, /uploads/*, SEO files & SPA
└────────────────┬───────────────────┘
                 ▼
┌────────────────────────────────────┐
│  service/                          │  AuthService (OTP + Sessions + RBAC)
│  (Business Logic Layer)            │  ItemService, ClaimService, MatchingService,
│                                    │  ImageStorageService
└────────────────┬───────────────────┘
                 ▼
┌────────────────────────────────────┐
│  repository/                       │  Repository<T> (Generic CRUD Interface)
│  (Data Access Layer)               │  FileUserRepository, FileItemRepository, FileClaimRepository
└────────────────┬───────────────────┘
                 ▼
   data/users.json, data/items.json, data/claims.json, uploads/*
```

---

## 3. Core Java Concepts Mapped to Exact Files

| Core Java Concept | Where It Lives | Simple Explanation |
|---|---|---|
| **Abstraction** | `model/Item.java` (`abstract class Item`) | Cannot create a raw `Item`; every report must be a `LostItem` or `FoundItem`. |
| **Encapsulation** | `model/User.java`, `Item.java`, `Claim.java` | Private fields with getters/setters. `User.toPublicMap()` **never** exposes `passwordHash` or `passwordSalt`. |
| **Inheritance & Polymorphism** | `LostItem extends Item`, `FoundItem extends Item` | Both override `getItemType()`, `getDateLabel()`, and `toPublicMap()`. Found items hide contact details until authorized or `RETURNED`. |
| **Interfaces & Generics** | `repository/Repository<T>` | Reusable CRUD contract implemented by `FileUserRepository`, `FileItemRepository`, and `FileClaimRepository`. |
| **Java Records** | `AuthService` (`OtpEntry`, `SessionEntry`) | Concise immutable data holders for expiring OTP codes and active login sessions. |
| **Regex Validation** | `AuthService.EMAIL_PATTERN` | Validates email format before generating OTPs or allowing registration/login. |
| **Cryptography & Security** | `util/SecurityUtil.java`, `AuthService.java` | `SecureRandom` generates 16-byte salts, 6-digit OTPs, and 32-byte Bearer session tokens. Passwords are hashed with `SHA-256` and compared in constant time via `MessageDigest.isEqual()`. |
| **Role-Based Access Control (RBAC)** | `User.role`, `AuthService.requireAdmin()`, `ItemService.verifyAuthorized()` | Unauthenticated calls return `401`. Only the item's owner or `ADMIN` can delete a post or approve/reject claims (`403` otherwise). |
| **Enums with Fields** | `ItemCategory`, `ItemStatus`, `ClaimStatus`, `CampusLocation` | Prevents invalid strings and provides human-readable display labels. |
| **Streams, Lambdas & Collections** | `ItemService`, `ClaimService`, `MatchingService` | `ConcurrentHashMap` (thread safety), `LinkedHashMap` (ordered JSON), `HashSet.retainAll()` (keyword matching), Streams for search/filtering/stats. |
| **Custom Exception Hierarchy** | `exception/CampusFindException` + subclasses | Maps domain errors directly to HTTP codes (`400`, `401`, `403`, `404`, `409`). |
| **Multithreading & Atomic File I/O** | `CampusFindServer`, `File*Repository` | 10-thread pool, `AtomicInteger` IDs (starting at `1010` for new users so demo accounts `USR-1000`/`USR-1001` are never overwritten!), `synchronized` writes via `.tmp` + atomic move. |
| **Base64 Image Storage** | `ImageStorageService.java` | Decodes browser Data URLs into `byte[]`, checks format (`jpg`, `png`, `webp`, `gif`) & 5 MB max, saves to `uploads/<uuid>.<ext>`. |
| **Zero-Dependency JSON** | `util/SimpleJson.java` | Pure Java recursive-descent JSON parser and pretty serializer. |
| **Built-in HTTP Server** | `CampusFindServer`, `ApiHandler`, `StaticFileHandler` | Serves REST API, uploaded images (with `../` path traversal protection), and SEO files (`robots.txt`, `sitemap.xml`, `manifest.webmanifest`, SVGs). |

---

## 4. 5-Step Live Presentation Demo Script

1. **Show the Public Website & SEO:**
   Open `http://localhost:8080`. Walk through the landing page (live snapshot, 3 steps, security features, FAQ). Mention `robots.txt`, `sitemap.xml`, Open Graph tags, and JSON-LD structured data in `index.html`.
2. **Demonstrate New Student Email OTP Registration:**
   Click **Register Student**, enter any new email (e.g., `demo@gecjamui.edu`), click **Send OTP**, copy the expiring 6-digit demo OTP, verify it, and fill in your Name, Registration No., Branch, Semester, College, Phone, Password, and optional ID photo.
3. **Report a Found Item with a Photo:**
   Click **+ Report Found**, upload a photo, write a verification question, and publish. Show that your verified Name & Registration No. are attached automatically!
4. **Log Out → Log In as Another Student & Claim with Proof:**
   Log out, log in as `student@campus.edu` / `student123`, open the Found item (notice finder contact info is **hidden**!), and submit ownership proof.
5. **Review Smart Matches & Approve Claim:**
   Show the **Smart Matches** tab (`100%` Casio calculator match), then open **My Activity** (or log in as `admin@campus.edu` / `admin123` → **Admin Review**) and approve a claim to flip the item to **`RETURNED`**.

---

## 5. Likely Viva Questions & Strong Answers

**Q1: Why is login mandatory before posting or claiming?**
> *A: Mandatory student login prevents spam and fake claims. Every report and claim is tied to an email-verified student's college registration number, branch, and contact details.*

**Q2: How does your email OTP work without internet/SMTP?**
> *A: `AuthService.sendEmailOtp()` generates a cryptographically random 6-digit OTP using `SecureRandom` with a 10-minute expiration stored in a thread-safe `ConcurrentHashMap`. For offline college demos it returns `demoOtp` so the evaluator can verify immediately; in production we simply plug JavaMail/SMTP into that method.*

**Q3: How do you protect passwords and sessions?**
> *A: Passwords are never stored as plain text — each user gets a unique 16-byte random salt and a `SHA-256` hash checked with constant-time `MessageDigest.isEqual()`. Successful login issues a 32-byte random Base64 Bearer token expiring after 24 hours.*

**Q4: How did you implement SEO for CampusFind?**
> *A: Semantic HTML5 markup, descriptive `<title>` / meta description / keywords, canonical URL, Open Graph & Twitter preview cards (`og-image.svg`), JSON-LD structured data (`WebSite`, `WebApplication`, `FAQPage`), `robots.txt`, `sitemap.xml`, and `manifest.webmanifest`. Once hosted on a custom domain, we replace `localhost:8080` with the domain and submit `sitemap.xml` to Google Search Console.*

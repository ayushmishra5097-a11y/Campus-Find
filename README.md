# CampusFind — Verified College Lost & Found Website (Core Java)

A full-featured, **zero-dependency Core Java** Lost & Found **website** built for college campuses with mandatory student login, email OTP verification, college ID details, photo uploads, smart matching, proof-based claims, and full SEO setup.

---

## Quick Start (Windows)

Double-click **`run.bat`**, or run inside the `CampusFind` folder:

```cmd
run.bat
```

Then open **http://localhost:8080** in your browser.

### Demo Login Accounts (Pre-seeded on first launch)
| Role | Email | Password |
|---|---|---|
| **Student** | `student@campus.edu` | `student123` |
| **Campus Admin** | `admin@campus.edu` | `admin123` |

*(You can also register as a brand-new student using **Create Student Account**: enter your email → verify the 6-digit OTP shown in demo mode → enter your Name, Registration/Roll No., Department, Semester, College Name, Phone, and optional College ID photo.)*

---

## Key Features
- **Public Website Landing Page:** Clean hero section, live campus stats, 3-step How It Works, Security features, and FAQ.
- **Mandatory Student Login & Email OTP Sign-Up:** Unauthenticated API access is blocked (`401`). New students verify their email with an expiring 6-digit OTP (`SecureRandom`) and submit college ID details before accessing the portal.
- **Report Lost & Found Items:** Real image uploads (JPG/PNG/WebP/GIF, up to 5 MB) saved directly in `uploads/`.
- **Anti-Fraud Proof-Based Claims:** Finder contact details stay hidden until a claim is approved. Claimants answer the verification question and can attach a proof photo.
- **Role-Based Access Control (RBAC):** Only the item's verified poster or Campus Admin can approve/reject claims or delete a post (`403` enforced on backend).
- **Smart Lost ↔ Found Matching:** Pure Java scoring engine (`+35` category, `+25` location, up to `+40` shared keywords).
- **My Activity & Admin Review:** Students track their own posts, submitted claims, and incoming claims; Admin reviews every claim campus-wide.
- **SEO Ready:** Includes semantic HTML5, meta tags, canonical URL, Open Graph/Twitter cards, JSON-LD structured data (`WebSite`, `WebApplication`, `FAQPage`), `robots.txt`, `sitemap.xml`, `manifest.webmanifest`, `favicon.svg`, and `og-image.svg`.

---

## Going Live With a Custom Domain (SEO Checklist)
When you purchase a domain name later (e.g., `https://campusfind.in`):
1. Replace `http://localhost:8080` in [public/index.html](public/index.html), [public/robots.txt](public/robots.txt), and [public/sitemap.xml](public/sitemap.xml) with your real HTTPS domain.
2. Submit `https://yourdomain/sitemap.xml` in **Google Search Console** so Google indexes **CampusFind** quickly.
3. Replace the `demoOtp` return in `AuthService.sendEmailOtp()` with JavaMail/SMTP to send real emails.

---

## Project Structure

```
CampusFind/
├── src/com/campusfind/
│   ├── Main.java                       # Entry point & manual dependency injection
│   ├── model/                          # User, Item (abstract), LostItem, FoundItem, Claim, Enums
│   ├── exception/                      # Custom exceptions mapped to HTTP status codes
│   ├── repository/                     # Generic Repository<T> + thread-safe JSON persistence
│   ├── service/                        # AuthService, ItemService, ClaimService, MatchingService, ImageStorageService
│   ├── server/                         # Built-in JDK HttpServer, ApiHandler, StaticFileHandler
│   └── util/                           # SimpleJson parser/writer, SecurityUtil (SHA-256), SeedDataLoader
├── public/
│   ├── index.html                      # Landing website + Auth modal + Student dashboard + SEO JSON-LD
│   ├── styles.css                      # Clean modern responsive CSS
│   ├── app.js                          # Vanilla JS + Bearer token auth + SVG category artwork
│   ├── robots.txt                      # Search engine crawler instructions
│   ├── sitemap.xml                     # XML sitemap for search indexing
│   ├── manifest.webmanifest            # Web app manifest
│   ├── favicon.svg                     # Brand vector logo / favicon
│   └── og-image.svg                    # Social share preview banner
├── data/                               # Auto-generated users.json, items.json, claims.json
├── uploads/                            # Auto-generated uploaded item, proof & ID images
├── compile.bat                         # One-click javac compilation
├── run.bat                             # One-click compile & start
└── EXPLAIN_TO_TEACHER.md               # Complete viva & presentation explanation guide
```

## Tests

Compile and run the standalone Java assertion suite:

```cmd
run-tests.bat
```

The suite verifies PBKDF2 password behavior, automatic matching, and JSON serialization. It does not replace browser/API smoke testing.

## Deployment

CampusFind uses one Docker application for the frontend and Java backend:

```cmd
docker build -t campusfind .
docker run --rm -p 8080:8080 -e APP_ENV=prod campusfind
```

Set `DATABASE_URL` to a Neon PostgreSQL connection URL for database-backed repository snapshots and private evidence. For persistent public item photos, set `STORAGE_PROVIDER=cloudinary` and configure `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, and `CLOUDINARY_API_SECRET` in Render.

To copy local records to Neon without adding them to GitHub, run `.\migrate-to-neon.bat` in PowerShell from the project folder. It reuses an inherited `DATABASE_URL` or requests it through hidden input when unset, verifies the JDBC driver and database connection before migrating, and validates the migrated collections. Standard Neon `postgresql://` URLs are converted for JDBC and use TLS.

Additional guides:

- [PROJECT_EXPLANATION.md](PROJECT_EXPLANATION.md)
- [DATABASE_SCHEMA.md](DATABASE_SCHEMA.md)
- [API_DOCUMENTATION.md](API_DOCUMENTATION.md)
- [DEPLOYMENT_GUIDE.md](DEPLOYMENT_GUIDE.md)
- [VIVA_QUESTIONS.md](VIVA_QUESTIONS.md)
- [PROJECT_PRESENTATION.md](PROJECT_PRESENTATION.md)

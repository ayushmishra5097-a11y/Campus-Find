# GitHub, Neon, and Render Deployment

## 1. Push to GitHub

1. Create an empty GitHub repository.
2. Run `git add .`
3. Run `git commit -m "Complete CampusFind application"`
4. Add the remote: `git remote add origin https://github.com/<username>/<repository>.git`
5. Run `git push -u origin main`

Do not commit `.env`, passwords, database URLs, or private uploads.

## 2. Create Neon

1. Create a Neon project.
2. Copy the PostgreSQL connection URL, but keep it private.
3. Open Neon SQL Editor and run `db/schema.sql`.
4. Add `DATABASE_URL` to Render environment variables.

## 3. Deploy on Render

1. Create a **Web Service** from the GitHub repository (not a static site).
2. Select Docker as the runtime.
3. Set `APP_ENV=prod`, `HOST=0.0.0.0`, `PORT=8080`, and `PUBLIC_BASE_URL=https://<service>.onrender.com`.
4. Set `ADMIN_EMAIL` and a unique `ADMIN_PASSWORD` of at least 12 characters. Production startup updates the configured admin account and disables the built-in demo logins.
5. Set `DATABASE_URL` to the Neon URL.
6. Configure a live `EMAIL_PROVIDER`, `EMAIL_API_KEY`, and real `EMAIL_FROM` address using a provider's free tier. Production signup returns an explicit unavailable response until live email is configured; no paid provider or plan is enabled by this project.
7. Leave the instance on the Free plan; the Render Blueprint configures Cloudinary for public item photos and Neon for private evidence.
8. Add the Cloudinary cloud name, API key, and API secret as the three `CLOUDINARY_*` environment values when prompted.

Render automatically rebuilds and redeploys after GitHub pushes.

The application stores JSON repository snapshots in Neon when `DATABASE_URL` is set. The local records in `data/*.json` are intentionally ignored by Git and are not included in the Docker image. Before deploying, run `.\migrate-to-neon.bat` from PowerShell in this project folder. It uses `DATABASE_URL` inherited from the current terminal when available; otherwise, it requests the URL through hidden input so CMD does not parse ampersands or other URL characters. It checks the JDBC driver, validates the URL and TLS mode, tests Neon connectivity before reading local records, then verifies users, items, claims, notifications, abuse reports, and private images. The migration uses database-key upserts and leaves local JSON and image files intact, so it can be retried. Never share the URL or paste it into chat.

Public item photos are sent directly from the Java server to Cloudinary. Private ID and claim evidence is stored in Neon PostgreSQL and remains protected by the application authorization route. Set `STORAGE_PROVIDER=cloudinary` and add the Cloudinary secrets in Render. The Cloudinary secret must never be committed or pasted into chat.

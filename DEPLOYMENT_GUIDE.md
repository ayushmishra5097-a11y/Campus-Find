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
4. Set `ADMIN_EMAIL` and `ADMIN_PASSWORD`.
5. Set `DATABASE_URL` to the Neon URL.
6. Configure `EMAIL_PROVIDER` and provider credentials for live OTP email.
7. Leave the instance on the Free plan; the Render Blueprint configures Cloudinary for public item photos and Neon for private evidence.
8. Add the Cloudinary cloud name, API key, and API secret as the three `CLOUDINARY_*` environment values when prompted.

Render automatically rebuilds and redeploys after GitHub pushes.

The application stores JSON repository snapshots in Neon when `DATABASE_URL` is set. The local records in `data/*.json` are intentionally ignored by Git and are not included in the Docker image. Before deploying, run `migrate-to-neon.bat` once from this project folder. It prompts for the Neon URL with hidden input and verifies that the local users, items, and claims have been copied to Neon. Do not share that URL or paste it into chat.

Public item photos are sent directly from the Java server to Cloudinary. Private ID and claim evidence is stored in Neon PostgreSQL and remains protected by the application authorization route. Set `STORAGE_PROVIDER=cloudinary` and add the Cloudinary secrets in Render. The Cloudinary secret must never be committed or pasted into chat.

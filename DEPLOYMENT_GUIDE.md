# GitHub, Neon, and Render Deployment

## 1. GitHub status

The project is already connected to GitHub, and the reviewed source has been pushed to `main`. Do not create another repository or remote. Once the Render service is connected to this repository, pushes to `main` trigger automatic deployment.

Never commit `.env`, passwords, database URLs, or private uploads.

## 2. Neon status

The Neon schema and local-record migration have already been completed. Do not rerun the migration. Keep the Neon URL private and add it as `DATABASE_URL` in the Render service's environment settings.

## 3. Deploy on Render

1. In Render, create a **Blueprint** from the connected GitHub repository and select the `main` branch. Its `render.yaml` defines one Docker Web Service; do not create a static site or additional service.
2. Confirm the Blueprint uses the Free plan, `/health` health check, and deploys on each pushed commit.
3. Set `PUBLIC_BASE_URL` to the HTTPS URL Render assigns to the service. Render supplies `PORT` automatically; do not hard-code it.
4. Enter the prompted secrets in Render's environment settings: `DATABASE_URL`, `ADMIN_EMAIL`, and a unique `ADMIN_PASSWORD` of at least 12 characters. Production startup updates the configured admin account and disables the built-in demo logins.
5. Configure `EMAIL_PROVIDER`, `EMAIL_API_KEY`, and a real `EMAIL_FROM` address using a provider's free tier. Production signup returns an explicit unavailable response until live email is configured.
6. Add `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, and `CLOUDINARY_API_SECRET` for public item photos. Private ID and claim evidence is stored in Neon. Use free-tier services only.

Render automatically rebuilds and redeploys after GitHub pushes.

The application stores JSON repository snapshots in Neon when `DATABASE_URL` is set. Local records in `data/*.json` are intentionally ignored by Git and are not included in the Docker image. The migration is complete; do not run it again as part of deployment.

Public item photos are sent directly from the Java server to Cloudinary. Private ID and claim evidence is stored in Neon PostgreSQL and remains protected by the application authorization route. Set `STORAGE_PROVIDER=cloudinary` and add the Cloudinary secrets in Render. The Cloudinary secret must never be committed or pasted into chat.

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
2. Copy the PostgreSQL connection URL.
3. Open Neon SQL Editor and run `db/schema.sql`.
4. Add `DATABASE_URL` to Render environment variables.

## 3. Deploy on Render

1. Create a **Web Service** from the GitHub repository.
2. Select Docker as the runtime.
3. Set `APP_ENV=prod`, `HOST=0.0.0.0`, `PORT=8080`, and `PUBLIC_BASE_URL=https://<service>.onrender.com`.
4. Set `ADMIN_EMAIL` and `ADMIN_PASSWORD`.
5. Set `DATABASE_URL` to the Neon URL.
6. Configure `EMAIL_PROVIDER` and provider credentials for live OTP email.
7. Optionally attach a Render persistent disk and mount it at `/app/data` and `/app/uploads`.

Render automatically rebuilds and redeploys after GitHub pushes.

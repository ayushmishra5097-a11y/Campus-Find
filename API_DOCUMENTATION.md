# API Documentation

Base URL: same origin as the website, for example `http://localhost:8080` or the Render URL.

## Public

- `GET /health`
- `GET /api/meta`
- `GET /api/stats`
- `POST /api/auth/send-otp`
- `POST /api/auth/verify-otp`
- `POST /api/auth/register`
- `POST /api/auth/login`

## Authenticated

- `POST /api/auth/logout`
- `GET /api/auth/me`
- `PUT /api/profile`
- `GET /api/notifications`
- `POST /api/notifications/read-all`
- `GET /api/items?page=1&size=12&type=ALL&status=ALL&category=ALL&location=ALL&q=wallet&sort=newest`
- `POST /api/items`
- `PUT /api/items/{id}`
- `DELETE /api/items/{id}`
- `GET /api/items/{id}`
- `POST /api/items/{id}/claims`
- `POST /api/items/{id}/report-abuse`
- `POST /api/claims/{id}/request-info`
- `POST /api/claims/{id}/approve`
- `POST /api/claims/{id}/reject`
- `POST /api/claims/{id}/confirm-handover`
- `GET /api/matches`
- `GET /api/my/activity`

## Admin

- `GET /api/admin/claims`
- `GET /api/admin/students`
- `POST /api/admin/students/{id}/approve`
- `POST /api/admin/students/{id}/reject`
- `GET /api/admin/abuse-reports`
- `POST /api/admin/abuse-reports/{id}/status`

Send `Authorization: Bearer <token>` or use the HttpOnly session cookie. Mutating requests require valid origin checks.

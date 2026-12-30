# Database Schema

CampusFind preserves JSON file persistence for local compatibility and supports Neon/PostgreSQL mirroring for deployment.

## PostgreSQL tables

- `users`: accounts, identity status, hashed passwords, and private ID-card path
- `items`: lost/found reports
- `claims`: ownership proof and handover state
- `notifications`: student notification records
- `abuse_reports`: suspicious listing reports
- `campusfind_json_store`: deployed JSON snapshot mirror used by the current repository adapters
- `campusfind_private_images`: private ID/claim evidence bytes, available only through the authorized application route

## Relationships

- Item.owner_user_id -> users.id
- Claim.item_id -> items.id
- Claim.claimant_user_id -> users.id
- Notification.user_id -> users.id
- AbuseReport.item_id -> items.id
- AbuseReport.reporter_user_id -> users.id

`db/schema.sql` contains primary keys, unique constraints, foreign keys, and indexes. Apply it to a Neon database with the SQL editor or `psql`.

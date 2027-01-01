# CampusFind Database Schema

This guide documents both the relational DDL in `db/schema.sql` and the persistence tables used by the current Java adapter. They are related designs, but they are **not the same storage path**:

- The five `File*Repository` classes serialize each collection as JSON. When `DATABASE_URL` is configured, `PostgresJsonStore` stores the collection snapshots in `campusfind_json_store` as JSONB.
- The Java adapter does not perform ordinary CRUD against the normalized `users`, `items`, `claims`, `notifications`, and `abuse_reports` tables below. Those definitions are present in `db/schema.sql` as the relational domain schema.
- Private image bytes are stored in `campusfind_private_images` in production and are served only after application authorization.

## 1. Runtime PostgreSQL persistence

### `campusfind_json_store`

Created by `PostgresJsonStore.ensureSchema()` when the adapter first reads/writes a collection.

| Column | Type | Constraints / purpose |
|---|---|---|
| `store_key` | `VARCHAR(100)` | Primary key; identifies a collection such as `users` or `items`. |
| `json_payload` | `JSONB` | Not null; serialized collection snapshot. |
| `updated_at` | `TIMESTAMPTZ` | Not null; defaults to `NOW()`. |

Each collection is a single JSONB value. A repository update serializes the collection and upserts that value; it is not one relational SQL row per Java model.

### `campusfind_private_images`

The runtime adapter creates this table when handling private images. Its runtime definition is `image_key TEXT PRIMARY KEY`, `content_type TEXT NOT NULL`, `image_bytes BYTEA NOT NULL`, and `updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()`. The DDL in `db/schema.sql` uses `VARCHAR(80)` for `content_type`, with the other columns equivalent.

Public listing photos use the configured public-image storage service (Cloudinary in the Render configuration); private identity and claim evidence are not treated as public media.

## 2. Relational domain schema in `db/schema.sql`

The following tables are created by the SQL file. `PK` means primary key, `FK` means foreign key, `UQ` means unique, and `NN` means not null. A column not marked `NN` is nullable unless a default is stated.

### `users`

| Column | Type | Constraints |
|---|---|---|
| `id` | `VARCHAR(32)` | PK |
| `full_name` | `VARCHAR(120)` | NN |
| `email` | `VARCHAR(180)` | NN, UQ |
| `email_verified` | `BOOLEAN` | NN, default `FALSE` |
| `identity_status` | `VARCHAR(30)` | NN |
| `identity_note` | `TEXT` | |
| `roll_no` | `VARCHAR(60)` | UQ; nullable |
| `department` | `VARCHAR(120)` | |
| `semester` | `VARCHAR(60)` | |
| `college_name` | `VARCHAR(160)` | |
| `phone` | `VARCHAR(30)` | |
| `id_card_proof_path` | `TEXT` | |
| `role` | `VARCHAR(20)` | NN |
| `password_hash` | `TEXT` | NN |
| `password_salt` | `TEXT` | NN |
| `created_at` | `TIMESTAMPTZ` | NN, default `NOW()` |

### `items`

| Column | Type | Constraints |
|---|---|---|
| `id` | `VARCHAR(32)` | PK |
| `type` | `VARCHAR(10)` | NN |
| `title` | `VARCHAR(120)` | NN |
| `category` | `VARCHAR(40)` | NN |
| `location` | `VARCHAR(40)` | NN |
| `location_detail` | `TEXT` | |
| `event_date` | `DATE` | NN |
| `description` | `TEXT` | NN |
| `brand` | `VARCHAR(120)` | |
| `color` | `VARCHAR(80)` | |
| `private_details` | `TEXT` | |
| `image_path` | `TEXT` | |
| `status` | `VARCHAR(30)` | NN |
| `owner_user_id` | `VARCHAR(32)` | FK to `users.id`; nullable |
| `reporter_name` | `VARCHAR(120)` | |
| `reporter_roll_no` | `VARCHAR(60)` | |
| `reporter_department` | `VARCHAR(120)` | |
| `created_at` | `TIMESTAMPTZ` | NN, default `NOW()` |

### `claims`

| Column | Type | Constraints |
|---|---|---|
| `id` | `VARCHAR(32)` | PK |
| `item_id` | `VARCHAR(32)` | NN, FK to `items.id`, `ON DELETE CASCADE` |
| `claimant_user_id` | `VARCHAR(32)` | NN, FK to `users.id` |
| `proof_answer` | `TEXT` | NN |
| `proof_image_path` | `TEXT` | |
| `additional_evidence` | `TEXT` | |
| `status` | `VARCHAR(30)` | NN |
| `reviewer_note` | `TEXT` | |
| `handover_code` | `VARCHAR(6)` | |
| `handover_confirmed_at` | `TIMESTAMPTZ` | |
| `created_at` | `TIMESTAMPTZ` | NN, default `NOW()` |
| `reviewed_at` | `TIMESTAMPTZ` | |

### `notifications`

| Column | Type | Constraints |
|---|---|---|
| `id` | `VARCHAR(32)` | PK |
| `user_id` | `VARCHAR(32)` | NN, FK to `users.id`, `ON DELETE CASCADE` |
| `type` | `VARCHAR(30)` | NN |
| `title` | `VARCHAR(160)` | NN |
| `message` | `TEXT` | NN |
| `link_item_id` | `VARCHAR(32)` | No FK is declared in this DDL. |
| `is_read` | `BOOLEAN` | NN, default `FALSE` |
| `created_at` | `TIMESTAMPTZ` | NN, default `NOW()` |

### `abuse_reports`

| Column | Type | Constraints |
|---|---|---|
| `id` | `VARCHAR(32)` | PK |
| `item_id` | `VARCHAR(32)` | NN, FK to `items.id`, `ON DELETE CASCADE` |
| `reporter_user_id` | `VARCHAR(32)` | NN, FK to `users.id` |
| `reason` | `VARCHAR(120)` | NN |
| `details` | `TEXT` | |
| `status` | `VARCHAR(20)` | NN, default `'OPEN'` |
| `created_at` | `TIMESTAMPTZ` | NN, default `NOW()` |

The file defines no explicit `CHECK` constraints. Values such as item type/status and user role are validated by application logic rather than a database `CHECK` in this DDL.

## 3. Relationships

```mermaid
erDiagram
    USERS ||--o{ ITEMS : owns
    USERS ||--o{ CLAIMS : submits
    ITEMS ||--o{ CLAIMS : receives
    USERS ||--o{ NOTIFICATIONS : receives
    ITEMS ||--o{ ABUSE_REPORTS : receives
    USERS ||--o{ ABUSE_REPORTS : submits
```

`items.owner_user_id` is nullable. The `claims.item_id` and `abuse_reports.item_id` foreign keys cascade when an item is deleted; the `notifications.user_id` foreign key cascades when a user is deleted. Other foreign keys have no `ON DELETE CASCADE` clause. `notifications.link_item_id` is not declared as a foreign key.

`campusfind_json_store` and `campusfind_private_images` are runtime persistence tables and are independent of these relational foreign-key relationships.

## 4. Indexes

`db/schema.sql` creates these indexes if absent:

- `idx_items_status` on `items(status)`
- `idx_items_category` on `items(category)`
- `idx_items_location` on `items(location)`
- `idx_items_owner` on `items(owner_user_id)`
- `idx_claims_item` on `claims(item_id)`
- `idx_claims_status` on `claims(status)`
- `idx_notifications_user_read` on `notifications(user_id, is_read)`

The primary-key and unique constraints also create the database's supporting uniqueness indexes.

## 5. JDBC operations used by the application

`PostgresJsonStore` uses `DriverManager`, JDBC `Connection`, `PreparedStatement`, and try-with-resources. It parses the configured PostgreSQL URI into a JDBC URL and separate username/password properties, requires TLS, and calls `SELECT 1` for the connectivity preflight.

The runtime snapshot table is read with a parameterized query equivalent to:

```sql
SELECT json_payload::text
FROM campusfind_json_store
WHERE store_key = ?;
```

Collection writes use a JSONB upsert:

```sql
INSERT INTO campusfind_json_store(store_key, json_payload, updated_at)
VALUES (?, CAST(? AS JSONB), NOW())
ON CONFLICT(store_key)
DO UPDATE SET json_payload = EXCLUDED.json_payload, updated_at = NOW();
```

`writeIfAbsent` uses `ON CONFLICT(store_key) DO NOTHING`, which supports initializing a missing collection without overwriting an existing one. Private image writes use a parameterized `INSERT ... ON CONFLICT(image_key) DO UPDATE` and bind the byte array as `BYTEA`.

The repository interface exposes `save`, `findById`, `findAll`, and `deleteById`. Under the current snapshot implementation, a collection change is serialized and written as a whole JSONB document; these are not row-by-row SQL CRUD operations on the normalized tables.

## 6. Database connectivity and privacy

In production, `Main` refuses to start without `DATABASE_URL` and tests connectivity before constructing the server. Connection credentials are supplied through environment configuration and are not part of this document. Do not commit `.env` files, local JSON records, uploaded files, or credentials.

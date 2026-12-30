CREATE TABLE IF NOT EXISTS users (
  id VARCHAR(32) PRIMARY KEY,
  full_name VARCHAR(120) NOT NULL,
  email VARCHAR(180) UNIQUE NOT NULL,
  email_verified BOOLEAN NOT NULL DEFAULT FALSE,
  identity_status VARCHAR(30) NOT NULL,
  identity_note TEXT,
  roll_no VARCHAR(60) UNIQUE,
  department VARCHAR(120),
  semester VARCHAR(60),
  college_name VARCHAR(160),
  phone VARCHAR(30),
  id_card_proof_path TEXT,
  role VARCHAR(20) NOT NULL,
  password_hash TEXT NOT NULL,
  password_salt TEXT NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS items (
  id VARCHAR(32) PRIMARY KEY,
  type VARCHAR(10) NOT NULL,
  title VARCHAR(120) NOT NULL,
  category VARCHAR(40) NOT NULL,
  location VARCHAR(40) NOT NULL,
  location_detail TEXT,
  event_date DATE NOT NULL,
  description TEXT NOT NULL,
  brand VARCHAR(120),
  color VARCHAR(80),
  private_details TEXT,
  image_path TEXT,
  status VARCHAR(30) NOT NULL,
  owner_user_id VARCHAR(32) REFERENCES users(id),
  reporter_name VARCHAR(120),
  reporter_roll_no VARCHAR(60),
  reporter_department VARCHAR(120),
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS claims (
  id VARCHAR(32) PRIMARY KEY,
  item_id VARCHAR(32) NOT NULL REFERENCES items(id) ON DELETE CASCADE,
  claimant_user_id VARCHAR(32) NOT NULL REFERENCES users(id),
  proof_answer TEXT NOT NULL,
  proof_image_path TEXT,
  additional_evidence TEXT,
  status VARCHAR(30) NOT NULL,
  reviewer_note TEXT,
  handover_code VARCHAR(6),
  handover_confirmed_at TIMESTAMPTZ,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  reviewed_at TIMESTAMPTZ
);

CREATE TABLE IF NOT EXISTS notifications (
  id VARCHAR(32) PRIMARY KEY,
  user_id VARCHAR(32) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  type VARCHAR(30) NOT NULL,
  title VARCHAR(160) NOT NULL,
  message TEXT NOT NULL,
  link_item_id VARCHAR(32),
  is_read BOOLEAN NOT NULL DEFAULT FALSE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS abuse_reports (
  id VARCHAR(32) PRIMARY KEY,
  item_id VARCHAR(32) NOT NULL REFERENCES items(id) ON DELETE CASCADE,
  reporter_user_id VARCHAR(32) NOT NULL REFERENCES users(id),
  reason VARCHAR(120) NOT NULL,
  details TEXT,
  status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS campusfind_private_images (
  image_key TEXT PRIMARY KEY,
  content_type VARCHAR(80) NOT NULL,
  image_bytes BYTEA NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_items_status ON items(status);
CREATE INDEX IF NOT EXISTS idx_items_category ON items(category);
CREATE INDEX IF NOT EXISTS idx_items_location ON items(location);
CREATE INDEX IF NOT EXISTS idx_items_owner ON items(owner_user_id);
CREATE INDEX IF NOT EXISTS idx_claims_item ON claims(item_id);
CREATE INDEX IF NOT EXISTS idx_claims_status ON claims(status);
CREATE INDEX IF NOT EXISTS idx_notifications_user_read ON notifications(user_id, is_read);

-- FitClub: предметная модель курсового проекта (SQLite)
PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS users (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    full_name TEXT NOT NULL CHECK(length(trim(full_name)) BETWEEN 2 AND 100),
    email TEXT NOT NULL COLLATE NOCASE UNIQUE,
    phone TEXT,
    password_hash TEXT NOT NULL,
    role TEXT NOT NULL CHECK(role IN ('client', 'trainer', 'admin')),
    membership_status TEXT NOT NULL DEFAULT 'inactive' CHECK(membership_status IN ('active', 'inactive')),
    reminders_consent INTEGER NOT NULL DEFAULT 0 CHECK(reminders_consent IN (0, 1)),
    created_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS directions (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    name TEXT NOT NULL UNIQUE,
    description TEXT NOT NULL DEFAULT ''
);

CREATE TABLE IF NOT EXISTS halls (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    name TEXT NOT NULL UNIQUE
);

CREATE TABLE IF NOT EXISTS lessons (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    direction_id INTEGER NOT NULL REFERENCES directions(id),
    hall_id INTEGER NOT NULL REFERENCES halls(id),
    trainer_id INTEGER NOT NULL REFERENCES users(id),
    starts_at TEXT NOT NULL,
    duration_min INTEGER NOT NULL CHECK(duration_min BETWEEN 15 AND 240),
    capacity INTEGER NOT NULL CHECK(capacity BETWEEN 1 AND 100),
    status TEXT NOT NULL DEFAULT 'scheduled' CHECK(status IN ('scheduled', 'cancelled')),
    price_cents INTEGER NOT NULL DEFAULT 1500 CHECK(price_cents BETWEEN 0 AND 10000000),
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_lessons_starts ON lessons(starts_at);
CREATE INDEX IF NOT EXISTS idx_lessons_trainer ON lessons(trainer_id, starts_at);
CREATE INDEX IF NOT EXISTS idx_lessons_hall ON lessons(hall_id, starts_at);

CREATE TABLE IF NOT EXISTS bookings (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    lesson_id INTEGER NOT NULL REFERENCES lessons(id) ON DELETE CASCADE,
    client_id INTEGER NOT NULL REFERENCES users(id),
    created_at TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'active' CHECK(status IN ('active', 'cancelled')),
    attendance TEXT NOT NULL DEFAULT 'not_marked' CHECK(attendance IN ('not_marked', 'present', 'absent')),
    is_walk_in INTEGER NOT NULL DEFAULT 0 CHECK(is_walk_in IN (0, 1)),
    reminder_sent_at TEXT,
    UNIQUE(lesson_id, client_id)
);
CREATE INDEX IF NOT EXISTS idx_bookings_lesson ON bookings(lesson_id, status);
CREATE INDEX IF NOT EXISTS idx_bookings_client ON bookings(client_id, status);

-- Идемпотентность: ключ принадлежит автору запроса (actor_id) и операции (scope).
-- request_hash позволяет отличить повтор того же запроса от повторного использования ключа с другим телом.
CREATE TABLE IF NOT EXISTS idempotency_keys (
    idempotency_key TEXT NOT NULL,
    actor_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    scope TEXT NOT NULL,
    request_hash TEXT NOT NULL,
    resource_id INTEGER NOT NULL,
    created_at TEXT NOT NULL,
    PRIMARY KEY(idempotency_key, actor_id, scope)
);

-- Документ «заявка на запись»: заголовок + позиции + история статусов (ЛР 4, п. 2).
-- Суммы хранятся в минимальных единицах (копейках), чтобы не накапливать ошибку округления.
CREATE TABLE IF NOT EXISTS reservations (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    number TEXT NOT NULL UNIQUE,
    client_id INTEGER NOT NULL REFERENCES users(id),
    status TEXT NOT NULL DEFAULT 'new' CHECK(status IN ('new', 'confirmed', 'completed', 'cancelled')),
    total_cents INTEGER NOT NULL DEFAULT 0 CHECK(total_cents >= 0),
    comment TEXT NOT NULL DEFAULT '' CHECK(length(comment) <= 300),
    created_by INTEGER NOT NULL REFERENCES users(id),
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_reservations_client ON reservations(client_id, status);
CREATE INDEX IF NOT EXISTS idx_reservations_status ON reservations(status, created_at);

CREATE TABLE IF NOT EXISTS reservation_items (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    reservation_id INTEGER NOT NULL REFERENCES reservations(id) ON DELETE CASCADE,
    lesson_id INTEGER NOT NULL REFERENCES lessons(id),
    quantity INTEGER NOT NULL CHECK(quantity BETWEEN 1 AND 10),
    unit_price_cents INTEGER NOT NULL CHECK(unit_price_cents >= 0),
    amount_cents INTEGER NOT NULL CHECK(amount_cents >= 0),
    UNIQUE(reservation_id, lesson_id)
);
CREATE INDEX IF NOT EXISTS idx_reservation_items_lesson ON reservation_items(lesson_id);

CREATE TABLE IF NOT EXISTS status_history (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    reservation_id INTEGER NOT NULL REFERENCES reservations(id) ON DELETE CASCADE,
    from_status TEXT CHECK(from_status IS NULL OR from_status IN ('new', 'confirmed', 'completed', 'cancelled')),
    to_status TEXT NOT NULL CHECK(to_status IN ('new', 'confirmed', 'completed', 'cancelled')),
    changed_by INTEGER NOT NULL REFERENCES users(id),
    changed_at TEXT NOT NULL,
    comment TEXT NOT NULL DEFAULT ''
);
CREATE INDEX IF NOT EXISTS idx_status_history_reservation ON status_history(reservation_id, id);

CREATE TABLE IF NOT EXISTS email_outbox (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    booking_id INTEGER NOT NULL REFERENCES bookings(id) ON DELETE CASCADE,
    recipient TEXT NOT NULL,
    subject TEXT NOT NULL,
    body TEXT NOT NULL,
    due_at TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'pending' CHECK(status IN ('pending', 'sent', 'cancelled')),
    attempts INTEGER NOT NULL DEFAULT 0,
    last_error TEXT,
    sent_at TEXT,
    UNIQUE(booking_id)
);
CREATE INDEX IF NOT EXISTS idx_outbox_due ON email_outbox(status, due_at);

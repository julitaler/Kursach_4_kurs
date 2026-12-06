-- Демонстрационные данные. Выполняется один раз, когда таблица users пуста (см. DatabaseInitializer).
-- Даты считаются относительно дня запуска, поэтому расписание всегда «ближайшее».
-- Пароли (bcrypt, cost 10): admin123 / trainer123 / client123. Только для локальной проверки.

INSERT INTO users (full_name, email, phone, password_hash, role, membership_status, reminders_consent, created_at) VALUES
 ('Администратор FitClub', 'admin@fitclub.ru', '+375 29 111-22-33', '$2a$10$yhTMWohOT9JaydaFhGCAquH7lwkMZfzubgBspwtLIY51H9uBJFM8m', 'admin', 'active', 0, strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime')),
 ('Анна Смирнова', 'anna@fitclub.ru', '+375 29 222-33-44', '$2a$10$yBs4Jynnu7MveFMzESko6.j0SMHcZeAJjB.0hMuLnQUgogvKZEZUa', 'trainer', 'active', 0, strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime')),
 ('Максим Соколов', 'maxim@fitclub.ru', '+375 29 333-44-55', '$2a$10$yBs4Jynnu7MveFMzESko6.j0SMHcZeAJjB.0hMuLnQUgogvKZEZUa', 'trainer', 'active', 0, strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime')),
 ('Елена Петрова', 'elena@fitclub.ru', '+375 29 444-55-66', '$2a$10$yBs4Jynnu7MveFMzESko6.j0SMHcZeAJjB.0hMuLnQUgogvKZEZUa', 'trainer', 'active', 0, strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime')),
 ('Дмитрий Орлов', 'dmitry@fitclub.ru', '+375 29 555-66-77', '$2a$10$yBs4Jynnu7MveFMzESko6.j0SMHcZeAJjB.0hMuLnQUgogvKZEZUa', 'trainer', 'active', 0, strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime')),
 ('София Лебедева', 'sofia@fitclub.ru', '+375 29 666-77-88', '$2a$10$yBs4Jynnu7MveFMzESko6.j0SMHcZeAJjB.0hMuLnQUgogvKZEZUa', 'trainer', 'active', 0, strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime')),
 ('Ольга Волкова', 'olga@fitclub.ru', '+375 29 777-88-99', '$2a$10$yBs4Jynnu7MveFMzESko6.j0SMHcZeAJjB.0hMuLnQUgogvKZEZUa', 'trainer', 'active', 0, strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime')),
 ('Иван Кузнецов', 'client@fitclub.ru', '+375 29 700-00-01', '$2a$10$V7EVgq16hXU.yI/X0EpPtOO7ibUuOug4zBjq.xkzxtFiAmXD8BX2e', 'client', 'active', 1, strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime')),
 ('Мария Иванова', 'maria@fitclub.ru', '+375 29 700-00-02', '$2a$10$V7EVgq16hXU.yI/X0EpPtOO7ibUuOug4zBjq.xkzxtFiAmXD8BX2e', 'client', 'active', 1, strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime')),
 ('Елена Лебедева', 'elena.client@fitclub.ru', '+375 29 700-00-03', '$2a$10$V7EVgq16hXU.yI/X0EpPtOO7ibUuOug4zBjq.xkzxtFiAmXD8BX2e', 'client', 'inactive', 0, strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime')),
 ('Пётр Дорохов', 'petr@fitclub.ru', '+375 29 700-00-04', '$2a$10$V7EVgq16hXU.yI/X0EpPtOO7ibUuOug4zBjq.xkzxtFiAmXD8BX2e', 'client', 'active', 0, strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime')),
 ('Алина Соколова', 'alina@fitclub.ru', '+375 29 700-00-05', '$2a$10$V7EVgq16hXU.yI/X0EpPtOO7ibUuOug4zBjq.xkzxtFiAmXD8BX2e', 'client', 'active', 1, strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime'));

-- 7 дней x 4 слота x 2 зала = 56 занятий. Цена зависит от направления (в копейках).
WITH RECURSIVE days(d) AS (SELECT 1 UNION ALL SELECT d + 1 FROM days WHERE d < 7),
 slots(s, t, dur) AS (VALUES (0, '08:00', 60), (1, '10:00', 50), (2, '18:00', 60), (3, '20:00', 60)),
 hall_idx(h) AS (VALUES (0), (1)),
 dir_map(s, h, direction_id) AS (VALUES (0, 0, 1), (0, 1, 2), (1, 0, 2), (1, 1, 5), (2, 0, 3), (2, 1, 4), (3, 0, 5), (3, 1, 1))
INSERT INTO lessons (direction_id, hall_id, trainer_id, starts_at, duration_min, capacity, status, price_cents, created_at, updated_at)
SELECT m.direction_id, h.h + 1,
       t.id,
       date('now', 'localtime', '+' || days.d || ' day') || 'T' || slots.t,
       slots.dur,
       CASE WHEN slots.s = 2 THEN 12 ELSE 15 + h.h * 3 END,
       'scheduled',
       CASE m.direction_id WHEN 1 THEN 1500 WHEN 2 THEN 1800 WHEN 3 THEN 1200 WHEN 4 THEN 1300 ELSE 1600 END,
       strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime'), strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime')
FROM days CROSS JOIN slots CROSS JOIN hall_idx h
JOIN dir_map m ON m.s = slots.s AND m.h = h.h
JOIN (SELECT id, row_number() OVER (ORDER BY id) - 1 AS tidx FROM users WHERE role = 'trainer') t
  ON t.tidx = (days.d + slots.s + h.h * 2) % 6;

CREATE TEMP VIEW demo_lessons AS
SELECT id, price_cents, row_number() OVER (ORDER BY starts_at, hall_id) - 1 AS idx FROM lessons;
CREATE TEMP VIEW demo_clients AS
SELECT id, row_number() OVER (ORDER BY id) - 1 AS cidx FROM users
WHERE email IN ('client@fitclub.ru', 'maria@fitclub.ru', 'petr@fitclub.ru', 'alina@fitclub.ru');

-- Записи на ближайшие 24 занятия: по 2-4 активных клиента на группу.
INSERT OR IGNORE INTO bookings (lesson_id, client_id, created_at, status, attendance, is_walk_in)
SELECT l.id, c.id, strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime', '-' || (l.idx % 18) || ' hours'), 'active', 'not_marked', 0
FROM demo_lessons l
JOIN (SELECT 0 AS i UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3) k ON k.i < 2 + (l.idx % 3)
JOIN demo_clients c ON c.cidx = (l.idx + k.i) % 4
WHERE l.idx < 24;

-- Заявки на запись: 5 документов по 2-4 позиции в разных статусах.
INSERT INTO reservations (id, number, client_id, status, total_cents, comment, created_by, created_at, updated_at) VALUES
 (1, 'ZP-' || strftime('%Y', 'now', 'localtime') || '-00001', (SELECT id FROM users WHERE email = 'client@fitclub.ru'), 'new', 0, 'Хочу ходить на этой неделе', (SELECT id FROM users WHERE email = 'client@fitclub.ru'), strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime', '-5 hours'), strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime', '-5 hours')),
 (2, 'ZP-' || strftime('%Y', 'now', 'localtime') || '-00002', (SELECT id FROM users WHERE email = 'maria@fitclub.ru'), 'confirmed', 0, '', (SELECT id FROM users WHERE email = 'maria@fitclub.ru'), strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime', '-1 day'), strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime', '-20 hours')),
 (3, 'ZP-' || strftime('%Y', 'now', 'localtime') || '-00003', (SELECT id FROM users WHERE email = 'alina@fitclub.ru'), 'confirmed', 0, 'Пришлю подругу на пилатес', (SELECT id FROM users WHERE email = 'admin@fitclub.ru'), strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime', '-2 days'), strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime', '-2 days', '+1 hour')),
 (4, 'ZP-' || strftime('%Y', 'now', 'localtime') || '-00004', (SELECT id FROM users WHERE email = 'petr@fitclub.ru'), 'cancelled', 0, 'Изменились планы', (SELECT id FROM users WHERE email = 'petr@fitclub.ru'), strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime', '-3 days'), strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime', '-2 days')),
 (5, 'ZP-' || strftime('%Y', 'now', 'localtime') || '-00005', (SELECT id FROM users WHERE email = 'client@fitclub.ru'), 'completed', 0, '', (SELECT id FROM users WHERE email = 'client@fitclub.ru'), strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime', '-9 days'), strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime', '-1 day'));

-- Позиции: (заявка, индекс занятия, количество мест). Цена фиксируется на момент добавления.
WITH v(rid, lidx, qty) AS (VALUES (1, 24, 1), (1, 26, 2), (1, 30, 1),
             (2, 25, 1), (2, 33, 1),
             (3, 28, 2), (3, 29, 1), (3, 36, 2), (3, 40, 1),
             (4, 27, 1), (4, 34, 3),
             (5, 31, 1), (5, 32, 2))
INSERT INTO reservation_items (reservation_id, lesson_id, quantity, unit_price_cents, amount_cents)
SELECT v.rid, l.id, v.qty, l.price_cents, l.price_cents * v.qty
FROM v JOIN demo_lessons l ON l.idx = v.lidx;

UPDATE reservations SET total_cents = (SELECT COALESCE(SUM(amount_cents), 0) FROM reservation_items WHERE reservation_id = reservations.id);

-- История статусов: создание + переходы.
INSERT INTO status_history (reservation_id, from_status, to_status, changed_by, changed_at, comment) VALUES
 (1, NULL, 'new', (SELECT id FROM users WHERE email = 'client@fitclub.ru'), strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime', '-5 hours'), 'Заявка создана'),
 (2, NULL, 'new', (SELECT id FROM users WHERE email = 'maria@fitclub.ru'), strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime', '-1 day'), 'Заявка создана'),
 (2, 'new', 'confirmed', (SELECT id FROM users WHERE email = 'admin@fitclub.ru'), strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime', '-20 hours'), 'Места подтверждены'),
 (3, NULL, 'new', (SELECT id FROM users WHERE email = 'admin@fitclub.ru'), strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime', '-2 days'), 'Заявка создана администратором'),
 (3, 'new', 'confirmed', (SELECT id FROM users WHERE email = 'admin@fitclub.ru'), strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime', '-2 days', '+1 hour'), ''),
 (4, NULL, 'new', (SELECT id FROM users WHERE email = 'petr@fitclub.ru'), strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime', '-3 days'), 'Заявка создана'),
 (4, 'new', 'cancelled', (SELECT id FROM users WHERE email = 'petr@fitclub.ru'), strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime', '-2 days'), 'Изменились планы'),
 (5, NULL, 'new', (SELECT id FROM users WHERE email = 'client@fitclub.ru'), strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime', '-9 days'), 'Заявка создана'),
 (5, 'new', 'confirmed', (SELECT id FROM users WHERE email = 'admin@fitclub.ru'), strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime', '-8 days'), ''),
 (5, 'confirmed', 'completed', (SELECT id FROM users WHERE email = 'admin@fitclub.ru'), strftime('%Y-%m-%dT%H:%M:%S', 'now', 'localtime', '-1 day'), 'Занятия посещены');

package ru.fitnessclub.repository;

import ru.fitnessclub.db.DataAccessException;
import ru.fitnessclub.db.Database;
import ru.fitnessclub.db.UniqueViolationException;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * Хранилище пользователей, расписания и записей. Только SQL: проверки и бизнес-правила находятся в FitnessService,
 * а транзакция (проверка + запись) открывается через {@link #tx(Function)} и объект {@link Tx}.
 * Все запросы параметризованы. Репозиторий не знает про HTTP и не бросает веб-исключения.
 */
public class FitnessRepository {
    private final Database db;

    public FitnessRepository(Database db) { this.db = db; }

    /** Выполняет работу сервиса в одной транзакции записи. */
    public <T> T tx(Function<Tx, T> work) { return db.tx(c -> work.apply(new Tx(c))); }

    // ====================================================================== чтение

    public Optional<Map<String, Object>> findUserByEmail(String email) {
        return db.read(c -> one(c, "SELECT * FROM users WHERE lower(email)=lower(?)", List.of(email)));
    }

    public Optional<Map<String, Object>> findUser(long id) {
        return db.read(c -> one(c, USER_VIEW + " WHERE id=?", List.of(id)));
    }

    public List<Map<String, Object>> listUsers(String role, String query, String membership, int limit, int offset) {
        return db.read(c -> {
            List<Object> params = new ArrayList<>();
            String sql = USER_VIEW + userFilter(role, query, membership, params)
                    + " ORDER BY CASE role WHEN 'admin' THEN 0 WHEN 'trainer' THEN 1 ELSE 2 END, full_name LIMIT ? OFFSET ?";
            params.add(limit); params.add(offset);
            return many(c, sql, params);
        });
    }

    public long countUsers(String role, String query, String membership) {
        return db.read(c -> {
            List<Object> params = new ArrayList<>();
            return scalar(c, "SELECT COUNT(*) FROM users" + userFilter(role, query, membership, params), params);
        });
    }

    private static String userFilter(String role, String query, String membership, List<Object> params) {
        StringBuilder sql = new StringBuilder(" WHERE 1=1");
        if (role != null && !role.isBlank()) { sql.append(" AND role=?"); params.add(role); }
        if (membership != null && !membership.isBlank()) { sql.append(" AND membership_status=?"); params.add(membership); }
        if (query != null && !query.isBlank()) {
            sql.append(" AND (lower(full_name) LIKE ? OR lower(email) LIKE ?)");
            String pattern = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
            params.add(pattern); params.add(pattern);
        }
        return sql.toString();
    }

    public List<Map<String, Object>> directions() {
        return db.read(c -> many(c, "SELECT id,name,description FROM directions ORDER BY name", List.of()));
    }

    public List<Map<String, Object>> halls() {
        return db.read(c -> many(c, "SELECT id,name FROM halls ORDER BY name", List.of()));
    }

    /** Фильтры списка занятий. status = scheduled | cancelled | null (все). */
    public record LessonFilter(String date, Long directionId, Long trainerId, String status, boolean includePast) { }

    public List<Map<String, Object>> lessons(LessonFilter f, Long currentUserId, int limit, int offset) {
        return db.read(c -> {
            List<Object> params = new ArrayList<>();
            long uid = currentUserId == null ? -1L : currentUserId;
            params.add(uid); params.add(uid);
            String sql = LESSON_VIEW + " WHERE 1=1" + lessonFilter(f, params) + " ORDER BY l.starts_at,l.hall_id LIMIT ? OFFSET ?";
            params.add(limit); params.add(offset);
            return many(c, sql, params);
        });
    }

    public long countLessons(LessonFilter f) {
        return db.read(c -> {
            List<Object> params = new ArrayList<>();
            return scalar(c, "SELECT COUNT(*) FROM lessons l WHERE 1=1" + lessonFilter(f, params), params);
        });
    }

    /** Итоги по всем занятиям фильтра (а не только по текущей странице). */
    public Map<String, Object> lessonSummary(LessonFilter f) {
        return db.read(c -> {
            List<Object> params = new ArrayList<>();
            List<Map<String, Object>> rows = many(c, "SELECT COUNT(*) AS lessons,"
                    + "COALESCE(SUM((SELECT COUNT(*) FROM bookings b WHERE b.lesson_id=l.id AND b.status='active')),0) AS bookings,"
                    + "COALESCE(SUM(CASE WHEN l.status='scheduled' THEN MAX(0,l.capacity-(SELECT COUNT(*) FROM bookings b WHERE b.lesson_id=l.id AND b.status='active')) ELSE 0 END),0) AS free_places "
                    + "FROM lessons l WHERE 1=1" + lessonFilter(f, params), params);
            return rows.get(0);
        });
    }

    private static String lessonFilter(LessonFilter f, List<Object> params) {
        StringBuilder sql = new StringBuilder();
        if (f.date() != null && !f.date().isBlank()) { sql.append(" AND date(l.starts_at)=date(?)"); params.add(f.date()); }
        if (f.directionId() != null) { sql.append(" AND l.direction_id=?"); params.add(f.directionId()); }
        if (f.trainerId() != null) { sql.append(" AND l.trainer_id=?"); params.add(f.trainerId()); }
        if (f.status() != null && !f.status().isBlank()) { sql.append(" AND l.status=?"); params.add(f.status()); }
        if (!f.includePast() && (f.date() == null || f.date().isBlank())) {
            sql.append(" AND l.starts_at>=?"); params.add(LocalDate.now() + "T00:00");
        }
        return sql.toString();
    }

    public Optional<Map<String, Object>> lesson(long id, Long currentUserId) {
        return db.read(c -> lessonView(c, id, currentUserId));
    }

    public Optional<Map<String, Object>> booking(long id) { return db.read(c -> bookingView(c, id)); }

    public List<Map<String, Object>> myBookings(long clientId) {
        return db.read(c -> many(c, "SELECT b.id,b.lesson_id,b.client_id,b.created_at,b.status,b.attendance,b.is_walk_in,"
                + "l.starts_at,l.duration_min,l.capacity,l.status AS lesson_status,d.name AS direction_name,h.name AS hall_name,t.full_name AS trainer_name,"
                + "(SELECT COUNT(*) FROM bookings x WHERE x.lesson_id=l.id AND x.status='active') AS booked_count,"
                + "(l.capacity-(SELECT COUNT(*) FROM bookings x WHERE x.lesson_id=l.id AND x.status='active')) AS free_places "
                + "FROM bookings b JOIN lessons l ON l.id=b.lesson_id JOIN directions d ON d.id=l.direction_id JOIN halls h ON h.id=l.hall_id JOIN users t ON t.id=l.trainer_id "
                + "WHERE b.client_id=? ORDER BY l.starts_at DESC", List.of(clientId)));
    }

    public List<Map<String, Object>> groupBookings(long lessonId) {
        return db.read(c -> many(c, "SELECT b.id,b.lesson_id,b.client_id,b.created_at,b.status,b.attendance,b.is_walk_in,"
                + "u.full_name AS client_name,u.email AS client_email,u.membership_status "
                + "FROM bookings b JOIN users u ON u.id=b.client_id WHERE b.lesson_id=? AND b.status='active' ORDER BY u.full_name", List.of(lessonId)));
    }

    public List<Map<String, Object>> attendanceReport(String from, String to) {
        return db.read(c -> many(c, "SELECT l.id,l.starts_at,d.name AS direction_name,h.name AS hall_name,t.full_name AS trainer_name,"
                + "l.capacity,COUNT(CASE WHEN b.status='active' THEN 1 END) AS booked,"
                + "COUNT(CASE WHEN b.status='active' AND b.attendance='present' THEN 1 END) AS present,"
                + "COUNT(CASE WHEN b.status='active' AND b.attendance='absent' THEN 1 END) AS absent,"
                + "COUNT(CASE WHEN b.status='active' AND b.attendance='not_marked' THEN 1 END) AS not_marked,"
                + "ROUND(100.0*COUNT(CASE WHEN b.status='active' THEN 1 END)/l.capacity,1) AS occupancy_percent "
                + "FROM lessons l JOIN directions d ON d.id=l.direction_id JOIN halls h ON h.id=l.hall_id JOIN users t ON t.id=l.trainer_id "
                + "LEFT JOIN bookings b ON b.lesson_id=l.id WHERE l.status='scheduled' AND date(l.starts_at)>=date(?) AND date(l.starts_at)<=date(?) "
                + "GROUP BY l.id ORDER BY l.starts_at", List.of(from, to)));
    }

    // ---------------------------------------------------------------------- очередь напоминаний

    public List<Map<String, Object>> pendingReminders(int limit) {
        return db.read(c -> many(c, "SELECT id,booking_id,recipient,subject,body,due_at,attempts FROM email_outbox WHERE status='pending' AND due_at<=? ORDER BY due_at LIMIT ?",
                List.of(java.time.LocalDateTime.now().toString(), limit)));
    }

    public void markReminderSent(long outboxId) {
        db.tx(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE email_outbox SET status='sent',sent_at=?,attempts=attempts+1,last_error=NULL WHERE id=?")) {
                ps.setString(1, java.time.LocalDateTime.now().toString()); ps.setLong(2, outboxId); ps.executeUpdate();
            }
            try (PreparedStatement ps = c.prepareStatement("UPDATE bookings SET reminder_sent_at=? WHERE id=(SELECT booking_id FROM email_outbox WHERE id=?)")) {
                ps.setString(1, java.time.LocalDateTime.now().toString()); ps.setLong(2, outboxId); ps.executeUpdate();
            }
            return null;
        });
    }

    public void markReminderAttempt(long outboxId, String error) {
        db.tx(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE email_outbox SET attempts=attempts+1,last_error=? WHERE id=? AND status='pending'")) {
                ps.setString(1, error == null ? "Ошибка отправки" : error.substring(0, Math.min(error.length(), 500))); ps.setLong(2, outboxId); ps.executeUpdate();
            }
            return null;
        });
    }

    // ====================================================================== транзакционные примитивы

    /** Операции внутри одной транзакции. Каждая выполняет ровно один SQL-запрос; решения принимает сервис. */
    public static final class Tx {
        private final Connection c;

        Tx(Connection c) { this.c = c; }

        // ---- занятия
        /** Берёт блокировку записи занятия (SQLite: первая запись в транзакции). false, если занятия нет. */
        public boolean touchLesson(long id) { return update("UPDATE lessons SET updated_at=updated_at WHERE id=?", id) > 0; }
        public Optional<Map<String, Object>> lessonRow(long id) { return exec(() -> one(c, "SELECT * FROM lessons WHERE id=?", List.of(id))); }
        public Optional<Map<String, Object>> lessonView(long id, Long userId) { return exec(() -> FitnessRepository.lessonView(c, id, userId)); }
        public boolean directionExists(long id) { return count("SELECT COUNT(*) FROM directions WHERE id=?", id) > 0; }
        public boolean hallExists(long id) { return count("SELECT COUNT(*) FROM halls WHERE id=?", id) > 0; }
        public boolean trainerExists(long id) { return count("SELECT COUNT(*) FROM users WHERE id=? AND role='trainer'", id) > 0; }
        /** Запланированные занятия, которые могут пересечься по залу или тренеру. */
        public List<Map<String, Object>> overlapCandidates(long exceptLessonId, long hallId, long trainerId) {
            return exec(() -> many(c, "SELECT id,hall_id,trainer_id,starts_at,duration_min FROM lessons WHERE status='scheduled' AND id<>? AND (hall_id=? OR trainer_id=?)",
                    List.of(exceptLessonId, hallId, trainerId)));
        }
        public long insertLesson(long direction, long hall, long trainer, String startsAt, int duration, int capacity, String status, long priceCents, String now) {
            return insert("INSERT INTO lessons(direction_id,hall_id,trainer_id,starts_at,duration_min,capacity,status,price_cents,created_at,updated_at) VALUES(?,?,?,?,?,?,?,?,?,?)",
                    direction, hall, trainer, startsAt, duration, capacity, status, priceCents, now, now);
        }
        /** priceCents = null оставляет прежнюю цену. */
        public void updateLesson(long id, long direction, long hall, long trainer, String startsAt, int duration, int capacity, String status, Long priceCents, String now) {
            update("UPDATE lessons SET direction_id=?,hall_id=?,trainer_id=?,starts_at=?,duration_min=?,capacity=?,status=?,price_cents=COALESCE(?,price_cents),updated_at=? WHERE id=?",
                    direction, hall, trainer, startsAt, duration, capacity, status, priceCents, now, id);
        }
        public long countActiveBookings(long lessonId) { return count("SELECT COUNT(*) FROM bookings WHERE lesson_id=? AND status='active'", lessonId); }
        public void cancelActiveBookings(long lessonId) { update("UPDATE bookings SET status='cancelled' WHERE lesson_id=? AND status='active'", lessonId); }
        public void cancelPendingRemindersForLesson(long lessonId) {
            update("UPDATE email_outbox SET status='cancelled' WHERE booking_id IN (SELECT id FROM bookings WHERE lesson_id=?) AND status='pending'", lessonId);
        }

        // ---- записи
        public Optional<Map<String, Object>> client(long id) {
            return exec(() -> one(c, "SELECT id,full_name,email,membership_status,reminders_consent FROM users WHERE id=? AND role='client'", List.of(id)));
        }
        public Optional<Map<String, Object>> bookingByPair(long lessonId, long clientId) {
            return exec(() -> one(c, "SELECT * FROM bookings WHERE lesson_id=? AND client_id=?", List.of(lessonId, clientId)));
        }
        public Optional<Map<String, Object>> bookingView(long id) { return exec(() -> FitnessRepository.bookingView(c, id)); }
        public long insertBooking(long lessonId, long clientId, String now, boolean walkIn) {
            return insert("INSERT INTO bookings(lesson_id,client_id,created_at,status,attendance,is_walk_in) VALUES(?,?,?,'active','not_marked',?)", lessonId, clientId, now, walkIn ? 1 : 0);
        }
        public void reactivateBooking(long id, String now, boolean walkIn) {
            update("UPDATE bookings SET created_at=?,status='active',attendance='not_marked',is_walk_in=?,reminder_sent_at=NULL WHERE id=?", now, walkIn ? 1 : 0, id);
        }
        public void markBookingCancelled(long id) { update("UPDATE bookings SET status='cancelled' WHERE id=?", id); }
        public int setAttendance(long id, String attendance) { return update("UPDATE bookings SET attendance=? WHERE id=? AND status='active'", attendance, id); }
        public void upsertReminder(long bookingId, String recipient, String subject, String body, String dueAt) {
            update("INSERT INTO email_outbox(booking_id,recipient,subject,body,due_at,status) VALUES(?,?,?,?,?,'pending') ON CONFLICT(booking_id) DO UPDATE SET recipient=excluded.recipient,subject=excluded.subject,body=excluded.body,due_at=excluded.due_at,status='pending',sent_at=NULL,last_error=NULL",
                    bookingId, recipient, subject, body, dueAt);
        }
        public void cancelPendingReminder(long bookingId) { update("UPDATE email_outbox SET status='cancelled' WHERE booking_id=? AND status='pending'", bookingId); }

        // ---- пользователи
        public Optional<Map<String, Object>> userView(long id) { return exec(() -> one(c, USER_VIEW + " WHERE id=?", List.of(id))); }
        /** @throws UniqueViolationException если email занят */
        public long insertUser(String fullName, String email, String phone, String passwordHash, String role, String membership, boolean consent, String now) {
            return insert("INSERT INTO users(full_name,email,phone,password_hash,role,membership_status,reminders_consent,created_at) VALUES(?,?,?,?,?,?,?,?)",
                    fullName, email, phone, passwordHash, role, membership, consent ? 1 : 0, now);
        }
        /** @throws UniqueViolationException если email занят */
        public int updateUser(long id, String fullName, String email, String phone, String role, boolean consent) {
            return update("UPDATE users SET full_name=?,email=?,phone=?,role=?,reminders_consent=? WHERE id=?", fullName, email, phone, role, consent ? 1 : 0, id);
        }
        public int updateMembership(long id, String status) { return update("UPDATE users SET membership_status=? WHERE id=? AND role='client'", status, id); }
        public void cancelPendingRemindersForClient(long clientId) {
            update("UPDATE email_outbox SET status='cancelled' WHERE booking_id IN (SELECT id FROM bookings WHERE client_id=?) AND status='pending'", clientId);
        }

        // ---- идемпотентность
        public Optional<IdempotencyRow> idempotency(String key, long actorId, String scope) {
            return exec(() -> one(c, "SELECT request_hash,resource_id FROM idempotency_keys WHERE idempotency_key=? AND actor_id=? AND scope=?", List.of(key, actorId, scope))
                    .map(r -> new IdempotencyRow(String.valueOf(r.get("request_hash")), ((Number) r.get("resource_id")).longValue())));
        }
        public void saveIdempotency(String key, long actorId, String scope, String hash, long resourceId, String now) {
            update("INSERT INTO idempotency_keys(idempotency_key,actor_id,scope,request_hash,resource_id,created_at) VALUES(?,?,?,?,?,?)", key, actorId, scope, hash, resourceId, now);
        }

        // ---- JDBC
        private long count(String sql, Object... params) { return exec(() -> scalar(c, sql, List.of(params))); }
        private int update(String sql, Object... params) {
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                bind(ps, java.util.Arrays.asList(params));
                return ps.executeUpdate();
            } catch (SQLException e) { throw translate(e); }
        }
        private long insert(String sql, Object... params) {
            try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                bind(ps, java.util.Arrays.asList(params));
                ps.executeUpdate();
                return generatedId(c, ps);
            } catch (SQLException e) { throw translate(e); }
        }
        private <T> T exec(SqlSupplier<T> supplier) {
            try { return supplier.get(); } catch (SQLException e) { throw translate(e); }
        }
    }

    public record IdempotencyRow(String requestHash, long resourceId) { }

    @FunctionalInterface private interface SqlSupplier<T> { T get() throws SQLException; }

    private static DataAccessException translate(SQLException e) {
        String message = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
        if (message.contains("unique")) return new UniqueViolationException("Нарушена уникальность", e);
        return new DataAccessException("Ошибка работы с БД", e);
    }

    // ====================================================================== SQL-фрагменты и помощники

    private static final String USER_VIEW = "SELECT id,full_name,email,phone,role,membership_status,reminders_consent,created_at FROM users";

    private static final String LESSON_VIEW = "SELECT l.id,l.direction_id,d.name AS direction_name,d.description AS direction_description,"
            + "l.hall_id,h.name AS hall_name,l.trainer_id,t.full_name AS trainer_name,l.starts_at,l.duration_min,l.capacity,l.status,l.price_cents/100.0 AS price,"
            + "(SELECT COUNT(*) FROM bookings b WHERE b.lesson_id=l.id AND b.status='active') AS booked_count,"
            + "(l.capacity-(SELECT COUNT(*) FROM bookings b WHERE b.lesson_id=l.id AND b.status='active')) AS free_places,"
            + "(SELECT b.status FROM bookings b WHERE b.lesson_id=l.id AND b.client_id=? LIMIT 1) AS my_booking_status,"
            + "(SELECT b.id FROM bookings b WHERE b.lesson_id=l.id AND b.client_id=? LIMIT 1) AS my_booking_id "
            + "FROM lessons l JOIN directions d ON d.id=l.direction_id JOIN halls h ON h.id=l.hall_id JOIN users t ON t.id=l.trainer_id";

    private static Optional<Map<String, Object>> lessonView(Connection c, long id, Long currentUserId) throws SQLException {
        long uid = currentUserId == null ? -1L : currentUserId;
        return one(c, LESSON_VIEW + " WHERE l.id=?", List.of(uid, uid, id));
    }

    private static Optional<Map<String, Object>> bookingView(Connection c, long id) throws SQLException {
        return one(c, "SELECT b.id,b.lesson_id,b.client_id,b.created_at,b.status,b.attendance,b.is_walk_in,b.reminder_sent_at,"
                + "u.full_name AS client_name,u.email AS client_email,u.membership_status,d.name AS direction_name,l.starts_at,l.duration_min,l.capacity,l.status AS lesson_status,"
                + "(l.capacity-(SELECT COUNT(*) FROM bookings x WHERE x.lesson_id=l.id AND x.status='active')) AS free_places "
                + "FROM bookings b JOIN users u ON u.id=b.client_id JOIN lessons l ON l.id=b.lesson_id JOIN directions d ON d.id=l.direction_id WHERE b.id=?", List.of(id));
    }

    private static long generatedId(Connection c, PreparedStatement ps) throws SQLException {
        try (ResultSet keys = ps.getGeneratedKeys()) {
            if (keys.next()) return keys.getLong(1);
        }
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT last_insert_rowid()")) {
            if (rs.next()) return rs.getLong(1);
        }
        throw new SQLException("Не удалось определить ID созданной записи");
    }

    private static long scalar(Connection c, String sql, List<?> params) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? rs.getLong(1) : 0L; }
        }
    }

    private static Optional<Map<String, Object>> one(Connection c, String sql, List<?> params) throws SQLException {
        List<Map<String, Object>> rows = many(c, sql, params);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    private static List<Map<String, Object>> many(Connection c, String sql, List<?> params) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                List<Map<String, Object>> rows = new ArrayList<>();
                ResultSetMetaData meta = rs.getMetaData();
                int count = meta.getColumnCount();
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= count; i++) row.put(meta.getColumnLabel(i), rs.getObject(i));
                    rows.add(row);
                }
                return rows;
            }
        }
    }

    private static void bind(PreparedStatement ps, List<?> params) throws SQLException {
        for (int i = 0; i < params.size(); i++) ps.setObject(i + 1, params.get(i));
    }
}

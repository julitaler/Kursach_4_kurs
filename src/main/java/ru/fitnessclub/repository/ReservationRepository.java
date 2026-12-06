package ru.fitnessclub.repository;

import ru.fitnessclub.db.Database;
import ru.fitnessclub.domain.Reservation;
import ru.fitnessclub.domain.ReservationItem;
import ru.fitnessclub.domain.ReservationStatus;
import ru.fitnessclub.domain.StatusHistoryEntry;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * Хранилище заявок: только SQL и отображение строк в модели. Бизнес-правил и веб-исключений здесь нет:
 * проверки выполняет ReservationService внутри транзакции, которую открывает {@link #inTransaction}.
 */
public class ReservationRepository {
    private final Database db;

    public ReservationRepository(Database db) { this.db = db; }

    /** Все записи в одной транзакции: при исключении в service откатывается всё. */
    public <T> T inTransaction(Function<Tx, T> work) { return db.tx(c -> work.apply(new Tx(c))); }

    public <T> T read(Function<Tx, T> work) { return db.read(c -> work.apply(new Tx(c))); }

    /** Снимок занятия с цифрами, нужными для правил заявки. */
    public record LessonInfo(long id, String status, String startsAt, int capacity, long priceCents,
                             String directionName, long activeBookings) { }

    public record ClientInfo(long id, String fullName, String role, boolean membershipActive) { }

    public record IdempotencyRecord(String requestHash, long resourceId) { }

    interface RowMapper<T> { T map(ResultSet rs) throws SQLException; }

    public static final class Tx {
        private final Connection c;

        Tx(Connection c) { this.c = c; }

        // ---------- справочные выборки для проверок ----------

        public Optional<LessonInfo> lesson(long id) {
            return first(query("SELECT l.id,l.status,l.starts_at,l.capacity,l.price_cents,d.name,"
                    + "(SELECT COUNT(*) FROM bookings b WHERE b.lesson_id=l.id AND b.status='active') "
                    + "FROM lessons l JOIN directions d ON d.id=l.direction_id WHERE l.id=?",
                    rs -> new LessonInfo(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getLong(5),
                            rs.getString(6), rs.getLong(7)), id));
        }

        public Optional<ClientInfo> user(long id) {
            return first(query("SELECT id,full_name,role,membership_status FROM users WHERE id=?",
                    rs -> new ClientInfo(rs.getLong(1), rs.getString(2), rs.getString(3), "active".equals(rs.getString(4))), id));
        }

        /** Сколько мест занято подтверждёнными заявками на это занятие (кроме указанной). */
        public long confirmedQuantity(long lessonId, long excludeReservationId) {
            return scalar("SELECT COALESCE(SUM(i.quantity),0) FROM reservation_items i JOIN reservations r ON r.id=i.reservation_id "
                    + "WHERE i.lesson_id=? AND r.status='confirmed' AND r.id<>?", lessonId, excludeReservationId);
        }

        public boolean lessonInReservation(long reservationId, long lessonId) {
            return scalar("SELECT COUNT(*) FROM reservation_items WHERE reservation_id=? AND lesson_id=?", reservationId, lessonId) > 0;
        }

        // ---------- заголовок ----------

        public long insertReservation(String temporaryNumber, long clientId, long createdBy, String comment, String now) {
            return insert("INSERT INTO reservations(number,client_id,status,total_cents,comment,created_by,created_at,updated_at) VALUES(?,?, 'new',0,?,?,?,?)",
                    temporaryNumber, clientId, comment, createdBy, now, now);
        }

        public void setNumber(long id, String number) { update("UPDATE reservations SET number=? WHERE id=?", number, id); }

        public void updateComment(long id, String comment, String now) {
            update("UPDATE reservations SET comment=?,updated_at=? WHERE id=?", comment, now, id);
        }

        /** Удаляет заявку вместе с позициями, историей и ключами идемпотентности (явно, не полагаясь на каскад). */
        public void deleteReservation(long id) {
            update("DELETE FROM reservation_items WHERE reservation_id=?", id);
            update("DELETE FROM status_history WHERE reservation_id=?", id);
            update("DELETE FROM idempotency_keys WHERE scope='reservation' AND resource_id=?", id);
            update("DELETE FROM reservations WHERE id=?", id);
        }

        public void updateTotal(long id, long totalCents, String now) {
            update("UPDATE reservations SET total_cents=?,updated_at=? WHERE id=?", totalCents, now, id);
        }

        public void updateStatus(long id, String status, String now) {
            update("UPDATE reservations SET status=?,updated_at=? WHERE id=?", status, now, id);
        }

        /** Заголовок без позиций и истории (для списков и проверок). */
        public Optional<Reservation> header(long id) {
            return first(query(HEADER_SQL + " WHERE r.id=?", Tx::mapHeader, id));
        }

        /** Полный документ: заголовок + позиции + история. */
        public Optional<Reservation> find(long id) {
            return header(id).map(h -> h.withDetails(items(id), history(id)));
        }

        public List<Reservation> list(String status, Long clientId, String number, int limit, int offset) {
            List<Object> params = new ArrayList<>();
            String sql = HEADER_SQL + where(status, clientId, number, params) + " ORDER BY r.created_at DESC, r.id DESC LIMIT ? OFFSET ?";
            params.add(limit); params.add(offset);
            return query(sql, Tx::mapHeader, params.toArray());
        }

        public long count(String status, Long clientId, String number) {
            List<Object> params = new ArrayList<>();
            return scalar("SELECT COUNT(*) FROM reservations r" + where(status, clientId, number, params), params.toArray());
        }

        private static String where(String status, Long clientId, String number, List<Object> params) {
            StringBuilder sb = new StringBuilder(" WHERE 1=1");
            if (status != null) { sb.append(" AND r.status=?"); params.add(status); }
            if (clientId != null) { sb.append(" AND r.client_id=?"); params.add(clientId); }
            if (number != null && !number.isBlank()) { sb.append(" AND upper(r.number) LIKE ?"); params.add("%" + number.trim().toUpperCase() + "%"); }
            return sb.toString();
        }

        // ---------- позиции ----------

        public List<ReservationItem> items(long reservationId) {
            return query("SELECT i.id,i.lesson_id,d.name,l.starts_at,i.quantity,i.unit_price_cents,i.amount_cents "
                    + "FROM reservation_items i JOIN lessons l ON l.id=i.lesson_id JOIN directions d ON d.id=l.direction_id "
                    + "WHERE i.reservation_id=? ORDER BY i.id", Tx::mapItem, reservationId);
        }

        public Optional<ReservationItem> item(long reservationId, long itemId) {
            return first(query("SELECT i.id,i.lesson_id,d.name,l.starts_at,i.quantity,i.unit_price_cents,i.amount_cents "
                    + "FROM reservation_items i JOIN lessons l ON l.id=i.lesson_id JOIN directions d ON d.id=l.direction_id "
                    + "WHERE i.reservation_id=? AND i.id=?", Tx::mapItem, reservationId, itemId));
        }

        public long insertItem(long reservationId, long lessonId, int quantity, long unitPriceCents, long amountCents) {
            return insert("INSERT INTO reservation_items(reservation_id,lesson_id,quantity,unit_price_cents,amount_cents) VALUES(?,?,?,?,?)",
                    reservationId, lessonId, quantity, unitPriceCents, amountCents);
        }

        public void updateItem(long itemId, int quantity, long amountCents) {
            update("UPDATE reservation_items SET quantity=?,amount_cents=? WHERE id=?", quantity, amountCents, itemId);
        }

        public void deleteItem(long itemId) { update("DELETE FROM reservation_items WHERE id=?", itemId); }

        public long sumAmountCents(long reservationId) {
            return scalar("SELECT COALESCE(SUM(amount_cents),0) FROM reservation_items WHERE reservation_id=?", reservationId);
        }

        // ---------- история статусов ----------

        public void insertHistory(long reservationId, String from, String to, long changedBy, String at, String comment) {
            update("INSERT INTO status_history(reservation_id,from_status,to_status,changed_by,changed_at,comment) VALUES(?,?,?,?,?,?)",
                    reservationId, from, to, changedBy, at, comment == null ? "" : comment);
        }

        public List<StatusHistoryEntry> history(long reservationId) {
            return query("SELECT h.id,h.from_status,h.to_status,h.changed_by,u.full_name,h.changed_at,h.comment "
                    + "FROM status_history h JOIN users u ON u.id=h.changed_by WHERE h.reservation_id=? ORDER BY h.id",
                    rs -> new StatusHistoryEntry(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getLong(4), rs.getString(5),
                            rs.getString(6), rs.getString(7)), reservationId);
        }

        // ---------- идемпотентность ----------

        public Optional<IdempotencyRecord> idempotency(String key, long actorId, String scope) {
            return first(query("SELECT request_hash,resource_id FROM idempotency_keys WHERE idempotency_key=? AND actor_id=? AND scope=?",
                    rs -> new IdempotencyRecord(rs.getString(1), rs.getLong(2)), key, actorId, scope));
        }

        public void saveIdempotency(String key, long actorId, String scope, String requestHash, long resourceId, String now) {
            update("INSERT INTO idempotency_keys(idempotency_key,actor_id,scope,request_hash,resource_id,created_at) VALUES(?,?,?,?,?,?)",
                    key, actorId, scope, requestHash, resourceId, now);
        }

        // ---------- отображение строк ----------

        private static final String HEADER_SQL = "SELECT r.id,r.number,r.client_id,u.full_name,r.status,r.total_cents,r.comment,r.created_by,"
                + "r.created_at,r.updated_at,(SELECT COUNT(*) FROM reservation_items i WHERE i.reservation_id=r.id) "
                + "FROM reservations r JOIN users u ON u.id=r.client_id";

        private static Reservation mapHeader(ResultSet rs) throws SQLException {
            String status = rs.getString(5);
            List<String> next = ReservationStatus.parse(status).orElseThrow().allowedNext().stream().map(ReservationStatus::code).toList();
            return new Reservation(rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getString(4), status, money(rs.getLong(6)),
                    rs.getString(7), rs.getLong(8), rs.getString(9), rs.getString(10), rs.getInt(11), next, false, List.of(), List.of());
        }

        private static ReservationItem mapItem(ResultSet rs) throws SQLException {
            return new ReservationItem(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getInt(5),
                    money(rs.getLong(6)), money(rs.getLong(7)));
        }

        public static BigDecimal money(long cents) { return BigDecimal.valueOf(cents, 2); }

        // ---------- JDBC-помощники ----------

        private <T> List<T> query(String sql, RowMapper<T> mapper, Object... params) {
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                bind(ps, params);
                try (ResultSet rs = ps.executeQuery()) {
                    List<T> rows = new ArrayList<>();
                    while (rs.next()) rows.add(mapper.map(rs));
                    return rows;
                }
            } catch (SQLException e) { throw new ru.fitnessclub.db.DataAccessException("Ошибка чтения из БД", e); }
        }

        private long scalar(String sql, Object... params) {
            return first(query(sql, rs -> rs.getLong(1), params)).orElse(0L);
        }

        private void update(String sql, Object... params) {
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                bind(ps, params);
                ps.executeUpdate();
            } catch (SQLException e) { throw new ru.fitnessclub.db.DataAccessException("Ошибка записи в БД", e); }
        }

        private long insert(String sql, Object... params) {
            try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                bind(ps, params);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (keys.next()) return keys.getLong(1);
                }
                try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT last_insert_rowid()")) {
                    if (rs.next()) return rs.getLong(1);
                }
                throw new SQLException("Не удалось определить ID созданной записи");
            } catch (SQLException e) { throw new ru.fitnessclub.db.DataAccessException("Ошибка записи в БД", e); }
        }

        private static <T> Optional<T> first(List<T> rows) { return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0)); }

        private static void bind(PreparedStatement ps, Object[] params) throws SQLException {
            for (int i = 0; i < params.length; i++) ps.setObject(i + 1, params[i]);
        }
    }
}

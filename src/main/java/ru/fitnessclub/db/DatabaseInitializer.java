package ru.fitnessclub.db;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;

/**
 * Создаёт схему предметной области, мигрирует базы предыдущих версий и один раз загружает демо-данные.
 * Порядок: (при reset или устаревшей схеме users) удалить всё → мигрировать → schema.sql → seed.sql →
 * seed_demo.sql, если пользователей ещё нет.
 */
public final class DatabaseInitializer {
    private DatabaseInitializer() { }

    public static void init(Database db, boolean reset) {
        if (reset || hasLegacyUsersSchema(db)) dropAll(db);
        db.execute("PRAGMA journal_mode = WAL");
        migrate(db);
        db.runScript("db/schema.sql");
        db.runScript("db/seed.sql");
        if (isEmpty(db)) db.runScript("db/seed_demo.sql");
    }

    private static boolean isEmpty(Database db) {
        return db.read(c -> {
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM users")) {
                return rs.next() && rs.getLong(1) == 0;
            }
        });
    }

    /** Доводит уже существующую БД до текущей схемы без потери данных. */
    private static void migrate(Database db) {
        db.read(c -> {
            Set<String> lessonColumns = columns(c, "lessons");
            if (!lessonColumns.isEmpty() && !lessonColumns.contains("price_cents")) {
                try (Statement st = c.createStatement()) {
                    st.execute("ALTER TABLE lessons ADD COLUMN price_cents INTEGER NOT NULL DEFAULT 1500 CHECK(price_cents BETWEEN 0 AND 10000000)");
                }
            }
            Set<String> idemColumns = columns(c, "idempotency_keys");
            if (!idemColumns.isEmpty() && !idemColumns.contains("scope")) {
                // Таблица хранит только кэш повторов; старый формат (booking_id) несовместим с новым.
                try (Statement st = c.createStatement()) { st.execute("DROP TABLE idempotency_keys"); }
            }
            return null;
        });
    }

    private static boolean hasLegacyUsersSchema(Database db) {
        return db.read(c -> {
            Set<String> columns = columns(c, "users");
            return !columns.isEmpty() && !columns.contains("full_name");
        });
    }

    private static Set<String> columns(Connection c, String table) throws SQLException {
        Set<String> result = new HashSet<>();
        if (!table.matches("[a-z_]+")) throw new IllegalArgumentException(table);
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (rs.next()) result.add(rs.getString("name").toLowerCase());
        }
        return result;
    }

    private static void dropAll(Database db) {
        // Порядок учитывает внешние ключи: сначала зависимые таблицы.
        for (String table : new String[]{"status_history", "reservation_items", "reservations", "email_outbox",
                "idempotency_keys", "bookings", "lessons", "halls", "directions", "users"}) {
            db.execute("DROP TABLE IF EXISTS " + table);
        }
    }
}

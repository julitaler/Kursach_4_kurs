package ru.fitnessclub.db;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Доступ к SQLite. read() - чтение без транзакции, tx() - запись в одной транзакции.
 * SQLite допускает одного писателя, поэтому транзакции записи сериализуются блокировкой:
 * это же защищает от гонки при проверке доступной вместимости групп.
 */
public class Database {
    private static final String PREFIX = "jdbc:sqlite:";

    private final String url;
    private final ReentrantLock writeLock = new ReentrantLock();

    public Database(String url) {
        this.url = url;
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("Не найден драйвер SQLite (org.xerial:sqlite-jdbc)", e);
        }
        ensureParentDirectory();
    }

    private void ensureParentDirectory() {
        if (!url.startsWith(PREFIX)) return;
        String file = url.substring(PREFIX.length());
        int q = file.indexOf('?');
        if (q >= 0) file = file.substring(0, q);
        if (file.isEmpty() || file.startsWith(":memory:") || file.startsWith("file:")) return;
        Path parent = Paths.get(file).toAbsolutePath().getParent();
        try {
            if (parent != null) Files.createDirectories(parent);
        } catch (IOException e) {
            throw new IllegalStateException("Не удалось создать каталог БД " + parent, e);
        }
    }

    public Connection open() throws SQLException {
        Connection c = DriverManager.getConnection(url);
        try (Statement st = c.createStatement()) {
            st.execute("PRAGMA foreign_keys = ON");
            st.execute("PRAGMA busy_timeout = 5000");
        } catch (SQLException e) {
            c.close();
            throw e;
        }
        return c;
    }

    /** Чтение без транзакции. */
    public <T> T read(Work<T> work) {
        try (Connection c = open()) {
            return work.run(c);
        } catch (SQLException e) {
            throw new DataAccessException("Ошибка чтения из БД", e);
        }
    }

    /** Выполняет работу в одной транзакции: либо всё применяется, либо ничего. */
    public <T> T tx(Work<T> work) {
        writeLock.lock();
        try (Connection c = open()) {
            c.setAutoCommit(false);
            try {
                T result = work.run(c);
                c.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(c);
                if (e instanceof SQLException) throw new DataAccessException("Ошибка записи в БД", e);
                throw (RuntimeException) e;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Ошибка соединения с БД", e);
        } finally {
            writeLock.unlock();
        }
    }

    private void rollbackQuietly(Connection c) {
        try {
            c.rollback();
        } catch (SQLException ignored) {
            // соединение всё равно будет закрыто
        }
    }

    /** Выполняет SQL-скрипт из classpath (команды разделены символом ';' в конце строки). */
    public void runScript(String resource) {
        String sql = readResource(resource);
        StringBuilder current = new StringBuilder();
        writeLock.lock();
        try (Connection c = open(); Statement st = c.createStatement()) {
            for (String line : sql.split("\\R")) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("--")) continue;
                current.append(line).append('\n');
                if (trimmed.endsWith(";")) {
                    st.execute(current.toString());
                    current.setLength(0);
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("Ошибка выполнения скрипта " + resource, e);
        } finally {
            writeLock.unlock();
        }
    }

    public void execute(String sql) {
        writeLock.lock();
        try (Connection c = open(); Statement st = c.createStatement()) {
            st.execute(sql);
        } catch (SQLException e) {
            throw new DataAccessException("Ошибка выполнения SQL", e);
        } finally {
            writeLock.unlock();
        }
    }

    private String readResource(String resource) {
        ClassLoader cl = Thread.currentThread().getContextClassLoader();
        if (cl == null) cl = Database.class.getClassLoader();
        try (InputStream in = cl.getResourceAsStream(resource)) {
            if (in == null) throw new IllegalStateException("Не найден ресурс " + resource);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Не удалось прочитать ресурс " + resource, e);
        }
    }
}

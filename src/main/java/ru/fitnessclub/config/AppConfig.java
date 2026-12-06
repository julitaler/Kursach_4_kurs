package ru.fitnessclub.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Настройки приложения. Порядок поиска: переменная окружения, системное свойство (-Dkey=value),
 * файл .env в рабочем каталоге (или по пути из ENV_FILE). Секреты в код не попадают.
 */
public final class AppConfig {
    private final Map<String, String> fileValues;
    private final Path envDirectory;

    private AppConfig(Map<String, String> fileValues, Path envDirectory) {
        this.fileValues = fileValues;
        this.envDirectory = envDirectory;
    }

    public static AppConfig load() {
        String path = System.getenv("ENV_FILE");
        if (path == null || path.trim().isEmpty()) path = System.getProperty("ENV_FILE", ".env");
        Path envFile = Paths.get(path).toAbsolutePath().normalize();
        Path baseDirectory = envFile.getParent() == null ? Paths.get(".").toAbsolutePath().normalize() : envFile.getParent();
        return new AppConfig(readEnvFile(envFile), baseDirectory);
    }

    public String get(String key, String defaultValue) {
        String v = System.getenv(key);
        if (v == null || v.isEmpty()) v = System.getProperty(key);
        if (v == null || v.isEmpty()) v = fileValues.get(key);
        return (v == null || v.isEmpty()) ? defaultValue : v;
    }

    public String require(String key) {
        String v = get(key, null);
        if (v == null) {
            throw new IllegalStateException("Не задан параметр " + key
                    + ". Скопируйте .env.example в .env и заполните значения.");
        }
        return v;
    }

    /** Относительный путь SQLite отсчитывается от каталога .env, а не от bin/ Tomcat. */
    public String resolveDatabaseUrl(String url) {
        final String prefix = "jdbc:sqlite:";
        if (url == null || !url.startsWith(prefix)) return url;
        String value = url.substring(prefix.length());
        if (value.isBlank() || value.startsWith(":memory:") || value.startsWith("file:")) return url;
        int queryIndex = value.indexOf('?');
        String suffix = queryIndex >= 0 ? value.substring(queryIndex) : "";
        String file = queryIndex >= 0 ? value.substring(0, queryIndex) : value;
        Path databasePath = Paths.get(file);
        if (!databasePath.isAbsolute()) databasePath = envDirectory.resolve(databasePath).normalize();
        return prefix + databasePath + suffix;
    }

    public long getLong(String key, long defaultValue) {
        String v = get(key, null);
        if (v == null) return defaultValue;
        try {
            return Long.parseLong(v.trim());
        } catch (NumberFormatException e) {
            throw new IllegalStateException("Параметр " + key + " должен быть числом, а не '" + v + "'");
        }
    }

    public boolean getBoolean(String key, boolean defaultValue) {
        String v = get(key, null);
        return v == null ? defaultValue : "true".equalsIgnoreCase(v.trim());
    }

    private static Map<String, String> readEnvFile(Path file) {
        Map<String, String> result = new HashMap<>();
        if (!Files.isRegularFile(file)) return result;
        try {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            for (String raw : lines) {
                String line = raw.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                int eq = line.indexOf('=');
                if (eq <= 0) continue;
                String key = line.substring(0, eq).trim();
                String value = line.substring(eq + 1).trim();
                if (value.length() >= 2
                        && ((value.startsWith("\"") && value.endsWith("\""))
                        || (value.startsWith("'") && value.endsWith("'")))) {
                    value = value.substring(1, value.length() - 1);
                }
                result.put(key, value);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Не удалось прочитать файл " + file, e);
        }
        return result;
    }
}

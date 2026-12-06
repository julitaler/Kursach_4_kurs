package ru.fitnessclub.service;

import ru.fitnessclub.exception.ApiException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Общие правила Idempotency-Key для всех операций создания. */
public final class Idempotency {
    private Idempotency() { }

    /** Результат создания: replayed = true, если вернулся ранее созданный ресурс по тому же ключу. */
    public record Created<T>(T value, boolean replayed) { }

    /** null - заголовок не передан; иначе проверенное значение. */
    public static String normalizeKey(String key) {
        if (key == null || key.isBlank()) return null;
        String value = key.trim();
        if (!value.matches("[A-Za-z0-9._:-]{1,100}")) {
            throw ApiException.badRequest("Idempotency-Key: допустимы буквы, цифры и символы . _ : - (до 100 знаков)");
        }
        return value;
    }

    /** Отпечаток запроса: тот же ключ с другим телом нельзя считать повтором. */
    public static String fingerprint(String canonicalRequest) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonicalRequest.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    public static ApiException keyReuse() {
        return ApiException.conflict("idempotency_key_reuse: этот Idempotency-Key уже использован для другого запроса");
    }
}

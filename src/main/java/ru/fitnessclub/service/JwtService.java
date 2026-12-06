package ru.fitnessclub.service;

import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.interfaces.DecodedJWT;
import ru.fitnessclub.domain.AuthUser;
import ru.fitnessclub.exception.ApiException;

import java.util.Date;

/** Выпуск и проверка JWT (HS256). Ключ задаётся в .env (JWT_SECRET). */
public class JwtService {
    private static final String ISSUER = "fitclub";

    private final Algorithm algorithm;
    private final JWTVerifier verifier;
    private final long ttlSeconds;

    public JwtService(String secret, long ttlSeconds) {
        if (secret == null || secret.length() < 32) {
            throw new IllegalStateException("JWT_SECRET должен содержать не менее 32 символов");
        }
        String lower = secret.toLowerCase();
        if (lower.contains("replace-with") || lower.contains("changethis") || lower.contains("change-me")) {
            throw new IllegalStateException("JWT_SECRET содержит значение-заглушку из .env.example: задайте случайный секрет (openssl rand -hex 32)");
        }
        this.algorithm = Algorithm.HMAC256(secret);
        this.verifier = JWT.require(algorithm).withIssuer(ISSUER).build();
        this.ttlSeconds = ttlSeconds;
    }

    public long getTtlSeconds() { return ttlSeconds; }

    public String issue(long id, String email, String role) {
        long now = System.currentTimeMillis();
        return JWT.create()
                .withIssuer(ISSUER)
                .withSubject(String.valueOf(id))
                .withClaim("email", email)
                .withClaim("role", role)
                .withIssuedAt(new Date(now))
                .withExpiresAt(new Date(now + ttlSeconds * 1000))
                .sign(algorithm);
    }

    /** Проверяет подпись и срок действия; при любой проблеме выбрасывает 401. */
    public AuthUser verify(String token) {
        try {
            DecodedJWT jwt = verifier.verify(token);
            String role = jwt.getClaim("role").asString();
            String email = jwt.getClaim("email").asString();
            long id = Long.parseLong(jwt.getSubject());
            if (role == null || !("client".equals(role) || "trainer".equals(role) || "admin".equals(role))) {
                throw ApiException.unauthorized("Токен недействителен");
            }
            return new AuthUser(id, email, role);
        } catch (JWTVerificationException | NumberFormatException e) {
            throw ApiException.unauthorized("Токен недействителен или просрочен");
        }
    }
}

package ru.fitnessclub.api;

import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/** HttpOnly JWT cookie для серверной проверки доступа к ролевым JSP-страницам. */
public final class AuthCookieSupport {
    public static final String COOKIE_NAME = "fitclub_access_token";

    private AuthCookieSupport() { }

    public static void set(HttpServletRequest request, HttpServletResponse response, String token, long ttlSeconds) {
        String path = request.getContextPath();
        if (path == null || path.isBlank()) path = "/";
        String value = COOKIE_NAME + "=" + token + "; Path=" + path + "; Max-Age=" + Math.max(0, ttlSeconds)
                + "; HttpOnly; SameSite=Lax";
        if (request.isSecure()) value += "; Secure";
        response.addHeader("Set-Cookie", value);
    }

    public static void clear(HttpServletRequest request, HttpServletResponse response) {
        String path = request.getContextPath();
        if (path == null || path.isBlank()) path = "/";
        String value = COOKIE_NAME + "=; Path=" + path + "; Max-Age=0; HttpOnly; SameSite=Lax";
        if (request.isSecure()) value += "; Secure";
        response.addHeader("Set-Cookie", value);
    }

    public static String read(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        for (Cookie cookie : cookies) {
            if (COOKIE_NAME.equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                return cookie.getValue();
            }
        }
        return null;
    }
}

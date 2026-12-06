package ru.fitnessclub.api;

import ru.fitnessclub.domain.AuthUser;
import ru.fitnessclub.exception.ApiException;

import javax.servlet.*;
import javax.servlet.annotation.WebFilter;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Gateway middleware: CORS (с проверкой Origin), request-id, JWT с проверкой по БД, лимит тела,
 * 404 для неизвестных путей и 405 (с Allow) для неподдерживаемых методов, единый формат ошибок, журнал запросов.
 */
@WebFilter(urlPatterns = "/api/v1/*", asyncSupported = true)
public class ApiGatewayFilter implements Filter {
    private static final Logger LOG = Logger.getLogger(ApiGatewayFilter.class.getName());
    private static final String ALLOWED_METHODS = "GET, POST, PUT, PATCH, DELETE, OPTIONS";
    private static final String ALLOWED_HEADERS = "Content-Type, Authorization, X-Request-Id, Idempotency-Key, Last-Event-ID";

    /** Маршрут: шаблон пути, допустимые методы и методы, не требующие токена. */
    private record Route(Pattern path, Set<String> methods, Set<String> publicMethods) { }

    private static final List<Route> ROUTES = new ArrayList<>();
    private static void route(String regex, String methods, String publicMethods) {
        ROUTES.add(new Route(Pattern.compile("/api/v1" + regex), Set.of(methods.split(",")),
                publicMethods.isEmpty() ? Set.of() : Set.of(publicMethods.split(","))));
    }
    static {
        route("/health", "GET", "GET");
        route("/auth/login", "POST", "POST");
        route("/auth/register", "POST", "POST");
        route("/auth/session", "GET", "GET");
        route("/auth/me", "GET", "");
        route("/auth/logout", "POST", "");
        route("/directions", "GET", "GET");
        route("/halls", "GET", "GET");
        route("/lessons", "GET,POST", "GET");
        route("/lessons/\\d+", "GET,PUT", "GET");
        route("/lessons/\\d+/bookings", "GET", "");
        route("/lessons/\\d+/walk-ins", "POST", "");
        route("/bookings", "POST", "");
        route("/bookings/my", "GET", "");
        route("/bookings/\\d+", "DELETE", "");
        route("/bookings/\\d+/attendance", "PATCH", "");
        route("/users", "GET,POST", "");
        route("/users/\\d+", "PUT", "");
        route("/users/\\d+/membership", "PATCH", "");
        route("/reports/attendance", "GET", "");
        route("/events", "GET", "");
        route("/reservations", "GET,POST", "");
        route("/reservations/\\d+", "GET,PATCH,DELETE", "");
        route("/reservations/\\d+/history", "GET", "");
        route("/reservations/\\d+/items", "POST", "");
        route("/reservations/\\d+/items/\\d+", "PATCH,DELETE", "");
        route("/reservations/\\d+/status", "PATCH", "");
    }

    private ApiContext context;

    @Override public void init(FilterConfig config) { context = ApiContext.from(config.getServletContext()); }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse res = (HttpServletResponse) response;
        String requestId = req.getHeader("X-Request-Id");
        if (requestId == null || !requestId.matches("[A-Za-z0-9._:-]{1,80}")) requestId = UUID.randomUUID().toString();
        res.setHeader("X-Request-Id", requestId);
        req.setAttribute(ApiSupport.ATTR_REQUEST_ID, requestId);

        String method = req.getMethod().toUpperCase();
        long start = System.currentTimeMillis();
        try {
            String path = fullPath(req);
            Route route = findRoute(path);
            boolean originAllowed = applySimpleCors(req, res);

            if ("OPTIONS".equals(method)) { handleOptions(req, res, route, originAllowed); return; }
            if (req.getContentLength() > ApiSupport.MAX_BODY_BYTES) throw ApiException.payloadTooLarge("Размер тела запроса не должен превышать 1 МБ");
            if (route == null) throw ApiException.notFound("Маршрут API не найден");
            if (!route.methods().contains(method)) {
                res.setHeader("Allow", String.join(", ", route.methods()) + ", OPTIONS");
                throw ApiException.methodNotAllowed("Метод " + method + " не поддерживается для этого маршрута");
            }

            String authorization = req.getHeader("Authorization");
            if (route.publicMethods().contains(method)) {
                // Публичный маршрут с просроченным или неверным токеном обслуживается как анонимный:
                // устаревшая сессия не должна ломать главную страницу и расписание.
                if ("GET".equals(method) && authorization != null && !authorization.isBlank()) {
                    try { req.setAttribute(ApiSupport.ATTR_USER, authenticate(req)); }
                    catch (ApiException ignored) { /* анонимный доступ */ }
                }
            } else {
                req.setAttribute(ApiSupport.ATTR_USER, authenticate(req));
            }

            if (requiresJson(method)) {
                String contentType = req.getContentType();
                String mediaType = contentType == null ? "" : contentType.split(";", 2)[0].trim();
                if (!"application/json".equalsIgnoreCase(mediaType)) {
                    throw ApiException.unsupportedMediaType("Content-Type должен быть application/json");
                }
            }
            chain.doFilter(request, response);
        } catch (ApiException ex) {
            ApiSupport.writeProblem(req, res, ex);
        } catch (Throwable ex) {
            LOG.log(Level.SEVERE, "Необработанная ошибка requestId=" + requestId, ex);
            if (!res.isCommitted()) {
                res.reset(); res.setHeader("X-Request-Id", requestId);
                ApiSupport.writeInternalError(req, res);
            }
        } finally {
            LOG.info("[API] " + method + " " + req.getRequestURI() + " -> " + res.getStatus()
                    + " (" + (System.currentTimeMillis() - start) + "ms) requestId=" + requestId);
        }
    }

    /** Токен проверяется по подписи, а затем по БД: существование пользователя и актуальная роль. */
    private AuthUser authenticate(HttpServletRequest req) {
        AuthUser fromToken = context.jwtService().verify(extractBearer(req));
        return context.fitnessService().reload(fromToken);
    }

    // ---------------------------------------------------------------- CORS

    private String configuredOrigin() { return context.config().get("FRONTEND_ORIGIN", "http://localhost:3000"); }

    private boolean isOriginAllowed(String origin) {
        String configured = configuredOrigin();
        return origin != null && ("*".equals(configured) || origin.equals(configured));
    }

    /** Заголовки обычного (не preflight) ответа: только для разрешённого Origin. */
    private boolean applySimpleCors(HttpServletRequest req, HttpServletResponse res) {
        String origin = req.getHeader("Origin");
        if (!"*".equals(configuredOrigin())) res.addHeader("Vary", "Origin");
        if (!isOriginAllowed(origin)) return origin == null;
        if ("*".equals(configuredOrigin())) res.setHeader("Access-Control-Allow-Origin", "*");
        else {
            res.setHeader("Access-Control-Allow-Origin", origin);
            res.setHeader("Access-Control-Allow-Credentials", "true");
        }
        res.setHeader("Access-Control-Expose-Headers", "X-Request-Id, Location, Idempotent-Replay, Allow");
        return true;
    }

    /**
     * Preflight: 204 только для разрешённого Origin и поддерживаемых метода/заголовков, иначе 403 без CORS-заголовков.
     * OPTIONS без Origin - обычный запрос возможностей: 204 + Allow.
     */
    private void handleOptions(HttpServletRequest req, HttpServletResponse res, Route route, boolean originAllowed) {
        String origin = req.getHeader("Origin");
        if (route == null) throw ApiException.notFound("Маршрут API не найден");
        if (origin == null) {
            res.setHeader("Allow", String.join(", ", route.methods()) + ", OPTIONS");
            res.setStatus(HttpServletResponse.SC_NO_CONTENT);
            return;
        }
        if (!originAllowed) throw new ApiException(403, "forbidden", "Forbidden", "Origin не разрешён политикой CORS", null);
        String requested = req.getHeader("Access-Control-Request-Method");
        if (requested != null && !route.methods().contains(requested.toUpperCase())) {
            res.setHeader("Allow", String.join(", ", route.methods()) + ", OPTIONS");
            throw ApiException.methodNotAllowed("Метод " + requested + " не поддерживается для этого маршрута");
        }
        res.setHeader("Access-Control-Allow-Methods", ALLOWED_METHODS);
        res.setHeader("Access-Control-Allow-Headers", ALLOWED_HEADERS);
        res.setHeader("Access-Control-Max-Age", "600");
        res.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    // ---------------------------------------------------------------- прочее

    private Route findRoute(String path) {
        for (Route r : ROUTES) if (r.path().matcher(path).matches()) return r;
        return null;
    }

    private boolean requiresJson(String method) {
        return "POST".equals(method) || "PUT".equals(method) || "PATCH".equals(method);
    }

    private String extractBearer(HttpServletRequest req) {
        String header = req.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) throw ApiException.unauthorized("Требуется заголовок Authorization: Bearer <token>");
        String token = header.substring(7).trim();
        if (token.isEmpty()) throw ApiException.unauthorized("Пустой токен");
        return token;
    }

    private String fullPath(HttpServletRequest req) {
        String path = req.getServletPath() + (req.getPathInfo() == null ? "" : req.getPathInfo());
        return path.length() > 1 && path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
    }
}

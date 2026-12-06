package ru.fitnessclub.api;

import ru.fitnessclub.domain.AuthUser;
import ru.fitnessclub.domain.Page;
import ru.fitnessclub.domain.Reservation;
import ru.fitnessclub.dto.AttendanceRequest;
import ru.fitnessclub.dto.BookingRequest;
import ru.fitnessclub.dto.LessonRequest;
import ru.fitnessclub.dto.LoginRequest;
import ru.fitnessclub.dto.MembershipRequest;
import ru.fitnessclub.dto.RegisterRequest;
import ru.fitnessclub.dto.ReservationCreateRequest;
import ru.fitnessclub.dto.ReservationItemRequest;
import ru.fitnessclub.dto.ReservationItemUpdateRequest;
import ru.fitnessclub.dto.ReservationStatusRequest;
import ru.fitnessclub.dto.ReservationUpdateRequest;
import ru.fitnessclub.dto.UserCreateRequest;
import ru.fitnessclub.dto.UserUpdateRequest;
import ru.fitnessclub.dto.WalkInRequest;
import ru.fitnessclub.exception.ApiException;
import ru.fitnessclub.service.Idempotency.Created;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Контроллер REST API: разбирает запрос, валидирует DTO и вызывает сервис. Бизнес-правил здесь нет.
 * Неизвестные пути (404) и неверные методы (405) отсекает шлюз ApiGatewayFilter до этого места.
 */
@WebServlet(urlPatterns = "/api/v1/*", asyncSupported = true)
public class FitnessApiServlet extends HttpServlet {
    private ApiContext ctx;

    @Override
    public void init() throws ServletException {
        this.ctx = ApiContext.from(getServletContext());
    }

    @Override
    protected void service(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String method = req.getMethod().toUpperCase();
        String path = req.getPathInfo() == null ? "" : req.getPathInfo();
        while (path.startsWith("/")) path = path.substring(1);
        while (path.endsWith("/") && !path.isEmpty()) path = path.substring(0, path.length() - 1);
        String[] parts = path.isEmpty() ? new String[0] : path.split("/");
        AuthUser user = ApiSupport.optionalCurrentUser(req);

        switch (parts.length == 0 ? "" : parts[0]) {
            case "events" -> ctx.events().connect(req, resp);
            case "health" -> writeJson(resp, HttpServletResponse.SC_OK, Map.of("status", "ok", "service", "FitClub API"));
            case "auth" -> auth(req, resp, parts);
            case "directions" -> writeList(resp, ctx.fitnessService().directions());
            case "halls" -> writeList(resp, ctx.fitnessService().halls());
            case "lessons" -> lessons(req, resp, method, parts, user);
            case "bookings" -> bookings(req, resp, method, parts);
            case "users" -> users(req, resp, method, parts);
            case "reports" -> writeJson(resp, HttpServletResponse.SC_OK,
                    ctx.fitnessService().report(req.getParameter("from"), req.getParameter("to"), ApiSupport.currentUser(req)));
            case "reservations" -> reservations(req, resp, method, parts);
            default -> throw ApiException.notFound("Маршрут API не найден");
        }
    }

    // ------------------------------------------------------------------ auth

    private void auth(HttpServletRequest req, HttpServletResponse resp, String[] parts) throws IOException {
        switch (parts[1]) {
            case "login" -> {
                Map<String, Object> auth = ctx.fitnessService().login(body(req, LoginRequest.class));
                AuthCookieSupport.set(req, resp, String.valueOf(auth.get("access_token")), ctx.jwtService().getTtlSeconds());
                writeJson(resp, HttpServletResponse.SC_OK, auth);
            }
            case "register" -> {
                Map<String, Object> auth = ctx.fitnessService().register(body(req, RegisterRequest.class));
                AuthCookieSupport.set(req, resp, String.valueOf(auth.get("access_token")), ctx.jwtService().getTtlSeconds());
                writeJson(resp, HttpServletResponse.SC_CREATED, auth);
            }
            case "session" -> {
                // Восстановление токена для sessionStorage по HttpOnly-cookie (после перезапуска браузера).
                String token = AuthCookieSupport.read(req);
                if (token == null) throw ApiException.unauthorized("Сессия не найдена");
                try {
                    writeJson(resp, HttpServletResponse.SC_OK, ctx.fitnessService().session(token));
                } catch (ApiException ex) {
                    AuthCookieSupport.clear(req, resp);
                    throw ex;
                }
            }
            case "me" -> writeJson(resp, HttpServletResponse.SC_OK, ctx.fitnessService().me(ApiSupport.currentUser(req)));
            case "logout" -> {
                AuthCookieSupport.clear(req, resp);
                ApiSupport.writeNoContent(resp);
            }
            default -> throw ApiException.notFound("Маршрут API не найден");
        }
    }

    // ------------------------------------------------------------------ lessons

    private void lessons(HttpServletRequest req, HttpServletResponse resp, String method, String[] parts, AuthUser user) throws IOException {
        if (parts.length == 1) {
            if ("GET".equals(method)) {
                writeJson(resp, HttpServletResponse.SC_OK, ctx.fitnessService().listLessons(
                        req.getParameter("date"), longParam(req, "direction_id"), longParam(req, "trainer_id"), req.getParameter("status"),
                        user, intParam(req, "page", 1, 1, 1000000), intParam(req, "limit", 50, 1, 100)));
            } else {
                requireAdmin(req);
                Map<String, Object> created = ctx.fitnessService().createLesson(body(req, LessonRequest.class));
                resp.setHeader("Location", req.getContextPath() + "/api/v1/lessons/" + created.get("id"));
                ctx.events().publish("lesson.created", created);
                writeJson(resp, HttpServletResponse.SC_CREATED, created);
            }
            return;
        }
        long lessonId = parseId(parts[1]);
        if (parts.length == 2) {
            if ("GET".equals(method)) writeJson(resp, HttpServletResponse.SC_OK, ctx.fitnessService().getLesson(lessonId, user));
            else {
                requireAdmin(req);
                Map<String, Object> updated = ctx.fitnessService().updateLesson(lessonId, body(req, LessonRequest.class));
                ctx.events().publish("lesson.updated", updated);
                writeJson(resp, HttpServletResponse.SC_OK, updated);
            }
            return;
        }
        if ("bookings".equals(parts[2])) {
            writeList(resp, ctx.fitnessService().groupBookings(lessonId, ApiSupport.currentUser(req)));
        } else if ("walk-ins".equals(parts[2])) {
            WalkInRequest body = body(req, WalkInRequest.class);
            Map<String, Object> created = ctx.fitnessService().addWalkIn(lessonId, body.client_id, ApiSupport.currentUser(req));
            ctx.events().publish("booking.created", created);
            writeJson(resp, HttpServletResponse.SC_CREATED, created);
        } else throw ApiException.notFound("Маршрут API не найден");
    }

    // ------------------------------------------------------------------ bookings

    private void bookings(HttpServletRequest req, HttpServletResponse resp, String method, String[] parts) throws IOException {
        if (parts.length == 1) {
            BookingRequest body = body(req, BookingRequest.class);
            Created<Map<String, Object>> result = ctx.fitnessService().createBooking(body, ApiSupport.currentUser(req), req.getHeader("Idempotency-Key"));
            if (result.replayed()) resp.setHeader("Idempotent-Replay", "true");
            else ctx.events().publish("booking.created", result.value());
            writeJson(resp, HttpServletResponse.SC_CREATED, result.value());
            return;
        }
        if ("my".equals(parts[1])) {
            writeList(resp, ctx.fitnessService().myBookings(ApiSupport.currentUser(req)));
            return;
        }
        long bookingId = parseId(parts[1]);
        if (parts.length == 2) {
            Map<String, Object> cancelled = ctx.fitnessService().cancelBooking(bookingId, ApiSupport.currentUser(req));
            ctx.events().publish("booking.cancelled", cancelled);
            writeJson(resp, HttpServletResponse.SC_OK, cancelled);
        } else {
            Map<String, Object> updated = ctx.fitnessService().markAttendance(bookingId, body(req, AttendanceRequest.class), ApiSupport.currentUser(req));
            ctx.events().publish("attendance.updated", updated);
            writeJson(resp, HttpServletResponse.SC_OK, updated);
        }
    }

    // ------------------------------------------------------------------ users

    private void users(HttpServletRequest req, HttpServletResponse resp, String method, String[] parts) throws IOException {
        AuthUser current = ApiSupport.currentUser(req);
        if (parts.length == 1) {
            if ("GET".equals(method)) {
                writeJson(resp, HttpServletResponse.SC_OK, ctx.fitnessService().listUsers(req.getParameter("role"), req.getParameter("q"), current,
                        intParam(req, "page", 1, 1, 1000000), intParam(req, "limit", 20, 1, 100)));
            } else {
                Map<String, Object> created = ctx.fitnessService().createUser(body(req, UserCreateRequest.class), current);
                resp.setHeader("Location", req.getContextPath() + "/api/v1/users/" + created.get("id"));
                writeJson(resp, HttpServletResponse.SC_CREATED, created);
            }
            return;
        }
        long userId = parseId(parts[1]);
        if (parts.length == 2) {
            writeJson(resp, HttpServletResponse.SC_OK, ctx.fitnessService().updateUser(userId, body(req, UserUpdateRequest.class), current));
        } else if ("membership".equals(parts[2])) {
            writeJson(resp, HttpServletResponse.SC_OK, ctx.fitnessService().updateMembership(userId, body(req, MembershipRequest.class), current));
        } else throw ApiException.notFound("Маршрут API не найден");
    }

    // ------------------------------------------------------------------ reservations (документ с позициями)

    private void reservations(HttpServletRequest req, HttpServletResponse resp, String method, String[] parts) throws IOException {
        AuthUser current = ApiSupport.currentUser(req);
        var service = ctx.reservationService();
        if (parts.length == 1) {
            if ("GET".equals(method)) {
                Page<Reservation> page = service.list(req.getParameter("status"), longParam(req, "client_id"), req.getParameter("number"),
                        intParam(req, "page", 1, 1, 1000000), intParam(req, "limit", 20, 1, 100), current);
                writeJson(resp, HttpServletResponse.SC_OK, page);
            } else {
                ReservationCreateRequest body = body(req, ReservationCreateRequest.class);
                Created<Reservation> result = service.create(body, current, req.getHeader("Idempotency-Key"));
                resp.setHeader("Location", req.getContextPath() + "/api/v1/reservations/" + result.value().id());
                if (result.replayed()) resp.setHeader("Idempotent-Replay", "true");
                else ctx.events().publish("reservation.created", Map.of("id", result.value().id()));
                writeJson(resp, HttpServletResponse.SC_CREATED, result.value());
            }
            return;
        }
        long id = parseId(parts[1]);
        if (parts.length == 2) {
            switch (method) {
                case "PATCH" -> {
                    Reservation updated = service.updateHeader(id, body(req, ReservationUpdateRequest.class), current);
                    ctx.events().publish("reservation.updated", Map.of("id", id));
                    writeJson(resp, HttpServletResponse.SC_OK, updated);
                }
                case "DELETE" -> {
                    service.delete(id, current);
                    ctx.events().publish("reservation.deleted", Map.of("id", id));
                    ApiSupport.writeNoContent(resp);
                }
                default -> writeJson(resp, HttpServletResponse.SC_OK, service.get(id, current));
            }
            return;
        }
        if ("history".equals(parts[2])) {
            writeList(resp, service.history(id, current));
            return;
        }
        if ("status".equals(parts[2])) {
            Reservation updated = service.changeStatus(id, body(req, ReservationStatusRequest.class), current);
            ctx.events().publish("reservation.status_changed", Map.of("id", id, "status", updated.status()));
            writeJson(resp, HttpServletResponse.SC_OK, updated);
            return;
        }
        if (!"items".equals(parts[2])) throw ApiException.notFound("Маршрут API не найден");
        Reservation result;
        if (parts.length == 3) {
            result = service.addItem(id, body(req, ReservationItemRequest.class), current);
            resp.setHeader("Location", req.getContextPath() + "/api/v1/reservations/" + id);
            ctx.events().publish("reservation.updated", Map.of("id", id));
            writeJson(resp, HttpServletResponse.SC_CREATED, result);
            return;
        }
        long itemId = parseId(parts[3]);
        if ("DELETE".equals(method)) {
            service.removeItem(id, itemId, current);
            ctx.events().publish("reservation.updated", Map.of("id", id));
            ApiSupport.writeNoContent(resp);
            return;
        }
        result = service.updateItem(id, itemId, body(req, ReservationItemUpdateRequest.class), current);
        ctx.events().publish("reservation.updated", Map.of("id", id));
        writeJson(resp, HttpServletResponse.SC_OK, result);
    }

    // ------------------------------------------------------------------ помощники

    private <T> T body(HttpServletRequest req, Class<T> type) throws IOException {
        T value = ApiSupport.readBody(req, type);
        ctx.validator().validate(value);
        return value;
    }

    private void requireAdmin(HttpServletRequest req) {
        if (!ApiSupport.currentUser(req).isAdmin()) throw ApiException.forbidden("Операция доступна только администратору");
    }

    private long parseId(String raw) {
        try {
            if (!raw.matches("\\d{1,18}")) throw new NumberFormatException();
            return Long.parseLong(raw);
        } catch (NumberFormatException ex) { throw ApiException.notFound("Ресурс не найден"); }
    }

    private Long longParam(HttpServletRequest req, String name) {
        String raw = req.getParameter(name);
        if (raw == null || raw.isBlank()) return null;
        try {
            long value = Long.parseLong(raw);
            if (value <= 0) throw new NumberFormatException();
            return value;
        } catch (NumberFormatException ex) { throw ApiException.validation(name, "Должно быть положительным целым числом"); }
    }

    private int intParam(HttpServletRequest req, String name, int fallback, int min, int max) {
        String raw = req.getParameter(name);
        if (raw == null || raw.isBlank()) return fallback;
        try {
            int value = Integer.parseInt(raw);
            if (value < min || value > max) throw new NumberFormatException();
            return value;
        } catch (NumberFormatException ex) { throw ApiException.validation(name, "Должно быть целым числом от " + min + " до " + max); }
    }

    /** Полные (непагинируемые) списки: items + total, без фиктивных page/limit. */
    private void writeList(HttpServletResponse resp, List<?> items) throws IOException {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", items);
        result.put("total", items.size());
        writeJson(resp, HttpServletResponse.SC_OK, result);
    }

    private void writeJson(HttpServletResponse resp, int status, Object body) throws IOException {
        ApiSupport.writeJson(resp, status, body);
    }
}

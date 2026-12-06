package ru.fitnessclub.api;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.exc.StreamReadException;
import com.fasterxml.jackson.databind.JsonMappingException;
import ru.fitnessclub.domain.AuthUser;
import ru.fitnessclub.exception.ApiException;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Общие помощники контроллеров: чтение тела, запись JSON и problem+json. */
public final class ApiSupport {
    public static final String ATTR_REQUEST_ID = "requestId";
    public static final long MAX_BODY_BYTES = 1_048_576L;
    public static final String ATTR_USER = "authUser";

    /** Базовый URI типов проблем (RFC 9457: type - URI-ссылка, идентифицирующая тип ошибки). */
    public static final String PROBLEM_TYPE_BASE = "https://fitclub.example/errors/";

    private ApiSupport() { }

    static String typeUri(String code) {
        return code.contains(":") ? code : PROBLEM_TYPE_BASE + code.replace('_', '-');
    }

    /**
     * Читает JSON из тела запроса. Синтаксическая ошибка или пустое тело - 400,
     * неверный тип поля (например, quantity: "abc") - 422 с путём к полю.
     */
    public static <T> T readBody(HttpServletRequest req, Class<T> type) throws IOException {
        try {
            T body = Json.mapper().readValue(readLimited(req), type);
            if (body == null) throw ApiException.badRequest("Тело запроса не должно быть null");
            return body;
        } catch (JsonMappingException e) {
            // Jackson оборачивает синтаксическую ошибку внутри вложенного поля в JsonMappingException
            if (e.getCause() instanceof StreamReadException) {
                throw ApiException.badRequest("Некорректный JSON");
            }
            if (!e.getPath().isEmpty()) {
                throw ApiException.validation(jsonPath(e), "Некорректный тип или значение поля");
            }
            throw ApiException.badRequest("Тело запроса пустое или имеет неверную структуру");
        } catch (JsonProcessingException e) {
            throw ApiException.badRequest("Некорректный JSON");
        }
    }

    /** Читает тело, но не больше лимита: защищает и от chunked-запросов без Content-Length. */
    private static byte[] readLimited(HttpServletRequest req) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        java.io.InputStream in = req.getInputStream();
        int n;
        while ((n = in.read(buffer)) != -1) {
            out.write(buffer, 0, n);
            if (out.size() > MAX_BODY_BYTES) throw ApiException.payloadTooLarge("Размер тела запроса не должен превышать 1 МБ");
        }
        return out.toByteArray();
    }

    private static String jsonPath(JsonMappingException e) {
        StringBuilder sb = new StringBuilder();
        for (JsonMappingException.Reference ref : e.getPath()) {
            if (ref.getFieldName() != null) {
                if (sb.length() > 0) sb.append('.');
                sb.append(ref.getFieldName());
            } else if (ref.getIndex() >= 0) {
                sb.append('[').append(ref.getIndex()).append(']');
            }
        }
        return sb.toString();
    }

    public static AuthUser currentUser(HttpServletRequest req) {
        Object u = req.getAttribute(ATTR_USER);
        if (!(u instanceof AuthUser)) throw ApiException.unauthorized("Требуется авторизация");
        return (AuthUser) u;
    }

    public static AuthUser optionalCurrentUser(HttpServletRequest req) {
        Object u = req.getAttribute(ATTR_USER);
        return u instanceof AuthUser ? (AuthUser) u : null;
    }

    public static void writeJson(HttpServletResponse resp, int status, Object body) throws IOException {
        resp.setStatus(status);
        resp.setContentType("application/json;charset=UTF-8");
        Json.mapper().writeValue(resp.getOutputStream(), body);
    }

    public static void writeNoContent(HttpServletResponse resp) {
        resp.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    public static void writeProblem(HttpServletRequest req, HttpServletResponse resp, ApiException e)
            throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", typeUri(e.getType()));
        body.put("title", e.getTitle());
        body.put("status", e.getStatus());
        body.put("detail", e.getMessage());
        body.put("requestId", req.getAttribute(ATTR_REQUEST_ID));
        if (!e.getErrors().isEmpty()) body.put("errors", e.getErrors());
        resp.setStatus(e.getStatus());
        resp.setContentType("application/problem+json;charset=UTF-8");
        Json.mapper().writeValue(resp.getOutputStream(), body);
    }

    /** Ответ 500: без стека и внутренних деталей, но с requestId для поиска в логе. */
    public static void writeInternalError(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", typeUri("internal_error"));
        body.put("title", "Internal server error");
        body.put("status", 500);
        body.put("detail", "Внутренняя ошибка сервера. Сообщите requestId администратору.");
        body.put("requestId", req.getAttribute(ATTR_REQUEST_ID));
        resp.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        resp.setContentType("application/problem+json;charset=UTF-8");
        Json.mapper().writeValue(resp.getOutputStream(), body);
    }
}

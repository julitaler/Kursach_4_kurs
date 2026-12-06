package ru.fitnessclub.exception;

import java.util.Collections;
import java.util.List;

/** Ожидаемая ошибка API. Преобразуется в ответ application/problem+json в ApiGatewayFilter. */
public class ApiException extends RuntimeException {
    private final int status;
    private final String type;
    private final String title;
    private final List<FieldError> errors;

    public ApiException(int status, String type, String title, String detail, List<FieldError> errors) {
        super(detail);
        this.status = status;
        this.type = type;
        this.title = title;
        this.errors = errors == null ? Collections.<FieldError>emptyList() : errors;
    }

    public int getStatus() { return status; }
    public String getType() { return type; }
    public String getTitle() { return title; }
    public List<FieldError> getErrors() { return errors; }

    public static ApiException badRequest(String detail) {
        return new ApiException(400, "bad_request", "Bad request", detail, null);
    }

    public static ApiException unauthorized(String detail) {
        return new ApiException(401, "unauthorized", "Unauthorized", detail, null);
    }

    public static ApiException forbidden(String detail) {
        return new ApiException(403, "forbidden", "Forbidden", detail, null);
    }

    public static ApiException notFound(String detail) {
        return new ApiException(404, "not_found", "Not found", detail, null);
    }

    public static ApiException methodNotAllowed(String detail) {
        return new ApiException(405, "method_not_allowed", "Method not allowed", detail, null);
    }

    public static ApiException conflict(String detail) {
        return new ApiException(409, "conflict", "Conflict", detail, null);
    }

    public static ApiException payloadTooLarge(String detail) {
        return new ApiException(413, "payload_too_large", "Payload too large", detail, null);
    }

    public static ApiException unsupportedMediaType(String detail) {
        return new ApiException(415, "unsupported_media_type", "Unsupported media type", detail, null);
    }

    public static ApiException validation(List<FieldError> errors) {
        return new ApiException(422, "validation_error", "Validation failed",
                "Некоторые поля заполнены неверно", errors);
    }

    public static ApiException validation(String path, String message) {
        return validation(Collections.singletonList(new FieldError(path, message)));
    }
}

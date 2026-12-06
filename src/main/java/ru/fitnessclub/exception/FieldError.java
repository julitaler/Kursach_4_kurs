package ru.fitnessclub.exception;

/** Ошибка отдельного поля запроса: путь (например, items[1].quantity) и сообщение. */
public class FieldError {
    private final String field;
    private final String message;

    public FieldError(String field, String message) {
        this.field = field;
        this.message = message;
    }

    public String getField() { return field; }
    public String getMessage() { return message; }
}

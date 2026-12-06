package ru.fitnessclub.db;

/** Нарушено ограничение уникальности (например, email). Сервис превращает его в ожидаемую бизнес-ошибку. */
public class UniqueViolationException extends DataAccessException {
    public UniqueViolationException(String message, Throwable cause) { super(message, cause); }
}

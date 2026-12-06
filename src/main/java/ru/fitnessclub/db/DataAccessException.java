package ru.fitnessclub.db;

/** Непредвиденная ошибка доступа к данным (превращается в 500 без раскрытия деталей). */
public class DataAccessException extends RuntimeException {
    public DataAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}

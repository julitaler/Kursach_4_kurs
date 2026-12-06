package ru.fitnessclub.db;

import java.sql.Connection;
import java.sql.SQLException;

/** Единица работы с БД, выполняемая на одном соединении. */
@FunctionalInterface
public interface Work<T> {
    T run(Connection connection) throws SQLException;
}

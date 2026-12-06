package ru.fitnessclub.domain;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Запись истории статусов. from_status = null у первой записи (создание документа). */
public record StatusHistoryEntry(
        long id,
        @JsonProperty("from_status") String fromStatus,
        @JsonProperty("to_status") String toStatus,
        @JsonProperty("changed_by") long changedBy,
        @JsonProperty("changed_by_name") String changedByName,
        @JsonProperty("changed_at") String changedAt,
        String comment) {
}

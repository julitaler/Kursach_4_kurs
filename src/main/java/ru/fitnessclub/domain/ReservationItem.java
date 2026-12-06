package ru.fitnessclub.domain;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;

/** Позиция заявки: занятие, число мест, цена места на момент добавления и сумма по строке. */
public record ReservationItem(
        long id,
        @JsonProperty("lesson_id") long lessonId,
        @JsonProperty("direction_name") String directionName,
        @JsonProperty("starts_at") String startsAt,
        int quantity,
        @JsonProperty("unit_price") BigDecimal unitPrice,
        BigDecimal amount) {
}

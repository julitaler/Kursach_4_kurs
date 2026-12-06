package ru.fitnessclub.dto;

import javax.validation.constraints.Max;
import javax.validation.constraints.Min;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Positive;

/** Позиция заявки во входящем запросе. Цена и сумма не принимаются: их определяет сервер. */
public class ReservationItemRequest {
    @NotNull(message = "Выберите занятие") @Positive(message = "Некорректный идентификатор занятия")
    public Long lesson_id;
    @NotNull(message = "Укажите количество мест") @Min(value = 1, message = "Минимум 1 место") @Max(value = 10, message = "Не более 10 мест в одной позиции")
    public Integer quantity;
}

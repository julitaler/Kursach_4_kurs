package ru.fitnessclub.dto;

import javax.validation.constraints.Max;
import javax.validation.constraints.Min;
import javax.validation.constraints.NotNull;

public class ReservationItemUpdateRequest {
    @NotNull(message = "Укажите количество мест") @Min(value = 1, message = "Минимум 1 место") @Max(value = 10, message = "Не более 10 мест в одной позиции")
    public Integer quantity;
}

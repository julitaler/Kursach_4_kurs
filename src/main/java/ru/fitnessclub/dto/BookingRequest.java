package ru.fitnessclub.dto;

import javax.validation.constraints.NotNull;
import javax.validation.constraints.Positive;

public class BookingRequest {
    @NotNull(message = "Выберите занятие") @Positive(message = "Некорректный идентификатор занятия")
    public Long lesson_id;
    @Positive(message = "Некорректный идентификатор клиента")
    public Long client_id;
}

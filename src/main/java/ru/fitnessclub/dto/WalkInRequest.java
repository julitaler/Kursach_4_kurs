package ru.fitnessclub.dto;

import javax.validation.constraints.NotNull;
import javax.validation.constraints.Positive;

public class WalkInRequest {
    @NotNull(message = "Выберите клиента") @Positive(message = "Некорректный идентификатор клиента")
    public Long client_id;
}

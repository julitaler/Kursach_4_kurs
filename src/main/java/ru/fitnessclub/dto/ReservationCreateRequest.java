package ru.fitnessclub.dto;

import javax.validation.Valid;
import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.Positive;
import javax.validation.constraints.Size;
import java.util.List;

/** Создание заявки: заголовок и позиции одним запросом (одна транзакция на сервере). */
public class ReservationCreateRequest {
    @Positive(message = "Некорректный идентификатор клиента")
    public Long client_id;
    @Size(max = 300, message = "Комментарий не длиннее 300 символов")
    public String comment;
    @NotEmpty(message = "Добавьте хотя бы одну позицию") @Size(max = 20, message = "В заявке не больше 20 позиций")
    @Valid
    public List<ReservationItemRequest> items;
}

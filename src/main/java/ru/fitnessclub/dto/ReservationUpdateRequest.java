package ru.fitnessclub.dto;

import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;

/** Изменение заголовка заявки (PATCH /reservations/{id}): редактируется только комментарий, и только в статусе new. */
public class ReservationUpdateRequest {
    @NotNull(message = "Укажите комментарий (пустая строка очищает его)")
    @Size(max = 300, message = "Комментарий не длиннее 300 символов")
    public String comment;
}

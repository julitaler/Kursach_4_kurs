package ru.fitnessclub.dto;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Pattern;
import javax.validation.constraints.Size;

public class ReservationStatusRequest {
    @NotBlank(message = "Укажите новый статус")
    @Pattern(regexp = "new|confirmed|completed|cancelled", message = "Допустимые статусы: new, confirmed, completed, cancelled")
    public String status;
    @Size(max = 300, message = "Комментарий не длиннее 300 символов")
    public String comment;
}

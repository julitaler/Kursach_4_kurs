package ru.fitnessclub.dto;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Pattern;

public class AttendanceRequest {
    @NotBlank(message = "Укажите посещаемость")
    @Pattern(regexp = "not_marked|present|absent", message = "Допустимые значения: not_marked, present или absent")
    public String attendance;
}

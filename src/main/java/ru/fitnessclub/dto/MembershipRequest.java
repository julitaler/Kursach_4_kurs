package ru.fitnessclub.dto;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Pattern;

public class MembershipRequest {
    @NotBlank(message = "Укажите статус абонемента")
    @Pattern(regexp = "active|inactive", message = "Допустимые значения: active или inactive")
    public String membership_status;
}

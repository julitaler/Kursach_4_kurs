package ru.fitnessclub.dto;

import javax.validation.constraints.Email;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;

public class UserUpdateRequest {
    @NotBlank(message = "Укажите ФИО") @Size(max = 100, message = "Не более 100 символов")
    public String full_name;
    @NotBlank(message = "Укажите email") @Email(message = "Некорректный email") @Size(max = 254, message = "Не более 254 символов")
    public String email;
    @Size(max = 30, message = "Не более 30 символов")
    public String phone;
    public Boolean reminders_consent;
    public String role;
}

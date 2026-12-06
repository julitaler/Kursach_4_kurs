package ru.fitnessclub.dto;

import javax.validation.constraints.Email;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Pattern;
import javax.validation.constraints.Size;

public class UserCreateRequest {
    @NotBlank(message = "Укажите ФИО") @Size(max = 100, message = "Не более 100 символов")
    public String full_name;
    @NotBlank(message = "Укажите email") @Email(message = "Некорректный email") @Size(max = 254, message = "Не более 254 символов")
    public String email;
    @Size(max = 30, message = "Не более 30 символов")
    public String phone;
    @NotBlank(message = "Введите пароль") @Size(min = 8, max = 128, message = "Пароль должен содержать от 8 до 128 символов")
    public String password;
    @NotBlank(message = "Выберите роль") @Pattern(regexp = "client|trainer|admin", message = "Допустимые роли: client, trainer, admin")
    public String role;
    @NotBlank(message = "Укажите статус абонемента") @Pattern(regexp = "active|inactive", message = "Допустимые значения: active или inactive")
    public String membership_status;
    public Boolean reminders_consent;
}

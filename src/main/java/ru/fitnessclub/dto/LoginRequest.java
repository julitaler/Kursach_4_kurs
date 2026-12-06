package ru.fitnessclub.dto;

import javax.validation.constraints.Email;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;

public class LoginRequest {
    @NotBlank(message = "Поле обязательно")
    @Email(message = "Некорректный email")
    @Size(max = 254, message = "Не более 254 символов")
    public String email;

    @NotBlank(message = "Поле обязательно")
    @Size(max = 128, message = "Не более 128 символов")
    public String password;
}

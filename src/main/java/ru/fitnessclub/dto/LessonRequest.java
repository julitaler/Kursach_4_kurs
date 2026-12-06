package ru.fitnessclub.dto;

import javax.validation.constraints.DecimalMax;
import javax.validation.constraints.DecimalMin;
import javax.validation.constraints.Digits;
import javax.validation.constraints.Max;
import javax.validation.constraints.Min;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Pattern;
import javax.validation.constraints.Positive;
import java.math.BigDecimal;

public class LessonRequest {
    @NotNull(message = "Выберите направление") @Positive(message = "Некорректное направление")
    public Long direction_id;
    @NotNull(message = "Выберите зал") @Positive(message = "Некорректный зал")
    public Long hall_id;
    @NotNull(message = "Выберите тренера") @Positive(message = "Некорректный тренер")
    public Long trainer_id;
    @NotBlank(message = "Укажите дату и время")
    public String starts_at;
    @NotNull(message = "Укажите длительность") @Min(value = 15, message = "Минимальная длительность - 15 минут") @Max(value = 240, message = "Максимальная длительность - 240 минут")
    public Integer duration_min;
    @NotNull(message = "Укажите вместимость") @Min(value = 1, message = "Минимальная вместимость - 1") @Max(value = 100, message = "Максимальная вместимость - 100")
    public Integer capacity;
    @Pattern(regexp = "scheduled|cancelled", message = "Статус должен быть scheduled или cancelled")
    public String status;
    /** Цена одного места. Не передано - остаётся прежняя (при создании 15.00). */
    @DecimalMin(value = "0.00", message = "Цена не может быть отрицательной") @DecimalMax(value = "100000.00", message = "Цена не выше 100000.00")
    @Digits(integer = 6, fraction = 2, message = "Не более двух знаков после запятой")
    public BigDecimal price;
}

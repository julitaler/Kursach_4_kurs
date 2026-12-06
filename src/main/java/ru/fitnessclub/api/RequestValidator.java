package ru.fitnessclub.api;

import org.hibernate.validator.messageinterpolation.ParameterMessageInterpolator;
import ru.fitnessclub.exception.ApiException;
import ru.fitnessclub.exception.FieldError;

import javax.validation.ConstraintViolation;
import javax.validation.Validation;
import javax.validation.Validator;
import javax.validation.ValidatorFactory;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/** Серверная DTO-валидация через Bean Validation. */
public class RequestValidator implements AutoCloseable {
    private final ValidatorFactory factory;
    private final Validator validator;

    public RequestValidator() {
        factory = Validation.byDefaultProvider().configure()
                .messageInterpolator(new ParameterMessageInterpolator()).buildValidatorFactory();
        validator = factory.getValidator();
    }

    public void validate(Object dto) {
        Set<ConstraintViolation<Object>> violations = validator.validate(dto);
        if (violations.isEmpty()) return;
        List<FieldError> errors = new ArrayList<>();
        for (ConstraintViolation<Object> violation : violations) {
            String path = violation.getPropertyPath().toString().replace(".<list element>", "");
            errors.add(new FieldError(path, violation.getMessage()));
        }
        errors.sort(Comparator.comparing(FieldError::getField).thenComparing(FieldError::getMessage));
        throw ApiException.validation(errors);
    }

    @Override public void close() { factory.close(); }
}

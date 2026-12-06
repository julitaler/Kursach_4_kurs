package ru.fitnessclub.domain;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Статусы заявки на запись и допустимые переходы (ЛР 4, п. 5).
 * <pre>
 * new ──► confirmed ──► completed
 *  │          │
 *  └──────────┴──────► cancelled
 * </pre>
 * completed и cancelled — конечные статусы. Позиции можно менять только в new.
 */
public enum ReservationStatus {
    NEW, CONFIRMED, COMPLETED, CANCELLED;

    public String code() { return name().toLowerCase(Locale.ROOT); }

    public static Optional<ReservationStatus> parse(String value) {
        if (value == null) return Optional.empty();
        for (ReservationStatus s : values()) if (s.code().equals(value.trim().toLowerCase(Locale.ROOT))) return Optional.of(s);
        return Optional.empty();
    }

    public Set<ReservationStatus> allowedNext() {
        switch (this) {
            case NEW: return EnumSet.of(CONFIRMED, CANCELLED);
            case CONFIRMED: return EnumSet.of(COMPLETED, CANCELLED);
            default: return EnumSet.noneOf(ReservationStatus.class);
        }
    }

    public boolean canMoveTo(ReservationStatus next) { return allowedNext().contains(next); }

    /** Позиции заявки (состав и количество) разрешено менять только в начальном статусе. */
    public boolean itemsEditable() { return this == NEW; }

    public String allowedNextCodes() {
        Set<ReservationStatus> next = allowedNext();
        return next.isEmpty() ? "нет (статус конечный)" : next.stream().map(ReservationStatus::code).collect(Collectors.joining(", "));
    }
}

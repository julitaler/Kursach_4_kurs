package ru.fitnessclub.domain;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.util.List;

/**
 * Заявка на запись: заголовок + позиции + история статусов.
 * В списках items и history пусты (items_count показывает размер), в карточке заполнены.
 * allowed_transitions и items_editable зависят от роли и вычисляются сервисом для текущего пользователя.
 */
public record Reservation(
        long id,
        String number,
        @JsonProperty("client_id") long clientId,
        @JsonProperty("client_name") String clientName,
        String status,
        BigDecimal total,
        String comment,
        @JsonProperty("created_by") long createdBy,
        @JsonProperty("created_at") String createdAt,
        @JsonProperty("updated_at") String updatedAt,
        @JsonProperty("items_count") int itemsCount,
        @JsonProperty("allowed_transitions") List<String> allowedTransitions,
        @JsonProperty("items_editable") boolean itemsEditable,
        List<ReservationItem> items,
        List<StatusHistoryEntry> history) {

    public ReservationStatus statusEnum() { return ReservationStatus.parse(status).orElseThrow(); }

    public Reservation withDetails(List<ReservationItem> newItems, List<StatusHistoryEntry> newHistory) {
        return new Reservation(id, number, clientId, clientName, status, total, comment, createdBy, createdAt,
                updatedAt, newItems.size(), allowedTransitions, itemsEditable, newItems, newHistory);
    }

    public Reservation forActor(List<String> transitions, boolean editable) {
        return new Reservation(id, number, clientId, clientName, status, total, comment, createdBy, createdAt,
                updatedAt, itemsCount, transitions, editable, items, history);
    }
}

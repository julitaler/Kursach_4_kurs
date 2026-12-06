package ru.fitnessclub.service;

import ru.fitnessclub.domain.AuthUser;
import ru.fitnessclub.domain.Page;
import ru.fitnessclub.domain.Reservation;
import ru.fitnessclub.domain.ReservationItem;
import ru.fitnessclub.domain.ReservationStatus;
import ru.fitnessclub.domain.StatusHistoryEntry;
import ru.fitnessclub.dto.ReservationCreateRequest;
import ru.fitnessclub.dto.ReservationItemRequest;
import ru.fitnessclub.dto.ReservationItemUpdateRequest;
import ru.fitnessclub.dto.ReservationStatusRequest;
import ru.fitnessclub.dto.ReservationUpdateRequest;
import ru.fitnessclub.exception.ApiException;
import ru.fitnessclub.exception.FieldError;
import ru.fitnessclub.repository.ReservationRepository;
import ru.fitnessclub.repository.ReservationRepository.ClientInfo;
import ru.fitnessclub.repository.ReservationRepository.IdempotencyRecord;
import ru.fitnessclub.repository.ReservationRepository.LessonInfo;
import ru.fitnessclub.repository.ReservationRepository.Tx;
import ru.fitnessclub.service.Idempotency.Created;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Бизнес-правила документа «заявка на запись» (ЛР 4):
 * номер, пересчёт amount/total, статусы с переходами и 409, запрет правки позиций вне начального статуса,
 * запрет удаления последней позиции, создание заголовка с позициями одной транзакцией, запись в историю.
 * Репозиторий только читает и пишет данные; все проверки находятся здесь.
 */
public class ReservationService {
    public static final String IDEMPOTENCY_SCOPE = "reservation";
    private static final int MAX_ITEMS = 20;
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private final ReservationRepository repository;

    public ReservationService(ReservationRepository repository) { this.repository = repository; }

    // ------------------------------------------------------------------ чтение

    public Page<Reservation> list(String status, Long clientId, String number, int page, int limit, AuthUser actor) {
        requireClientOrAdmin(actor);
        String statusFilter = null;
        if (status != null && !status.isBlank()) {
            statusFilter = ReservationStatus.parse(status).orElseThrow(() ->
                    ApiException.validation("status", "Допустимые статусы: new, confirmed, completed, cancelled")).code();
        }
        Long owner = clientId;
        if (actor.isClient()) {
            if (clientId != null && clientId != actor.getId()) throw ApiException.forbidden("Можно просматривать только свои заявки");
            owner = actor.getId();
        }
        final String st = statusFilter;
        final Long own = owner;
        return repository.read(tx -> {
            List<Reservation> rows = tx.list(st, own, number, limit, (page - 1) * limit).stream()
                    .map(r -> r.forActor(transitionsFor(actor, r), false)).toList();
            return new Page<>(rows, tx.count(st, own, number), page, limit);
        });
    }

    public Reservation get(long id, AuthUser actor) {
        requireClientOrAdmin(actor);
        return repository.read(tx -> view(tx, id, actor));
    }

    /** История статусов заявки (доступна автору и администратору). */
    public List<StatusHistoryEntry> history(long id, AuthUser actor) {
        requireClientOrAdmin(actor);
        return repository.read(tx -> {
            loadFor(tx, id, actor);
            return tx.history(id);
        });
    }

    // ------------------------------------------------------------------ создание

    public Created<Reservation> create(ReservationCreateRequest request, AuthUser actor, String idempotencyKey) {
        requireClientOrAdmin(actor);
        final long clientId;
        if (actor.isAdmin()) {
            if (request.client_id == null) throw ApiException.validation("client_id", "Для заявки администратором выберите клиента");
            clientId = request.client_id;
        } else {
            if (request.client_id != null && request.client_id != actor.getId()) throw ApiException.forbidden("Нельзя создавать заявку за другого клиента");
            clientId = actor.getId();
        }
        final String key = Idempotency.normalizeKey(idempotencyKey);
        final String hash = Idempotency.fingerprint(canonical(clientId, request));
        final String comment = request.comment == null ? "" : request.comment.trim();

        return repository.inTransaction(tx -> {
            if (key != null) {
                Optional<IdempotencyRecord> prior = tx.idempotency(key, actor.getId(), IDEMPOTENCY_SCOPE);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw Idempotency.keyReuse();
                    return new Created<>(view(tx, prior.get().resourceId(), actor), true);
                }
            }
            ClientInfo client = tx.user(clientId).filter(u -> "client".equals(u.role()))
                    .orElseThrow(() -> ApiException.validation("client_id", "Клиент не найден"));
            if (!client.membershipActive()) throw ApiException.conflict("membership_inactive: у клиента неактивный абонемент");

            List<Prepared> prepared = prepare(tx, request.items, "items", Set.of());
            String now = now();
            long id = tx.insertReservation("TMP-" + UUID.randomUUID(), clientId, actor.getId(), comment, now);
            tx.setNumber(id, number(id));
            long total = 0;
            for (Prepared p : prepared) {
                long amount = Math.multiplyExact(p.lesson.priceCents(), (long) p.quantity);
                tx.insertItem(id, p.lesson.id(), p.quantity, p.lesson.priceCents(), amount);
                total += amount;
            }
            tx.updateTotal(id, total, now);
            tx.insertHistory(id, null, ReservationStatus.NEW.code(), actor.getId(), now,
                    actor.isAdmin() ? "Заявка создана администратором" : "Заявка создана");
            if (key != null) tx.saveIdempotency(key, actor.getId(), IDEMPOTENCY_SCOPE, hash, id, now);
            return new Created<>(view(tx, id, actor), false);
        });
    }

    /** Изменение заголовка: только комментарий и только пока заявка в статусе new. */
    public Reservation updateHeader(long id, ReservationUpdateRequest request, AuthUser actor) {
        requireClientOrAdmin(actor);
        return repository.inTransaction(tx -> {
            Reservation r = loadFor(tx, id, actor);
            if (!r.statusEnum().itemsEditable()) {
                throw ApiException.conflict("header_locked: заголовок можно менять только в статусе «new», сейчас «" + r.status() + "»");
            }
            tx.updateComment(id, request.comment.trim(), now());
            return view(tx, id, actor);
        });
    }

    /** Удаление заявки с позициями и историей. Только администратор (проверяется в сервисе). */
    public void delete(long id, AuthUser actor) {
        if (!actor.isAdmin()) throw ApiException.forbidden("Удалять заявки может только администратор");
        repository.inTransaction(tx -> {
            tx.header(id).orElseThrow(() -> ApiException.notFound("Заявка не найдена"));
            tx.deleteReservation(id);
            return null;
        });
    }

    // ------------------------------------------------------------------ позиции

    public Reservation addItem(long id, ReservationItemRequest request, AuthUser actor) {
        requireClientOrAdmin(actor);
        return repository.inTransaction(tx -> {
            Reservation r = loadFor(tx, id, actor);
            requireEditable(r);
            if (r.itemsCount() >= MAX_ITEMS) throw ApiException.conflict("items_limit: в заявке не больше " + MAX_ITEMS + " позиций");
            Set<Long> existing = new HashSet<>();
            for (ReservationItem i : tx.items(id)) existing.add(i.lessonId());
            Prepared p = prepare(tx, List.of(request), "", existing).get(0);
            tx.insertItem(id, p.lesson.id(), p.quantity, p.lesson.priceCents(), Math.multiplyExact(p.lesson.priceCents(), (long) p.quantity));
            return recalculate(tx, id, actor);
        });
    }

    public Reservation updateItem(long id, long itemId, ReservationItemUpdateRequest request, AuthUser actor) {
        requireClientOrAdmin(actor);
        return repository.inTransaction(tx -> {
            Reservation r = loadFor(tx, id, actor);
            requireEditable(r);
            ReservationItem item = tx.item(id, itemId).orElseThrow(() -> ApiException.notFound("Позиция не найдена"));
            LessonInfo lesson = tx.lesson(item.lessonId()).orElseThrow(() -> ApiException.notFound("Занятие не найдено"));
            if (request.quantity > lesson.capacity()) {
                throw ApiException.validation("quantity", "Количество мест не может превышать вместимость группы (" + lesson.capacity() + ")");
            }
            // Цена зафиксирована при добавлении позиции; пересчитывается только сумма строки и итог.
            tx.updateItem(itemId, request.quantity, Math.multiplyExact(item.unitPrice().movePointRight(2).longValueExact(), (long) request.quantity));
            return recalculate(tx, id, actor);
        });
    }

    public Reservation removeItem(long id, long itemId, AuthUser actor) {
        requireClientOrAdmin(actor);
        return repository.inTransaction(tx -> {
            Reservation r = loadFor(tx, id, actor);
            requireEditable(r);
            tx.item(id, itemId).orElseThrow(() -> ApiException.notFound("Позиция не найдена"));
            if (r.itemsCount() <= 1) {
                throw ApiException.conflict("last_item: нельзя удалить последнюю позицию. Отмените заявку, если она не нужна");
            }
            tx.deleteItem(itemId);
            return recalculate(tx, id, actor);
        });
    }

    // ------------------------------------------------------------------ статусы

    public Reservation changeStatus(long id, ReservationStatusRequest request, AuthUser actor) {
        requireClientOrAdmin(actor);
        ReservationStatus target = ReservationStatus.parse(request.status)
                .orElseThrow(() -> ApiException.validation("status", "Допустимые статусы: new, confirmed, completed, cancelled"));
        return repository.inTransaction(tx -> {
            Reservation r = loadFor(tx, id, actor);
            ReservationStatus current = r.statusEnum();
            if (current == target) throw ApiException.conflict("same_status: заявка уже в статусе «" + current.code() + "»");
            if (!current.canMoveTo(target)) {
                throw ApiException.conflict("invalid_transition: из статуса «" + current.code() + "» нельзя перейти в «" + target.code()
                        + "». Допустимо: " + current.allowedNextCodes());
            }
            if (!actor.isAdmin() && target != ReservationStatus.CANCELLED) {
                throw ApiException.forbidden("Клиент может только отменить собственную заявку");
            }
            if (target == ReservationStatus.CONFIRMED) ensureCanConfirm(tx, r);
            String now = now();
            tx.updateStatus(id, target.code(), now);
            tx.insertHistory(id, current.code(), target.code(), actor.getId(), now, request.comment == null ? "" : request.comment.trim());
            return view(tx, id, actor);
        });
    }

    /** Подтверждение закрепляет места: занятия должны быть актуальны и вмещать количество из заявки. */
    private void ensureCanConfirm(Tx tx, Reservation r) {
        ClientInfo client = tx.user(r.clientId()).orElseThrow(() -> ApiException.notFound("Клиент не найден"));
        if (!client.membershipActive()) throw ApiException.conflict("membership_inactive: у клиента неактивный абонемент");
        LocalDateTime now = LocalDateTime.now();
        for (ReservationItem item : tx.items(r.id())) {
            LessonInfo lesson = tx.lesson(item.lessonId()).orElseThrow(() -> ApiException.notFound("Занятие не найдено"));
            if (!"scheduled".equals(lesson.status())) throw ApiException.conflict("lesson_cancelled: занятие «" + lesson.directionName() + "» отменено");
            if (!LocalDateTime.parse(lesson.startsAt()).isAfter(now)) throw ApiException.conflict("lesson_started: занятие «" + lesson.directionName() + "» уже началось");
            long free = lesson.capacity() - lesson.activeBookings() - tx.confirmedQuantity(lesson.id(), r.id());
            if (item.quantity() > free) {
                throw ApiException.conflict("no_free_places: на занятие «" + lesson.directionName() + "» свободно мест: " + Math.max(0, free)
                        + ", в заявке: " + item.quantity());
            }
        }
    }

    // ------------------------------------------------------------------ внутренние правила

    private record Prepared(LessonInfo lesson, int quantity) { }

    /**
     * Проверка позиций. Сначала собираются все ошибки полей (422 с путями items[i].lesson_id / items[i].quantity),
     * затем проверяются состояние занятий (409). prefix пустой для одиночной позиции (POST /items).
     */
    private List<Prepared> prepare(Tx tx, List<ReservationItemRequest> items, String prefix, Set<Long> alreadyInDocument) {
        List<FieldError> errors = new ArrayList<>();
        List<Prepared> result = new ArrayList<>();
        Set<Long> seen = new HashSet<>(alreadyInDocument);
        for (int i = 0; i < items.size(); i++) {
            ReservationItemRequest item = items.get(i);
            String path = prefix.isEmpty() ? "" : prefix + "[" + i + "].";
            Optional<LessonInfo> lesson = tx.lesson(item.lesson_id);
            if (lesson.isEmpty()) { errors.add(new FieldError(path + "lesson_id", "Занятие не найдено")); continue; }
            if (!seen.add(item.lesson_id)) { errors.add(new FieldError(path + "lesson_id", "Это занятие уже есть в заявке")); continue; }
            if (item.quantity > lesson.get().capacity()) {
                errors.add(new FieldError(path + "quantity", "Количество мест не может превышать вместимость группы (" + lesson.get().capacity() + ")"));
                continue;
            }
            result.add(new Prepared(lesson.get(), item.quantity));
        }
        if (!errors.isEmpty()) throw ApiException.validation(errors);
        LocalDateTime now = LocalDateTime.now();
        for (Prepared p : result) {
            if (!"scheduled".equals(p.lesson.status())) throw ApiException.conflict("lesson_cancelled: занятие «" + p.lesson.directionName() + "» отменено");
            if (!LocalDateTime.parse(p.lesson.startsAt()).isAfter(now)) throw ApiException.conflict("lesson_started: занятие «" + p.lesson.directionName() + "» уже началось");
        }
        return result;
    }

    /** Итог документа всегда равен сумме строк; пересчитывается после любого изменения позиций. */
    private Reservation recalculate(Tx tx, long id, AuthUser actor) {
        tx.updateTotal(id, tx.sumAmountCents(id), now());
        return view(tx, id, actor);
    }

    private Reservation loadFor(Tx tx, long id, AuthUser actor) {
        Reservation r = tx.header(id).orElseThrow(() -> ApiException.notFound("Заявка не найдена"));
        authorize(actor, r);
        return r;
    }

    private Reservation view(Tx tx, long id, AuthUser actor) {
        Reservation r = tx.find(id).orElseThrow(() -> ApiException.notFound("Заявка не найдена"));
        authorize(actor, r);
        return r.forActor(transitionsFor(actor, r), r.statusEnum().itemsEditable());
    }

    private void authorize(AuthUser actor, Reservation r) {
        if (actor.isAdmin()) return;
        if (actor.isClient() && r.clientId() == actor.getId()) return;
        throw ApiException.forbidden("Нет доступа к этой заявке");
    }

    private List<String> transitionsFor(AuthUser actor, Reservation r) {
        ReservationStatus s = r.statusEnum();
        if (actor.isAdmin()) return s.allowedNext().stream().map(ReservationStatus::code).toList();
        return s.canMoveTo(ReservationStatus.CANCELLED) ? List.of(ReservationStatus.CANCELLED.code()) : List.of();
    }

    private void requireEditable(Reservation r) {
        if (!r.statusEnum().itemsEditable()) {
            throw ApiException.conflict("items_locked: позиции можно менять только в статусе «new», сейчас «" + r.status() + "»");
        }
    }

    private void requireClientOrAdmin(AuthUser actor) {
        if (!actor.isAdmin() && !actor.isClient()) throw ApiException.forbidden("Заявки доступны клиенту и администратору");
    }

    private String canonical(long clientId, ReservationCreateRequest request) {
        StringBuilder sb = new StringBuilder("reservation|").append(clientId).append('|').append(request.comment == null ? "" : request.comment.trim());
        for (ReservationItemRequest item : request.items) sb.append('|').append(item.lesson_id).append(':').append(item.quantity);
        return sb.toString();
    }

    static String number(long id) { return String.format("ZP-%d-%05d", LocalDate.now().getYear(), id); }

    private String now() { return LocalDateTime.now().format(TS); }
}

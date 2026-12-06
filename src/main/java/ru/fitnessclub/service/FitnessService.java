package ru.fitnessclub.service;

import org.mindrot.jbcrypt.BCrypt;
import ru.fitnessclub.db.UniqueViolationException;
import ru.fitnessclub.domain.AuthUser;
import ru.fitnessclub.dto.AttendanceRequest;
import ru.fitnessclub.dto.BookingRequest;
import ru.fitnessclub.dto.LessonRequest;
import ru.fitnessclub.dto.LoginRequest;
import ru.fitnessclub.dto.MembershipRequest;
import ru.fitnessclub.dto.RegisterRequest;
import ru.fitnessclub.dto.UserCreateRequest;
import ru.fitnessclub.dto.UserUpdateRequest;
import ru.fitnessclub.exception.ApiException;
import ru.fitnessclub.repository.FitnessRepository;
import ru.fitnessclub.repository.FitnessRepository.LessonFilter;
import ru.fitnessclub.repository.FitnessRepository.Tx;
import ru.fitnessclub.service.Idempotency.Created;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Бизнес-правила записи на групповые занятия, расписания, ролей и учёта посещаемости.
 * Репозиторий только читает и пишет; проверки выполняются здесь, внутри транзакции (repository.tx).
 */
public class FitnessService {
    public static final String BOOKING_SCOPE = "booking";

    private final FitnessRepository repository;
    private final JwtService jwt;
    private final String dummyHash = BCrypt.hashpw("not-a-real-password", BCrypt.gensalt(10));

    public FitnessService(FitnessRepository repository, JwtService jwt) {
        this.repository = repository;
        this.jwt = jwt;
    }

    // ------------------------------------------------------------------ аутентификация

    public Map<String, Object> login(LoginRequest request) {
        String email = normalizeEmail(request.email);
        Optional<Map<String, Object>> found = repository.findUserByEmail(email);
        if (found.isEmpty()) {
            BCrypt.checkpw(request.password, dummyHash);
            throw ApiException.unauthorized("Неверный email или пароль");
        }
        Map<String, Object> user = found.get();
        if (!BCrypt.checkpw(request.password, String.valueOf(user.get("password_hash")))) {
            throw ApiException.unauthorized("Неверный email или пароль");
        }
        return authResponse(user);
    }

    public Map<String, Object> register(RegisterRequest request) {
        String fullName = normalizeText(request.full_name);
        String email = normalizeEmail(request.email);
        String phone = normalizeText(request.phone);
        if (fullName.length() < 2) throw ApiException.validation("full_name", "Укажите ФИО");
        validatePhone(phone);
        String hash = BCrypt.hashpw(request.password, BCrypt.gensalt(10));
        boolean consent = Boolean.TRUE.equals(request.reminders_consent);
        Map<String, Object> user = repository.tx(tx -> {
            try {
                long id = tx.insertUser(fullName, email, phone, hash, "client", "inactive", consent, LocalDateTime.now().toString());
                return tx.userView(id).orElseThrow(() -> ApiException.notFound("Пользователь не найден"));
            } catch (UniqueViolationException e) {
                throw ApiException.conflict("Пользователь с таким email уже зарегистрирован");
            }
        });
        return authResponse(user);
    }

    private Map<String, Object> authResponse(Map<String, Object> user) {
        long id = number(user.get("id"));
        String email = String.valueOf(user.get("email"));
        String role = String.valueOf(user.get("role"));
        return tokenResponse(jwt.issue(id, email, role), user);
    }

    private Map<String, Object> tokenResponse(String token, Map<String, Object> user) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("access_token", token);
        result.put("token_type", "Bearer");
        result.put("expires_in", jwt.getTtlSeconds());
        result.put("user", safeUser(user));
        return result;
    }

    /** Восстановление сессии по HttpOnly-cookie: возвращает тот же токен и актуальные данные пользователя. */
    public Map<String, Object> session(String token) {
        AuthUser user = reload(jwt.verify(token));
        return tokenResponse(token, me(user));
    }

    /**
     * Сверяет токен с базой: учётная запись должна существовать, а роль берётся из БД.
     * Так смена роли и удаление пользователя действуют сразу, а не по истечении срока токена.
     */
    public AuthUser reload(AuthUser fromToken) {
        Map<String, Object> user = repository.findUser(fromToken.getId())
                .orElseThrow(() -> ApiException.unauthorized("Учётная запись не найдена"));
        return new AuthUser(fromToken.getId(), String.valueOf(user.get("email")), String.valueOf(user.get("role")));
    }

    public AuthUser verifyToken(String token) { return jwt.verify(token); }

    public Map<String, Object> me(AuthUser current) {
        return repository.findUser(current.getId()).orElseThrow(() -> ApiException.unauthorized("Учётная запись не найдена"));
    }

    public Map<String, Object> safeUser(Map<String, Object> raw) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (String key : List.of("id", "full_name", "email", "phone", "role", "membership_status", "reminders_consent", "created_at")) {
            if (raw.containsKey(key)) result.put(key, raw.get(key));
        }
        return result;
    }

    // ------------------------------------------------------------------ расписание

    public Map<String, Object> listLessons(String date, Long directionId, Long trainerId, String status, AuthUser current,
                                            int page, int limit) {
        if (date != null && !date.isBlank()) {
            try { LocalDate.parse(date); }
            catch (DateTimeParseException ex) { throw ApiException.validation("date", "Дата должна быть в формате ГГГГ-ММ-ДД"); }
        }
        if (status != null && !status.isBlank() && !List.of("scheduled", "cancelled").contains(status)) {
            throw ApiException.validation("status", "Допустимые значения: scheduled или cancelled");
        }
        if (current != null && current.isTrainer()) {
            if (trainerId != null && trainerId != current.getId()) throw ApiException.forbidden("Тренер может просматривать только свои занятия");
            trainerId = current.getId();
        }
        boolean includePast = current != null && (current.isAdmin() || current.isTrainer());
        LessonFilter filter = new LessonFilter(date, directionId, trainerId, status == null || status.isBlank() ? null : status, includePast);
        List<Map<String, Object>> items = repository.lessons(filter, current == null ? null : current.getId(), limit, (page - 1) * limit);
        Map<String, Object> result = pageResult(items, repository.countLessons(filter), page, limit);
        result.put("summary", repository.lessonSummary(filter));
        return result;
    }

    public Map<String, Object> getLesson(long id, AuthUser current) {
        return repository.lesson(id, current == null ? null : current.getId())
                .orElseThrow(() -> ApiException.notFound("Занятие не найдено"));
    }

    public Map<String, Object> createLesson(LessonRequest request) {
        LocalDateTime startsAt = futureStart(request);
        String status = request.status == null ? "scheduled" : request.status;
        long price = request.price == null ? 1500L : cents(request.price);
        return repository.tx(tx -> {
            validateLessonRefs(tx, request);
            ensureNoOverlap(tx, 0, request.hall_id, request.trainer_id, startsAt, request.duration_min);
            long id = tx.insertLesson(request.direction_id, request.hall_id, request.trainer_id, startsAt.toString(),
                    request.duration_min, request.capacity, status, price, LocalDateTime.now().toString());
            return tx.lessonView(id, null).orElseThrow(() -> ApiException.notFound("Занятие не найдено"));
        });
    }

    public Map<String, Object> updateLesson(long id, LessonRequest request) {
        LocalDateTime startsAt = futureStart(request);
        String status = request.status == null ? "scheduled" : request.status;
        Long price = request.price == null ? null : cents(request.price);
        return repository.tx(tx -> {
            if (tx.lessonRow(id).isEmpty()) throw ApiException.notFound("Занятие не найдено");
            validateLessonRefs(tx, request);
            ensureNoOverlap(tx, id, request.hall_id, request.trainer_id, startsAt, request.duration_min);
            if (request.capacity < tx.countActiveBookings(id)) {
                throw ApiException.conflict("Вместимость не может быть меньше количества действующих записей");
            }
            tx.updateLesson(id, request.direction_id, request.hall_id, request.trainer_id, startsAt.toString(),
                    request.duration_min, request.capacity, status, price, LocalDateTime.now().toString());
            if ("cancelled".equals(status)) {
                // Отмена занятия снимает все записи и отменяет ожидающие напоминания.
                tx.cancelActiveBookings(id);
                tx.cancelPendingRemindersForLesson(id);
            }
            return tx.lessonView(id, null).orElseThrow(() -> ApiException.notFound("Занятие не найдено"));
        });
    }

    private LocalDateTime futureStart(LessonRequest request) {
        LocalDateTime startsAt = parseStart(request.starts_at);
        if (!startsAt.isAfter(LocalDateTime.now())) throw ApiException.validation("starts_at", "Дата и время занятия должны быть в будущем");
        return startsAt;
    }

    private void validateLessonRefs(Tx tx, LessonRequest r) {
        if (!tx.directionExists(r.direction_id)) throw ApiException.validation("direction_id", "Направление не найдено");
        if (!tx.hallExists(r.hall_id)) throw ApiException.validation("hall_id", "Зал не найден");
        if (!tx.trainerExists(r.trainer_id)) throw ApiException.validation("trainer_id", "Выберите пользователя с ролью тренера");
    }

    private void ensureNoOverlap(Tx tx, long lessonId, long hallId, long trainerId, LocalDateTime startsAt, int duration) {
        LocalDateTime endsAt = startsAt.plusMinutes(duration);
        for (Map<String, Object> row : tx.overlapCandidates(lessonId, hallId, trainerId)) {
            LocalDateTime existingStart = LocalDateTime.parse(String.valueOf(row.get("starts_at")));
            LocalDateTime existingEnd = existingStart.plusMinutes(((Number) row.get("duration_min")).intValue());
            if (startsAt.isBefore(existingEnd) && endsAt.isAfter(existingStart)) {
                if (((Number) row.get("hall_id")).longValue() == hallId) throw ApiException.conflict("Выбранный зал уже занят в это время");
                throw ApiException.conflict("У выбранного тренера уже есть занятие в это время");
            }
        }
    }

    // ------------------------------------------------------------------ записи на занятия

    public Created<Map<String, Object>> createBooking(BookingRequest request, AuthUser current, String idempotencyKey) {
        long clientId;
        if (current.isAdmin()) {
            if (request.client_id == null) throw ApiException.validation("client_id", "Для записи администратором выберите клиента");
            clientId = request.client_id;
        } else if (current.isClient()) {
            if (request.client_id != null && request.client_id != current.getId()) throw ApiException.forbidden("Нельзя записывать другого клиента");
            clientId = current.getId();
        } else {
            throw ApiException.forbidden("Записывать клиентов может клиент или администратор");
        }
        String key = Idempotency.normalizeKey(idempotencyKey);
        String hash = Idempotency.fingerprint("booking|" + request.lesson_id + "|" + clientId);
        long lessonId = request.lesson_id;
        final long targetClient = clientId;
        return repository.tx(tx -> {
            if (!tx.touchLesson(lessonId)) throw ApiException.notFound("Занятие не найдено");
            if (key != null) {
                // Ключ принадлежит автору запроса (а не клиенту): запись от имени админа не конфликтует с чужими ключами.
                Optional<FitnessRepository.IdempotencyRow> prior = tx.idempotency(key, current.getId(), BOOKING_SCOPE);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw Idempotency.keyReuse();
                    return new Created<>(tx.bookingView(prior.get().resourceId()).orElseThrow(() -> ApiException.notFound("Запись не найдена")), true);
                }
            }
            Map<String, Object> booking = book(tx, lessonId, targetClient, false);
            if (key != null) tx.saveIdempotency(key, current.getId(), BOOKING_SCOPE, hash, number(booking.get("id")), LocalDateTime.now().toString());
            return new Created<>(booking, false);
        });
    }

    public Map<String, Object> addWalkIn(long lessonId, long clientId, AuthUser current) {
        requireRole(current, AuthUser.ROLE_TRAINER);
        Map<String, Object> lesson = repository.lesson(lessonId, current.getId())
                .orElseThrow(() -> ApiException.notFound("Занятие не найдено"));
        if (number(lesson.get("trainer_id")) != current.getId()) throw ApiException.forbidden("Можно добавлять участников только в свои группы");
        return trainerSafeBooking(repository.tx(tx -> book(tx, lessonId, clientId, true)));
    }

    /** Правила записи: абонемент, статус и время занятия, дубликат, вместимость, напоминание. */
    private Map<String, Object> book(Tx tx, long lessonId, long clientId, boolean walkIn) {
        if (!tx.touchLesson(lessonId)) throw ApiException.notFound("Занятие не найдено");
        Map<String, Object> lesson = tx.lessonRow(lessonId).orElseThrow(() -> ApiException.notFound("Занятие не найдено"));
        Map<String, Object> client = tx.client(clientId).orElseThrow(() -> ApiException.validation("client_id", "Клиент не найден"));
        if (!"active".equals(client.get("membership_status"))) throw ApiException.conflict("membership_inactive: у клиента неактивный абонемент");
        if (!"scheduled".equals(lesson.get("status"))) throw ApiException.conflict("lesson_cancelled: занятие отменено");
        LocalDateTime startsAt = LocalDateTime.parse(String.valueOf(lesson.get("starts_at")));
        LocalDateTime now = LocalDateTime.now();
        if (!walkIn && !startsAt.isAfter(now)) throw ApiException.conflict("lesson_started: занятие уже началось");
        if (walkIn && now.isAfter(startsAt.plusMinutes(((Number) lesson.get("duration_min")).intValue()))) {
            throw ApiException.conflict("lesson_finished: занятие уже завершилось");
        }
        Optional<Map<String, Object>> existing = tx.bookingByPair(lessonId, clientId);
        if (existing.isPresent() && "active".equals(existing.get().get("status"))) throw ApiException.conflict("already_booked: клиент уже записан на это занятие");
        if (tx.countActiveBookings(lessonId) >= ((Number) lesson.get("capacity")).intValue()) throw ApiException.conflict("no_free_places: свободных мест нет");

        long bookingId;
        if (existing.isPresent()) {
            bookingId = number(existing.get().get("id"));
            tx.reactivateBooking(bookingId, now.toString(), walkIn);
        } else {
            bookingId = tx.insertBooking(lessonId, clientId, now.toString(), walkIn);
        }
        // Напоминание ставится в очередь только при явном согласии клиента.
        if (((Number) client.get("reminders_consent")).intValue() == 1) {
            tx.upsertReminder(bookingId, String.valueOf(client.get("email")), "Напоминание о тренировке в FitClub",
                    "Здравствуйте, " + client.get("full_name") + "! Напоминаем о вашем групповом занятии: " + lesson.get("starts_at") + ". До встречи в FitClub!",
                    startsAt.minusHours(24).toString());
        }
        return tx.bookingView(bookingId).orElseThrow(() -> ApiException.notFound("Запись не найдена"));
    }

    public List<Map<String, Object>> myBookings(AuthUser current) {
        requireRole(current, AuthUser.ROLE_CLIENT);
        return repository.myBookings(current.getId());
    }

    public Map<String, Object> cancelBooking(long bookingId, AuthUser current) {
        return repository.tx(tx -> {
            Map<String, Object> booking = tx.bookingView(bookingId).orElseThrow(() -> ApiException.notFound("Запись не найдена"));
            if (!current.isAdmin() && number(booking.get("client_id")) != current.getId()) {
                throw ApiException.forbidden("Можно отменять только собственные записи");
            }
            if (!"active".equals(booking.get("status"))) throw ApiException.conflict("Запись уже отменена");
            if (!LocalDateTime.parse(String.valueOf(booking.get("starts_at"))).isAfter(LocalDateTime.now())) {
                throw ApiException.conflict("lesson_started: отменить запись после начала занятия нельзя");
            }
            tx.markBookingCancelled(bookingId);
            tx.cancelPendingReminder(bookingId);
            return tx.bookingView(bookingId).orElseThrow(() -> ApiException.notFound("Запись не найдена"));
        });
    }

    public List<Map<String, Object>> groupBookings(long lessonId, AuthUser current) {
        Map<String, Object> lesson = repository.lesson(lessonId, current.getId())
                .orElseThrow(() -> ApiException.notFound("Занятие не найдено"));
        if (current.isTrainer() && number(lesson.get("trainer_id")) != current.getId()) {
            throw ApiException.forbidden("Можно просматривать только свои группы");
        }
        if (!current.isTrainer() && !current.isAdmin()) throw ApiException.forbidden("Недостаточно прав для просмотра списка группы");
        List<Map<String, Object>> rows = repository.groupBookings(lessonId);
        // Тренер видит имя и статус абонемента, но не контакты клиента.
        if (current.isTrainer()) rows.forEach(row -> row.remove("client_email"));
        return rows;
    }

    public Map<String, Object> markAttendance(long bookingId, AttendanceRequest request, AuthUser current) {
        requireRole(current, AuthUser.ROLE_TRAINER);
        return trainerSafeBooking(repository.tx(tx -> {
            Map<String, Object> booking = tx.bookingView(bookingId).orElseThrow(() -> ApiException.notFound("Запись не найдена"));
            Map<String, Object> lesson = tx.lessonRow(number(booking.get("lesson_id"))).orElseThrow(() -> ApiException.notFound("Занятие не найдено"));
            if (number(lesson.get("trainer_id")) != current.getId()) throw ApiException.forbidden("Отмечать посещение можно только в своих группах");
            if (!"scheduled".equals(lesson.get("status"))) throw ApiException.conflict("Нельзя отмечать посещение отменённого занятия");
            if (tx.setAttendance(bookingId, request.attendance) == 0) throw ApiException.notFound("Действующая запись не найдена");
            return tx.bookingView(bookingId).orElseThrow(() -> ApiException.notFound("Запись не найдена"));
        }));
    }

    /** Минимальный ответ тренеру: без email и других контактных сведений клиента. */
    private Map<String, Object> trainerSafeBooking(Map<String, Object> raw) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (String key : List.of("id", "lesson_id", "client_id", "status", "attendance", "is_walk_in",
                "client_name", "membership_status", "direction_name", "starts_at", "capacity", "free_places")) {
            if (raw.containsKey(key)) result.put(key, raw.get(key));
        }
        return result;
    }

    // ------------------------------------------------------------------ пользователи

    public Map<String, Object> listUsers(String role, String query, AuthUser current, int page, int limit) {
        if (role != null && !role.isBlank() && !List.of("client", "trainer", "admin").contains(role)) {
            throw ApiException.validation("role", "Неизвестная роль пользователя");
        }
        String roleFilter = role == null || role.isBlank() ? null : role;
        if (current.isAdmin()) {
            List<Map<String, Object>> items = repository.listUsers(roleFilter, query, null, limit, (page - 1) * limit);
            return pageResult(items, repository.countUsers(roleFilter, query, null), page, limit);
        }
        // Тренеру для регистрации пришедшего без записи участника доступен только справочник активных клиентов.
        if (current.isTrainer() && "client".equals(roleFilter)) {
            List<Map<String, Object>> items = repository.listUsers("client", query, "active", limit, (page - 1) * limit).stream()
                    .map(item -> {
                        Map<String, Object> safe = new LinkedHashMap<>();
                        safe.put("id", item.get("id")); safe.put("full_name", item.get("full_name"));
                        safe.put("membership_status", item.get("membership_status"));
                        return safe;
                    }).toList();
            return pageResult(items, repository.countUsers("client", query, "active"), page, limit);
        }
        throw ApiException.forbidden("Недостаточно прав для просмотра пользователей");
    }

    public Map<String, Object> createUser(UserCreateRequest request, AuthUser current) {
        requireRole(current, AuthUser.ROLE_ADMIN);
        String fullName = normalizeText(request.full_name);
        String email = normalizeEmail(request.email);
        String phone = normalizeText(request.phone);
        validatePhone(phone);
        String membership = request.membership_status == null ? "inactive" : request.membership_status;
        String hash = BCrypt.hashpw(request.password, BCrypt.gensalt(10));
        return safeUser(repository.tx(tx -> {
            try {
                long id = tx.insertUser(fullName, email, phone, hash, request.role, membership,
                        Boolean.TRUE.equals(request.reminders_consent), LocalDateTime.now().toString());
                return tx.userView(id).orElseThrow(() -> ApiException.notFound("Пользователь не найден"));
            } catch (UniqueViolationException e) {
                throw ApiException.conflict("Пользователь с таким email уже существует");
            }
        }));
    }

    public Map<String, Object> updateUser(long id, UserUpdateRequest request, AuthUser current) {
        requireRole(current, AuthUser.ROLE_ADMIN);
        String fullName = normalizeText(request.full_name);
        String email = normalizeEmail(request.email);
        String phone = normalizeText(request.phone);
        validatePhone(phone);
        String role = request.role == null || request.role.isBlank() ? "client" : request.role;
        if (!List.of("client", "trainer", "admin").contains(role)) throw ApiException.validation("role", "Неизвестная роль");
        boolean consent = Boolean.TRUE.equals(request.reminders_consent);
        return safeUser(repository.tx(tx -> {
            try {
                if (tx.updateUser(id, fullName, email, phone, role, consent) == 0) throw ApiException.notFound("Пользователь не найден");
            } catch (UniqueViolationException e) {
                throw ApiException.conflict("Пользователь с таким email уже существует");
            }
            if (!consent) tx.cancelPendingRemindersForClient(id);
            return tx.userView(id).orElseThrow(() -> ApiException.notFound("Пользователь не найден"));
        }));
    }

    public Map<String, Object> updateMembership(long id, MembershipRequest request, AuthUser current) {
        requireRole(current, AuthUser.ROLE_ADMIN);
        return safeUser(repository.tx(tx -> {
            if (tx.updateMembership(id, request.membership_status) == 0) throw ApiException.notFound("Клиент не найден");
            return tx.userView(id).orElseThrow(() -> ApiException.notFound("Клиент не найден"));
        }));
    }

    // ------------------------------------------------------------------ отчёт и справочники

    public Map<String, Object> report(String from, String to, AuthUser current) {
        requireRole(current, AuthUser.ROLE_ADMIN);
        LocalDate start;
        LocalDate end;
        try {
            start = from == null || from.isBlank() ? LocalDate.now().minusDays(30) : LocalDate.parse(from);
            end = to == null || to.isBlank() ? LocalDate.now().plusDays(30) : LocalDate.parse(to);
        } catch (DateTimeParseException ex) {
            throw ApiException.validation("from", "Даты должны быть в формате ГГГГ-ММ-ДД");
        }
        if (end.isBefore(start)) throw ApiException.validation("to", "Дата окончания периода должна быть не раньше даты начала");
        List<Map<String, Object>> items = repository.attendanceReport(start.toString(), end.toString());
        long total = items.size();
        long booked = 0, present = 0, absent = 0, capacity = 0;
        for (Map<String, Object> row : items) {
            booked += number(row.get("booked")); present += number(row.get("present"));
            absent += number(row.get("absent")); capacity += number(row.get("capacity"));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("from", start.toString()); result.put("to", end.toString());
        result.put("summary", Map.of("lessons", total, "bookings", booked, "present", present, "absent", absent,
                "occupancy_percent", capacity == 0 ? 0 : Math.round(booked * 1000.0 / capacity) / 10.0,
                "no_show_percent", present + absent == 0 ? 0 : Math.round(absent * 1000.0 / (present + absent)) / 10.0));
        result.put("items", items);
        return result;
    }

    public List<Map<String, Object>> directions() { return repository.directions(); }
    public List<Map<String, Object>> halls() { return repository.halls(); }

    // ------------------------------------------------------------------ помощники

    private LocalDateTime parseStart(String value) {
        try { return LocalDateTime.parse(value); }
        catch (Exception ex) { throw ApiException.validation("starts_at", "Ожидается дата и время в формате ГГГГ-ММ-ДДTЧЧ:ММ"); }
    }

    private long cents(BigDecimal price) { return price.movePointRight(2).longValueExact(); }

    private void requireRole(AuthUser user, String role) {
        if (!role.equals(user.getRole())) throw ApiException.forbidden("Недостаточно прав для выполнения операции");
    }

    private void validatePhone(String phone) {
        if (!phone.isEmpty() && !phone.matches("^[+0-9()\\-\\s]{6,30}$")) throw ApiException.validation("phone", "Некорректный номер телефона");
    }

    private String normalizeText(String value) { return value == null ? "" : value.replaceAll("\\s+", " ").trim(); }
    private String normalizeEmail(String value) { return normalizeText(value).toLowerCase(Locale.ROOT); }
    private long number(Object value) { return value instanceof Number ? ((Number) value).longValue() : Long.parseLong(String.valueOf(value)); }

    private Map<String, Object> pageResult(List<Map<String, Object>> items, long total, int page, int limit) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", items); result.put("total", total); result.put("page", page); result.put("limit", limit);
        return result;
    }
}

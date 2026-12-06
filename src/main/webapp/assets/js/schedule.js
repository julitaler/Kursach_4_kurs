/** Расписание, фильтры, состояния списка, запись клиента и SSE-обновления. */
(function () {
  'use strict';
  const FC = window.FitClub;
  const API = FC.api;
  const list = FC.byId('schedule-list');
  const dateInput = FC.byId('filter-date');
  const directionSelect = FC.byId('filter-direction');
  const count = FC.byId('result-count');
  const pagination = FC.byId('schedule-pagination');
  const pageSize = 10;
  let page = 1;
  let total = 0;
  let unsubscribe = null;

  function el(tag, className, text) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined && text !== null) node.textContent = String(text);
    return node;
  }
  function showState(title, message, retry = false) {
    const box = el('div', 'empty-state');
    box.append(el('strong', '', title), el('p', '', message));
    if (retry) {
      box.setAttribute('role', 'alert');
      const button = el('button', 'row-button', 'Повторить');
      button.type = 'button'; button.addEventListener('click', loadLessons); box.append(button);
    }
    list.replaceChildren(box);
  }
  async function loadDirections() {
    const result = await API.get('/directions');
    const selected = new URLSearchParams(location.search).get('direction') || '';
    result.items.forEach((direction) => {
      const option = el('option', '', direction.name); option.value = direction.id;
      if (String(direction.id) === selected) option.selected = true;
      directionSelect.append(option);
    });
  }
  function makeLessonCard(lesson) {
    const card = el('article', `lesson-card${lesson.status === 'cancelled' ? ' is-cancelled' : ''}${Number(lesson.free_places) <= 0 ? ' is-full' : ''}`);
    const time = el('div', 'lesson-time', FC.formatTime(lesson.starts_at));
    time.append(el('span', 'lesson-date', FC.formatWeekday(lesson.starts_at)));
    const info = el('div', 'lesson-info');
    info.append(el('div', 'lesson-name', lesson.direction_name), el('div', 'lesson-detail', `${lesson.duration_min} минут · ${lesson.hall_name}`));
    const trainer = el('div', 'lesson-trainer', `Тренер · ${lesson.trainer_name}`);
    const seats = el('div', 'lesson-seats');
    seats.append(el('strong', '', `${Math.max(0, lesson.free_places)} из ${lesson.capacity}`), el('span', '', 'свободно мест'));
    const bar = el('div', 'seat-bar'); const fill = el('span');
    fill.style.width = `${Math.max(0, Math.min(100, 100 * (Number(lesson.booked_count || 0) / Number(lesson.capacity || 1))))}%`;
    bar.append(fill); seats.append(bar);
    const action = el('div', 'lesson-action');
    const button = el('button', 'button button-small'); button.type = 'button';
    if (lesson.status === 'cancelled') {
      button.textContent = 'Отменено'; button.disabled = true;
    } else if (lesson.my_booking_status === 'active') {
      button.textContent = 'Отменить запись';
      button.classList.add('button-outline');
      button.addEventListener('click', () => cancelLesson(lesson, button));
    } else if (Number(lesson.free_places) <= 0) {
      button.textContent = 'Мест нет'; button.disabled = true; button.classList.add('button-outline');
    } else {
      button.textContent = 'Записаться ↗';
      button.addEventListener('click', () => bookLesson(lesson, button));
    }
    action.append(button);
    if (lesson.my_booking_status === 'cancelled') action.append(el('small', '', 'Можно записаться снова'));
    card.append(time, info, trainer, seats, action);
    return card;
  }

  async function loadLessons() {
    list.setAttribute('aria-busy', 'true');
    list.replaceChildren();
    const loading = el('div', 'loading-panel');
    loading.append(el('span', 'spinner'), el('span', '', 'Загружаем расписание…'));
    list.append(loading);
    count.textContent = 'Загрузка';
    const params = new URLSearchParams({ page: String(page), limit: String(pageSize) });
    if (dateInput.value) params.set('date', dateInput.value);
    if (directionSelect.value) params.set('direction_id', directionSelect.value);
    try {
      const result = await API.get(`/lessons?${params.toString()}`);
      const lessons = result.items || [];
      total = result.total || lessons.length;
      count.textContent = `${total} ${total === 1 ? 'занятие' : 'занятий'}`;
      list.replaceChildren();
      if (!lessons.length) {
        showState('Пока нет занятий', 'Попробуй выбрать другую дату или направление.');
      } else {
        lessons.forEach((lesson) => list.append(makeLessonCard(lesson)));
      }
      pagination.hidden = total <= pageSize;
      FC.byId('page-label').textContent = String(page);
      FC.byId('page-prev').disabled = page <= 1;
      FC.byId('page-next').disabled = page * pageSize >= total;
      FC.byId('schedule-title').textContent = dateInput.value ? FC.formatLongDate(`${dateInput.value}T12:00`) : 'Выбери своё занятие';
    } catch (error) {
      count.textContent = 'Ошибка загрузки';
      showState('Не удалось получить расписание', error.message, true);
    } finally { list.setAttribute('aria-busy', 'false'); }
  }

  async function cancelLesson(lesson, button) {
    if (!lesson.my_booking_id) {
      FC.toast('Не удалось определить запись. Обнови расписание.', 'error');
      await loadLessons();
      return;
    }
    if (!globalThis.confirm(`Отменить запись на «${lesson.direction_name}»?`)) return;
    FC.setLoading(button, true, 'Отменяем…');
    try {
      await API.delete(`/bookings/${lesson.my_booking_id}`);
      FC.toast('Запись отменена. Место снова доступно.', 'success');
      await loadLessons();
    } catch (error) {
      FC.toastError(error, () => cancelLesson(lesson, button));
      if (!error.retryable) await loadLessons();
    } finally { FC.setLoading(button, false); }
  }

  async function bookLesson(lesson, button) {
    const user = API.getToken() ? API.getUser() : await API.restoreSession();
    if (!user) {
      const next = encodeURIComponent('schedule.jsp'); location.assign(`login.jsp?next=${next}`); return;
    }
    // Ключ живёт, пока нет определённого ответа: повтор после сбоя сети не создаст вторую запись.
    const scope = `booking_${lesson.id}`;
    FC.setLoading(button, true, 'Записываем…');
    try {
      await API.post('/bookings', { lesson_id: lesson.id }, { headers: { 'Idempotency-Key': API.idempotency.forScope(scope) } });
      API.idempotency.release(scope);
      FC.toast('Место забронировано. Увидимся на тренировке!', 'success');
      await loadLessons();
    } catch (error) {
      if (error.retryable) {
        FC.toastError(error, () => bookLesson(lesson, button));
      } else {
        API.idempotency.release(scope);
        FC.toast(error.message, 'error');
        if (error.status === 422) Object.values(error.fieldErrors).forEach((message) => FC.toast(message, 'error'));
        await loadLessons();
      }
    } finally { FC.setLoading(button, false); }
  }

  dateInput.addEventListener('change', () => { page = 1; loadLessons(); });
  directionSelect.addEventListener('change', () => { page = 1; loadLessons(); });
  FC.byId('reset-filters').addEventListener('click', () => { dateInput.value = ''; directionSelect.value = ''; page = 1; loadLessons(); });
  FC.byId('page-prev').addEventListener('click', () => { page = Math.max(1, page - 1); loadLessons(); });
  FC.byId('page-next').addEventListener('click', () => { page += 1; loadLessons(); });

  (async function init() {
    try { await loadDirections(); }
    catch (error) { FC.toast(`Не удалось загрузить направления: ${error.message}`, 'error'); }
    await loadLessons();
    // Расписание публично; если сессия жива (в том числе только по cookie), включаем обновления и кабинет.
    const user = await API.restoreSession();
    if (user) {
      unsubscribe = API.subscribeEvents((eventName) => {
        if (eventName.startsWith('lesson.') || eventName.startsWith('booking.')) loadLessons();
      }, (state) => FC.setConnectionState('connection-status', state));
      FC.byId('schedule-account-link').textContent = 'Мой кабинет';
      FC.byId('schedule-account-link').href = FC.roleHome(user.role);
      loadLessons();
    }
  }());
  window.addEventListener('pagehide', () => { if (unsubscribe) unsubscribe(); });
}());

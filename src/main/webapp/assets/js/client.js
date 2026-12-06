/** Личный кабинет клиента: текущие записи, посещения и отмена бронирования. */
(function () {
  'use strict';
  const FC = window.FitClub;
  const API = FC.api;

  function node(tag, className, text) {
    const item = document.createElement(tag);
    if (className) item.className = className;
    if (text !== undefined && text !== null) item.textContent = String(text);
    return item;
  }
  function empty(target, title, text, isError = false) {
    const box = node('div', 'empty-state'); box.append(node('strong', '', title), node('p', '', text));
    if (isError) {
      box.setAttribute('role', 'alert');
      const retry = node('button', 'button button-outline button-small', 'Повторить'); retry.type = 'button';
      retry.addEventListener('click', load); box.append(retry);
    }
    target.replaceChildren(box);
  }
  function makeBookingCard(booking, upcoming) {
    const card = node('article', 'booking-card');
    const main = node('div', 'booking-card-main');
    const date = new Date(String(booking.starts_at).replace(' ', 'T'));
    const dateBlock = node('div', 'booking-date-block');
    dateBlock.append(node('strong', '', Number.isNaN(date.getTime()) ? '—' : new Intl.DateTimeFormat('ru-RU', { day: '2-digit' }).format(date)),
      node('span', '', Number.isNaN(date.getTime()) ? '' : new Intl.DateTimeFormat('ru-RU', { month: 'short' }).format(date)));
    const detail = node('div');
    detail.append(node('h3', '', booking.direction_name), node('p', '', `${FC.formatTime(booking.starts_at)} · ${booking.duration_min} мин. · ${booking.hall_name}`),
      node('p', '', `Тренер: ${booking.trainer_name}`));
    main.append(dateBlock, detail);
    const actions = node('div', 'booking-actions');
    let stateText = 'Запись активна';
    let stateClass = 'status-pill';
    if (booking.status === 'cancelled' || booking.lesson_status === 'cancelled') { stateText = 'Отменено'; stateClass += ' cancelled'; }
    else if (!upcoming && booking.attendance === 'present') stateText = 'Посещено';
    else if (!upcoming && booking.attendance === 'absent') { stateText = 'Неявка'; stateClass += ' cancelled'; }
    else if (!upcoming) { stateText = 'Ожидает отметки'; stateClass += ' neutral'; }
    actions.append(node('span', stateClass, stateText));
    if (upcoming && booking.status === 'active' && booking.lesson_status !== 'cancelled') {
      const cancel = node('button', '', 'Отменить запись'); cancel.type = 'button';
      cancel.addEventListener('click', () => cancelBooking(booking, cancel)); actions.append(cancel);
    }
    card.append(main, actions);
    return card;
  }

  async function load() {
    const upcomingTarget = FC.byId('client-upcoming');
    const historyTarget = FC.byId('client-history');
    upcomingTarget.setAttribute('aria-busy', 'true'); historyTarget.setAttribute('aria-busy', 'true');
    try {
      const [user, result] = await Promise.all([API.get('/auth/me'), API.get('/bookings/my')]);
      if (user.role !== 'client') { FC.redirectForRole(user.role); return; }
      FC.byId('client-name').textContent = user.full_name;
      FC.byId('client-first-name').textContent = (user.full_name || 'друг').split(' ')[0] + '!';
      const membership = FC.byId('membership-badge');
      const activeMembership = user.membership_status === 'active';
      membership.classList.toggle('inactive', !activeMembership);
      membership.replaceChildren(node('span', 'live-dot'), document.createTextNode(activeMembership ? 'Абонемент активен' : 'Абонемент неактивен'));
      const bookings = (result.items || []).slice().sort((a, b) => String(a.starts_at).localeCompare(String(b.starts_at)));
      const now = new Date();
      const upcoming = bookings.filter((b) => b.status === 'active' && b.lesson_status !== 'cancelled' && new Date(String(b.starts_at).replace(' ', 'T')) >= now);
      const history = bookings.filter((b) => !upcoming.includes(b)).sort((a, b) => String(b.starts_at).localeCompare(String(a.starts_at)));
      FC.byId('client-active-count').textContent = String(upcoming.length);
      FC.byId('client-visit-count').textContent = String(bookings.filter((b) => b.attendance === 'present').length);
      FC.byId('client-reminders').textContent = user.reminders_consent ? 'Включены' : 'Выключены';
      upcomingTarget.replaceChildren();
      if (!upcoming.length) empty(upcomingTarget, 'Пока нет записей', 'Открой расписание и выбери тренировку, которая подходит тебе по времени.');
      else upcoming.forEach((b) => upcomingTarget.append(makeBookingCard(b, true)));
      historyTarget.replaceChildren();
      if (!history.length) empty(historyTarget, 'История пока пуста', 'После первой тренировки здесь появятся посещения и отменённые записи.');
      else history.forEach((b) => historyTarget.append(makeBookingCard(b, false)));
    } catch (error) {
      empty(upcomingTarget, 'Не удалось загрузить записи', error.message, true);
    } finally { upcomingTarget.setAttribute('aria-busy', 'false'); historyTarget.setAttribute('aria-busy', 'false'); }
  }

  async function cancelBooking(booking, button) {
    if (!button.dataset.retry && !confirm(`Отменить запись на «${booking.direction_name}»?`)) return;
    FC.setLoading(button, true, 'Отменяем…');
    try { await API.delete(`/bookings/${booking.id}`); FC.toast('Запись отменена', 'success'); await load(); }
    catch (error) { FC.toastError(error, () => cancelBooking(booking, button)); }
    finally { FC.setLoading(button, false); }
  }

  document.querySelectorAll('[data-logout]').forEach((button) => button.addEventListener('click', API.logout));

  async function start() {
    // Токен в sessionStorage может отсутствовать после перезапуска браузера, а HttpOnly-cookie ещё жива.
    const user = await API.restoreSession();
    if (!user) { location.replace('login.jsp?next=' + encodeURIComponent(location.pathname)); return; }
    load();
    const stop = API.subscribeEvents((name) => {
      if (name.startsWith('booking.') || name.startsWith('lesson.')) load();
    }, (state) => FC.setConnectionState('connection-status', state));
    window.addEventListener('pagehide', stop, { once: true });
  }
  start();
}());

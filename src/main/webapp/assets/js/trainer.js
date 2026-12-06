/** Кабинет тренера: собственные группы, список участников, отметка посещаемости и walk-in. */
(function () {
  'use strict';
  const FC = window.FitClub;
  const API = FC.api;
  let selectedLesson = null;
  let lessonCache = [];
  let activeClients = [];
  let stopEvents = null;

  function node(tag, cls, text) { const n = document.createElement(tag); if (cls) n.className = cls; if (text !== undefined) n.textContent = String(text); return n; }
  function showEmpty(target, title, message, retry) {
    const box = node('div', 'empty-state'); box.append(node('strong', '', title), node('p', '', message));
    if (retry) {
      box.setAttribute('role', 'alert');
      const button = node('button', 'button button-outline button-small', 'Повторить'); button.type = 'button';
      button.addEventListener('click', retry); box.append(button);
    }
    target.replaceChildren(box);
  }

  async function loadLessons() {
    const target = FC.byId('trainer-lessons'); target.setAttribute('aria-busy', 'true');
    try {
      const result = await API.get('/lessons?page=1&limit=100');
      lessonCache = result.items || [];
      FC.byId('trainer-lesson-count').textContent = String(lessonCache.length);
      target.replaceChildren();
      if (!lessonCache.length) { showEmpty(target, 'Занятий пока нет', 'Администратор добавит ваши группы в расписание.'); return; }
      lessonCache.forEach((lesson) => {
        const button = node('button', `trainer-lesson-item${selectedLesson && selectedLesson.id === lesson.id ? ' is-active' : ''}`);
        button.type = 'button';
        button.append(node('strong', '', `${FC.formatTime(lesson.starts_at)} · ${lesson.direction_name}`),
          node('span', '', `${FC.formatWeekday(lesson.starts_at)} · ${lesson.hall_name}`),
          node('small', '', `${lesson.booked_count}/${lesson.capacity} участников · ${lesson.status === 'cancelled' ? 'отменено' : `${lesson.free_places} мест свободно`}`));
        button.addEventListener('click', () => selectLesson(lesson));
        target.append(button);
      });
      if (!selectedLesson) {
        const now = new Date();
        const upcoming = lessonCache.find((lesson) => lesson.status === 'scheduled' && new Date(String(lesson.starts_at).replace(' ', 'T')) >= now);
        if (upcoming) selectLesson(upcoming);
      }
    } catch (error) { showEmpty(target, 'Не удалось загрузить расписание', error.message, loadLessons); }
    finally { target.setAttribute('aria-busy', 'false'); }
  }

  async function loadClients() {
    const result = await API.get('/users?role=client&page=1&limit=100');
    activeClients = result.items || [];
    const select = FC.byId('walkin-client');
    select.replaceChildren(new Option('Выберите клиента', ''));
    activeClients.forEach((client) => select.add(new Option(client.full_name, client.id)));
  }

  async function selectLesson(lesson) {
    selectedLesson = lesson;
    document.querySelectorAll('.trainer-lesson-item').forEach((button) => button.classList.remove('is-active'));
    const selectedButton = Array.from(document.querySelectorAll('.trainer-lesson-item')).find((button) => button.querySelector('strong')?.textContent.includes(FC.formatTime(lesson.starts_at)) && button.querySelector('strong')?.textContent.includes(lesson.direction_name));
    if (selectedButton) selectedButton.classList.add('is-active');
    FC.byId('trainer-group-empty').hidden = true;
    FC.byId('trainer-group-content').hidden = false;
    FC.byId('group-heading').textContent = lesson.direction_name;
    FC.byId('group-subtitle').textContent = `${FC.formatLongDate(lesson.starts_at)} · ${FC.formatTime(lesson.starts_at)} · ${lesson.hall_name}`;
    FC.byId('group-capacity').textContent = `${lesson.booked_count}/${lesson.capacity}`;
    await loadRoster();
  }

  async function loadRoster() {
    if (!selectedLesson) return;
    const target = FC.byId('group-roster'); target.setAttribute('aria-busy', 'true');
    try {
      const result = await API.get(`/lessons/${selectedLesson.id}/bookings`);
      target.replaceChildren();
      const items = result.items || [];
      if (!items.length) { showEmpty(target, 'В группе пока нет записей', 'Можно добавить участника, который пришёл без предварительной записи.'); }
      items.forEach((booking) => {
        const row = node('div', 'roster-row');
        const person = node('div'); person.append(node('div', 'roster-name', booking.client_name));
        if (booking.is_walk_in) person.append(node('span', 'walkin-badge', 'Без записи'));
        const membership = node('span', 'attendance-state', booking.membership_status === 'active' ? 'Абонемент активен' : 'Абонемент неактивен');
        const select = node('select', 'attendance-select'); select.setAttribute('aria-label', `Посещаемость: ${booking.client_name}`);
        select.add(new Option('Не отмечено', 'not_marked'));
        select.add(new Option('Присутствовал', 'present'));
        select.add(new Option('Не пришёл', 'absent'));
        select.value = booking.attendance || 'not_marked';
        select.disabled = booking.status !== 'active' || selectedLesson.status !== 'scheduled';
        select.addEventListener('change', () => saveAttendance(booking, select));
        row.append(person, membership, select); target.append(row);
      });
      const active = items.filter((b) => b.status === 'active').length;
      FC.byId('group-capacity').textContent = `${active}/${selectedLesson.capacity}`;
      FC.byId('attendance-state').textContent = `${active} участников · ${selectedLesson.capacity - active} свободных мест`;
      const walkInSelect = FC.byId('walkin-client');
      const startsAt = new Date(String(selectedLesson.starts_at).replace(' ', 'T'));
      const endsAt = new Date(startsAt.getTime() + Number(selectedLesson.duration_min) * 60000);
      const now = new Date();
      const canAdd = selectedLesson.status === 'scheduled' && Number(selectedLesson.free_places) > 0
        && !Number.isNaN(endsAt.getTime()) && now <= endsAt;
      walkInSelect.disabled = !canAdd;
      FC.byId('walkin-form').querySelector('button').disabled = !canAdd;
    } catch (error) { showEmpty(target, 'Не удалось загрузить группу', error.message, loadRoster); }
    finally { target.setAttribute('aria-busy', 'false'); }
  }

  async function saveAttendance(booking, select) {
    const value = select.value; select.disabled = true;
    try {
      await API.patch(`/bookings/${booking.id}/attendance`, { attendance: value });
      FC.toast('Посещаемость обновлена', 'success');
      FC.byId('attendance-state').textContent = `Отметка сохранена для ${booking.client_name}`;
    } catch (error) {
      select.value = booking.attendance || 'not_marked';
      FC.toastError(error, () => { select.value = value; saveAttendance(booking, select); });
    } finally { select.disabled = false; }
  }

  FC.byId('walkin-form').addEventListener('submit', async (event) => {
    event.preventDefault();
    if (!selectedLesson) return;
    const form = event.currentTarget;
    const validation = FC.validateForm(form, { client_id: { checks: [FC.rules.required('Выберите клиента.')] } });
    if (!validation.valid) return;
    const button = form.querySelector('button[type="submit"]');
    async function send() {
      FC.setLoading(button, true, 'Добавляем…');
      try {
        await API.post(`/lessons/${selectedLesson.id}/walk-ins`, { client_id: Number(validation.data.client_id) });
        FC.toast('Участник добавлен в группу', 'success');
        form.reset(); await loadRoster(); await loadLessons();
      } catch (error) {
        if (FC.applyServerErrors(form, error)) FC.showMessage('walkin-message', 'Проверьте выбранное значение.');
        else FC.toastError(error, send);
      } finally { FC.setLoading(button, false); }
    }
    await send();
  });
  FC.byId('refresh-roster').addEventListener('click', loadRoster);
  document.querySelectorAll('[data-logout]').forEach((button) => button.addEventListener('click', API.logout));

  (async function init() {
    try {
      // Токен в sessionStorage может отсутствовать после перезапуска браузера, а HttpOnly-cookie ещё жива.
      const restored = await API.restoreSession();
      if (!restored) { location.replace('login.jsp?next=' + encodeURIComponent(location.pathname)); return; }
      const user = restored;
      if (user.role !== 'trainer') { FC.redirectForRole(user.role); return; }
      FC.byId('trainer-name').textContent = user.full_name;
      await Promise.all([loadClients(), loadLessons()]);
      stopEvents = API.subscribeEvents((name) => {
        if (name.startsWith('booking.') || name.startsWith('attendance.') || name.startsWith('lesson.')) {
          loadLessons(); if (selectedLesson) loadRoster();
        }
      }, (state) => FC.setConnectionState('connection-status', state));
    } catch (error) { FC.toastError(error, () => window.location.reload()); }
  }());
  window.addEventListener('pagehide', () => { if (stopEvents) stopEvents(); });
}());

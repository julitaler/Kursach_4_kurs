/** Панель администратора: расписание, пользователи, абонементы, записи и аналитика. */
(function () {
  'use strict';
  const FC = window.FitClub;
  const API = FC.api;

  const pageSize = 10;
  let page = 1;
  let lessons = [];
  let lessonTotal = 0;
  let userPage = 1;
  let userTotal = 0;
  const userPageSize = 10;
  let users = [];
  let directions = [];
  let halls = [];
  let trainers = [];
  let clients = [];
  let selectedGroupLesson = null;
  let activeTab = 'lessons';
  let stopEvents = null;

  function node(tag, cls, text) {
    const item = document.createElement(tag);
    if (cls) item.className = cls;
    if (text !== undefined && text !== null) item.textContent = String(text);
    return item;
  }
  function td(text, className) { const cell = node('td', className || '', text); return cell; }
  function setTableState(target, colspan, title, detail, retry) {
    const row = node('tr'); const cell = node('td', 'table-state'); cell.colSpan = colspan;
    const wrap = node('div'); wrap.append(node('strong', '', title)); if (detail) wrap.append(node('p', '', detail));
    if (retry) {
      wrap.setAttribute('role', 'alert');
      const button = node('button', 'row-button', 'Повторить'); button.type = 'button'; button.addEventListener('click', retry); wrap.append(button);
    }
    cell.append(wrap); row.append(cell); target.replaceChildren(row);
  }
  function showModal(id) {
    const modal = FC.byId(id); modal.hidden = false;
    document.body.style.overflow = 'hidden';
    const focusable = modal.querySelector('input:not([type="hidden"]), select, button'); if (focusable) focusable.focus();
  }
  function closeModal(id) { FC.byId(id).hidden = true; if (!document.querySelector('.modal-backdrop:not([hidden])')) document.body.style.overflow = ''; }
  document.querySelectorAll('[data-close-modal]').forEach((button) => button.addEventListener('click', () => {
    const modal = button.closest('.modal-backdrop'); if (modal) closeModal(modal.id);
  }));
  document.querySelectorAll('.modal-backdrop').forEach((modal) => modal.addEventListener('click', (event) => { if (event.target === modal) closeModal(modal.id); }));
  document.addEventListener('keydown', (event) => { if (event.key === 'Escape') document.querySelectorAll('.modal-backdrop:not([hidden])').forEach((modal) => closeModal(modal.id)); });

  function fillSelect(select, items, placeholder, labelField = 'name') {
    select.replaceChildren(new Option(placeholder, ''));
    items.forEach((item) => select.add(new Option(item[labelField], item.id)));
  }
  async function loadDictionaries() {
    const [directionsResult, hallsResult, trainersResult, clientsResult] = await Promise.all([
      API.get('/directions'), API.get('/halls'),
      API.get('/users?role=trainer&page=1&limit=100'), API.get('/users?role=client&page=1&limit=100')
    ]);
    directions = directionsResult.items || [];
    halls = hallsResult.items || [];
    trainers = trainersResult.items || [];
    clients = clientsResult.items || [];
    fillSelect(FC.byId('admin-direction'), directions, 'Все направления');
    fillSelect(FC.byId('lesson-direction'), directions, 'Выбрать направление');
    fillSelect(FC.byId('lesson-hall'), halls, 'Выбрать зал');
    fillSelect(FC.byId('lesson-trainer'), trainers, 'Выбрать тренера', 'full_name');
    fillSelect(FC.byId('admin-book-client'), clients.filter((u) => u.membership_status === 'active'), 'Выберите клиента с активным абонементом', 'full_name');
  }

  /** Страница и фильтры обрабатываются сервером: таблица показывает ровно то, что пришло в ответе. */
  function renderLessonTable() {
    const target = FC.byId('admin-lessons-body');
    const visible = lessons;
    const totalPages = Math.max(1, Math.ceil(lessonTotal / pageSize));
    FC.byId('admin-result-count').textContent = `${lessonTotal} занятий`;
    FC.byId('admin-page-info').textContent = `Страница ${page} из ${totalPages}`;
    FC.byId('admin-prev').disabled = page <= 1;
    FC.byId('admin-next').disabled = page >= totalPages;
    if (!visible.length) { setTableState(target, 7, 'Занятий не найдено', 'Измени фильтры или создай новое занятие.'); return; }
    target.replaceChildren();
    visible.forEach((lesson) => {
      const row = node('tr');
      const when = node('div', 'cell-title', `${FC.formatWeekday(lesson.starts_at)} · ${FC.formatTime(lesson.starts_at)}`);
      when.append(node('span', 'cell-sub', `${lesson.duration_min} минут`));
      const direction = node('div', 'cell-title', lesson.direction_name);
      direction.append(node('span', 'cell-sub', `${lesson.booked_count}/${lesson.capacity} участников`));
      const whenCell = td(''); whenCell.append(when); row.append(whenCell);
      const directionCell = td(''); directionCell.append(direction); row.append(directionCell);
      const trainerCell = td(lesson.trainer_name); const hallCell = td(lesson.hall_name);
      const seatsCell = td(`${Math.max(0, lesson.free_places)} свободно`);
      const status = node('span', `status-pill ${lesson.status === 'cancelled' ? 'cancelled' : ''}`, lesson.status === 'cancelled' ? 'Отменено' : 'Запланировано');
      const statusCell = td(''); statusCell.append(status);
      const actions = td(''); const actionWrap = node('div', 'row-actions-inline');
      const groupButton = node('button', 'row-button', 'Группа'); groupButton.type = 'button'; groupButton.addEventListener('click', () => openGroup(lesson));
      const editButton = node('button', 'row-button', 'Изменить'); editButton.type = 'button'; editButton.addEventListener('click', () => openLessonEditor(lesson));
      actionWrap.append(groupButton, editButton); actions.append(actionWrap);
      row.append(trainerCell, hallCell, seatsCell, statusCell, actions);
      target.append(row);
    });
  }

  async function loadLessons() {
    const target = FC.byId('admin-lessons-body');
    setTableState(target, 7, 'Загружаем занятия…', '');
    const params = new URLSearchParams({ page: String(page), limit: String(pageSize) });
    if (FC.byId('admin-date').value) params.set('date', FC.byId('admin-date').value);
    if (FC.byId('admin-direction').value) params.set('direction_id', FC.byId('admin-direction').value);
    if (FC.byId('admin-status').value) params.set('status', FC.byId('admin-status').value);
    try {
      const result = await API.get(`/lessons?${params.toString()}`);
      lessons = result.items || [];
      lessonTotal = Number(result.total || 0);
      const maxPage = Math.max(1, Math.ceil(lessonTotal / pageSize));
      if (page > maxPage) { page = maxPage; await loadLessons(); return; }
      // Итоги считает сервер по всем занятиям фильтра, а не по текущей странице.
      const summary = result.summary || {};
      FC.byId('stat-lessons').textContent = String(summary.lessons ?? lessonTotal);
      FC.byId('stat-bookings').textContent = String(summary.bookings ?? 0);
      FC.byId('stat-free').textContent = String(summary.free_places ?? 0);
      FC.byId('stat-trainers').textContent = String(trainers.length);
      renderLessonTable();
    } catch (error) {
      setTableState(target, 7, 'Ошибка загрузки', error.message, loadLessons);
      FC.toastError(error, loadLessons);
    }
  }

  function openLessonEditor(lesson = null) {
    const form = FC.byId('lesson-form'); form.reset(); FC.clearErrors(form);
    FC.byId('lesson-message').hidden = true;
    form.elements.id.value = lesson ? lesson.id : '';
    FC.byId('lesson-modal-title').textContent = lesson ? 'Изменить занятие' : 'Новое занятие';
    if (lesson) {
      form.elements.direction_id.value = lesson.direction_id;
      form.elements.hall_id.value = lesson.hall_id;
      form.elements.trainer_id.value = lesson.trainer_id;
      form.elements.starts_at.value = String(lesson.starts_at).slice(0, 16);
      form.elements.duration_min.value = lesson.duration_min;
      form.elements.capacity.value = lesson.capacity;
      form.elements.status.value = lesson.status;
      form.elements.price.value = lesson.price !== undefined && lesson.price !== null ? Number(lesson.price).toFixed(2) : '';
    } else {
      const start = new Date(Date.now() + 24 * 60 * 60 * 1000);
      start.setMinutes(0, 0, 0);
      const local = new Date(start.getTime() - start.getTimezoneOffset() * 60000).toISOString().slice(0, 16);
      form.elements.starts_at.value = local;
      form.elements.status.value = 'scheduled';
    }
    showModal('lesson-modal');
  }

  FC.byId('new-lesson-button').addEventListener('click', () => openLessonEditor());
  FC.byId('lesson-form').addEventListener('submit', async (event) => {
    event.preventDefault();
    const form = event.currentTarget;
    const validation = FC.validateForm(form, {
      direction_id: { checks: [FC.rules.required('Выберите направление.')] },
      hall_id: { checks: [FC.rules.required('Выберите зал.')] },
      trainer_id: { checks: [FC.rules.required('Выберите тренера.')] },
      starts_at: { checks: [FC.rules.required('Укажите дату и время.')] },
      duration_min: { checks: [FC.rules.required('Укажи длительность.'), FC.rules.numberRange(15, 240, 'Длительность от 15 до 240 минут.')] },
      capacity: { checks: [FC.rules.required('Укажи вместимость.'), FC.rules.numberRange(1, 100, 'Вместимость от 1 до 100 человек.')] },
      price: { checks: [FC.rules.numberRange(0, 100000, 'Цена от 0 до 100000.')] }
    });
    if (!validation.valid) return;
    const data = validation.data;
    ['direction_id', 'hall_id', 'trainer_id', 'duration_min', 'capacity'].forEach((key) => { data[key] = Number(data[key]); });
    const id = data.id; delete data.id;
    if (data.price === null || data.price === undefined) delete data.price;
    const button = form.querySelector('button[type="submit"]');
    async function save() {
      FC.setLoading(button, true, 'Сохраняем…');
      try {
        if (id) await API.put(`/lessons/${id}`, data); else await API.post('/lessons', data);
        closeModal('lesson-modal'); FC.toast(id ? 'Занятие обновлено' : 'Занятие добавлено', 'success'); await loadLessons();
      } catch (error) {
        // 422: ошибки раскладываются по полям, фокус уходит на первое ошибочное; сбой сети/5xx: «Повторить» без потери данных.
        const hasFields = FC.applyServerErrors(form, error);
        if (!hasFields && error.retryable) FC.showRetryMessage('lesson-message', error.message, save);
        else FC.showMessage('lesson-message', hasFields ? 'Проверьте выделенные поля.' : error.message);
      } finally { FC.setLoading(button, false); }
    }
    await save();
  });

  async function openGroup(lesson) {
    selectedGroupLesson = lesson;
    FC.byId('group-modal-title').textContent = lesson.direction_name;
    FC.byId('group-modal-subtitle').textContent = `${FC.formatLongDate(lesson.starts_at)} · ${FC.formatTime(lesson.starts_at)} · ${lesson.trainer_name} · ${lesson.hall_name}`;
    await loadGroup();
    showModal('group-modal');
  }
  async function loadGroup() {
    if (!selectedGroupLesson) return;
    const target = FC.byId('admin-group-list');
    target.replaceChildren(node('div', 'loading-panel', 'Загружаем список участников…'));
    try {
      const result = await API.get(`/lessons/${selectedGroupLesson.id}/bookings`);
      const items = result.items || [];
      target.replaceChildren();
      if (!items.length) {
        const box = node('div', 'empty-state'); box.append(node('strong', '', 'Пока нет записей'), node('p', '', 'Добавь клиента с действующим абонементом.')); target.append(box);
      }
      items.forEach((booking) => {
        const row = node('div', 'roster-row');
        const name = node('div'); name.append(node('div', 'roster-name', booking.client_name), node('div', 'roster-contact', booking.client_email));
        const membership = node('span', 'attendance-state', booking.membership_status === 'active' ? 'Абонемент активен' : 'Абонемент неактивен');
        const actions = node('div', 'row-actions-inline');
        if (booking.is_walk_in) actions.append(node('span', 'walkin-badge', 'Без записи'));
        const cancel = node('button', 'row-button danger', 'Отменить'); cancel.type = 'button';
        cancel.addEventListener('click', async () => {
          if (!confirm(`Отменить запись ${booking.client_name}?`)) return;
          FC.setLoading(cancel, true, '…');
          try { await API.delete(`/bookings/${booking.id}`); FC.toast('Запись отменена', 'success'); await loadGroup(); await loadLessons(); }
          catch (error) { FC.toastError(error, () => cancel.click()); }
          finally { FC.setLoading(cancel, false); }
        });
        if (booking.status === 'active') actions.append(cancel);
        row.append(name, membership, actions); target.append(row);
      });
      fillSelect(FC.byId('admin-book-client'), clients.filter((u) => u.membership_status === 'active'), 'Выберите клиента с активным абонементом', 'full_name');
      FC.byId('admin-book-client').disabled = selectedGroupLesson.status !== 'scheduled' || Number(selectedGroupLesson.free_places) <= 0;
      FC.byId('admin-book-form').querySelector('button').disabled = FC.byId('admin-book-client').disabled;
    } catch (error) { setTableState(target, 1, 'Не удалось загрузить список', error.message, loadGroup); }
  }

  FC.byId('admin-book-form').addEventListener('submit', async (event) => {
    event.preventDefault();
    const select = FC.byId('admin-book-client');
    if (!selectedGroupLesson || !select.value) { FC.toast('Выбери клиента с действующим абонементом', 'error'); return; }
    const button = event.currentTarget.querySelector('button');
    const payload = { lesson_id: selectedGroupLesson.id, client_id: Number(select.value) };
    const scope = `adminbook_${payload.lesson_id}_${payload.client_id}`;
    async function send() {
      FC.setLoading(button, true, 'Записываем…');
      try {
        await API.post('/bookings', payload, { headers: { 'Idempotency-Key': API.idempotency.forScope(scope) } });
        API.idempotency.release(scope);
        FC.toast('Клиент записан на занятие', 'success'); select.value = ''; await loadGroup(); await loadLessons();
      } catch (error) {
        if (error.retryable) FC.toastError(error, send);
        else { API.idempotency.release(scope); FC.toast(error.message, 'error'); }
      } finally { FC.setLoading(button, false); }
    }
    await send();
  });

  async function loadUsers() {
    const target = FC.byId('admin-users-body'); setTableState(target, 6, 'Загружаем пользователей…', '');
    const params = new URLSearchParams({ page: String(userPage), limit: String(userPageSize) });
    if (FC.byId('user-role-filter').value) params.set('role', FC.byId('user-role-filter').value);
    if (FC.byId('user-search').value.trim()) params.set('q', FC.byId('user-search').value.trim());
    try {
      const result = await API.get(`/users?${params.toString()}`);
      users = result.items || [];
      userTotal = Number(result.total || 0);
      const pages = Math.max(1, Math.ceil(userTotal / userPageSize));
      if (userPage > pages) { userPage = pages; await loadUsers(); return; }
      FC.byId('users-page-info').textContent = `Страница ${userPage} из ${pages} · ${userTotal} пользователей`;
      FC.byId('users-prev').disabled = userPage <= 1;
      FC.byId('users-next').disabled = userPage >= pages;
      target.replaceChildren();
      if (!users.length) { setTableState(target, 6, 'Пользователи не найдены', 'Проверь поисковый запрос.'); return; }
      users.forEach((user) => {
        const row = node('tr');
        const identity = td(''); identity.append(node('div', 'cell-title', user.full_name), node('span', 'cell-sub', `ID ${user.id}`));
        const contacts = td(''); contacts.append(node('div', '', user.email), node('span', 'cell-sub', user.phone || 'Телефон не указан'));
        const roleNames = { client: 'Клиент', trainer: 'Тренер', admin: 'Администратор' };
        const role = td(''); role.append(node('span', `role-label ${user.role}`, roleNames[user.role] || user.role));
        const membership = td('');
        if (user.role === 'client') {
          const toggle = node('button', 'row-button', user.membership_status === 'active' ? 'Активен' : 'Неактивен');
          toggle.type = 'button'; toggle.classList.toggle('danger', user.membership_status !== 'active');
          toggle.setAttribute('aria-label', `Изменить статус абонемента ${user.full_name}`);
          toggle.addEventListener('click', () => toggleMembership(user, toggle)); membership.append(toggle);
        } else membership.textContent = '—';
        const reminder = td(user.reminders_consent ? 'Согласие есть' : 'Нет согласия');
        const actions = td(''); const actionButton = node('button', 'row-button', 'Изменить'); actionButton.type = 'button'; actionButton.addEventListener('click', () => openUserEditor(user)); actions.append(actionButton);
        row.append(identity, contacts, role, membership, reminder, actions); target.append(row);
      });
    } catch (error) { setTableState(target, 6, 'Ошибка загрузки пользователей', error.message, loadUsers); }
  }

  async function toggleMembership(user, button) {
    const next = user.membership_status === 'active' ? 'inactive' : 'active';
    FC.setLoading(button, true, '…');
    try { await API.patch(`/users/${user.id}/membership`, { membership_status: next }); FC.toast('Статус абонемента обновлён', 'success'); await loadUsers(); await loadDictionaries(); }
    catch (error) { FC.toastError(error, () => toggleMembership(user, button)); }
    finally { FC.setLoading(button, false); }
  }

  function openUserEditor(user = null) {
    const form = FC.byId('user-form'); form.reset(); FC.clearErrors(form); FC.byId('user-message').hidden = true;
    form.elements.id.value = user ? user.id : '';
    FC.byId('user-modal-title').textContent = user ? 'Изменить пользователя' : 'Новый пользователь';
    FC.byId('user-password-field').hidden = Boolean(user);
    FC.byId('user-membership-field').hidden = Boolean(user);
    form.elements.password.required = !user;
    form.elements.membership_status.required = !user;
    if (user) {
      form.elements.full_name.value = user.full_name || '';
      form.elements.email.value = user.email || '';
      form.elements.phone.value = user.phone || '';
      form.elements.role.value = user.role || 'client';
      form.elements.reminders_consent.checked = Boolean(user.reminders_consent);
    }
    showModal('user-modal');
  }
  FC.byId('new-user-button').addEventListener('click', () => openUserEditor());
  FC.byId('user-form').addEventListener('submit', async (event) => {
    event.preventDefault();
    const form = event.currentTarget; const id = form.elements.id.value;
    const rules = {
      full_name: { checks: [FC.rules.required('Укажите имя и фамилию.'), FC.rules.minLength(2)] },
      email: { normalize: FC.normalizeEmail, checks: [FC.rules.required('Укажите email.'), FC.rules.email()] },
      phone: { checks: [FC.rules.phone()] },
      password: { checks: id ? [] : [FC.rules.required('Задайте пароль.'), FC.rules.minLength(8)] },
      membership_status: { checks: id ? [] : [FC.rules.required('Укажите статус абонемента.')] }
    };
    const validation = FC.validateForm(form, rules); if (!validation.valid) return;
    const data = validation.data; data.reminders_consent = form.elements.reminders_consent.checked;
    if (id) { delete data.password; delete data.membership_status; }
    delete data.id;
    const button = form.querySelector('button[type="submit"]');
    async function save() {
      FC.setLoading(button, true, 'Сохраняем…');
      try {
        if (id) await API.put(`/users/${id}`, data); else await API.post('/users', data);
        closeModal('user-modal'); FC.toast(id ? 'Данные пользователя обновлены' : 'Пользователь создан', 'success');
        await loadUsers(); await loadDictionaries();
      } catch (error) {
        const hasFields = FC.applyServerErrors(form, error);
        if (!hasFields && error.retryable) FC.showRetryMessage('user-message', error.message, save);
        else FC.showMessage('user-message', hasFields ? 'Проверьте выделенные поля.' : error.message);
      } finally { FC.setLoading(button, false); }
    }
    await save();
  });

  async function loadReport() {
    const target = FC.byId('report-body'); setTableState(target, 7, 'Формируем отчёт…', '');
    const params = new URLSearchParams();
    if (FC.byId('report-from').value) params.set('from', FC.byId('report-from').value);
    if (FC.byId('report-to').value) params.set('to', FC.byId('report-to').value);
    try {
      const report = await API.get(`/reports/attendance?${params.toString()}`);
      const s = report.summary;
      const values = [s.lessons, s.bookings, s.present, s.absent, `${s.occupancy_percent}%`];
      const labels = ['Занятий', 'Записей', 'Посещено', 'Неявки', 'Заполняемость'];
      const summary = FC.byId('report-summary'); summary.replaceChildren();
      values.forEach((value, index) => { const card = node('article', 'report-stat'); card.append(node('span', '', labels[index]), node('strong', '', value)); summary.append(card); });
      target.replaceChildren();
      if (!report.items.length) { setTableState(target, 7, 'Нет данных за период', 'Измени даты и повтори запрос.'); return; }
      report.items.forEach((item) => {
        const row = node('tr');
        row.append(td(`${FC.formatWeekday(item.starts_at)} · ${FC.formatTime(item.starts_at)}`), td(item.direction_name), td(item.trainer_name),
          td(`${item.booked}/${item.capacity}`), td(item.present), td(item.absent), td(`${item.occupancy_percent || 0}%`));
        target.append(row);
      });
    } catch (error) { setTableState(target, 7, 'Не удалось сформировать отчёт', error.message, loadReport); }
  }

  function activateTab(tab) {
    activeTab = tab;
    document.querySelectorAll('[data-admin-tab]').forEach((button) => button.classList.toggle('is-active', button.dataset.adminTab === tab));
    document.querySelectorAll('.admin-tab-panel').forEach((panel) => { panel.hidden = panel.id !== `tab-${tab}`; });
    const labels = { lessons: 'Расписание', users: 'Пользователи', reports: 'Отчёты' };
    FC.byId('admin-breadcrumb').textContent = labels[tab];
    if (tab === 'users') loadUsers();
    if (tab === 'reports') loadReport();
  }
  document.querySelectorAll('[data-admin-tab]').forEach((button) => button.addEventListener('click', () => activateTab(button.dataset.adminTab)));
  FC.byId('admin-date').addEventListener('change', () => { page = 1; loadLessons(); });
  FC.byId('admin-direction').addEventListener('change', () => { page = 1; loadLessons(); });
  FC.byId('admin-status').addEventListener('change', () => { page = 1; loadLessons(); });
  FC.byId('admin-refresh').addEventListener('click', loadLessons);
  FC.byId('admin-prev').addEventListener('click', () => { page = Math.max(1, page - 1); loadLessons(); });
  FC.byId('admin-next').addEventListener('click', () => { page += 1; loadLessons(); });
  FC.byId('users-prev').addEventListener('click', () => { userPage = Math.max(1, userPage - 1); loadUsers(); });
  FC.byId('users-next').addEventListener('click', () => { userPage += 1; loadUsers(); });
  FC.byId('users-refresh').addEventListener('click', loadUsers);
  FC.byId('user-role-filter').addEventListener('change', () => { userPage = 1; loadUsers(); });
  FC.byId('user-search').addEventListener('keydown', (event) => { if (event.key === 'Enter') { event.preventDefault(); userPage = 1; loadUsers(); } });
  FC.byId('load-report').addEventListener('click', loadReport);
  document.querySelectorAll('[data-logout]').forEach((button) => button.addEventListener('click', API.logout));

  const mobileMenu = document.querySelector('.mobile-menu');
  mobileMenu.addEventListener('click', () => {
    const sidebar = document.querySelector('.admin-sidebar');
    const opened = sidebar.classList.toggle('is-open'); mobileMenu.setAttribute('aria-expanded', String(opened));
  });

  (async function init() {
    try {
      // Токен в sessionStorage может отсутствовать после перезапуска браузера, а HttpOnly-cookie ещё жива.
      const restored = await API.restoreSession();
      if (!restored) { location.replace('login.jsp?next=' + encodeURIComponent(location.pathname)); return; }
      const user = restored;
      if (user.role !== 'admin') { FC.redirectForRole(user.role); return; }
      FC.byId('admin-name').textContent = user.full_name;
      await loadDictionaries();
      await loadLessons();
      stopEvents = API.subscribeEvents((name) => {
        if (name.startsWith('lesson.') || name.startsWith('booking.')) {
          if (activeTab === 'lessons') loadLessons();
          if (selectedGroupLesson && !FC.byId('group-modal').hidden) loadGroup();
          if (activeTab === 'reports') loadReport();
        }
        if (name.startsWith('attendance.') && activeTab === 'reports') loadReport();
      }, (state) => FC.setConnectionState('connection-status', state));
    } catch (error) { FC.toastError(error, () => window.location.reload()); }
  }());
  window.addEventListener('pagehide', () => { if (stopEvents) stopEvents(); });
}());

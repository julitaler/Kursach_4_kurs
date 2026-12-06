/**
 * Заявки на запись: документ «заголовок + позиции + история статусов» (ЛР № 4–5).
 * Форма с динамическими строками, предварительный итог в браузере и итог сервера, ошибки 422 по строкам
 * (items[i].quantity), карточка с историей, правка позиций, смена статуса (409 при недопустимом переходе).
 */
(function () {
  'use strict';
  const FC = window.FitClub;
  const API = FC.api;

  const STATUS_LABEL = { new: 'Новая', confirmed: 'Подтверждена', completed: 'Завершена', cancelled: 'Отменена' };
  const ACTION_LABEL = { confirmed: 'Подтвердить', completed: 'Завершить', cancelled: 'Отменить заявку' };
  const pageSize = 10;
  const MAX_QTY = 10;
  const money = new Intl.NumberFormat('ru-RU', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  const formatMoney = (value) => `${money.format(Number(value || 0))} BYN`;

  let me = null;
  let page = 1;
  let openId = null;
  let lessons = [];
  let lessonById = new Map();
  let formDone = false;

  function node(tag, className, text) {
    const item = document.createElement(tag);
    if (className) item.className = className;
    if (text !== undefined && text !== null) item.textContent = String(text);
    return item;
  }
  function statusPill(status) { return node('span', `status-pill s-${status}`, STATUS_LABEL[status] || status); }
  function tableState(target, colspan, title, detail, retry) {
    const row = node('tr'); const cell = node('td', 'table-state'); cell.colSpan = colspan;
    const wrap = node('div'); wrap.append(node('strong', '', title));
    if (detail) wrap.append(node('p', '', detail));
    if (retry) {
      wrap.setAttribute('role', 'alert');
      const button = node('button', 'row-button', 'Повторить'); button.type = 'button'; button.addEventListener('click', retry); wrap.append(button);
    }
    cell.append(wrap); row.append(cell); target.replaceChildren(row);
  }
  function field(labelText, control) {
    const wrap = node('div', 'form-field');
    const label = node('label', '', labelText); label.htmlFor = control.id;
    wrap.append(label, control, node('p', 'field-error'));
    wrap.lastChild.hidden = true;
    return wrap;
  }

  // ====================================================================== список

  async function loadList() {
    const body = FC.byId('res-list-body');
    tableState(body, 7, 'Загружаем заявки…', '');
    const params = new URLSearchParams({ page: String(page), limit: String(pageSize) });
    if (FC.byId('res-status-filter').value) params.set('status', FC.byId('res-status-filter').value);
    const number = FC.byId('res-number-filter').value.trim();
    if (number) params.set('number', number);
    try {
      const result = await API.get(`/reservations?${params.toString()}`);
      const items = result.items || [];
      const totalCount = Number(result.total || 0);
      const pages = Math.max(1, Math.ceil(totalCount / pageSize));
      if (page > pages) { page = pages; await loadList(); return; }
      FC.byId('res-count').textContent = `${totalCount} ${totalCount === 1 ? 'заявка' : 'заявок'}`;
      FC.byId('res-page-info').textContent = `Страница ${page} из ${pages}`;
      FC.byId('res-prev').disabled = page <= 1;
      FC.byId('res-next').disabled = page >= pages;
      if (!items.length) { tableState(body, 7, 'Заявок не найдено', 'Измени фильтры или создай новую заявку.'); return; }
      body.replaceChildren();
      items.forEach((reservation) => {
        const row = node('tr');
        const numberCell = node('td'); numberCell.append(node('div', 'cell-title', reservation.number));
        const statusCell = node('td'); statusCell.append(statusPill(reservation.status));
        const openCell = node('td'); const open = node('button', 'row-button', 'Открыть'); open.type = 'button';
        open.setAttribute('aria-label', `Открыть заявку ${reservation.number}`);
        open.addEventListener('click', () => openCard(reservation.id));
        openCell.append(open);
        row.append(numberCell, node('td', '', reservation.client_name), statusCell, node('td', '', reservation.items_count),
          node('td', '', formatMoney(reservation.total)), node('td', '', FC.formatDateTime(reservation.created_at, { hour: '2-digit', minute: '2-digit' })), openCell);
        body.append(row);
      });
    } catch (error) {
      FC.byId('res-count').textContent = 'Ошибка загрузки';
      tableState(body, 7, 'Не удалось загрузить заявки', error.message, loadList);
    }
  }

  // ====================================================================== карточка документа

  const cardMessage = (message) => FC.showMessage('res-card-message', message);

  async function openCard(id, quiet = false) {
    openId = id;
    try {
      renderCard(await API.get(`/reservations/${id}`));
      if (!quiet) FC.byId('res-card').scrollIntoView({ behavior: FC.prefersReducedMotion() ? 'auto' : 'smooth', block: 'start' });
    } catch (error) {
      FC.toastError(error, () => openCard(id, quiet));
    }
  }

  function renderCard(r) {
    const card = FC.byId('res-card');
    card.hidden = false;
    const title = FC.byId('res-card-title');
    title.textContent = `Заявка ${r.number}`;
    title.tabIndex = -1;
    FC.byId('res-card-subtitle').textContent = `Клиент: ${r.client_name}`;
    const pill = FC.byId('res-card-status');
    pill.className = `status-pill s-${r.status}`; pill.textContent = STATUS_LABEL[r.status] || r.status;

    const meta = FC.byId('res-card-meta'); meta.replaceChildren();
    [['Создана', FC.formatDateTime(r.created_at, { hour: '2-digit', minute: '2-digit' })],
      ['Обновлена', FC.formatDateTime(r.updated_at, { hour: '2-digit', minute: '2-digit' })],
      ['Комментарий', r.comment || '—']].forEach(([label, value]) => {
      const box = node('div'); box.append(node('span', '', label), node('strong', '', value)); meta.append(box);
    });

    const body = FC.byId('res-items-body'); body.replaceChildren();
    (r.items || []).forEach((item) => body.append(itemRow(r, item)));
    FC.byId('res-card-total').textContent = formatMoney(r.total);

    const addForm = FC.byId('res-add-item-form');
    addForm.hidden = !r.items_editable;
    if (r.items_editable) fillAddLessons(r);

    const statusBox = FC.byId('res-status-box');
    const actions = FC.byId('res-status-actions'); actions.replaceChildren();
    (r.allowed_transitions || []).forEach((target) => {
      const button = node('button', target === 'cancelled' ? 'button button-outline button-small' : 'button button-small', ACTION_LABEL[target] || target);
      button.type = 'button';
      button.addEventListener('click', () => changeStatus(r, target, button));
      actions.append(button);
    });
    statusBox.hidden = !(r.allowed_transitions || []).length;

    const history = FC.byId('res-history'); history.replaceChildren();
    (r.history || []).forEach((entry) => {
      const li = node('li');
      const text = entry.from_status
        ? `${STATUS_LABEL[entry.from_status] || entry.from_status} → ${STATUS_LABEL[entry.to_status] || entry.to_status}`
        : `Создана (${STATUS_LABEL[entry.to_status] || entry.to_status})`;
      li.append(node('strong', '', text));
      li.append(node('small', '', `${FC.formatDateTime(entry.changed_at, { hour: '2-digit', minute: '2-digit' })} · ${entry.changed_by_name}${entry.comment ? ` · ${entry.comment}` : ''}`));
      history.append(li);
    });
  }

  function itemRow(r, item) {
    const row = node('tr');
    const lessonCell = node('td'); lessonCell.append(node('div', 'cell-title', item.direction_name));
    const qtyCell = node('td');
    let input = null;
    if (r.items_editable) {
      input = node('input', 'res-qty-input'); input.type = 'number'; input.min = '1'; input.max = String(MAX_QTY); input.value = String(item.quantity);
      input.id = `res-item-qty-${item.id}`; input.setAttribute('aria-label', `Количество мест: ${item.direction_name}`);
      const wrap = node('div', 'form-field'); wrap.append(input, node('p', 'field-error')); wrap.lastChild.hidden = true; qtyCell.append(wrap);
    } else qtyCell.textContent = String(item.quantity);
    const actions = node('td');
    if (r.items_editable) {
      const wrap = node('div', 'row-actions-inline');
      const save = node('button', 'row-button', 'Сохранить'); save.type = 'button';
      save.addEventListener('click', () => saveItem(r, item, input, save));
      const remove = node('button', 'row-button danger', 'Удалить'); remove.type = 'button';
      remove.addEventListener('click', () => removeItem(r, item, remove));
      wrap.append(save, remove); actions.append(wrap);
    }
    row.append(lessonCell, node('td', '', FC.formatDateTime(item.starts_at, { hour: '2-digit', minute: '2-digit' })), qtyCell,
      node('td', '', formatMoney(item.unit_price)), node('td', '', formatMoney(item.amount)), actions);
    return row;
  }

  /** Общая обработка ошибок операций в карточке: 422 по полям, 409 с обновлением состояния, сбой сети с «Повторить». */
  function handleCardError(error, retry, applyFields) {
    if (error.status === 422 && applyFields && applyFields(error)) { cardMessage('Проверьте выделенные поля.'); return; }
    if (error.retryable) { FC.showRetryMessage('res-card-message', error.message, retry); return; }
    cardMessage(error.message);
    if (error.status === 409 || error.status === 404) openCard(openId, true);
  }

  async function saveItem(r, item, input, button) {
    cardMessage('');
    FC.setFieldError(input, '');
    const quantity = Number(input.value);
    if (!Number.isInteger(quantity) || quantity < 1 || quantity > MAX_QTY) {
      FC.setFieldError(input, `Количество мест: от 1 до ${MAX_QTY}.`); input.focus(); return;
    }
    FC.setLoading(button, true, '…');
    try {
      renderCard(await API.patch(`/reservations/${r.id}/items/${item.id}`, { quantity }));
      FC.toast('Позиция обновлена, итог пересчитан', 'success'); loadList();
    } catch (error) {
      handleCardError(error, () => saveItem(r, item, input, button), (e) => FC.applyServerErrors(null, e, (path) => (path === 'quantity' ? input : null)));
    } finally { FC.setLoading(button, false); }
  }

  async function removeItem(r, item, button) {
    cardMessage('');
    if (!confirm(`Удалить позицию «${item.direction_name}» из заявки?`)) return;
    FC.setLoading(button, true, '…');
    try {
      await API.delete(`/reservations/${r.id}/items/${item.id}`);
      renderCard(await API.get(`/reservations/${r.id}`));
      FC.toast('Позиция удалена, итог пересчитан', 'success'); loadList();
    } catch (error) { handleCardError(error, () => removeItem(r, item, button)); }
    finally { FC.setLoading(button, false); }
  }

  async function changeStatus(r, target, button) {
    cardMessage('');
    if (target === 'cancelled' && !confirm('Отменить заявку? Это действие необратимо.')) return;
    const comment = FC.byId('res-status-comment').value.trim();
    FC.setLoading(button, true, '…');
    try {
      const body = { status: target };
      if (comment) body.comment = comment;
      renderCard(await API.patch(`/reservations/${r.id}/status`, body));
      FC.byId('res-status-comment').value = '';
      FC.toast(`Статус: ${STATUS_LABEL[target]}`, 'success'); loadList();
    } catch (error) {
      handleCardError(error, () => changeStatus(r, target, button), (e) => FC.applyServerErrors(null, e, (path) => (path === 'comment' ? FC.byId('res-status-comment') : null)));
    } finally { FC.setLoading(button, false); }
  }

  function fillAddLessons(r) {
    const select = FC.byId('res-add-lesson');
    const used = new Set((r.items || []).map((i) => i.lesson_id));
    select.replaceChildren(new Option('Выберите занятие', ''));
    lessons.filter((l) => !used.has(l.id)).forEach((l) => select.add(new Option(lessonLabel(l), String(l.id))));
  }

  FC.byId('res-add-item-form').addEventListener('submit', async (event) => {
    event.preventDefault();
    const form = event.currentTarget;
    cardMessage(''); FC.clearErrors(form);
    const lessonSelect = form.elements.lesson_id; const qtyInput = form.elements.quantity;
    if (!lessonSelect.value) { FC.setFieldError(lessonSelect, 'Выберите занятие.'); lessonSelect.focus(); return; }
    const quantity = Number(qtyInput.value);
    if (!Number.isInteger(quantity) || quantity < 1 || quantity > MAX_QTY) { FC.setFieldError(qtyInput, `Количество мест: от 1 до ${MAX_QTY}.`); qtyInput.focus(); return; }
    const button = form.querySelector('button[type="submit"]');
    async function send() {
      FC.setLoading(button, true, 'Добавляем…');
      try {
        renderCard(await API.post(`/reservations/${openId}/items`, { lesson_id: Number(lessonSelect.value), quantity }));
        FC.toast('Позиция добавлена, итог пересчитан', 'success'); loadList();
      } catch (error) {
        handleCardError(error, send, (e) => FC.applyServerErrors(form, e));
      } finally { FC.setLoading(button, false); }
    }
    await send();
  });

  // ====================================================================== форма нового документа

  const rowsBox = () => FC.byId('res-form-items');
  const lessonLabel = (l) => `${FC.formatWeekday(l.starts_at)} ${FC.formatTime(l.starts_at)} · ${l.direction_name} · ${formatMoney(l.price)} · мест: ${Math.max(0, l.free_places)}`;

  function renumber() {
    Array.from(rowsBox().children).forEach((row, index) => {
      const select = row.querySelector('select'); const qty = row.querySelector('input');
      select.id = `res-row-${index}-lesson`; select.name = `items[${index}].lesson_id`;
      qty.id = `res-row-${index}-quantity`; qty.name = `items[${index}].quantity`;
      row.querySelectorAll('label')[0].htmlFor = select.id; row.querySelectorAll('label')[1].htmlFor = qty.id;
      row.querySelector('.row-button').setAttribute('aria-label', `Удалить позицию ${index + 1}`);
    });
  }

  function addRow() {
    const row = node('div', 'res-form-row');
    const select = node('select'); select.append(new Option('Выберите занятие', ''));
    lessons.forEach((l) => select.add(new Option(lessonLabel(l), String(l.id))));
    const qty = node('input'); qty.type = 'number'; qty.min = '1'; qty.max = String(MAX_QTY); qty.value = '1';
    const unit = node('div', 'res-line-value'); const amount = node('div', 'res-line-value');
    const remove = node('button', 'row-button danger', 'Удалить'); remove.type = 'button';
    row.append(field('Занятие', select), field('Мест', qty), unit, amount, remove);
    function update() {
      const lesson = lessonById.get(Number(select.value));
      const q = Number(qty.value);
      unit.textContent = lesson ? formatMoney(lesson.price) : '—';
      amount.textContent = lesson && Number.isFinite(q) ? formatMoney(lesson.price * q) : '—';
      updatePreview();
    }
    [select, qty].forEach((control) => control.addEventListener('input', () => { FC.setFieldError(control, ''); onFormEdit(); update(); }));
    remove.addEventListener('click', () => {
      if (rowsBox().children.length <= 1) { FC.showMessage('res-items-message', 'В заявке должна остаться хотя бы одна позиция.'); return; }
      row.remove(); renumber(); updatePreview(); onFormEdit();
    });
    rowsBox().append(row); renumber(); update();
    return row;
  }

  function collectItems() {
    return Array.from(rowsBox().children).map((row) => {
      const select = row.querySelector('select'); const qty = row.querySelector('input');
      return { select, qty, lesson_id: select.value ? Number(select.value) : null, quantity: qty.value === '' ? null : Number(qty.value) };
    });
  }

  /** Предварительный итог только для удобства: окончательную сумму считает сервер. */
  function updatePreview() {
    const sum = collectItems().reduce((acc, item) => {
      const lesson = lessonById.get(item.lesson_id);
      return lesson && Number.isInteger(item.quantity) && item.quantity > 0 ? acc + Math.round(lesson.price * 100) * item.quantity : acc;
    }, 0);
    FC.byId('res-preview-total').textContent = formatMoney(sum / 100);
  }

  function onFormEdit() {
    if (formDone) {
      formDone = false;
      FC.byId('res-form-submit').disabled = false;
      FC.byId('res-server-total-box').hidden = true;
      FC.showMessage('res-form-message', '');
    }
  }

  function validateLocally(items, form) {
    let first = null;
    const fail = (control, message) => { FC.setFieldError(control, message); first = first || control; };
    FC.showMessage('res-items-message', '');
    if (me.role === 'admin' && !form.elements.client_id.value) fail(form.elements.client_id, 'Выберите клиента.');
    const seen = new Set();
    items.forEach((item) => {
      if (item.lesson_id === null) fail(item.select, 'Выберите занятие.');
      else if (seen.has(item.lesson_id)) fail(item.select, 'Это занятие уже добавлено.');
      else seen.add(item.lesson_id);
      if (!Number.isInteger(item.quantity) || item.quantity < 1 || item.quantity > MAX_QTY) fail(item.qty, `Количество мест: от 1 до ${MAX_QTY}.`);
    });
    if (!items.length) FC.showMessage('res-items-message', 'Добавьте хотя бы одну позицию.');
    if (first) first.focus();
    return !first && items.length > 0;
  }

  /** Путь ошибки сервера (items[1].quantity) → элемент строки формы. */
  function resolveFormPath(form, path) {
    const match = /^items\[(\d+)\]\.(lesson_id|quantity)$/.exec(path);
    if (match) {
      const row = rowsBox().children[Number(match[1])];
      if (!row) return null;
      return match[2] === 'lesson_id' ? row.querySelector('select') : row.querySelector('input');
    }
    return form.elements.namedItem(path);
  }

  FC.byId('res-form').addEventListener('submit', async (event) => {
    event.preventDefault();
    const form = event.currentTarget;
    FC.clearErrors(form);
    const items = collectItems();
    if (!validateLocally(items, form)) return;
    const payload = { items: items.map((i) => ({ lesson_id: i.lesson_id, quantity: i.quantity })) };
    const comment = FC.normalizeText(form.elements.comment.value);
    if (comment) payload.comment = comment;
    if (me.role === 'admin') payload.client_id = Number(form.elements.client_id.value);
    // Ключ привязан к содержимому: повтор после сбоя сети отправит тот же ключ и не создаст дубль.
    const scope = `reservation_${API.idempotency.fingerprint(payload)}`;
    const button = FC.byId('res-form-submit');

    async function send() {
      FC.showMessage('res-form-message', '');
      FC.setLoading(button, true, 'Создаём…');
      let created = false;
      try {
        const reservation = await API.post('/reservations', payload, { headers: { 'Idempotency-Key': API.idempotency.forScope(scope) } });
        API.idempotency.release(scope);
        created = true;
        formDone = true;
        FC.byId('res-server-total').textContent = formatMoney(reservation.total);
        FC.byId('res-server-total-box').hidden = false;
        FC.showMessage('res-form-message', `Заявка ${reservation.number} создана. Итог сервера: ${formatMoney(reservation.total)}.`, 'success');
        FC.toast(`Заявка ${reservation.number} создана`, 'success');
        page = 1; loadList(); openCard(reservation.id, true);
      } catch (error) {
        const hasFields = error.status === 422 && FC.applyServerErrors(form, error, (path) => resolveFormPath(form, path));
        if (error.status === 422 && error.fieldErrors && error.fieldErrors.items) FC.showMessage('res-items-message', error.fieldErrors.items);
        if (hasFields || (error.status === 422 && error.fieldErrors && error.fieldErrors.items)) {
          API.idempotency.release(scope);
          FC.showMessage('res-form-message', 'Проверьте выделенные поля.');
        } else if (error.retryable) {
          // Данные формы и ключ сохраняются: «Повторить» отправит тот же запрос.
          FC.showRetryMessage('res-form-message', error.message, send);
        } else {
          API.idempotency.release(scope);
          FC.showMessage('res-form-message', error.message);
        }
      } finally {
        FC.setLoading(button, false);
        if (created) button.disabled = true;
      }
    }
    await send();
  });

  async function ensureLessons() {
    try {
      const result = await API.get('/lessons?page=1&limit=100');
      lessons = (result.items || []).filter((l) => l.status === 'scheduled' && new Date(String(l.starts_at).replace(' ', 'T')) > new Date());
      lessonById = new Map(lessons.map((l) => [l.id, l]));
    } catch (error) {
      FC.toastError(error, ensureLessons);
    }
  }

  async function ensureClients() {
    if (me.role !== 'admin') return;
    try {
      const result = await API.get('/users?role=client&page=1&limit=100');
      const select = FC.byId('res-client');
      select.replaceChildren(new Option('Выберите клиента', ''));
      (result.items || []).forEach((c) => select.add(new Option(`${c.full_name}${c.membership_status === 'active' ? '' : ' (абонемент неактивен)'}`, String(c.id))));
    } catch (error) { FC.toastError(error, ensureClients); }
  }

  async function openForm() {
    const panel = FC.byId('res-form-panel');
    const form = FC.byId('res-form');
    form.reset(); FC.clearErrors(form);
    formDone = false;
    FC.byId('res-form-submit').disabled = false;
    FC.byId('res-server-total-box').hidden = true;
    FC.showMessage('res-items-message', ''); FC.showMessage('res-form-message', '');
    FC.byId('res-client-field').hidden = me.role !== 'admin';
    rowsBox().replaceChildren();
    panel.hidden = false;
    await Promise.all([ensureLessons(), ensureClients()]);
    addRow();
    updatePreview();
    const first = me.role === 'admin' ? FC.byId('res-client') : FC.byId('res-row-0-lesson');
    first.focus();
    panel.scrollIntoView({ behavior: FC.prefersReducedMotion() ? 'auto' : 'smooth', block: 'start' });
  }

  function closeForm() { FC.byId('res-form-panel').hidden = true; FC.byId('res-new-button').focus(); }

  // ====================================================================== инициализация

  FC.byId('res-new-button').addEventListener('click', openForm);
  FC.byId('res-form-close').addEventListener('click', closeForm);
  FC.byId('res-form-cancel').addEventListener('click', closeForm);
  FC.byId('res-add-row').addEventListener('click', () => {
    if (rowsBox().children.length >= 20) { FC.showMessage('res-items-message', 'В заявке не больше 20 позиций.'); return; }
    FC.showMessage('res-items-message', ''); onFormEdit();
    addRow().querySelector('select').focus();
  });
  FC.byId('res-form-items').addEventListener('input', onFormEdit);
  FC.byId('res-comment').addEventListener('input', onFormEdit);
  FC.byId('res-card-close').addEventListener('click', () => { FC.byId('res-card').hidden = true; openId = null; });
  FC.byId('res-status-filter').addEventListener('change', () => { page = 1; loadList(); });
  FC.byId('res-number-filter').addEventListener('keydown', (event) => { if (event.key === 'Enter') { event.preventDefault(); page = 1; loadList(); } });
  FC.byId('res-number-filter').addEventListener('change', () => { page = 1; loadList(); });
  FC.byId('res-prev').addEventListener('click', () => { page = Math.max(1, page - 1); loadList(); });
  FC.byId('res-next').addEventListener('click', () => { page += 1; loadList(); });
  document.querySelectorAll('[data-logout]').forEach((button) => button.addEventListener('click', API.logout));

  (async function init() {
    me = await API.restoreSession();
    if (!me) { location.replace(`login.jsp?next=${encodeURIComponent(location.pathname)}`); return; }
    if (me.role !== 'client' && me.role !== 'admin') { FC.redirectForRole(me.role); return; }
    FC.byId('user-name').textContent = me.full_name;
    FC.byId('nav-home').href = FC.roleHome(me.role);
    FC.byId('res-list-title').textContent = me.role === 'admin' ? 'Все заявки' : 'Мои заявки';
    await ensureLessons();
    await loadList();
    const stop = API.subscribeEvents((name) => {
      if (!name.startsWith('reservation.') && !name.startsWith('lesson.')) return;
      loadList();
      const active = document.activeElement;
      const editing = active && FC.byId('res-card').contains(active) && /^(INPUT|SELECT|TEXTAREA)$/.test(active.tagName);
      if (openId && !editing) openCard(openId, true);
    }, (state) => FC.setConnectionState('connection-status', state));
    window.addEventListener('pagehide', stop, { once: true });
  }());
}());

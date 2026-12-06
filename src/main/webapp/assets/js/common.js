/** Общие DOM-утилиты, клиентская валидация и подготовка данных формы (ЛР № 2). */
(function (global) {
  'use strict';

  const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;
  const prefersReducedMotion = () => global.matchMedia('(prefers-reduced-motion: reduce)').matches;
  const normalizeText = (value) => String(value ?? '').replace(/\s+/g, ' ').trim();
  const normalizeEmail = (value) => normalizeText(value).toLowerCase();
  const keepAsIs = (value) => String(value ?? '');
  const byId = (id) => document.getElementById(id);

  /** Ошибки объявляются скринридерам как alert; action добавляет кнопку («Повторить»). */
  function toast(message, type = 'info', duration = 3600, action = null) {
    const region = byId('toast-region');
    if (!region) return;
    const item = document.createElement('div');
    item.className = `toast ${type}`;
    item.setAttribute('role', type === 'error' ? 'alert' : 'status');
    const text = document.createElement('span');
    text.textContent = message;
    item.append(text);
    if (action && action.label && typeof action.onClick === 'function') {
      const button = document.createElement('button');
      button.type = 'button';
      button.className = 'toast-action';
      button.textContent = action.label;
      button.addEventListener('click', () => { item.remove(); action.onClick(); });
      item.append(button);
    }
    region.append(item);
    global.setTimeout(() => item.remove(), action ? Math.max(duration, 9000) : duration);
  }

  /** Сообщение об ошибке с кнопкой «Повторить» для сбоя сети или 5xx; введённые данные остаются в форме. */
  function toastError(error, retry) {
    const message = error && error.message ? error.message : 'Не удалось выполнить действие';
    if (retry && error && error.retryable) toast(message, 'error', 6000, { label: 'Повторить', onClick: retry });
    else toast(message, 'error');
  }

  function showMessage(element, message, type = 'error') {
    const target = typeof element === 'string' ? byId(element) : element;
    if (!target) return;
    target.textContent = message || '';
    target.hidden = !message;
    target.classList.toggle('is-success', type === 'success');
    if (message && type !== 'success') target.setAttribute('role', 'alert'); else target.removeAttribute('role');
  }

  /** Ошибка формы + кнопка «Повторить» (для сбоя сети и 5xx): данные формы не сбрасываются. */
  function showRetryMessage(element, message, onRetry) {
    const target = typeof element === 'string' ? byId(element) : element;
    if (!target) return;
    showMessage(target, message, 'error');
    if (typeof onRetry !== 'function') return;
    const button = document.createElement('button');
    button.type = 'button';
    button.className = 'button button-outline button-small retry-button';
    button.textContent = 'Повторить';
    button.addEventListener('click', onRetry);
    target.append(' ', button);
  }

  /**
   * Раскладывает ошибки 422 по полям формы и переводит фокус на первое ошибочное поле.
   * resolve(path) может сопоставить путь (например, items[1].quantity) элементу формы.
   */
  function applyServerErrors(form, error, resolve) {
    const errors = (error && error.fieldErrors) || {};
    let first = null;
    Object.entries(errors).forEach(([path, message]) => {
      const input = resolve ? resolve(path) : form.elements.namedItem(path);
      if (input) { setFieldError(input, message); first = first || input; }
    });
    if (first) first.focus();
    return Object.keys(errors).length > 0;
  }

  /** Индикатор состояния соединения SSE. */
  function setConnectionState(element, state) {
    const target = typeof element === 'string' ? byId(element) : element;
    if (!target) return;
    const labels = { online: 'Обновления в реальном времени', connecting: 'Подключаемся…', offline: 'Нет связи, переподключаемся…' };
    target.dataset.state = state;
    target.textContent = labels[state] || '';
    target.hidden = false;
  }

  function setFieldError(input, message) {
    if (!input) return;
    const field = input.closest('.form-field');
    if (!field) return;
    let error = field.querySelector('.field-error');
    if (!error) {
      error = document.createElement('p');
      error.className = 'field-error';
      error.id = `${input.id || input.name}-error`;
      field.append(error);
    }
    field.classList.toggle('has-error', Boolean(message));
    input.setAttribute('aria-invalid', message ? 'true' : 'false');
    if (message) {
      input.setAttribute('aria-describedby', error.id);
      error.textContent = message;
      error.hidden = false;
    } else {
      input.removeAttribute('aria-describedby');
      error.textContent = '';
      error.hidden = true;
    }
  }

  function clearErrors(form) {
    form.querySelectorAll('input, select, textarea').forEach((input) => setFieldError(input, ''));
    form.querySelectorAll('.form-message').forEach((element) => showMessage(element, ''));
  }

  function serializeForm(form) {
    const data = {};
    for (const [key, rawValue] of new FormData(form).entries()) {
      const input = form.elements.namedItem(key);
      let value = typeof rawValue === 'string' ? normalizeText(rawValue) : rawValue;
      if (input && input.type === 'email') value = normalizeEmail(value);
      if (input && input.type === 'number') value = value === '' ? null : Number(value);
      if (Object.hasOwn(data, key)) data[key] = Array.isArray(data[key]) ? [...data[key], value] : [data[key], value];
      else data[key] = value;
    }
    form.querySelectorAll('input[type="checkbox"][name]').forEach((input) => { data[input.name] = input.checked; });
    return data;
  }

  function validateForm(form, rules = {}) {
    clearErrors(form);
    let firstInvalid = null;
    const payload = serializeForm(form);
    for (const [name, fieldRules] of Object.entries(rules)) {
      const input = form.elements.namedItem(name);
      if (!input) continue;
      let value = payload[name];
      if (fieldRules.normalize) value = fieldRules.normalize(value);
      payload[name] = value;
      for (const rule of fieldRules.checks || []) {
        const message = rule(value, payload);
        if (message) {
          setFieldError(input, message);
          firstInvalid ||= input;
          break;
        }
      }
    }
    if (firstInvalid) {
      firstInvalid.focus();
      const container = firstInvalid.closest('form');
      if (container && !prefersReducedMotion()) {
        container.classList.remove('shake');
        void container.offsetWidth;
        container.classList.add('shake');
      }
      return { valid: false, data: payload };
    }
    return { valid: true, data: payload };
  }

  const rules = {
    required: (message = 'Заполните поле.') => (value) => (value === '' || value === null || value === undefined ? message : ''),
    email: (message = 'Введите корректный email.') => (value) => (value && !EMAIL.test(value) ? message : ''),
    minLength: (min, message) => (value) => (value && String(value).length < min ? message || `Минимум ${min} символов.` : ''),
    maxLength: (max, message) => (value) => (value && String(value).length > max ? message || `Не более ${max} символов.` : ''),
    numberRange: (min, max, message) => (value) => (value !== '' && value !== null && (!Number.isFinite(Number(value)) || Number(value) < min || Number(value) > max) ? message || `Значение от ${min} до ${max}.` : ''),
    phone: (message = 'Проверьте номер телефона.') => (value) => (value && !/^[+0-9()\-\s]{6,30}$/.test(value) ? message : '')
  };

  function setLoading(button, loading, label) {
    if (!button) return;
    if (loading) {
      if (!button.dataset.originalText) button.dataset.originalText = button.textContent;
      if (label) button.textContent = label;
      button.classList.add('is-loading');
      button.disabled = true;
      button.setAttribute('aria-busy', 'true');
    } else {
      if (button.dataset.originalText) button.textContent = button.dataset.originalText;
      delete button.dataset.originalText;
      button.classList.remove('is-loading');
      button.disabled = false;
      button.removeAttribute('aria-busy');
    }
  }

  function setFormState(form, state) {
    form.dataset.state = state;
    form.setAttribute('aria-busy', String(state === 'loading'));
  }

  function formatDateTime(value, options = {}) {
    if (!value) return '—';
    const date = new Date(value.replace(' ', 'T'));
    if (Number.isNaN(date.getTime())) return value;
    return new Intl.DateTimeFormat('ru-RU', { day: 'numeric', month: 'short', ...options }).format(date);
  }
  function formatTime(value) {
    if (!value) return '—';
    const date = new Date(value.replace(' ', 'T'));
    return Number.isNaN(date.getTime()) ? value.slice(11, 16) : new Intl.DateTimeFormat('ru-RU', { hour: '2-digit', minute: '2-digit' }).format(date);
  }
  function formatWeekday(value) {
    if (!value) return '';
    const date = new Date(value.replace(' ', 'T'));
    return Number.isNaN(date.getTime()) ? '' : new Intl.DateTimeFormat('ru-RU', { weekday: 'short', day: 'numeric', month: 'short' }).format(date);
  }
  function formatLongDate(value) {
    if (!value) return '';
    const date = new Date(value.replace(' ', 'T'));
    return Number.isNaN(date.getTime()) ? value : new Intl.DateTimeFormat('ru-RU', { weekday: 'long', day: 'numeric', month: 'long' }).format(date);
  }
  function roleHome(role) {
    return ({ admin: 'admin.jsp', trainer: 'trainer.jsp', client: 'client.jsp' })[role] || 'login.jsp';
  }
  function redirectForRole(role) { global.location.assign(roleHome(role)); }
  function escapeText(value) { return String(value ?? ''); }

  global.FitClub = {
    byId, toast, toastError, showMessage, showRetryMessage, applyServerErrors, setConnectionState, setFieldError, clearErrors, serializeForm, validateForm, rules,
    normalizeText, normalizeEmail, keepAsIs, setLoading, setFormState,
    formatDateTime, formatTime, formatWeekday, formatLongDate, roleHome, redirectForRole,
    prefersReducedMotion, escapeText,
    toJson: (value) => JSON.stringify(value, null, 2),
    toFormData: (value) => { const data = new FormData(); Object.entries(value).forEach(([key, item]) => data.append(key, String(item ?? ''))); return data; }
  };
}(window));

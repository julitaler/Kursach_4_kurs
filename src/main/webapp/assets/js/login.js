/** Авторизация и регистрация клиента. Значения нормализуются до передачи в api.js. */
(function () {
  'use strict';
  const FC = window.FitClub;
  const API = FC.api;
  const loginForm = FC.byId('login-form');
  const registerForm = FC.byId('register-form');
  if (!loginForm || !registerForm) return;

  const loginPanel = FC.byId('login-panel');
  const registerPanel = FC.byId('register-panel');
  const loginTab = FC.byId('tab-login');
  const registerTab = FC.byId('tab-register');
  const heading = FC.byId('auth-heading');
  const params = new URLSearchParams(location.search);

  /** Разрешены только пути этого же сайта. Обратные слеши и абсолютные URL отвергаются (открытый редирект). */
  function safeNext(value) {
    if (!value || !value.startsWith('/') || value.startsWith('//') || value.includes('\\') || value.includes('login.jsp')) return null;
    try {
      const url = new URL(value, location.origin);
      return url.origin === location.origin ? url.pathname + url.search + url.hash : null;
    } catch { return null; }
  }

  function switchTab(tab) {
    const isLogin = tab === 'login';
    loginPanel.hidden = !isLogin;
    registerPanel.hidden = isLogin;
    loginTab.classList.toggle('is-active', isLogin);
    registerTab.classList.toggle('is-active', !isLogin);
    loginTab.setAttribute('aria-selected', String(isLogin));
    registerTab.setAttribute('aria-selected', String(!isLogin));
    heading.textContent = isLogin ? 'С возвращением.' : 'Создай аккаунт.';
  }
  loginTab.addEventListener('click', () => switchTab('login'));
  registerTab.addEventListener('click', () => switchTab('register'));

  document.querySelectorAll('[data-toggle-password]').forEach((button) => {
    button.addEventListener('click', () => {
      const input = FC.byId(button.dataset.togglePassword);
      if (!input) return;
      const show = input.type === 'password';
      input.type = show ? 'text' : 'password';
      button.textContent = show ? 'Скрыть' : 'Показать';
      button.setAttribute('aria-pressed', String(show));
      input.focus();
    });
  });

  const loginRules = {
    email: { normalize: FC.normalizeEmail, checks: [FC.rules.required('Укажи email.'), FC.rules.email('Проверь формат email.')] },
    password: { normalize: FC.keepAsIs, checks: [FC.rules.required('Введи пароль.'), FC.rules.minLength(8, 'Пароль должен содержать не менее 8 символов.')] }
  };
  const registerRules = {
    full_name: { normalize: FC.normalizeText, checks: [FC.rules.required('Укажи имя и фамилию.'), FC.rules.minLength(2)] },
    email: { normalize: FC.normalizeEmail, checks: [FC.rules.required('Укажи email.'), FC.rules.email('Проверь формат email.')] },
    phone: { normalize: FC.normalizeText, checks: [FC.rules.phone()] },
    password: { normalize: FC.keepAsIs, checks: [FC.rules.required('Создай пароль.'), FC.rules.minLength(8, 'Минимум 8 символов.')] }
  };

  async function submit(form, rules, action, messageId, label) {
    const button = form.querySelector('button[type="submit"]');
    const validation = FC.validateForm(form, rules);
    if (!validation.valid) return;
    const payload = validation.data;
    if (form === registerForm) payload.reminders_consent = Boolean(form.elements.reminders_consent.checked);
    FC.showMessage(messageId, '');
    FC.setFormState(form, 'loading');
    FC.setLoading(button, true, label);
    try {
      // Подготовка нормализованного JSON и FormData (ЛР № 2).
      // Пароли не сохраняются в DOM-атрибутах или логах.
      const preparedJson = FC.toJson(payload);
      const jsonPayload = JSON.parse(preparedJson);
      FC.toFormData(payload); // альтернативный формат отправки, подготовлен без сериализации в DOM
      const result = await action(jsonPayload);
      FC.setFormState(form, 'success');
      FC.toast(form === loginForm ? 'Вход выполнен. Добро пожаловать!' : 'Аккаунт создан. Добро пожаловать в FitClub!', 'success');
      const next = safeNext(params.get('next'));
      if (next) location.assign(next);
      else FC.redirectForRole(result.user.role);
    } catch (error) {
      FC.setFormState(form, 'error');
      const hasFieldErrors = FC.applyServerErrors(form, error);
      const detail = hasFieldErrors ? 'Проверь поля формы.' : error.message;
      if (!hasFieldErrors && error.retryable) FC.showRetryMessage(messageId, detail, () => submit(form, rules, action, messageId, label));
      else FC.showMessage(messageId, detail, 'error');
    } finally {
      FC.setLoading(button, false);
      form.setAttribute('aria-busy', 'false');
    }
  }

  loginForm.addEventListener('submit', (event) => {
    event.preventDefault();
    submit(loginForm, loginRules, (data) => API.login(data), 'login-message', 'Входим…');
  });
  registerForm.addEventListener('submit', (event) => {
    event.preventDefault();
    submit(registerForm, registerRules, (data) => API.register(data), 'register-message', 'Создаём…');
  });

  const demoAccounts = {
    'demo-admin': ['admin@fitclub.ru', 'admin123'],
    'demo-trainer': ['anna@fitclub.ru', 'trainer123'],
    'demo-client': ['client@fitclub.ru', 'client123']
  };
  Object.entries(demoAccounts).forEach(([id, credentials]) => {
    FC.byId(id).addEventListener('click', () => {
      switchTab('login');
      loginForm.elements.email.value = credentials[0];
      loginForm.elements.password.value = credentials[1];
      FC.clearErrors(loginForm);
      FC.toast('Демо-данные подставлены');
      loginForm.elements.password.focus();
    });
  });

  document.querySelectorAll('input').forEach((input) => {
    input.addEventListener('input', () => {
      if (input.getAttribute('aria-invalid') === 'true') FC.setFieldError(input, '');
    });
  });
}());

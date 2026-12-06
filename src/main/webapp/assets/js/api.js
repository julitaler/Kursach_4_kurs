/** Единый транспорт frontend → backend (ЛР № 5). Все fetch выполняются только здесь. */
(function (global) {
  'use strict';

  const base = (document.documentElement.dataset.apiBase || '/api/v1').replace(/\/$/, '');
  const TOKEN_KEY = 'fitclub_access_token';
  const USER_KEY = 'fitclub_user';
  const timeoutMs = 12000;

  class ApiError extends Error {
    constructor(status, message, fieldErrors = {}, requestId = null, payload = null) {
      super(message || 'Не удалось выполнить запрос');
      this.name = 'ApiError'; this.status = status; this.message = message || 'Ошибка сервера';
      this.fieldErrors = fieldErrors; this.requestId = requestId; this.payload = payload;
    }
    /** Сбой сети, таймаут или 5xx: повтор тех же данных имеет смысл (ошибки валидации и 4xx - нет). */
    get retryable() { return this.status === 0 || this.status >= 500 || this.status === 408 || this.status === 429; }
  }

  const getToken = () => sessionStorage.getItem(TOKEN_KEY);
  const getUser = () => {
    try { return JSON.parse(sessionStorage.getItem(USER_KEY) || 'null'); }
    catch { return null; }
  };
  function saveAuth(payload) {
    sessionStorage.setItem(TOKEN_KEY, payload.access_token);
    sessionStorage.setItem(USER_KEY, JSON.stringify(payload.user));
  }
  function clearAuth() {
    sessionStorage.removeItem(TOKEN_KEY);
    sessionStorage.removeItem(USER_KEY);
  }
  function buildFieldErrors(payload) {
    const result = {};
    const list = payload && (payload.errors || payload.fieldErrors);
    if (Array.isArray(list)) list.forEach((item) => { if (item && (item.field || item.path)) result[item.field || item.path] = item.message || 'Проверьте значение'; });
    else if (list && typeof list === 'object') Object.assign(result, list);
    return result;
  }
  function toApiError(status, payload, requestId) {
    return new ApiError(status, (payload && (payload.detail || payload.message || payload.title)) || `Ошибка запроса (${status})`, buildFieldErrors(payload), requestId, payload);
  }
  function loginRedirect() {
    if (location.pathname.endsWith('/login.jsp')) return;
    clearAuth();
    const next = encodeURIComponent(location.pathname + location.search + location.hash);
    location.assign(`${location.pathname.substring(0, location.pathname.lastIndexOf('/') + 1)}login.jsp?next=${next}`);
  }
  // Публичные GET-маршруты: просроченная сессия не должна уводить посетителя на страницу входа.
  const PUBLIC_GET = /^\/?(health|directions|halls|lessons(\/\d+)?)(\?.*)?$/;
  function isPublicGet(method, path) { return method === 'GET' && PUBLIC_GET.test(path.replace(base, '')); }
  function isAuthCall(path) { return path.includes('/auth/login') || path.includes('/auth/register'); }

  async function request(path, options = {}) {
    const method = (options.method || 'GET').toUpperCase();
    const url = path.startsWith('http') ? path : `${base}${path.startsWith('/') ? path : `/${path}`}`;
    const headers = new Headers(options.headers || {});
    headers.set('Accept', 'application/json, application/problem+json');
    const token = getToken();
    if (token) headers.set('Authorization', `Bearer ${token}`);
    let body = options.body;
    if (body !== undefined && body !== null && !(body instanceof FormData) && typeof body !== 'string') {
      headers.set('Content-Type', 'application/json'); body = JSON.stringify(body);
    }
    const maxRetries = method === 'GET' ? 2 : 0;
    let attempt = 0;
    while (true) {
      const controller = new AbortController();
      const timeout = global.setTimeout(() => controller.abort(new Error('timeout')), options.timeout || timeoutMs);
      if (options.signal) options.signal.addEventListener('abort', () => controller.abort(), { once: true });
      try {
        const response = await global.fetch(url, { method, headers, body, signal: controller.signal, credentials: 'same-origin' });
        const raw = response.status === 204 ? '' : await response.text();
        let payload = null;
        if (raw) { try { payload = JSON.parse(raw); } catch { payload = { detail: raw.slice(0, 500) }; } }
        if (!response.ok) {
          if (response.status === 401 && token && !isAuthCall(path) && options.redirectOn401 !== false) {
            if (isPublicGet(method, path)) clearAuth(); else loginRedirect();
          }
          const error = toApiError(response.status, payload, response.headers.get('X-Request-Id'));
          if (method === 'GET' && attempt < maxRetries && [502, 503, 504].includes(response.status)) { attempt += 1; await new Promise((resolve) => global.setTimeout(resolve, 350 * attempt)); continue; }
          throw error;
        }
        return payload;
      } catch (error) {
        if (error instanceof ApiError) throw error;
        if (controller.signal.aborted && attempt >= maxRetries) throw new ApiError(0, 'Сервер не ответил вовремя. Проверь подключение и повтори попытку.');
        if (attempt < maxRetries) { attempt += 1; await new Promise((resolve) => global.setTimeout(resolve, 350 * attempt)); continue; }
        throw new ApiError(0, error && error.message === 'Failed to fetch' ? 'Не удалось подключиться к серверу. Проверь соединение.' : 'Сетевая ошибка. Проверь подключение и повтори попытку.');
      } finally { global.clearTimeout(timeout); }
    }
  }

  /**
   * Ключ идемпотентности живёт, пока операция не завершится определённым ответом. Повтор после сбоя сети или 5xx
   * отправляет тот же ключ (сервер вернёт уже созданный ресурс), а не создаёт дубль.
   * scope должен включать содержимое запроса, иначе тот же ключ с другим телом получит 409.
   */
  function randomId() {
    if (global.crypto && typeof global.crypto.randomUUID === 'function') return global.crypto.randomUUID();
    const bytes = new Uint8Array(16);
    if (global.crypto && global.crypto.getRandomValues) global.crypto.getRandomValues(bytes);
    else for (let i = 0; i < 16; i += 1) bytes[i] = Math.floor(Math.random() * 256);
    return Array.from(bytes, (byte) => byte.toString(16).padStart(2, '0')).join('');
  }
  const idempotency = {
    forScope(scope) {
      const storageKey = `fitclub_idem_${scope}`;
      try {
        let key = sessionStorage.getItem(storageKey);
        if (!key) { key = randomId(); sessionStorage.setItem(storageKey, key); }
        return key;
      } catch { return randomId(); }
    },
    release(scope) { try { sessionStorage.removeItem(`fitclub_idem_${scope}`); } catch { /* хранилище недоступно */ } },
    /** Простой отпечаток содержимого для scope. */
    fingerprint(value) {
      const text = typeof value === 'string' ? value : JSON.stringify(value);
      let hash = 5381;
      for (let i = 0; i < text.length; i += 1) hash = ((hash << 5) + hash + text.charCodeAt(i)) | 0;
      return (hash >>> 0).toString(36);
    }
  };

  /**
   * Проверяет и при необходимости восстанавливает сессию (один раз за загрузку страницы):
   * 1) токен из sessionStorage проверяется запросом /auth/me; просроченный токен сбрасывается без редиректа;
   * 2) без токена (новая вкладка, перезапуск браузера) токен берётся по HttpOnly-cookie через /auth/session.
   * Возвращает пользователя или null; при сбое сети остаётся кэшированный пользователь.
   */
  let sessionPromise = null;
  function restoreSession() {
    if (!sessionPromise) {
      sessionPromise = (async () => {
        if (getToken()) {
          try {
            const user = await request('/auth/me', { method: 'GET', redirectOn401: false });
            sessionStorage.setItem(USER_KEY, JSON.stringify(user));
            return user;
          } catch (error) {
            if (error.status !== 401) return getUser();
            clearAuth();
          }
        }
        try {
          const payload = await request('/auth/session', { method: 'GET', redirectOn401: false });
          saveAuth(payload);
          return payload.user;
        } catch { return null; }
      })();
    }
    return sessionPromise;
  }

  /**
   * SSE через fetch (нужен заголовок Authorization). Устойчивость:
   * - id событий и Last-Event-ID: после обрыва сервер повторяет пропущенное;
   * - переподключение с нарастающей паузой (1 с до 30 с) и случайным разбросом;
   * - сторож тишины: сервер шлёт ping каждые 20 с, нет данных 45 с - соединение считается мёртвым;
   * - onStatus('connecting' | 'online' | 'offline') для индикатора на странице.
   */
  function subscribeEvents(onEvent, onStatus) {
    const SILENCE_MS = 45000;
    let stopped = false;
    let controller = null;
    let retryTimer = null;
    let watchdog = null;
    let lastEventId = null;
    let failures = 0;
    const status = (value) => { if (onStatus) onStatus(value); };

    function armWatchdog() {
      global.clearTimeout(watchdog);
      watchdog = global.setTimeout(() => { if (controller) controller.abort(new Error('silence')); }, SILENCE_MS);
    }

    function dispatch(block) {
      let eventName = 'message'; let data = ''; let id = null;
      block.split(/\r?\n/).forEach((line) => {
        if (line.startsWith('event:')) eventName = line.slice(6).trim();
        else if (line.startsWith('data:')) data += line.slice(5).trim();
        else if (line.startsWith('id:')) id = line.slice(3).trim();
      });
      if (id) lastEventId = id;
      if (!data) return;
      let parsed;
      try { parsed = JSON.parse(data); } catch (error) { console.error('SSE: повреждённое событие', error); return; }
      try { onEvent(eventName, parsed); } catch (error) { console.error('SSE: ошибка обработчика события', eventName, error); }
    }

    async function connect() {
      if (stopped || !getToken()) return;
      status('connecting');
      controller = new AbortController();
      try {
        const headers = { Accept: 'text/event-stream', Authorization: `Bearer ${getToken()}` };
        if (lastEventId) headers['Last-Event-ID'] = lastEventId;
        const response = await global.fetch(`${base}/events`, { headers, signal: controller.signal });
        if (response.status === 401) { clearAuth(); stopped = true; status('offline'); return; }
        if (!response.ok || !response.body) throw new Error('SSE connection failed');
        failures = 0;
        status('online');
        armWatchdog();
        const reader = response.body.getReader();
        const decoder = new TextDecoder();
        let buffer = '';
        while (!stopped) {
          const { value, done } = await reader.read();
          if (done) break;
          armWatchdog();
          buffer += decoder.decode(value, { stream: true });
          let boundary;
          while ((boundary = buffer.indexOf('\n\n')) >= 0) {
            const block = buffer.slice(0, boundary); buffer = buffer.slice(boundary + 2);
            dispatch(block);
          }
        }
      } catch (error) {
        if (!stopped && error.name !== 'AbortError') console.error('SSE: соединение прервано', error);
      } finally { global.clearTimeout(watchdog); }
      if (stopped) return;
      failures += 1;
      status('offline');
      const delay = Math.min(30000, 1000 * (2 ** Math.min(failures - 1, 5))) + Math.floor(Math.random() * 500);
      retryTimer = global.setTimeout(connect, delay);
    }
    connect();
    return () => { stopped = true; global.clearTimeout(watchdog); if (controller) controller.abort(); if (retryTimer) global.clearTimeout(retryTimer); };
  }

  global.FitClub.api = {
    ApiError, request, subscribeEvents, getToken, getUser, saveAuth, clearAuth, idempotency, restoreSession,
    get: (path, options) => request(path, { ...options, method: 'GET' }),
    post: (path, body, options = {}) => request(path, { ...options, method: 'POST', body }),
    put: (path, body, options = {}) => request(path, { ...options, method: 'PUT', body }),
    patch: (path, body, options = {}) => request(path, { ...options, method: 'PATCH', body }),
    delete: (path, options = {}) => request(path, { ...options, method: 'DELETE' }),
    login: async (body) => { const result = await request('/auth/login', { method: 'POST', body, redirectOn401: false }); saveAuth(result); return result; },
    register: async (body) => { const result = await request('/auth/register', { method: 'POST', body }); saveAuth(result); return result; },
    logout: async () => { try { await request('/auth/logout', { method: 'POST', body: {} }); } catch { /* локальный выход всё равно выполняется при истёкшем токене */ } finally { clearAuth(); location.assign('login.jsp'); } }
  };
}(window));

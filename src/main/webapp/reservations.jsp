<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<!doctype html>
<html lang="ru" data-api-base="${pageContext.request.contextPath}/api/v1">
<head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><meta name="theme-color" content="#101510"><title>Заявки на запись — FitClub</title><link href="https://fonts.googleapis.com/css2?family=Manrope:wght@400;500;600;700;800&display=swap" rel="stylesheet"><link rel="stylesheet" href="${pageContext.request.contextPath}/assets/css/style.css?v=20261208"></head>
<body class="dashboard-page">
<header class="app-header"><a class="brand" href="${pageContext.request.contextPath}/index.jsp"><span class="brand-mark">F</span><span>fitclub<span class="brand-dot">.</span></span></a><nav class="top-nav" aria-label="Основная навигация"><a href="${pageContext.request.contextPath}/schedule.jsp">Расписание</a><a id="nav-home" href="${pageContext.request.contextPath}/client.jsp">Кабинет</a><a class="is-active" href="${pageContext.request.contextPath}/reservations.jsp">Заявки</a></nav><div class="header-actions"><span class="user-chip" id="user-name">Пользователь</span><button class="text-link" type="button" data-logout>Выйти</button></div></header>
<main class="page-shell">
<p id="connection-status" class="connection-status" role="status" hidden></p>
<section class="page-intro"><div><p class="eyebrow dark-eyebrow">ДОКУМЕНТ С ПОЗИЦИЯМИ</p><h1>Заявки <em>на запись.</em></h1><p>Одна заявка может включать несколько занятий. Итог рассчитывает сервер; статус заявки меняется по правилам переходов, а каждое изменение попадает в историю.</p></div></section>

<section class="filter-panel res-filters" aria-label="Фильтры заявок">
  <div class="form-field"><label for="res-status-filter">Статус</label><select id="res-status-filter"><option value="">Все</option><option value="new">Новая</option><option value="confirmed">Подтверждена</option><option value="completed">Завершена</option><option value="cancelled">Отменена</option></select></div>
  <div class="form-field"><label for="res-number-filter">Номер</label><input id="res-number-filter" type="search" placeholder="ZP-2026-00001" maxlength="30"></div>
  <div class="filter-hint"><span class="live-dot"></span><span>Список и фильтры обрабатываются сервером</span></div>
  <button class="button button-small" type="button" id="res-new-button">+ Новая заявка</button>
</section>

<section id="res-form-panel" class="res-panel" aria-labelledby="res-form-title" hidden>
  <div class="panel-title"><div><p class="eyebrow dark-eyebrow">НОВЫЙ ДОКУМЕНТ</p><h2 id="res-form-title">Создать заявку</h2></div><button class="row-button" type="button" id="res-form-close">Закрыть</button></div>
  <form id="res-form" novalidate>
    <div class="form-field" id="res-client-field" hidden><label for="res-client">Клиент</label><select id="res-client" name="client_id"><option value="">Выберите клиента</option></select><p class="field-error" hidden></p></div>
    <div class="form-field"><label for="res-comment">Комментарий <span class="optional-label">(необязательно)</span></label><textarea id="res-comment" name="comment" maxlength="400" rows="2"></textarea><p class="field-error" hidden></p></div>
    <fieldset class="res-items-fieldset"><legend>Позиции заявки</legend>
      <div id="res-form-items" class="res-form-items"></div>
      <p class="form-message" id="res-items-message" hidden></p>
      <button class="button button-outline button-small" type="button" id="res-add-row">+ Добавить позицию</button>
    </fieldset>
    <div class="res-totals"><div><span>Предварительный итог</span><strong id="res-preview-total">0,00</strong><small>Ориентировочный расчёт в браузере. Окончательную сумму определяет сервер.</small></div><div id="res-server-total-box" hidden><span>Итог сервера</span><strong id="res-server-total">—</strong></div></div>
    <p class="form-message" id="res-form-message" hidden></p>
    <div class="modal-actions"><button class="button button-outline" type="button" id="res-form-cancel">Отмена</button><button class="button" type="submit" id="res-form-submit">Создать заявку</button></div>
  </form>
</section>

<section class="client-bookings" aria-labelledby="res-list-title">
  <div class="list-heading"><div><p class="eyebrow dark-eyebrow">СПИСОК</p><h2 id="res-list-title">Мои заявки</h2></div><span class="result-count" id="res-count">Загружаем…</span></div>
  <div class="admin-table-card"><div class="table-scroll"><table class="data-table res-table"><thead><tr><th>Номер</th><th>Клиент</th><th>Статус</th><th>Позиций</th><th>Итог</th><th>Создана</th><th></th></tr></thead><tbody id="res-list-body" aria-live="polite"><tr><td colspan="7" class="table-state"><span class="spinner"></span> Загружаем заявки…</td></tr></tbody></table></div>
  <div class="table-pagination"><span id="res-page-info">Страница 1</span><div><button type="button" id="res-prev" aria-label="Предыдущая страница">←</button><button type="button" id="res-next" aria-label="Следующая страница">→</button></div></div></div>
</section>

<section id="res-card" class="res-panel" aria-labelledby="res-card-title" hidden>
  <div class="panel-title"><div><p class="eyebrow dark-eyebrow">КАРТОЧКА ДОКУМЕНТА</p><h2 id="res-card-title">Заявка</h2><p class="muted-copy" id="res-card-subtitle"></p></div><div class="res-card-head-right"><span class="status-pill" id="res-card-status">—</span><button class="row-button" type="button" id="res-card-close">Закрыть</button></div></div>
  <p class="form-message" id="res-card-message" hidden></p>
  <div class="res-meta" id="res-card-meta"></div>
  <h3 class="res-subheading">Позиции</h3>
  <div class="table-scroll"><table class="data-table"><thead><tr><th>Занятие</th><th>Начало</th><th>Мест</th><th>Цена</th><th>Сумма</th><th></th></tr></thead><tbody id="res-items-body"></tbody><tfoot><tr><td colspan="4" class="res-total-label">Итого (рассчитано сервером)</td><td id="res-card-total" class="res-total-value">—</td><td></td></tr></tfoot></table></div>
  <form id="res-add-item-form" class="res-add-item" hidden novalidate>
    <div class="form-field"><label for="res-add-lesson">Добавить занятие</label><select id="res-add-lesson" name="lesson_id"><option value="">Выберите занятие</option></select><p class="field-error" hidden></p></div>
    <div class="form-field"><label for="res-add-quantity">Мест</label><input id="res-add-quantity" name="quantity" type="number" min="1" max="10" value="1"><p class="field-error" hidden></p></div>
    <button class="button button-small" type="submit">Добавить</button>
  </form>
  <div class="res-status-box" id="res-status-box" hidden>
    <div class="form-field"><label for="res-status-comment">Комментарий к смене статуса <span class="optional-label">(необязательно)</span></label><input id="res-status-comment" type="text" maxlength="300"><p class="field-error" hidden></p></div>
    <div class="res-status-actions" id="res-status-actions"></div>
  </div>
  <h3 class="res-subheading">История статусов</h3>
  <ol class="res-history" id="res-history"></ol>
</section>
</main>
<footer class="site-footer compact-footer"><a class="brand brand-footer" href="${pageContext.request.contextPath}/index.jsp"><span class="brand-mark">F</span><span>fitclub<span class="brand-dot">.</span></span></a><p>Твоё движение. Твой ритм.</p><small>© 2026 FitClub</small></footer>
<div class="toast-region" id="toast-region" aria-live="polite" aria-atomic="true"></div>
<script src="${pageContext.request.contextPath}/assets/js/common.js?v=20261203" defer></script><script src="${pageContext.request.contextPath}/assets/js/api.js?v=20261203" defer></script><script src="${pageContext.request.contextPath}/assets/js/reservations.js?v=20261203" defer></script>
</body></html>

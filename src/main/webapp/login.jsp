<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<!doctype html>
<html lang="ru" data-api-base="${pageContext.request.contextPath}/api/v1">
<head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><meta name="theme-color" content="#101510"><title>Вход — FitClub</title><link href="https://fonts.googleapis.com/css2?family=Manrope:wght@400;500;600;700;800&display=swap" rel="stylesheet"><link rel="stylesheet" href="${pageContext.request.contextPath}/assets/css/style.css?v=20261208"></head>
<body class="auth-page">
<div class="auth-layout"><a class="brand auth-brand" href="${pageContext.request.contextPath}/index.jsp"><span class="brand-mark">F</span><span>fitclub<span class="brand-dot">.</span></span></a>
    <div class="auth-art"><div class="auth-art-orbit"></div><div class="auth-art-caption"><span>MOVE WITH PURPOSE</span><strong>Место,<br>где начинается<br><em>твой прогресс.</em></strong></div><a href="${pageContext.request.contextPath}/schedule.jsp">Посмотреть расписание ↗</a></div>
    <main class="auth-main"><div class="auth-card"><a class="back-link" href="${pageContext.request.contextPath}/index.jsp">← На главную</a><p class="eyebrow dark-eyebrow">РАДЫ ВИДЕТЬ ТЕБЯ</p><h1 id="auth-heading">С возвращением.</h1><p class="auth-subtitle">Войди, чтобы управлять записями и планировать тренировки.</p>
        <div class="auth-tabs" role="tablist" aria-label="Способ входа"><button class="auth-tab is-active" id="tab-login" type="button" role="tab" aria-selected="true" aria-controls="login-panel">Войти</button><button class="auth-tab" id="tab-register" type="button" role="tab" aria-selected="false" aria-controls="register-panel">Регистрация</button></div>
        <section id="login-panel" role="tabpanel" aria-labelledby="tab-login"><form id="login-form" novalidate>
            <div class="form-field"><label for="login-email">Электронная почта</label><input id="login-email" name="email" type="email" autocomplete="username" required maxlength="254" placeholder="name@example.com"><p class="field-error" id="login-email-error" hidden></p></div>
            <div class="form-field"><div class="label-row"><label for="login-password">Пароль</label><button class="inline-button" type="button" data-toggle-password="login-password" aria-pressed="false">Показать</button></div><input id="login-password" name="password" type="password" autocomplete="current-password" required minlength="8" maxlength="128" placeholder="Не менее 8 символов"><p class="field-error" id="login-password-error" hidden></p></div>
            <p class="form-message" id="login-message" role="alert" hidden></p><button class="button button-full" type="submit">Войти в FitClub <span>→</span></button>
        </form></section>
        <section id="register-panel" role="tabpanel" aria-labelledby="tab-register" hidden><form id="register-form" novalidate>
            <div class="form-field"><label for="register-name">Имя и фамилия</label><input id="register-name" name="full_name" autocomplete="name" required maxlength="100" placeholder="Например, Анна Смирнова"><p class="field-error" hidden></p></div>
            <div class="form-field"><label for="register-email">Электронная почта</label><input id="register-email" name="email" type="email" autocomplete="email" required maxlength="254" placeholder="name@example.com"><p class="field-error" hidden></p></div>
            <div class="form-field"><label for="register-phone">Телефон <span class="optional-label">необязательно</span></label><input id="register-phone" name="phone" type="tel" autocomplete="tel" maxlength="30" placeholder="+375 29 000-00-00"><p class="field-error" hidden></p></div>
            <div class="form-field"><label for="register-password">Пароль</label><div class="password-wrap"><input id="register-password" name="password" type="password" autocomplete="new-password" required minlength="8" maxlength="128" placeholder="Минимум 8 символов"><button class="inline-button" type="button" data-toggle-password="register-password">Показать</button></div><p class="field-error" hidden></p></div>
            <label class="check-row"><input type="checkbox" name="reminders_consent" value="true"><span>Хочу получать email-напоминания о тренировках за 24 часа.</span></label>
            <p class="form-message" id="register-message" role="alert" hidden></p><button class="button button-full" type="submit">Создать аккаунт <span>→</span></button>
        </form></section>
        <div class="demo-access"><div><strong>Демо-доступ</strong><span>Для проверки трёх ролей</span></div><button id="demo-admin" type="button">Администратор</button><button id="demo-trainer" type="button">Тренер</button><button id="demo-client" type="button">Клиент</button></div>
        <p class="auth-footnote">Продолжая, вы используете учебный демонстрационный сервис FitClub.</p>
    </div><div class="auth-copyright">© 2026 FitClub · Учебный проект</div></main>
</div><div class="toast-region" id="toast-region" aria-live="polite" aria-atomic="true"></div>
<script src="${pageContext.request.contextPath}/assets/js/common.js?v=20261203" defer></script><script src="${pageContext.request.contextPath}/assets/js/api.js?v=20261203" defer></script><script src="${pageContext.request.contextPath}/assets/js/login.js?v=20261203" defer></script>
</body></html>

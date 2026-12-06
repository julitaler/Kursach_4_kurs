<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<!doctype html>
<html lang="ru" data-api-base="${pageContext.request.contextPath}/api/v1">
<head>
    <meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="description" content="FitClub — расписание групповых тренировок, свободные места и онлайн-запись в фитнес-клуб.">
    <meta name="theme-color" content="#101510">
    <title>FitClub — тренируйся в своём ритме</title>
    <link rel="preconnect" href="https://fonts.googleapis.com"><link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
    <link href="https://fonts.googleapis.com/css2?family=Manrope:wght@400;500;600;700;800&display=swap" rel="stylesheet">
    <link rel="stylesheet" href="${pageContext.request.contextPath}/assets/css/style.css?v=20261208">
</head>
<body class="public-page">
<header class="site-header">
    <a class="brand" href="${pageContext.request.contextPath}/index.jsp" aria-label="FitClub — главная"><span class="brand-mark">F</span><span>fitclub<span class="brand-dot">.</span></span></a>
    <nav class="top-nav" aria-label="Основная навигация">
        <a href="${pageContext.request.contextPath}/schedule.jsp">Расписание</a>
        <a href="#directions">Направления</a><a href="#about">О клубе</a>
    </nav>
    <div class="header-actions">
        <a class="text-link auth-link" href="${pageContext.request.contextPath}/login.jsp">Войти</a>
        <a class="button button-small" href="${pageContext.request.contextPath}/schedule.jsp">Выбрать тренировку <span aria-hidden="true">↗</span></a>
    </div>
    <button class="menu-toggle" type="button" aria-label="Открыть меню" aria-expanded="false">☰</button>
</header>
<main>
    <section class="hero-section">
        <div class="hero-copy-block">
            <div class="eyebrow"><span class="eyebrow-line"></span> ГРУППОВЫЕ ТРЕНИРОВКИ В FITCLUB</div>
            <h1>Твоё движение.<br><span>Твой ритм.</span></h1>
            <p class="hero-lead">Йога, пилатес, аэробика, степ и функциональный тренинг. Выбирай занятие, проверяй свободные места и записывайся онлайн — без звонков и ожидания.</p>
            <div class="hero-actions"><a class="button" href="${pageContext.request.contextPath}/schedule.jsp">Открыть расписание <span aria-hidden="true">→</span></a><a class="text-link" href="#how-it-works">Как это работает <span aria-hidden="true">↓</span></a></div>
            <div class="hero-proof"><div class="proof-avatars" aria-hidden="true"><span>А</span><span>М</span><span>Е</span><span>+</span></div><p><strong>Тренировки для каждого</strong><br><span>Выбирай комфортный темп и направление</span></p></div>
        </div>
        <div class="hero-visual" aria-label="Абстрактный графический образ спортивного движения">
            <div class="visual-glow"></div><div class="visual-ring ring-a"></div><div class="visual-ring ring-b"></div>
            <div class="visual-disc"><span class="disc-label">MOVE<br>WITH<br>PURPOSE</span><span class="disc-number">01</span></div>
            <div class="visual-tag tag-top">STRENGTH <span>↗</span></div><div class="visual-tag tag-bottom">BALANCE <span>✳</span></div>
            <div class="visual-side-note">MIND · BODY · ENERGY</div>
        </div>
        <div class="hero-bottomline"><span>01 / 04</span><span class="bottomline-rule"></span><span>FIND YOUR FLOW</span></div>
    </section>

    <section class="metrics-strip" aria-label="О клубе в цифрах">
        <div><strong>2</strong><span>зала для групповых занятий</span></div><div><strong>8–10</strong><span>тренировок каждый день</span></div><div><strong>6+</strong><span>профессиональных тренеров</span></div><div><strong>24/7</strong><span>онлайн-запись на занятия</span></div>
    </section>

    <section class="section section-light" id="directions">
        <div class="section-topline"><div><p class="eyebrow dark-eyebrow">ВЫБИРАЙ СВОЁ</p><h2>Направления<br>для твоего <em>баланса.</em></h2></div><p class="section-intro">От спокойной практики до интенсивной нагрузки — найди тренировку под настроение, цели и уровень подготовки.</p></div>
        <div class="direction-grid">
            <article class="direction-card direction-yoga"><div class="direction-index">01</div><img class="direction-photo" src="${pageContext.request.contextPath}/assets/img/directions/yoga.jpg" alt="Занятие йогой" width="640" height="480" onload="this.parentNode.classList.add('has-photo')" onerror="this.remove()"><div class="direction-symbol" aria-hidden="true">◌</div><div class="direction-meta"><span>ГИБКОСТЬ · БАЛАНС</span><span>50–60 МИН</span></div><h3>Йога</h3><p>Движение в гармонии с дыханием. Больше гибкости, концентрации и спокойствия.</p><a href="${pageContext.request.contextPath}/schedule.jsp?direction=1" aria-label="Записаться на йогу">Выбрать занятие <span>↗</span></a></article>
            <article class="direction-card direction-pilates"><div class="direction-index">02</div><img class="direction-photo" src="${pageContext.request.contextPath}/assets/img/directions/pilates.jpg" alt="Занятие пилатесом" width="640" height="480" onload="this.parentNode.classList.add('has-photo')" onerror="this.remove()"><div class="direction-symbol" aria-hidden="true">⌁</div><div class="direction-meta"><span>КОНТРОЛЬ · СИЛА</span><span>50–60 МИН</span></div><h3>Пилатес</h3><p>Осознанная работа с телом, укрепление мышц корпуса и точность каждого движения.</p><a href="${pageContext.request.contextPath}/schedule.jsp?direction=2" aria-label="Записаться на пилатес">Выбрать занятие <span>↗</span></a></article>
            <article class="direction-card direction-aerobic"><div class="direction-index">03</div><img class="direction-photo" src="${pageContext.request.contextPath}/assets/img/directions/aerobic.jpg" alt="Занятие аэробикой" width="640" height="480" onload="this.parentNode.classList.add('has-photo')" onerror="this.remove()"><div class="direction-symbol" aria-hidden="true">✳</div><div class="direction-meta"><span>ЭНЕРГИЯ · КАРДИО</span><span>50–60 МИН</span></div><h3>Аэробика</h3><p>Ритм, музыка и заряд энергии. Развивай выносливость и получай удовольствие.</p><a href="${pageContext.request.contextPath}/schedule.jsp?direction=3" aria-label="Записаться на аэробику">Выбрать занятие <span>↗</span></a></article>
            <article class="direction-card direction-step"><div class="direction-index">04</div><img class="direction-photo" src="${pageContext.request.contextPath}/assets/img/directions/step.jpg" alt="Занятие степ-аэробикой" width="640" height="480" onload="this.parentNode.classList.add('has-photo')" onerror="this.remove()"><div class="direction-symbol" aria-hidden="true">▱</div><div class="direction-meta"><span>РИТМ · КАРДИО</span><span>50–60 МИН</span></div><h3>Степ-аэробика</h3><p>Динамичные связки со степ-платформой для выносливости, координации и энергии.</p><a href="${pageContext.request.contextPath}/schedule.jsp?direction=4" aria-label="Записаться на степ-аэробику">Выбрать занятие <span>↗</span></a></article>
            <article class="direction-card direction-functional"><div class="direction-index">05</div><img class="direction-photo" src="${pageContext.request.contextPath}/assets/img/directions/functional.jpg" alt="Функциональный тренинг" width="640" height="480" onload="this.parentNode.classList.add('has-photo')" onerror="this.remove()"><div class="direction-symbol" aria-hidden="true">↗</div><div class="direction-meta"><span>СИЛА · ВЫНОСЛИВОСТЬ</span><span>50–60 МИН</span></div><h3>Функциональный тренинг</h3><p>Комплексная нагрузка для силы, координации и уверенности в каждом движении.</p><a href="${pageContext.request.contextPath}/schedule.jsp?direction=5" aria-label="Записаться на функциональный тренинг">Выбрать занятие <span>↗</span></a></article>
        </div>
    </section>

    <section class="section schedule-preview" id="classes">
        <div class="section-topline"><div><p class="eyebrow">ПЛАНИРУЙ СВОЮ НЕДЕЛЮ</p><h2>Ближайшие<br><em>тренировки.</em></h2></div><a class="button button-outline" href="${pageContext.request.contextPath}/schedule.jsp">Все занятия <span>↗</span></a></div>
        <div class="preview-list" id="home-lessons" aria-live="polite"><div class="loading-line"><span class="spinner"></span> Загружаем расписание…</div></div>
    </section>

    <section class="how-section" id="how-it-works">
        <div class="how-heading"><p class="eyebrow">БЕЗ ЛИШНИХ ШАГОВ</p><h2>Запись — это<br><em>просто.</em></h2></div>
        <div class="how-steps"><article><span>01</span><div><h3><a class="step-link" href="${pageContext.request.contextPath}/schedule.jsp">Выбери занятие <span aria-hidden="true">↗</span></a></h3><p>Открой расписание, выбери направление и удобное время.</p></div></article><article><span>02</span><div><h3><a class="step-link" href="${pageContext.request.contextPath}/schedule.jsp">Забронируй место <span aria-hidden="true">↗</span></a></h3><p>Увидь количество свободных мест и подтверди запись в один клик.</p></div></article><article><span>03</span><div><h3>Приходи на тренировку</h3><p>Сохраняй свои записи в кабинете и следи за историей посещений.</p></div></article></div>
    </section>

    <section class="cta-panel" id="about"><div><p class="eyebrow">ТВОЯ СЛЕДУЮЩАЯ ТРЕНИРОВКА ЖДЁТ</p><h2>Начни с одного<br><em>движения.</em></h2><p>Смотри актуальное расписание и бронируй место в группе онлайн.</p><a class="button button-dark" href="${pageContext.request.contextPath}/schedule.jsp">Найти тренировку <span>↗</span></a></div><div class="cta-shape" aria-hidden="true"><span>FC</span></div></section>
</main>
<footer class="site-footer"><a class="brand brand-footer" href="${pageContext.request.contextPath}/index.jsp"><span class="brand-mark">F</span><span>fitclub<span class="brand-dot">.</span></span></a><p>Движение — часть твоей жизни.</p><nav aria-label="Навигация в подвале"><a href="${pageContext.request.contextPath}/schedule.jsp">Расписание</a><a href="${pageContext.request.contextPath}/login.jsp">Личный кабинет</a></nav><small>© 2026 FitClub. Учебный веб-продукт.</small></footer>
<div class="toast-region" id="toast-region" aria-live="polite" aria-atomic="true"></div>
<script src="${pageContext.request.contextPath}/assets/js/common.js?v=20261203" defer></script><script src="${pageContext.request.contextPath}/assets/js/api.js?v=20261203" defer></script><script src="${pageContext.request.contextPath}/assets/js/home.js?v=20261203" defer></script>
</body></html>

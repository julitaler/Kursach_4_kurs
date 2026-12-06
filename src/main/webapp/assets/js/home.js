/** Главная: загрузка четырёх ближайших занятий и мобильное меню. */
(function () {
  'use strict';
  const FC = window.FitClub;
  const API = FC.api;
  const target = FC.byId('home-lessons');

  function node(tag, className, text) {
    const element = document.createElement(tag);
    if (className) element.className = className;
    if (text !== undefined) element.textContent = String(text);
    return element;
  }

  async function loadPreview() {
    try {
      const result = await API.get('/lessons?page=1&limit=4');
      target.replaceChildren();
      const lessons = (result.items || []).filter((lesson) => lesson.status === 'scheduled');
      if (!lessons.length) {
        target.append(node('div', 'empty-state', 'Расписание скоро появится. Загляни позже.'));
        return;
      }
      lessons.slice(0, 4).forEach((lesson) => {
        const item = node('article', 'preview-item');
        const time = node('div', 'preview-time', FC.formatTime(lesson.starts_at));
        const title = node('div', 'preview-name', lesson.direction_name);
        const detail = node('div', 'preview-meta', `${FC.formatWeekday(lesson.starts_at)} · ${lesson.hall_name}`);
        const seats = node('div', 'preview-seats', `${Math.max(0, lesson.free_places)} свободных мест`);
        const link = node('a', 'text-link', 'Подробнее ↗');
        link.href = 'schedule.jsp';
        item.append(time, title, detail, seats, link);
        target.append(item);
      });
    } catch {
      target.replaceChildren(node('div', 'empty-state', 'Не удалось загрузить расписание. Открой страницу расписания и попробуй ещё раз.'));
    }
  }
  loadPreview();

  const menuButton = document.querySelector('.menu-toggle');
  if (menuButton) {
    menuButton.addEventListener('click', () => {
      const header = document.querySelector('.site-header');
      const isOpen = header.classList.toggle('menu-open');
      menuButton.setAttribute('aria-expanded', String(isOpen));
      menuButton.setAttribute('aria-label', isOpen ? 'Закрыть меню' : 'Открыть меню');
      let menu = header.querySelector('.mobile-nav');
      if (isOpen && !menu) {
        menu = node('nav', 'mobile-nav'); menu.setAttribute('aria-label', 'Мобильная навигация');
        [['Расписание', 'schedule.jsp'], ['Направления', '#directions'], ['О клубе', '#about'], ['Войти', 'login.jsp']].forEach(([label, href]) => {
          const link = node('a', '', label); link.href = href; menu.append(link);
        });
        header.append(menu);
      }
      if (menu) menu.hidden = !isOpen;
    });
  }
}());

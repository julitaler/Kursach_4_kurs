# ЛР № 3. Gateway-слой и контракт REST API (вариант «Заявка на запись»)

Тема: запись клиентов фитнес-клуба на групповые занятия. Документ — **заявка на запись** (заголовок + позиции + история статусов). Полная спецификация: [`docs/api/openapi.yaml`](api/openapi.yaml) (OpenAPI 3.0.3). Префикс всех маршрутов — `/api/v1`.

## 1. Сущности и поля

Поля, которые задаёт только сервер, выделены в последнем столбце. Клиент их не присылает: лишние поля в теле игнорируются.

| Сущность | Поля | Задаёт только сервер |
|---|---|---|
| User | `id`, `email`, `full_name`, `role` (`client`, `trainer`, `admin`), `membership_status` | `id`, `role` |
| Reservation (заголовок) | `id`, `number`, `client_id`, `client_name`, `comment`, `status`, `total`, `created_by`, `created_at`, `updated_at`, `items_count`, `allowed_transitions`, `items_editable` | `id`, `number` (`ZP-ГГГГ-NNNNN`), `client_name`, `status`, `total`, `created_by`, `created_at`, `updated_at`, `items_count`, `allowed_transitions`, `items_editable`; `client_id` сервер берёт из токена, у администратора он обязателен в теле |
| ReservationItem (позиция) | `id`, `lesson_id`, `direction_name`, `starts_at`, `quantity`, `unit_price`, `amount` | `id`, `direction_name`, `starts_at`, `unit_price` (цена места на момент добавления), `amount = quantity × unit_price` |
| StatusHistoryEntry | `id`, `from_status`, `to_status`, `changed_by`, `changed_by_name`, `changed_at`, `comment` | все поля (`comment` передаётся при смене статуса) |

## 2. Статусы и переходы

```
new ──► confirmed ──► completed
 │          │
 └──────────┴──────► cancelled
```

| Из статуса | Допустимые переходы |
|---|---|
| `new` | `confirmed`, `cancelled` |
| `confirmed` | `completed`, `cancelled` |
| `completed`, `cancelled` | нет (конечные) |

Любой другой переход и повтор текущего статуса — **409**. Позиции и заголовок можно менять только в `new` (иначе 409). Последнюю позицию удалить нельзя (409). Подтверждение проверяет абонемент клиента, актуальность занятий и свободные места (409).

## 3. Маршруты

| Метод и путь | Назначение | Доступ | Успех | Ошибки |
|---|---|---|---|---|
| `POST /auth/login` | Вход, выдача токена | все | 200 | 400, 401, 422 |
| `GET /auth/me` | Текущий пользователь | авторизованные | 200 | 401 |
| `GET /reservations?status=&number=&client_id=&page=&limit=` | Список заявок (заголовки) | client: свои, admin: все | 200 | 400, 401, 403, 422 |
| `POST /reservations` | Создание: заголовок и позиции одним запросом, одна транзакция | client, admin | 201 | 400, 401, 403, 409, 415, 422 |
| `GET /reservations/{id}` | Заявка с позициями и историей | автор, admin | 200 | 401, 403, 404 |
| `PATCH /reservations/{id}` | Изменение заголовка (комментарий), только в `new` | автор, admin | 200 | 401, 403, 404, 409, 422 |
| `DELETE /reservations/{id}` | Удаление заявки вместе с позициями и историей | admin | 204 | 401, 403, 404 |
| `POST /reservations/{id}/items` | Добавление позиции | автор, admin | 201 | 401, 403, 404, 409, 422 |
| `PATCH /reservations/{id}/items/{itemId}` | Изменение позиции (количество) | автор, admin | 200 | 401, 403, 404, 409, 422 |
| `DELETE /reservations/{id}/items/{itemId}` | Удаление позиции | автор, admin | 204 | 401, 403, 404, 409 |
| `PATCH /reservations/{id}/status` | Смена статуса | admin; клиент — только отмена своей заявки | 200 | 401, 403, 404, 409, 422 |
| `GET /reservations/{id}/history` | История статусов | автор, admin | 200 | 401, 403, 404 |
| `GET /health` | Проверка работоспособности | все | 200 | нет |

Отличие от примера ЛР: клиенту разрешена отмена собственной заявки (`new`/`confirmed` → `cancelled`); все остальные переходы выполняет администратор. Остальные маршруты проекта (занятия, записи, пользователи, отчёты, SSE) описаны в OpenAPI.

## 4. Правила серверной валидации

| Поле | Правило |
|---|---|
| `client_id` | целое > 0; у администратора обязательно, у клиента необязательно и должно совпадать с его id (иначе 403) |
| `comment` | строка, необязательно при создании, до 300 символов после trim; в `PATCH` обязательно (пустая строка очищает) |
| `items` | массив, от 1 до 20 позиций |
| `items[].lesson_id` | целое > 0, обязательно, занятие существует, не отменено и ещё не началось; в заявке не должно повторяться |
| `items[].quantity` | целое 1–10, не больше вместимости группы |
| `status` | одно из `new`, `confirmed`, `completed`, `cancelled`; комментарий до 300 символов |
| `email` (вход) | обязательно, формат email, до 254 символов |
| `password` (вход) | обязательно, до 128 символов |
| `total`, `amount`, `unit_price`, `number`, `status` при создании | от клиента не принимаются, вычисляет сервер |
| `page`, `limit` | целые: `page` ≥ 1, `limit` 1–100 (по умолчанию 20) |

Строки в JSON должны быть строками, числа — числами: `"quantity": "2"` даёт 422 с путём поля.

## 5. Единые форматы

Список:

```json
{ "items": [ ], "total": 0, "page": 1, "limit": 20 }
```

Ошибка — Problem Details (RFC 9457), `Content-Type: application/problem+json`:

```json
{
  "type": "https://fitclub.example/errors/validation-error",
  "title": "Validation failed",
  "status": 422,
  "detail": "Некоторые поля заполнены неверно",
  "requestId": "b7f3c2a1",
  "errors": [
    { "field": "items[1].quantity", "message": "Количество мест не может превышать вместимость группы (20)" }
  ]
}
```

`errors` присутствует только у 422. Остальные поля JSON в проекте — `snake_case`.

## 6. Gateway-слой

Реализован как фильтр `api/ApiGatewayFilter.java`, отдельно от обработчиков маршрутов (`api/FitnessApiServlet.java`):

| Требование ЛР | Реализация |
|---|---|
| Префикс `/api/v1` | `@WebFilter("/api/v1/*")`, таблица маршрутов в фильтре |
| CORS | разрешён только `FRONTEND_ORIGIN`; preflight с чужим Origin — 403 |
| Content-Type | для POST/PUT/PATCH только `application/json`, иначе 415 |
| Размер тела | не более 1 МБ: по `Content-Length` и по фактически прочитанным байтам, иначе 413 |
| Токен | `Authorization: Bearer`, подпись JWT и актуальная роль из БД; публичные маршруты — без токена |
| `X-Request-Id` | принимается корректный входящий, иначе генерируется; возвращается в заголовке и в `requestId` ошибки |
| Журнал | метод, путь, код, время (мс), `requestId` |
| Единый обработчик ошибок | `ApiException` → Problem Details; непредвиденное → 500 без стека |
| 404 / 405 | неизвестный маршрут — 404; неверный метод — 405 с `Allow` |
| Порт и origin из окружения | `FRONTEND_ORIGIN` в `.env`; порт — `PORT` (Tomcat, см. `docs/tomcat/PORT.md`) или `-Dfitclub.port` для `mvn tomcat7:run` |

В отличие от «заглушек» из задания, все маршруты уже реализованы с базой данных (ЛР № 4); контракт и коды ответов те же.

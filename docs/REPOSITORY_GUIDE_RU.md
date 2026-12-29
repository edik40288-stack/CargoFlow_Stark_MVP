# CargoFlow — карта репозитория и границы MVP

> Статический разбор исходников. Android build и backend smoke test в рамках этого аудита не запускались.

## 1. Состав системы

Gradle project включает три модуля:

- `:clientApp` — Android-приложение заказчика.
- `:driverApp` — Android-приложение перевозчика.
- `:core` — общие UI-компоненты, тема, анимации и API helper.

Оба приложения подключают `:core`. Backend — отдельное Python/FastAPI приложение в `backend/`, использующее SQLite.

## 2. Реальный поток заказа

1. Клиентское приложение собирает данные о грузе и адресах.
2. Клиент вызывает REST endpoint backend для расчёта предварительной стоимости.
3. Создание заказа сохраняет запись в SQLite.
4. Водительское приложение запрашивает доступные заказы.
5. Водитель отправляет offer с ценой и ETA.
6. Клиент принимает одно из предложений.
7. Backend фиксирует назначение водителя и платёжную запись sandbox.
8. Водитель обновляет статусы доставки.
9. Backend записывает историю статусов и уведомления.
10. Стороны обмениваются сообщениями через order-scoped REST endpoints; сообщения сохраняются в SQLite.

Текущая реализация не должна называться GPS live tracking или WebSocket real-time chat без соответствующей реализации. Подтверждённый код показывает статусы и REST-обмен сообщениями.

## 3. Структура

| Путь | Ответственность |
|---|---|
| `clientApp/` | UI и сценарии клиента |
| `driverApp/` | UI и сценарии водителя |
| `core/` | общий Compose UI, тема, анимации и HTTP API helper |
| `backend/app.py` | FastAPI routes, Pydantic models, SQLite schema и бизнес-операции |
| `backend/requirements.txt` | Python dependencies |
| `tests/backend_smoke.py` | smoke-сценарий клиент → заказ → offer → accept → payment sandbox → статусы |
| `START_ALL.bat` и другие scripts | локальный запуск, сборка и установка |

## 4. Технологии и почему они здесь

- Kotlin — язык Android-клиентов.
- Jetpack Compose / Material 3 — декларативный UI.
- Gradle Kotlin DSL — сборка multi-module Android project.
- Shared `:core` — повторное использование общих компонентов между двумя приложениями.
- FastAPI — REST API и валидация входных моделей.
- Pydantic — проверка структуры запросов.
- SQLite — локальная база для MVP и тестового запуска.

## 5. Известные архитектурные компромиссы

1. `backend/app.py` совмещает схему БД, авторизацию, бизнес-логику и HTTP endpoints.
2. `MainActivity.kt` клиентского и водительского приложений слишком велики и совмещают состояние экранов, UI и часть API orchestration.
3. `core/Core.kt` содержит и Compose-компоненты, и сетевой API helper. В целевой архитектуре их следует разделить на UI design system и data/network layer.
4. Backend использует SQLite и локальные sandbox-провайдеры.
5. В проекте заявлены адаптерные границы будущих внешних провайдеров, но наличие конфигурационных переменных не означает, что подключены реальные SMS, карты, платежи, push, KYC или страхование.

## 6. Границы готовности

Проект — локальный MVP/prototype, не production logistics platform.

Перед реальным запуском необходимы как минимум:
- полноценная OTP/refresh-token auth и безопасное хранение токенов;
- серверная авторизация каждого действия и RBAC;
- PostgreSQL и миграции;
- корректные транзакции и ограничения конкурентного доступа;
- реальный платёжный провайдер и проверка подписей webhook;
- HTTPS, CORS allowlist, rate limiting, audit logs;
- реальные карты/geocoding/GPS tracking и push;
- загрузка документов через безопасное хранилище с проверкой файлов;
- интеграционные и Android UI tests.

Не вводить реальные номера карт или секреты в локальную демонстрационную систему.

## 7. Приоритеты рефакторинга

1. Сначала зафиксировать поведение smoke test и собрать оба APK.
2. Разбить backend на `api/routes`, `services`, `repositories`, `domain/models`, `providers`.
3. Вынести из `MainActivity.kt` экраны, ViewModel/state и API repositories.
4. Разделить `core` на shared UI и network/data modules.
5. Добавить API contract tests и Android UI tests.
6. Только после этого менять базу и auth.

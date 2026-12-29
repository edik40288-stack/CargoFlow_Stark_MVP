# CargoFlow — логистическая платформа MVP

## Назначение
CargoFlow — локальный MVP процесса перевозки груза между заказчиком и перевозчиком. Есть два Android-клиента с разными ролями и единый FastAPI backend. Клиент создаёт заказ, водитель отправляет offer, клиент выбирает предложение, стороны работают со статусами и сообщениями; платёжная запись в текущем локальном сценарии — sandbox.

## Стек
**Android:** Kotlin, Jetpack Compose, Material 3, Gradle Kotlin DSL.  
**Backend:** Python, FastAPI, Pydantic, SQLite, Uvicorn, python-dotenv.

## Архитектура
- clientApp — UI и сценарии заказчика;
- driverApp — UI и сценарии перевозчика;
- core — общие Compose UI-компоненты, тема, анимации и API helper;
- backend — REST API, Pydantic models, SQLite schema и бизнес-операции.

Оба Android-приложения подключают общий Gradle module core. Backend запускается отдельно от Android.

## Жизненный цикл заказа
1. Клиент вводит параметры груза и адреса.
2. Приложение отправляет REST запрос.
3. Backend валидирует и сохраняет заказ.
4. Водительское приложение получает доступные заказы.
5. Водитель отправляет предложение с ценой и ETA.
6. Клиент принимает offer.
7. Backend связывает заказ с водителем и создаёт sandbox payment record.
8. Водитель меняет статусы; backend хранит status history и notifications.
9. Сообщения сторон сохраняются через REST endpoints.

Это REST workflow. Не называть его GPS live tracking или WebSocket real-time chat.

## База данных
SQLite. Схема содержит users, drivers, driver_documents, client_addresses, orders, offers, payments, refunds, messages, status_history, notifications, ratings, incidents, support_tickets, favorite_drivers, promo_codes и provider_events. Для production нужен PostgreSQL, migrations и транзакционная обработка конкурентных изменений.

## Структура
- clientApp/ — Android приложение заказчика;
- driverApp/ — Android приложение водителя;
- core/ — общие Compose UI компоненты и API helper;
- backend/app.py — FastAPI routes, модели, SQLite schema и бизнес-операции;
- backend/requirements.txt — зависимости backend;
- tests/backend_smoke.py — backend workflow smoke test;
- settings.gradle.kts — Gradle modules;
- build.gradle.kts — Android/Kotlin plugin versions.

## Сборка и локальная сеть
Android требует JDK 17, Android SDK и Gradle wrapper. Собрать оба приложения можно через Android Studio или Gradle wrapper. Backend: создать Python venv, установить backend/requirements.txt и запустить Uvicorn согласно точке входа приложения.

Важно: на физическом телефоне localhost указывает на сам телефон, а не на Windows-компьютер. Для обращения к backend на компьютере используй LAN IP компьютера, общий Wi-Fi и разрешённый порт firewall. Для эмулятора адрес хоста отличается.

## Архитектурная классификация
Это не микросервисная система. Android содержит три Gradle modules; backend — один FastAPI модульный монолит. Клиенты и backend — отдельные приложения, но внутри backend нет независимых микросервисов.

## Ограничения
backend/app.py объединяет routes, модели, DB и бизнес-логику; MainActivity обоих приложений перегружены UI/state/orchestration; core смешивает UI и networking. Demo auth и sandbox payments не являются production providers. Не подтверждены GPS streaming, WebSocket chat, production KYC, страхование, карты и push.

Перед production нужны OTP/refresh-token rotation, secure storage, RBAC, ownership checks, PostgreSQL, migrations, transactions, HTTPS, rate limiting, webhook signature verification, audit logs, monitoring и backup.

Подробнее: TECHNICAL_GUIDE_RU.md и docs/REPOSITORY_GUIDE_RU.md.

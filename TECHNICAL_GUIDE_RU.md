# CargoFlow — техническая подготовка к собеседованию

## 1. Идея и роли
CargoFlow моделирует логистического посредника. Клиент и водитель имеют разные задачи, права и пользовательские сценарии, поэтому предусмотрены два Android приложения. Backend общий: он является источником истины по заказам, назначению водителя, статусам и доступу.

## 2. Android modules
Gradle settings включает :clientApp, :driverApp и :core.

- clientApp: ввод груза/адресов, создание заказа, предложения, выбор водителя, статусы, сообщения, профиль.
- driverApp: профиль перевозчика/транспорта, доступные заказы, отправка offer, активные заказы, изменение статусов, история и коммуникация.
- core: общий Compose UI, тема, анимации, компоненты и API helper.

Core снижает дублирование UI между приложениями. Архитектурный долг: Core.kt смешивает UI primitives и networking. В будущем UI design system и network/data layer лучше разделить.

## 3. Backend сейчас
Точка входа — backend/app.py. Один файл содержит FastAPI app, Pydantic request models, SQLite connection/schema, helpers, auth helpers и клиентские/водительские endpoints. Для MVP это ускорило разработку, но теперь файл слишком концентрированный.

Целевая структура (план, не текущее состояние):
    backend/app/
      main.py
      api/
      domain/
      services/
      repositories/
      providers/
      core/
    migrations/
    tests/

## 4. Полный поток заказа
1. Клиент передаёт адреса, параметры груза, вес/объём и условия.
2. FastAPI принимает JSON, Pydantic проверяет типы и ограничения.
3. Backend создаёт запись orders и связывает её с пользователем.
4. Driver API отдаёт доступные заказы.
5. Водитель отправляет offer: цена, ETA, транспорт, комментарий.
6. Клиент принимает offer.
7. Backend проверяет принадлежность заказа, статус и доступность offer, назначает водителя.
8. Создаётся sandbox payment record.
9. Водитель меняет статус; backend обновляет order и записывает status_history.
10. Сообщения сохраняются в messages; уведомления — в notifications.
11. Завершение, оценка и обращения сохраняются в отдельных сущностях.

Backend должен проверять ownership и допустимость перехода состояния. Android UI не является границей безопасности.

## 5. SQLite
Файл: backend/data/cargoflow.db. При подключении включаются foreign_keys и WAL. Таблицы включают users, drivers, documents, addresses, orders, offers, payments, refunds, messages, status_history, notifications, ratings, incidents, support_tickets, favorites, promo_codes и provider_events.

SQLite удобна для локального MVP, но ограничена конкурентной записью и масштабированием нескольких backend instances. Целевой вариант — PostgreSQL с Alembic migrations. Принятие offer и платежные операции должны иметь транзакционные гарантии, уникальные ограничения и idempotency.

## 6. Как связываются Android и backend
Android приложения отправляют HTTP requests к FastAPI; API helper находится в core. Backend возвращает JSON, UI отображает состояние.

На физическом телефоне localhost — это сам телефон. Для backend на компьютере нужно использовать LAN IP компьютера, общую сеть и разрешённый firewall port. Для эмулятора используется другой host mapping. В production нужны HTTPS, таймауты, retry policy, обработка ошибок, secure token storage и API versioning.

## 7. Почему два приложения
Плюсы: раздельные сценарии, меньше перегруженная навигация, независимые релизы, отдельная роль и UX. Минусы: две сборки и необходимость синхронизировать общие компоненты. Shared core сокращает повторение.

Альтернатива — одно приложение с role-based navigation. Оно проще в распространении, но может усложнить UX и permission model. Два приложения оправданы, если роли фактически являются отдельными продуктами.

## 8. Монолит и микросервисы
Backend — модульный монолит: единое FastAPI приложение, единая БД и общая бизнес-логика. Android Gradle modules не являются микросервисами. Два Android apps плюс backend — несколько deployable applications, но не означает, что backend разбит на сервисы.

Монолит подходит MVP: единый transaction boundary, простая отладка, меньше инфраструктуры. Позже можно выделить payments, notifications, pricing/dispatch или identity, если появятся независимая нагрузка и требования. Микросервисы добавят service auth, queues, retries, idempotency, distributed tracing и эксплуатационные расходы.

## 9. Железо и сборка
Android development:
- Windows/Linux/macOS;
- JDK 17;
- Android SDK, Gradle wrapper;
- 16 GB RAM — практический минимум, 32 GB комфортнее;
- SSD и современный 4–8 core CPU;
- физический Android телефон с USB debugging или эмулятор.

GPU не требуется бизнес-логике; может помочь эмулятору. Backend FastAPI + SQLite для локального теста лёгкий и работает на обычном ноутбуке.

Сборка: открыть проект в Android Studio либо использовать Gradle wrapper; проверить JDK/SDK; собрать clientApp и driverApp; установить APK на устройство через USB/ADB. Backend поднять отдельно и проверить /docs и smoke workflow.

## 10. Production gaps
- OTP auth и refresh-token rotation;
- безопасное хранение токенов;
- RBAC и ownership checks для каждого endpoint;
- PostgreSQL, migrations и транзакции;
- реальный payment provider и проверка webhook signatures;
- HTTPS, CORS allowlist, rate limiting;
- audit logs, monitoring, backups;
- безопасная загрузка документов;
- защита от двойного accept offer и повторного списания.

Sandbox payment record — не эквайринг. REST status update — не GPS tracking. REST messages — не WebSocket chat.

## 11. Вопросы на собеседовании

**Почему два приложения?** Разные роли, сценарии и права; shared core уменьшает дублирование.

**Где бизнес-логика?** В backend; UI отправляет команды и показывает состояние, backend проверяет доступ и переходы.

**Как избежать двойного принятия offer?** Транзакция, проверка статуса внутри транзакции, уникальные ограничения/optimistic locking и idempotency key.

**Почему SQLite?** Для локального MVP. PostgreSQL нужен при конкурентной нагрузке и нескольких backend instances.

**Это микросервисы?** Нет. Один FastAPI backend — модульный монолит; Gradle modules — модули Android сборки.

**Что рефакторить первым?** Тесты API contracts, backend routes/services/repositories/domain split, Android ViewModels/repositories, разделение shared UI и network modules, затем DB/auth.

## 12. Честное описание проекта
«CargoFlow — локальный Android + FastAPI MVP логистического процесса с отдельными приложениями клиента и водителя. Реализованы базовые сущности заказа, offer, назначения, статусов, сообщений и sandbox payment records. Backend пока монолитный и требует разделения ответственности и production hardening».

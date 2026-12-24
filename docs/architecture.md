# Архитектура проекта

Чтобы проследить одну команду от запроса до обновления лампы, перейдите к [выполнению сценария](#выполнение-сценария). Для знакомства с кодом выберите модуль.

1. [Общая архитектура](#общая-архитектура)
2. [Зависимости модулей](#зависимости-модулей)
3. [Server](#server) — запросы и фоновые задачи
4. [Domain](#domain) — модели и правила
5. [Infrastructure](#infrastructure) — хранение и адаптеры
6. [Выполнение сценария](#выполнение-сценария)

## Общая архитектура

Сплошные линии показывают работающие связи. Пунктиром отмечены запланированные интеграции.

```mermaid
flowchart TD
    Client["Android<br/>Jetpack Compose"]:::client -.->|HTTPS / JSON| Backend["Бэкенд<br/>Kotlin и Spring Boot"]:::srv
    Backend --> DB[("SQLite")]:::infra
    Backend -.-> ML["Python<br/>ML-сервис"]:::future
    Backend -.-> External["Внешние<br/>сервисы"]:::future
    classDef client fill:#E0F2FE,stroke:#0369A1,color:#172033,font-size:18px
    classDef srv fill:#E0E7FF,stroke:#4338CA,color:#172033,font-size:18px
    classDef infra fill:#FEF3C7,stroke:#B45309,color:#172033,font-size:18px
    classDef future fill:#F1F5F9,stroke:#64748B,color:#172033,font-size:18px
```

В Docker Compose бэкенд работает в одном контейнере. Файл SQLite и данные для HTTPS и авторизации находятся в постоянном томе. На компьютере порт доступен только через локальный интерфейс.

- **Android:** `app` зависит от `data`. Приложение открывает экран-заглушку; модуль `data` подготовлен для будущей работы с данными и пока не подключён к бэкенду.
- **Бэкенд:** `server` предоставляет API и координирует выполнение команд; `domain` содержит модели и правила предметной области; `infrastructure` реализует хранение в SQLite. Модуль `domain` не зависит от остальных модулей проекта.
- **Хранение:** бэкенд сохраняет данные устройств, сценариев, запусков и расписаний в SQLite. Состав таблиц и их связи показаны на [ER-диаграмме](er-diagram.md).

## Зависимости модулей

Читайте стрелку как «использует». На всех схемах синий обозначает `server`, зелёный — `domain`, золотистый — `infrastructure`.

```mermaid
flowchart TD
    App["android-app/app"]:::client --> Data["android-app/data"]:::client
    Server["server"]:::srv --> Infra["infrastructure"]:::infra
    Infra --> Domain["domain"]:::dom
    Server --> Domain
    classDef client fill:#E0F2FE,stroke:#0369A1,color:#172033,font-size:18px
    classDef srv fill:#E0E7FF,stroke:#4338CA,color:#172033,font-size:18px
    classDef dom fill:#D1FAE5,stroke:#047857,color:#172033,font-size:18px
    classDef infra fill:#FEF3C7,stroke:#B45309,color:#172033,font-size:18px
```

Android и бэкенд собираются в одном репозитории. Клиент будет взаимодействовать с сервером по сети. Общих зависимостей Gradle между ними нет.

**Почему обе стрелки ведут к `domain`?** Сервис вызывает методы интерфейса `ScenarioRepository`, а `SqliteScenarioRepository` реализует этот интерфейс. Контракт определён в `domain`, поэтому сервису не нужно знать SQL.

## Server

У [серверного модуля](../server/src/main/kotlin/smarthome/server) два входа. Запрос клиента проходит проверку доступа. Фоновые задачи обращаются к сервисам напрямую.

```mermaid
flowchart TD
    Filter["HTTP-фильтр<br/>ApiAccess"]:::srv --> Http["Контроллеры<br/>REST"]:::srv
    Http --> Services["Сервисный<br/>слой"]:::srv
    Jobs["Планировщики<br/>и обработчики"]:::srv --> Services
    Http --> Reply["Ответ API<br/>или ошибка"]:::srv
    Services --> Command["Команда<br/>устройству"]:::srv
    Services --> Events["События<br/>SSE"]:::srv
    classDef srv fill:#E0E7FF,stroke:#4338CA,color:#172033,font-size:18px
```

1. **Команда пользователя.** Например, при включении лампы `ApiAccess` проверяет частоту запросов и токен. `DeviceController` разбирает JSON через функции из `RequestBody.kt` и вызывает `DeviceService`. Контроллер преобразует результат в DTO (Data Transfer Object) — объект с полями ответа API. Spring отправляет его клиенту в виде JSON.
2. **Команда по расписанию.** `WeeklyScheduler` вызывает `ScheduleService`, который инициирует постановку запуска в очередь. `ScenarioRunner` вызывает `ScenarioRunService` для обработки очереди. На шаге включения лампы сервис использует тот же `DeviceCommandService`, что и при ручном управлении.

| Где искать | Что происходит |
|---|---|
| `config` | При старте Spring открывает базу, создаёт репозитории и назначает виртуальный адаптер по умолчанию. |
| `ApiAccess` | Фильтр ограничивает частоту запросов и проверяет Bearer-токен. При отказе возвращает 429 или 401 до вызова контроллера. |
| `service` | `DeviceService` управляет устройствами, `ScenarioService` — описаниями сценариев, `ScenarioRunService` — запусками, `ScheduleService` — расписаниями. |
| `dto` и `ApiErrors` | Контроллер формирует ответ с данными или без тела. Обработчик ошибок сопоставляет исключения с HTTP-статусами. |
| `DeviceEvents` | При подключении отправляет снимок устройств, затем передаёт изменения подписчикам по SSE после успешной записи. |

## Domain

В [предметной области](../domain/src/main/kotlin/smarthome/domain) начните с блока «Сценарий». Сверху видно, кто ссылается на него. Ниже показано, из чего состоит отдельный шаг.

```mermaid
flowchart TD
    Run["Запуск<br/>ScenarioRun"]:::dom -->|scenarioId| Scenario["Сценарий<br/>Scenario"]:::dom
    Rule["Расписание<br/>Schedule"]:::dom -->|scenarioId| Scenario
    Scenario --> Step["Действие<br/>ScenarioAction"]:::dom
    Step -->|deviceId| Device["Устройство<br/>Device"]:::dom
    Step --> Update["Команда<br/>DeviceUpdate"]:::dom
    classDef dom fill:#D1FAE5,stroke:#047857,color:#172033,font-size:18px
```

Начните со сценария «Доброе утро» в [PredefinedScenarios.kt](../domain/src/main/kotlin/smarthome/domain/scenario/PredefinedScenarios.kt). Первый шаг содержит идентификатор лампы и команду включить её с яркостью 80 %. В пакете `device` класс `DeviceUpdate` проверяет, поддерживает ли устройство яркость, и вычисляет новое состояние лампы.

Запуск и расписание ссылаются на сценарий по `scenarioId`. Стрелки с этой подписью показывают логическую связь по идентификатору. Они не требуют загрузки полного сценария или наличия внешнего ключа в БД.

Пакет `repository` определяет, как работать с хранилищем, а `adapter` — как передать устройству команду и получить результат. Конкретные реализации находятся в `infrastructure`. Сам `domain` не зависит от Spring, SQLite и других модулей проекта.

`ScenarioRun` хранит статус `RunStatus` и прогресс конкретного запуска. В пакете `schedule` функция `nextOccurrence` вычисляет ближайшее будущее срабатывание.

| Пакет | Контракты |
|---|---|
| `repository` | `DeviceRepository`, `ScenarioRepository`, `RunRepository`, `ScheduleRepository` |
| `adapter` | `DeviceAdapter` принимает устройство и команду, возвращает `DeviceCommandResult`. |

## Infrastructure

В [модуле инфраструктуры](../infrastructure/src/main/kotlin/smarthome/infrastructure) две ветки ведут к одному файлу SQLite. Flyway готовит структуру базы при старте, а репозитории читают и записывают данные во время работы сервера.

```mermaid
flowchart TD
    Init["Подготовка<br/>базы"]:::infra --> Schema["Миграция V1"]:::infra
    Schema --> DB[("SQLite")]:::infra
    Repo["Репозитории<br/>SQLite"]:::infra -->|чтение| DB
    Repo -->|запись| Tx["Транзакция"]:::infra
    Tx --> DB
    classDef infra fill:#FEF3C7,stroke:#B45309,color:#172033,font-size:18px
```

При запуске `SqliteDatabase.open` передаёт Flyway адрес файла базы. Если первая миграция ещё не применена, [V1__Smart_home_schema.kt](../infrastructure/src/main/kotlin/smarthome/infrastructure/sqlite/V1__Smart_home_schema.kt) вызывает функции из четырёх файлов `*Schema.kt`. Таблицы и связи показаны на [ER-диаграмме](er-diagram.md).

При работе сервера четыре репозитория читают строки SQLite и собирают из них модели `domain`. Например, `SqliteDeviceRepository` объединяет общие данные устройства с состоянием лампы, телевизора или колонки. При записи `SqliteTransaction` позволяет нескольким операциям использовать одно соединение. Так `SqliteScheduleRepository` создаёт запуск через `SqliteRunRepository` и обновляет время следующего срабатывания в одной транзакции.

### Управление устройствами

Тип устройства и способ управления разделены. Модели `Lamp`, `Relay`, `Speaker` и `Television` реализуют `Device`. Шаг сценария хранит идентификатор устройства и команду `DeviceUpdate`. При замене адаптера идентификатор остаётся прежним.

Ручная команда из `DeviceService` и шаг из `ScenarioRunService` проходят через `DeviceCommandService`. Реестр `DeviceAdapterRegistry` выбирает адаптер по идентификатору устройства. Сейчас в конфигурации для всех устройств задан `VirtualDeviceAdapter`. В тестах можно назначить отдельный адаптер конкретной лампе. Привязки существуют только в памяти.

Виртуальный адаптер вычисляет новое состояние по текущему состоянию и команде. Репозиторий выполняет это вычисление внутри транзакции записи. Если адаптер отклоняет команду, состояние и счётчик выполненных шагов остаются прежними, событие об изменении устройства не отправляется.

Этот порядок рассчитан на локальное вычисление. При добавлении BLE или Zigbee отправку команды и ожидание ответа потребуется вынести за пределы транзакции SQLite.

## Выполнение сценария

Что происходит, когда клиент запускает «Доброе утро» через `POST /scenarios/{id}/runs`? Ответ **202 Accepted** означает, что сервер принял запуск. Устройство может ещё не успеть изменить состояние.

```mermaid
flowchart TD
    Register["Регистрация запуска"]:::srv
    Register --> Queue["Снимок шагов и очередь"]:::infra
    Queue --> Runner["Обработка очереди<br/>и выбор адаптера"]:::srv
    Runner --> Virtual["Виртуальный адаптер"]:::infra
    Virtual --> Apply["Яркость лампы 80 %"]:::dom
    Apply --> Save["Состояние и прогресс<br/>в одной транзакции"]:::infra
    Save --> Notify["Уведомление по SSE"]:::srv
    classDef srv fill:#E0E7FF,stroke:#4338CA,color:#172033,font-size:18px
    classDef dom fill:#D1FAE5,stroke:#047857,color:#172033,font-size:18px
    classDef infra fill:#FEF3C7,stroke:#B45309,color:#172033,font-size:18px
```

Например, при запуске сценария `ScenarioRunService` регистрирует запрос через `RunRepository`. Фоновый обработчик `ScenarioRunner` вызывает сервис для обработки очереди. При выполнении шага SQLite сохраняет состояние устройства и прогресс запуска в одной транзакции. После успешной записи подписчики получают обновление через SSE.

Копия шагов защищает уже принятый запуск от последующих правок сценария. После лампы сервис переходит к колонке. Если шаг завершится ошибкой, ранее выполненные шаги останутся в силе.

## Что планируется

- Подключить Android-приложение к API бэкенда через домашнюю сеть. Сервер уже принимает HTTPS-запросы с Bearer-токеном, однако Android-клиент для них ещё не реализован.
- Добавить отдельный Python ML-сервис и его HTTP-клиент для обмена JSON в `infrastructure`.
- Добавить внешние интеграции, в том числе с погодными, музыкальными и LLM-сервисами. Конкретные реализации и выбор поставщиков пока не готовы.

[Контракт API](openapi.yaml) описывает интерфейс бэкенда; [документация сервера](server.md) — его настройку и примеры запросов.

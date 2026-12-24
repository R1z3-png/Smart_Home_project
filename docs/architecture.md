# Архитектура проекта

Схема показывает состав проекта и направления зависимостей между его модулями. Сплошные стрелки обозначают существующие зависимости и взаимодействия; пунктирные — предполагаемые, ещё не реализованные связи. Направление стрелки между модулями означает «использует».

```mermaid
flowchart LR
    User["Пользователь"]

    subgraph Android["Android-приложение"]
        App["android-app/app<br/>Compose, точка входа"]
        Data["android-app/data<br/>модуль данных"]
        App -->|"зависимость Gradle"| Data
    end

    subgraph Backend["Kotlin-бэкенд"]
        Server["server<br/>REST API и координация"]
        Domain["domain<br/>модели и правила"]
        Infra["infrastructure<br/>доступ к данным и интеграции"]
        Server -->|"зависимость Gradle"| Domain
        Server -->|"зависимость Gradle"| Infra
        Infra -->|"зависимость Gradle"| Domain
    end

    DB[("SQLite<br/>база бэкенда")]
    ML["Python ML-сервис<br/>планируется"]
    Providers["Внешние сервисы<br/>планируются"]

    User -->|"открывает приложение"| App
    Infra -->|"миграции Flyway, чтение и запись"| DB
    Data -.->|"планируется: HTTPS / JSON"| Server
    Infra -.->|"планируется: HTTP / JSON"| ML
    Infra -.->|"планируются интеграции"| Providers
```

## Как выполняются команды

```mermaid
flowchart TD
    subgraph Server["server"]
        Request["HTTPS-запрос"] --> Filter["HTTP-фильтр · ApiAccess<br/>Лимит запросов и проверка токена"]
        Filter -->|"доступ разрешён"| Http["REST-контроллеры · controller<br/>Разбор запроса и выбор операции"]
        Filter -->|"отказ"| Denied["401 · неверный токен<br/>429 · превышен лимит"]
        Http -->|"вызов операции"| Services["Сервисный слой · service<br/>DeviceService · ScenarioService<br/>ScenarioRunService · ScheduleService"]
        Http -->|"результат операции"| Response["Ответ клиенту · dto<br/>Данные в формате JSON или пустой ответ"]
        Http -->|"ошибка обработки"| Errors["ApiErrors<br/>HTTP-статус и описание ошибки"]
        Jobs["Планировщики и фоновые обработчики · scheduler<br/>WeeklyScheduler · проверка расписаний<br/>ScenarioRunner · обработка очереди"] -->|"без HTTP-запроса"| Services
        Services -->|"после записи состояния"| Events["DeviceEvents · поток SSE<br/>Обновления для подписчиков"]
        Services -->|"ручная команда или шаг сценария"| Commands["DeviceCommandService<br/>Выполнение команды устройства"]
        Commands --> Registry["DeviceAdapterRegistry<br/>Выбор адаптера по deviceId"]
        Config["Конфигурация Spring · config<br/>Сборка компонентов при старте"]
    end
    subgraph Domain["domain · предметная область"]
        subgraph Rules["Модели и бизнес-правила"]
            Devices["device · устройства<br/>Device · Lamp · Relay · Speaker · Television"]
            Update["device · команда и проверка состояния<br/>DeviceUpdate"]
            Scenarios["scenario · сценарии и действия<br/>Scenario · ScenarioAction"]
            Runs["scenario · запуски и статусы<br/>ScenarioRun · RunStatus"]
            Schedules["schedule · расписания и расчёт времени<br/>Schedule · nextOccurrence"]
            Presets["Предустановленные сценарии<br/>predefinedScenarios"]
            Presets --> Scenarios
            Scenarios -->|"команда шага"| Update
            Update -->|"проверяет и меняет состояние"| Devices
            Runs -->|"scenarioId"| Scenarios
            Schedules -->|"scenarioId"| Scenarios
        end
        subgraph Contracts["Интерфейсы"]
            Ports["repository · хранилища<br/>DeviceRepository · ScenarioRepository<br/>RunRepository · ScheduleRepository"]
            Adapter["adapter · управление устройствами<br/>DeviceAdapter · DeviceCommandResult"]
        end
        Ports -->|"принимают и возвращают модели"| Rules
        Adapter -->|"текущее состояние"| Devices
        Adapter -->|"команда"| Update
    end
    subgraph Infra["infrastructure"]
        subgraph Storage["sqlite · хранение данных"]
            Init["Подготовка базы · SqliteDatabase<br/>Flyway и миграция V1"]
            Schema["Структура таблиц<br/>DeviceSchema · ScenarioSchema<br/>RunSchema · ScheduleSchema"]
            Impl["Репозитории SQLite<br/>Устройства · сценарии<br/>Запуски · расписания"]
            Tx["Транзакции записи<br/>SqliteTransaction"]
            Init -->|"применяет миграцию"| Schema
            Impl -->|"запись"| Tx
        end
        subgraph Adapters["adapter · управление устройствами"]
            Virtual["VirtualDeviceAdapter<br/>Вычисление нового состояния"]
        end
    end
    Services --> Rules
    Services --> Ports
    Registry -->|"выбирает по deviceId"| Adapter
    Commands -->|"выполняет команду через"| Adapter
    Virtual -->|"реализует"| Adapter
    Virtual -->|"applyTo"| Update
    Config -->|"задаёт адаптер по умолчанию"| Registry
    Events --> Ports
    Config -->|"создаёт"| Impl
    Impl -->|"реализуют"| Ports
    Config -->|"открывает базу"| Init
    Schema -->|"создание таблиц и начальных данных"| DB[(SQLite)]
    Impl -->|"чтение"| DB
    Tx -->|"фиксация или откат"| DB
```

Начните с одного из двух входов в сервисный слой. Стрелки показывают, кто кого вызывает и куда уходит результат. Блок `config` относится к запуску сервера.

1. **Команда пользователя.** Например, при включении лампы `ApiAccess` проверяет частоту запросов и токен. `DeviceController` разбирает JSON через функции из `RequestBody.kt` и вызывает `DeviceService`. Контроллер преобразует результат в DTO (Data Transfer Object) — объект с полями ответа API. Spring отправляет его клиенту в виде JSON.
2. **Команда по расписанию.** `WeeklyScheduler` вызывает `ScheduleService`, который инициирует постановку запуска в очередь. `ScenarioRunner` вызывает `ScenarioRunService` для обработки очереди. На шаге включения лампы сервис использует тот же `DeviceCommandService`, что и при ручном управлении.

Например, при запуске сценария `ScenarioRunService` регистрирует запрос через `RunRepository`. Фоновый обработчик `ScenarioRunner` вызывает сервис для обработки очереди. При выполнении шага SQLite сохраняет состояние устройства и прогресс запуска в одной транзакции. После успешной записи подписчики получают обновление через SSE.

### Как читать блок domain

Начните со сценария «Доброе утро» в [PredefinedScenarios.kt](../domain/src/main/kotlin/smarthome/domain/scenario/PredefinedScenarios.kt). Первый шаг содержит идентификатор лампы и команду включить её с яркостью 80 %. В пакете `device` класс `DeviceUpdate` проверяет, поддерживает ли устройство яркость, и вычисляет новое состояние лампы.

Запуск и расписание ссылаются на сценарий по `scenarioId`. Стрелки с этой подписью показывают логическую связь по идентификатору. Они не требуют загрузки полного сценария или наличия внешнего ключа в БД.

Пакет `repository` определяет, как работать с хранилищем, а `adapter` — как передать устройству команду и получить результат. Конкретные реализации находятся в `infrastructure`. Сам `domain` не зависит от Spring, SQLite и других модулей проекта.

### Как читать блок infrastructure

При запуске `SqliteDatabase.open` передаёт Flyway адрес файла базы. Если первая миграция ещё не применена, [V1__Smart_home_schema.kt](../infrastructure/src/main/kotlin/smarthome/infrastructure/sqlite/V1__Smart_home_schema.kt) вызывает функции из четырёх файлов `*Schema.kt`. Таблицы и связи показаны на [ER-диаграмме](er-diagram.md).

При работе сервера четыре репозитория читают строки SQLite и собирают из них модели `domain`. Например, `SqliteDeviceRepository` объединяет общие данные устройства с состоянием лампы, телевизора или колонки. При записи `SqliteTransaction` позволяет нескольким операциям использовать одно соединение. Так `SqliteScheduleRepository` создаёт запуск через `SqliteRunRepository` и обновляет время следующего срабатывания в одной транзакции.

### Управление устройствами

Тип устройства и способ управления разделены. Модели `Lamp`, `Relay`, `Speaker` и `Television` реализуют `Device`. Шаг сценария хранит идентификатор устройства и команду `DeviceUpdate`. При замене адаптера идентификатор остаётся прежним.

Ручная команда из `DeviceService` и шаг из `ScenarioRunService` проходят через `DeviceCommandService`. Реестр выбирает адаптер по идентификатору устройства. Сейчас в конфигурации для всех устройств задан `VirtualDeviceAdapter`. В тестах можно назначить отдельный адаптер конкретной лампе. Привязки существуют только в памяти.

Виртуальный адаптер вычисляет новое состояние по текущему состоянию и команде. Репозиторий выполняет это вычисление внутри транзакции записи. Если адаптер отклоняет команду, состояние и счётчик выполненных шагов остаются прежними, событие об изменении устройства не отправляется.

Этот порядок рассчитан на локальное вычисление. При добавлении BLE или Zigbee отправку команды и ожидание ответа потребуется вынести за пределы транзакции SQLite.

## Что реализовано

В Docker Compose бэкенд работает в одном контейнере. Файл SQLite и данные для HTTPS и авторизации находятся в постоянном томе. На компьютере порт доступен только через локальный интерфейс.

- **Android:** `app` зависит от `data`. Приложение открывает экран-заглушку; модуль `data` подготовлен для будущей работы с данными и пока не подключён к бэкенду.
- **Бэкенд:** `server` предоставляет API и координирует выполнение команд; `domain` содержит модели и правила предметной области; `infrastructure` реализует хранение в SQLite. Модуль `domain` не зависит от остальных модулей проекта.
- **Хранение:** бэкенд сохраняет данные устройств, сценариев, запусков и расписаний в SQLite. Состав таблиц и их связи показаны на [ER-диаграмме](er-diagram.md).

## Что планируется

- Подключить Android-приложение к API бэкенда через домашнюю сеть. Сервер уже принимает HTTPS-запросы с Bearer-токеном, однако Android-клиент для них ещё не реализован.
- Добавить отдельный Python ML-сервис и его клиент в `infrastructure`.
- Добавить внешние интеграции, в том числе с погодными, музыкальными и LLM-сервисами. Конкретные реализации и выбор поставщиков пока не готовы.

Стрелки между Android-модулями и модулями бэкенда обозначают сетевое взаимодействие, а не зависимость Gradle. [Контракт API](openapi.yaml) описывает интерфейс бэкенда; [документация сервера](server.md) — его настройку и примеры запросов.

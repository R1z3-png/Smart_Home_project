# ER-диаграмма базы данных

Диаграмма описывает текущую схему SQLite на стороне бэкенда. Таблицы создаются при запуске в модуле `infrastructure`. Данные Android-приложения и планируемые интеграции в неё не входят.

На схеме показаны прикладные таблицы. Служебная таблица `flyway_schema_history` хранит историю миграций и не связана с ними внешними ключами.

```mermaid
erDiagram
    rooms ||--o{ devices : "содержит"
    devices ||--o| light_state : "состояние лампы"
    devices ||--o| tv_state : "состояние телевизора"
    devices ||--o| speaker_state : "состояние колонки"
    scenarios ||--o{ scenario_actions : "содержит действия"
    devices ||--o{ scenario_actions : "используется в действиях"
    scenarios ||--o{ schedules : "имеет расписания"
    scenario_runs o|--o{ schedules : "последний запуск"
    scenario_runs ||--o{ scenario_run_actions : "содержит копии действий"

    rooms {
        TEXT id PK
        TEXT name
    }
    devices {
        TEXT id PK
        TEXT name
        TEXT room_id FK
        TEXT type
        INTEGER is_on
    }
    light_state {
        TEXT device_id PK,FK
        TEXT device_type FK
        INTEGER brightness
    }
    tv_state {
        TEXT device_id PK,FK
        TEXT device_type FK
        INTEGER volume
    }
    speaker_state {
        TEXT device_id PK,FK
        TEXT device_type FK
        INTEGER volume
        TEXT playback
    }
    scenarios {
        TEXT id PK
        TEXT name
        TEXT type
        TEXT created_at
        TEXT updated_at
    }
    scenario_actions {
        TEXT scenario_id PK,FK
        INTEGER position PK
        TEXT action_type
        TEXT device_id FK
        TEXT parameters
    }
    schedules {
        TEXT id PK
        TEXT scenario_id FK
        TEXT time
        TEXT days
        TEXT time_zone
        INTEGER next_at_ms
        TEXT last_run_id FK
    }
    scenario_runs {
        TEXT id PK
        TEXT scenario_id
        TEXT request_id UK
        TEXT status
        INTEGER completed_steps
        INTEGER failed_step
        TEXT error
        INTEGER run_at_ms
    }
    scenario_run_actions {
        TEXT run_id PK,FK
        INTEGER position PK
        TEXT device_id
        TEXT action_type
        TEXT parameters
    }
```

`PK` — первичный ключ, `FK` — внешний ключ, `UK` — уникальное значение. Обозначение `||--o{` означает «один ко многим», `||--o|` — «один к нулю или одному»; `o|--o{` означает, что ссылка может отсутствовать и на одну запись могут ссылаться несколько записей.

## Какие таблицы используют репозитории

Интерфейсы определены в `domain`, а их реализации в `infrastructure` работают с таблицами SQLite. Связи на диаграмме обозначают внешние ключи. Зависимости сервисов показаны на [схеме архитектуры](architecture.md).

| Интерфейс | Основные таблицы | Что записывается вместе |
|---|---|---|
| `DeviceRepository` | `rooms`, `devices`, `light_state`, `tv_state`, `speaker_state` | Общее и специфичное для типа состояние устройства |
| `ScenarioRepository` | `scenarios`, `scenario_actions` | Сценарий и упорядоченные действия |
| `RunRepository` | `scenario_runs`, `scenario_run_actions` | При регистрации сохраняется копия действий, при выполнении шага обновляются устройство и прогресс запуска |
| `ScheduleRepository` | `schedules` | При срабатывании расписания создаётся запуск и обновляется время следующего срабатывания |

У активных расписаний уникальна комбинация `(scenario_id, time, days)`. Это ограничение задаёт частичный индекс `active_schedule` для строк с заполненным `next_at_ms`. По отдельности эти поля могут повторяться.

## Как читать схему

- **Комнаты и устройства.** Устройство принадлежит одной комнате. Дополнительное состояние лампы, телевизора и колонки хранится в отдельных таблицах; у реле отдельной таблицы состояния нет. Поле `device_type` в таблицах состояния вычисляется SQLite, а составной внешний ключ `(device_id, device_type)` связывает его с парой `(id, type)` устройства и проверяет тип.
- **Сценарии и действия.** Сценарий состоит из упорядоченных действий. Пара `(scenario_id, position)` определяет ключ действия; `parameters` содержит JSON с изменяемыми полями устройства. При удалении сценария его действия удаляются автоматически.
- **Расписания.** Расписание относится к сценарию; `days` хранит дни недели, `time_zone` — часовой пояс. Если `next_at_ms` отсутствует, расписание отключено. `last_run_id` при наличии ссылается на последний запуск. При удалении сценария его расписания удаляются автоматически.
- **История запусков.** При принятии запуска его действия копируются в `scenario_run_actions`. Поля `scenario_runs.scenario_id` и `scenario_run_actions.device_id` хранят идентификаторы, но внешних ключей к `scenarios` и `devices` для них нет. Поэтому эти логические связи не показаны как связи внешних ключей: история запуска и копия действий сохраняются при удалении или изменении сценария. Удаление записи запуска каскадно удаляет его копии действий.
- **Необязательные значения.** В `scenario_runs` поля `failed_step`, `error` и `run_at_ms` могут отсутствовать. В `schedules` могут отсутствовать `next_at_ms` и `last_run_id`.

Схема создаётся в файлах [DeviceSchema.kt](../infrastructure/src/main/kotlin/smarthome/infrastructure/sqlite/DeviceSchema.kt), [ScenarioSchema.kt](../infrastructure/src/main/kotlin/smarthome/infrastructure/sqlite/ScenarioSchema.kt), [RunSchema.kt](../infrastructure/src/main/kotlin/smarthome/infrastructure/sqlite/RunSchema.kt) и [ScheduleSchema.kt](../infrastructure/src/main/kotlin/smarthome/infrastructure/sqlite/ScheduleSchema.kt).

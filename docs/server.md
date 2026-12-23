# Запуск сервера

## Docker Compose

Из корня проекта с запущенным Docker Desktop и свободным портом 8080 выполните `docker compose up -d --build --wait`. Перед первым запуском при необходимости перенесите базу по инструкции ниже. Compose дождётся успешного запроса к `/devices` с проверкой сертификата и токена.

Сервер доступен только с этого ПК. Внутри контейнера он слушает все интерфейсы, на хосте порт опубликован на `127.0.0.1`. Для проверки в PowerShell получите публичный сертификат и токен из контейнера. Переменные также подходят для примеров запросов ниже.

~~~powershell
$dir = Join-Path $env:TEMP 'smart-home-compose'
New-Item -ItemType Directory -Force $dir | Out-Null
docker compose cp backend:/state/credentials/server.pem "$dir/server.pem"
$env:SMART_HOME_TOKEN = docker compose exec -T backend cat /state/credentials/token
curl.exe --cacert "$dir/server.pem" -H "Authorization: Bearer $env:SMART_HOME_TOKEN" https://localhost:8080/scenarios
~~~

Ожидается список сценариев. Токен храните в секрете. Для диагностики используйте `docker compose ps` и `docker compose logs backend`. Команда `docker compose down` остановит сервер и сохранит именованный том `state` с базой и учётными данными. Флаг `-v` удаляет том вместе с данными. Повторный запуск использует тот же том. Самоподписанный сертификат действует год.

## Перенос базы

1. Остановите прежний сервер. Сохраните резервную копию. При стандартном пути в Windows выполните из корня проекта `Copy-Item "$HOME/.smart-home/home.db" docker/import/home.db`. Если задана `SMART_HOME_DB`, используйте её путь. При наличии файлов `-wal` или `-journal` подготовьте единый снимок через команду SQLite `.backup` вместо копирования одного файла.
2. Запустите Compose. Только если в томе ещё нет `home.db`, контейнер проверит снимок и скопирует его из каталога импорта, подключённого только для чтения. Без снимка создаётся новая база. Импорт не объединяет две базы и не перезаписывает существующую.
3. Проверьте свои сценарии через `GET /scenarios`. После проверки уберите снимок из `docker/import`. Исходная база останется на месте.

При запуске сервер применяет миграции Flyway. Для прежней базы проекта без истории миграций используется начальная версия 0. Миграция V1 добавляет недостающие таблицы и обновляет старую таблицу запусков без потери шагов. Не запускайте два сервера с одной базой.

## Запуск в Windows без Docker

Из корня репозитория используйте JDK 25. Для первой проверки на этом ПК подготовьте сертификат вне проекта. Введите пароль при запросе keytool, затем используйте тот же пароль в настройках запуска.

~~~powershell
$dir = Join-Path $HOME '.smart-home'
New-Item -ItemType Directory -Force $dir | Out-Null
$store = Join-Path $dir 'server.p12'
keytool -genkeypair -alias server -keyalg RSA -storetype PKCS12 -keystore $store -dname "CN=localhost" -ext "SAN=DNS:localhost,IP:127.0.0.1" -validity 365
keytool -exportcert -rfc -alias server -keystore $store -file "$dir/server.pem"
~~~

В том же терминале задайте настройки. Токен генерируется для текущего запуска. Для постоянной установки сохраните его в менеджере паролей и используйте одно значение при следующих запусках и в клиенте.

~~~powershell
$bytes = New-Object byte[] 32
$rng = [Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($bytes)
$rng.Dispose()
$env:SMART_HOME_TOKEN = [Convert]::ToBase64String($bytes)
$env:SMART_HOME_KEYSTORE = ([uri]$store).AbsoluteUri
$env:SMART_HOME_KEYSTORE_PASSWORD = [Net.NetworkCredential]::new('', (Read-Host 'Пароль PKCS12' -AsSecureString)).Password
Start-Process powershell.exe -ArgumentList '-NoExit', '-Command', '.\gradlew.bat :server:run'
~~~

Для интерактивного запуска из IDEA задайте эти же переменные в конфигурации MainKt. Из терминала можно запустить сервер на переднем плане командой `.\gradlew.bat :server:run`. Для следующих запросов используйте терминал с тем же токеном. При использовании Windows-сборки curl с поддержкой PEM-файла:

~~~powershell
curl.exe --cacert "$dir/server.pem" -H "Authorization: Bearer $env:SMART_HOME_TOKEN" https://localhost:8080/devices
'{"on":true}' | curl.exe --cacert "$dir/server.pem" -H "Authorization: Bearer $env:SMART_HOME_TOKEN" -H "Content-Type: application/json" -X PATCH --data-binary '@-' https://localhost:8080/devices/lamp-1/state
'{"brightness":40}' | curl.exe --cacert "$dir/server.pem" -H "Authorization: Bearer $env:SMART_HOME_TOKEN" -H "Content-Type: application/json" -X PATCH --data-binary '@-' https://localhost:8080/devices/lamp-1/state
~~~

Яркость задаётся целым числом от 0 до 100 и сохраняется при выключении. Можно изменить оба поля одним запросом, например `{"on":true,"brightness":40}`. Если поле пропущено, его значение сохраняется. При недопустимом значении сервер отклоняет весь запрос.

SQLite по умолчанию использует файл `~/.smart-home/home.db`. Путь можно задать переменной `SMART_HOME_DB`. Перезапуск с тем же файлом сохраняет состояние. По умолчанию сервер слушает 127.0.0.1:8080. Для телефона задайте `SMART_HOME_BIND` равным адресу домашнего Wi-Fi-интерфейса ПК, выпустите сертификат с этим IP или DNS в SAN и настройте доверие клиента к сертификату. Закрытый ключ и токен храните вне репозитория.

## Виртуальные устройства

В гостиной при первом запуске появляются четыре устройства. Используйте тот же PATCH /devices/{id}/state для каждого из них. GET /devices возвращает тип и полное состояние каждого устройства.

| id | type | Пример PATCH |
|---|---|---|
| lamp-1 | LIGHT | `{"brightness":40}` |
| relay-1 | RELAY | `{"on":true}` |
| tv-1 | TV | `{"on":true,"volume":25}` |
| speaker-1 | SPEAKER | `{"on":true,"volume":35,"playback":"PLAYING"}` |

Громкость — целое число от 0 до 100. Новые устройства выключены, начальная громкость равна 0, начальное состояние воспроизведения колонки — STOPPED. Допустимы также PLAYING и PAUSED. Поле, которое отсутствует у выбранного типа, приводит к отклонению всего запроса с кодом 400.

Выключение колонки останавливает воспроизведение и сохраняет громкость. Включение оставляет колонку в STOPPED. При выключенном питании запрос PLAYING или PAUSED отклоняется целиком (400).

В файле home.db таблица devices хранит id, название, комнату, тип и питание каждого устройства. Таблица light_state хранит яркость ламп, tv_state — громкость телевизоров, speaker_state — громкость и состояние воспроизведения колонок. У реле все поля помещаются в devices. Записи состояния связаны с устройством по device_id и проверяются на соответствие типу.

Перед обновлением сделайте резервную копию базы. Если миграция завершилась ошибкой, сохраните исходный файл и проверьте журнал сервера.

## Создание и чтение сценариев

Редактор отправляет название и массив действий в порядке выполнения одним запросом POST /scenarios с Bearer-токеном и Content-Type: application/json.

~~~json
{"name":"Уход из дома","actions":[
  {"type":"DEVICE_STATE","deviceId":"lamp-1","state":{"on":false}},
  {"type":"DEVICE_STATE","deviceId":"tv-1","state":{"on":false}}
]}
~~~

Ответ 201 содержит сценарий с присвоенным id и типом USER. Заголовок Location указывает путь для GET /scenarios/{id}. Создание сохраняет шаги без выполнения. Если устройство отсутствует или поле ему не подходит, сервер возвращает 400 и откатывает создание всего сценария.

В SQLite шаг сценария хранит ссылку на устройство, позицию и параметры команды в JSON-объекте parameters. Пропущенные поля отсутствуют в объекте.

GET /scenarios возвращает список сценариев с полями id, name и type. Полные шаги доступны через GET /scenarios/{id}. При старте сервер добавляет отсутствующие предустановленные сценарии с постоянными идентификаторами.

## Редактирование и удаление

PUT /scenarios/{id} принимает те же name и actions, что POST /scenarios. Весь новый список заменяет предыдущий атомарно. DELETE /scenarios/{id} удаляет пользовательский сценарий и возвращает 204. Для предустановленных сценариев обе операции возвращают 403.

При регистрации запуска сервер копирует действия и параметры в SQLite. Принятый запуск выполняет эту копию даже после изменения или удаления сценария. Статус остаётся доступен по runId, а повтор исходного requestId возвращает прежний запуск.

## Немедленный запуск сценария

Отправьте POST /scenarios/{scenarioId}/runs с JSON `{"requestId":"8c100433-27bb-4592-ac37-c61d47e03d1f"}`. Клиент создаёт новый UUID для каждого нажатия и сохраняет его для повторов той же команды. Ответ 202 содержит runId и заголовок Location. После потери ответа повторите POST с исходным UUID. Один UUID относится к одному сценарию.

GET /scenario-runs/{runId} возвращает статус PENDING, RUNNING, SUCCEEDED или FAILED и число завершённых шагов completedSteps. При ошибке действия failedStep указывает его номер (с единицы), error содержит причину. Один фоновый исполнитель обрабатывает очередь по порядку приёма. Выполненные действия сохраняются. После перезапуска сервера прерванные RUNNING становятся FAILED, ожидающие PENDING продолжают ждать исполнения. Для одной базы предусмотрен один работающий экземпляр сервера.

## Одноразовый отложенный запуск

В том же PowerShell, где заданы токен и путь к сертификату, назначьте запуск первого сценария из списка через минуту:

~~~powershell
$api = 'https://localhost:8080'
$auth = "Authorization: Bearer $env:SMART_HOME_TOKEN"
$cert = "$dir/server.pem"
$scenarios = curl.exe --cacert $cert -H $auth "$api/scenarios" | ConvertFrom-Json
$id = $scenarios[0].id
$body = @{ requestId = [guid]::NewGuid().ToString(); runAt = [DateTime]::UtcNow.AddMinutes(1).ToString("yyyy-MM-ddTHH:mm:ss.fffZ") } | ConvertTo-Json -Compress
$run = $body | curl.exe --cacert $cert -H $auth -H 'Content-Type: application/json' --data-binary '@-' "$api/scenarios/$id/runs" | ConvertFrom-Json
curl.exe --cacert $cert -H $auth "$api/scenario-runs/$($run.runId)"
~~~

Повторите последнюю команду после назначенного времени для просмотра результата. Чтобы отменить ожидающий отложенный запуск, выполните:

~~~powershell
curl.exe --cacert $cert -H $auth -X DELETE "$api/scenario-runs/$($run.runId)"
~~~

При первом запросе runAt должен быть в будущем и содержать часовой пояс (Z или смещение) с точностью до миллисекунд. Ответ возвращает время в UTC. Для повтора отправьте исходный JSON с тем же requestId и временем. Шаги фиксируются при назначении. После редактирования или удаления сценария запуск сохранит время, шаги и статус. Отмена сохраняет запись со статусом CANCELLED, повторная отмена возвращает тот же результат. Для немедленного или уже начавшегося запуска сервер возвращает 409. Если срок ожидающего запуска прошёл во время остановки сервера, после восстановления его статус станет MISSED, а действия не выполнятся.

## Еженедельные расписания

Расписание задаёт время в формате HH:mm по Москве и непустой список дней недели. Сервер хранит ближайшее срабатывание в UTC. Пока используется часовой пояс Europe/Moscow. Например, чтобы запускать сценарий по понедельникам и пятницам в 07:30, в PowerShell с настроенными $api, $auth, $cert и идентификатором сценария $id выполните:

~~~powershell
$body = @{ scenarioId = $id; time = '07:30'; daysOfWeek = @('MONDAY', 'FRIDAY') } | ConvertTo-Json -Compress
$rule = $body | curl.exe --cacert $cert -H $auth -H 'Content-Type: application/json' --data-binary '@-' "$api/schedules" | ConvertFrom-Json
curl.exe --cacert $cert -H $auth "$api/schedules/$($rule.id)"
~~~

GET /schedules возвращает все правила. При срабатывании планировщик сохраняет копию текущих шагов в новом запуске и устанавливает следующее время одной транзакцией. Даже при занятом исполнителе запуск попадает в очередь. В lastRunId доступен идентификатор последнего созданного запуска, его статус можно прочитать через GET /scenario-runs/{id}. При восстановлении сервера все пропущенные срабатывания пропускаются.

~~~powershell
'{"enabled":false}' | curl.exe --cacert $cert -H $auth -H 'Content-Type: application/json' -X PATCH --data-binary '@-' "$api/schedules/$($rule.id)"
~~~

Для включения передайте true. Отключение, удаление правила через DELETE /schedules/{id} и удаление самого сценария сохраняют уже созданные запуски. Повторное включение назначает ближайшее будущее срабатывание. Второе активное правило с тем же сценарием, временем и набором дней возвращает 409.

## Изменение контракта в 0.10.0

Во всех шести операциях с JSON-телом (`PATCH /devices/{id}/state`, `POST /scenarios`, `PUT /scenarios/{id}`, `POST /scenarios/{id}/runs`, `POST /schedules`, `PATCH /schedules/{id}`) клиент получает следующие ответы:

| Условие | HTTP | Ответ |
|---|---|---|
| Тело пусто, содержит только пробелы, оборванный JSON, повтор ключа или данные после корневого значения | 400 | `{"code":"INVALID_JSON","message":"Malformed JSON request body"}` |
| JSON прочитан, но поле устройства недопустимо, например `{"brightness":150}` или `{"brightness":null}` | 400 | `{"code":"INVALID_STATE","message":"Invalid state fields or values for this device"}` |
| Ошибка определения сценария, запуска или расписания, например время расписания `24:00` | 400 | `INVALID_SCENARIO` с пояснением для соответствующего поля |

При переходе с 0.9.0 обработчику клиента следует учитывать новый код `INVALID_JSON` для ошибок чтения тела. Прежде ошибка парсера возвращала `INVALID_STATE`, а пустое тело могло попасть в проверку полей маршрута. Сервер сначала проверяет лимит запросов, токен, тип и размер тела (до 1 МиБ), затем разбирает JSON. Превышение размера и неподдерживаемый Content-Type для операций с телом по-прежнему дают 400 с `INVALID_STATE`.

Успешные ответы сериализуются из типизированных DTO с прежними именами полей, HTTP-статусами и форматами времени. В шаг сценария попадают только заданные поля устройства, включая явные `false` и `0`. У запусков и расписаний сохраняются предусмотренные контрактом значения `null`. Ошибки используют общий объект с полями `code` и `message`, включая ответы фильтра 401 и 429.

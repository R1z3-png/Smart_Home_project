# Запуск сервера в Windows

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

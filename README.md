# Smart Home

## Android-приложение

`android-app/app` содержит точку входа приложения и интерфейс на Jetpack Compose;
`android-app/data` предназначен для доступа к данным и зависит от серверного API,
а не от серверных модулей. Приложение поддерживает Android 10 (API 29) и новее.
Пока доступна только стартовая заглушка без подключения к серверу.

Для сборки необходимы JDK 25, Android SDK Platform 37 и Build Tools 36.0.0.
Откройте корень репозитория в Android Studio и настройте Android SDK или задайте
`ANDROID_HOME`. В PowerShell из корня проекта выполните:

```powershell
.\gradlew.bat :android-app:app:assembleDebug
```

APK появится в `android-app/app/build/outputs/apk/debug/` и может быть установлен
на подключённый телефон или эмулятор командой `adb install -r <путь-к-apk>`.

![Kotlin](https://img.shields.io/badge/Kotlin-7F52FF?logo=kotlin&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-417E17?logo=springboot&logoColor=white)
![SQLite](https://img.shields.io/badge/SQLite-003B57?logo=sqlite&logoColor=white)
![Gradle](https://img.shields.io/badge/Gradle-02303A?logo=gradle&logoColor=white)

Многомодульный Kotlin-бэкенд для Android-приложения «Умный дом».

| Модуль | Назначение |
|---|---|
| server | Точка входа, REST API и координация выполнения команд. |
| domain | Модели устройств и сценариев, правила их поведения. |
| infrastructure | Хранение данных, клиенты внешних сервисов и адаптеры устройств. |

## Возможности

- Управление четырьмя виртуальными устройствами. Все поддерживают включение и выключение, у лампы регулируется яркость, у телевизора и колонки — громкость. Колонка также поддерживает управление воспроизведением.
- Три предустановленных сценария и редактируемые пользовательские сценарии с последовательным выполнением шагов.
- Запуск сценариев сразу, в назначенное время или по дням недели (по Москве). Статус каждого запуска доступен через API.

[Сервер](docs/server.md) принимает HTTPS-запросы с Bearer-токеном и хранит данные в SQLite. [Контракт API](docs/openapi.yaml)

## Сборка

Из корня репозитория с JDK 25 выполните:

~~~powershell
.\gradlew.bat clean build
~~~

На Linux или macOS используйте `bash ./gradlew clean build`. После настройки HTTPS и токена сервер запускается командой `.\gradlew.bat :server:run`. GitHub Actions выполняет сборку и тесты при push и создании или обновлении pull request.

[Документация проекта](docs/README.md)

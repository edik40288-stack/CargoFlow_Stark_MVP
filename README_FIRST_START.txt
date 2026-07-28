CARGOFLOW STARK MVP v2.0.4

Два приложения на Kotlin + Jetpack Compose:
- CargoFlow Client
- CargoFlow Driver

Один общий FastAPI backend и одна SQLite база.

ПЕРВЫЙ ЗАПУСК
1. Полностью распакуйте архив.
2. Подключите Samsung по USB и подтвердите USB debugging.
3. Откройте корневую папку в VS Code.
4. Выполните:
   .\START_ALL.bat

Команда проверит JDK 17, Android SDK 35 и Build Tools 35.0.0, запустит backend,
настроит adb reverse, соберёт два APK, установит их и запустит клиентское приложение.

APK после сборки:
clientApp\build\outputs\apk\debug\clientApp-debug.apk
driverApp\build\outputs\apk\debug\driverApp-debug.apk

Backend: http://127.0.0.1:8000
Swagger: http://127.0.0.1:8000/docs
Sandbox карта: 4242 4242 4242 4242

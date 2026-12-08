# AGENTS.md

## Правила

- **После каждого исправления или изменения делай git-коммит** с осмысленным сообщением.

## Проект

- Android-приложение **CardLoyal** (карты лояльности): Jetpack Compose + Material 3,
  CameraX + ML Kit (сканирование), ZXing (генерация кода), SharedPreferences (хранение).
- Application ID: `ru.kopchan.cardloyal`, minSdk 24, UI на русском языке.
- Сборка: `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`.
- Логотип-источник: `logo.svg` (скругления только для README; иконка приложения —
  адаптивная: градиентный квадрат-фон + элемент лого в безопасной зоне 66dp).
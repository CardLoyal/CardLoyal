# AGENTS.md

## Правила

- **После каждого исправления или изменения делай git-коммит** с осмысленным сообщением.

## MCP и недостающие инструменты

- Для Android-задач используй инструменты `android_*`, а не shell-команды, которые их дублируют.
- Если инструмента не хватает (например, нужна сигнатура или поведение API из зависимости) —
  вызови `android_request_feature { need, suggestedTool }`, затем продолжай обычным путём:
  `android_snippet` → правка кода → `android_build`; поведение проверяй через `android_run`/`android_ui`.
- Не ищи API в кэше Gradle, не распаковывай AAR/JAR и не запускай `javap`.
- Вопросы об API и поведении — `android_source_lookup { query }`: исходники ровно той версии, что в BOM.
  Не тяни `developer.android.com/reference`: там main-ветка (новее релиза) и мегабайты HTML.
- Не правь исходники MCP-сервера во время задачи: запущенный процесс не подхватит изменения до реконнекта.

## Проект

- Android-приложение **CardLoyal** (карты лояльности): Jetpack Compose + Material 3,
  CameraX + ML Kit (сканирование), ZXing (генерация кода), SharedPreferences (хранение).
- Application ID: `ru.kopchan.cardloyal`, minSdk 24, UI на русском языке.
- Сборка: `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`.
- Логотип-источник: `logo.svg` (скругления только для README; иконка приложения —
  адаптивная: градиентный квадрат-фон + элемент лого в безопасной зоне 66dp).
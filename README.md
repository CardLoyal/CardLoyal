<p align="center">
  <img src="logo.svg" alt="Логотип CardLoyal" width="128">
</p>

<h1 align="center">CardLoyal</h1>

<p align="center">
  <b>Карты лояльности — в одном месте.</b><br>
  Отсканируйте код один раз — и карта всегда будет под рукой.
</p>

<p align="center">
  <a href="https://github.com/CardLoyal/CardLoyal/releases/latest"><img src="docs/badges/github.png" alt="Get it on GitHub" height="64"></a>
  &nbsp;&nbsp;
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22ru.kopchan.cardloyal%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FCardLoyal%2FCardLoyal%22%2C%22author%22%3A%22Kopchan%22%2C%22name%22%3A%22CardLoyal%22%7D"><img src="docs/badges/obtainium.png" alt="Get it on Obtainium" height="64"></a>
</p>

<p align="center">
  <a href="https://github.com/CardLoyal/CardLoyal/actions/workflows/tests.yml"><img src="https://github.com/CardLoyal/CardLoyal/actions/workflows/tests.yml/badge.svg" alt="Tests"></a>
  <a href="https://github.com/CardLoyal/CardLoyal/actions/workflows/release.yml"><img src="https://github.com/CardLoyal/CardLoyal/actions/workflows/release.yml/badge.svg" alt="Release"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue.svg" alt="MIT License"></a>
</p>

---

**CardLoyal** — Android-приложение для хранения карт лояльности магазинов.
Больше не нужно искать пластиковую карту или приложение сети в момент оплаты:
достаточно один раз отсканировать штрих-код или QR-код на кассе, и CardLoyal
покажет его крупным планом, когда понадобится. Список сортируется по частоте
использования, так что самые любимые магазины — всегда наверху.

<p align="center">
  <img src="docs/screenshots/home.png" width="200" alt="Список карт">
  <img src="docs/screenshots/show-card.png" width="200" alt="Показ QR-кода">
  <img src="docs/screenshots/edit-card.png" width="200" alt="Редактирование карты">
  <img src="docs/screenshots/share-cards.png" width="200" alt="Экспорт карт">
</p>

## Скачать

<!-- latest-release:start -->
**Последняя версия: [1.3.0](https://github.com/CardLoyal/CardLoyal/releases/tag/v1.3.0)**

| Сборка | Для чего | APK |
|---|---|---|
| Универсальная | любое устройство | [CardLoyal-1.3.0-universal.apk](https://github.com/CardLoyal/CardLoyal/releases/download/v1.3.0/CardLoyal-1.3.0-universal.apk) |
| ARM64 | большинство современных телефонов | [CardLoyal-1.3.0-arm64-v8a.apk](https://github.com/CardLoyal/CardLoyal/releases/download/v1.3.0/CardLoyal-1.3.0-arm64-v8a.apk) |
| ARMv7 | старые 32-битные телефоны | [CardLoyal-1.3.0-armeabi-v7a.apk](https://github.com/CardLoyal/CardLoyal/releases/download/v1.3.0/CardLoyal-1.3.0-armeabi-v7a.apk) |
| x86_64 | эмуляторы и планшеты x86_64 | [CardLoyal-1.3.0-x86_64.apk](https://github.com/CardLoyal/CardLoyal/releases/download/v1.3.0/CardLoyal-1.3.0-x86_64.apk) |
| x86 | старые эмуляторы x86 | [CardLoyal-1.3.0-x86.apk](https://github.com/CardLoyal/CardLoyal/releases/download/v1.3.0/CardLoyal-1.3.0-x86.apk) |

[Все файлы релиза, включая SHA256SUMS.txt](https://github.com/CardLoyal/CardLoyal/releases/tag/v1.3.0)
<!-- latest-release:end -->

### Obtainium

[Obtainium](https://github.com/ImranR98/Obtainium) устанавливает APK прямо из
GitHub Releases и следит за обновлениями.

[Добавить CardLoyal в Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22ru.kopchan.cardloyal%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FCardLoyal%2FCardLoyal%22%2C%22author%22%3A%22Kopchan%22%2C%22name%22%3A%22CardLoyal%22%7D)

Прямая ссылка для установленного Obtainium:
`obtainium://add/https://github.com/CardLoyal/CardLoyal`

Если ссылка не открывается, нажмите в Obtainium «+» и вставьте
`https://github.com/CardLoyal/CardLoyal`.

## Возможности

- 📷 **Добавление карты** — сканирование камерой или выбор готового фото из
  системной галереи.
- **Номер карты** — если номер на пластике отличается от данных штрихкода
  или QR, укажите его при добавлении или редактировании. Он появится под
  кодом на экране и в PNG. Сам код останется прежним. Очистите поле,
  чтобы снова видеть считанное значение.
- **Подсказка названия** — для нового числового штрихкода приложение ищет
  на устройстве хотя бы две разные карты с тем же форматом, длиной кода
  и первыми шестью цифрами. Если у всех совпадает название, оно появится
  в редакторе. Проверьте его: разные сети могут использовать один диапазон.
- **Логотип** — выберите изображение из галереи или иконку установленного
  приложения. В начале списка — похожие названия, есть поиск. Миниатюра
  хранится только на устройстве и не передаётся в JSON или ссылках.
- 🎨 **Удобный список** — карточки на автоматически тёмной/белой теме в два
  столбца, каждая в выбранном вами цвете, отсортированные по числу использований.
- 💳 **Показ на кассе** — тап по карте показывает крупный штрих-/QR-код
  на цветном фоне и выкручивает яркость экрана на максимум, чтобы код
  гарантированно считался.
- 🧩 **Группы** — карты можно раскладывать по категориям и фильтровать списком
  капсул; порядок групп — по количеству карт и дате создания.
- 🗂️ **Выделение и групповые действия** — долгое нажатие включает режим
  редактирования: карты отмечаются кружками, а снизу появляются действия
  «добавить в группу», «удалить» и «поделиться».
- 📤 **Экспорт и импорт** — карты выгружаются в JSON (файл или буфер),
  картинками с прозрачным фоном и короткой ссылкой
  `https://cardloyal.github.io/import?d=…` (сжатый JSON в base64url);
  импорт — из файла на экране сканера или по ссылке. Лимит файла и
  распакованных данных ссылки — 8 МиБ. Ссылка содержит сами данные карт:
  отправляйте её только тем, кому доверяете.
- 🔍 **Точный QR** — при распознавании структуры кода сохраняются версия,
  уровень коррекции и маска. Для нестандартных QR приложение сохраняет
  проверенную матрицу модулей. Если структуру восстановить не удалось,
  QR строится по прочитанному значению и может отличаться внешне.
- 🔒 **Без интернета** — сканер работает локально. Карты исключены из облачного
  резервного копирования Android. Перед удалением приложения или сменой
  телефона сохраните карты в JSON.

## Планы

Открытые задачи, статусы и прогресс — на [доске GitHub Projects](https://github.com/users/Kopchan/projects/1).

## Сборка

### Требования

- JDK 17+;
- Android SDK: платформа `android-37.0`, build-tools `36.0.0`;
- Gradle скачивается автоматически (wrapper).

### Debug-сборка (для разработки)

```bash
./gradlew assembleDebug
```

Готовые APK: `app/build/outputs/apk/debug/` — `app-universal-debug.apk` и
отдельные сборки под ABI (`app-arm64-v8a-debug.apk` и т. д.).

### Продакшен-сборка (release)

Release-сборка должна быть подписана. Ключ и пароли **не хранятся в
репозитории**: `keystore.properties` и файлы `*.jks` / `*.keystore` добавлены
в `.gitignore`.

#### 1. Создать ключ подписи (один раз)

```bash
keytool -genkeypair -v \
  -keystore release.keystore \
  -alias cardloyal \
  -keyalg RSA -keysize 4096 -validity 10000
```

Храните `release.keystore` и пароли в надёжном месте: обновления приложения
должны быть подписаны тем же ключом, иначе Android не установит их поверх
старой версии.

#### 2. Указать параметры подписи

Создайте в корне проекта файл `keystore.properties`:

```properties
storeFile=release.keystore
storePassword=ваш_пароль_хранилища
keyAlias=cardloyal
keyPassword=ваш_пароль_ключа
```

`storeFile` — путь относительно корня проекта или абсолютный. В `properties`
используйте прямые слэши (`C:/keys/release.keystore`), обратный слэш там
является экранирующим символом.

Вместо файла можно задать переменные окружения:
`CARDLOYAL_KEYSTORE_FILE`, `CARDLOYAL_KEYSTORE_PASSWORD`,
`CARDLOYAL_KEY_ALIAS`, `CARDLOYAL_KEY_PASSWORD`.

#### 3. Собрать APK

```bash
./gradlew clean testDebugUnitTest lintDebug assembleRelease
```

Результат в `app/build/outputs/apk/release/`:

- `app-universal-release.apk` — универсальный APK для любого устройства;
- `app-arm64-v8a-release.apk`, `app-armeabi-v7a-release.apk`,
  `app-x86-release.apk`, `app-x86_64-release.apk` — сборки под конкретную ABI
  (меньше размером).

Если параметры подписи не заданы, Gradle соберёт неподписанный APK. Такой
файл нельзя установить на устройство и нельзя публиковать.

#### 4. Проверить подпись

```bash
# apksigner лежит в Android SDK: build-tools/<версия>/apksigner
apksigner verify --print-certs app/build/outputs/apk/release/app-universal-release.apk
```

## Релизы через GitHub Actions

Workflow **Release** запускается автоматически после успешного workflow
**Tests**, если в `main` подняты `versionName`/`versionCode`. Вручную его тоже
можно запустить — через **Actions → Release → Run workflow** — например, для
повторной попытки.

1. проверяет ветку `main`, что `versionName` выше последнего тега `v*`, а
   `versionCode` больше, чем в прошлом релизе;
2. для автозапуска требует успешного завершения **Tests**;
3. прогоняет юнит-тесты и lint, собирает подписанные универсальный APK и APK
   под каждую ABI;
4. создаёт build provenance attestation для каждого APK;
5. создаёт тег `v<versionName>` и GitHub Release с APK, `SHA256SUMS.txt` и
   ссылкой на полный diff коммитов;
6. обновляет в README таблицу «Скачать» ссылками на файлы этого релиза и
   коммитит изменение в `main`.

Если версия не изменилась, тяжёлая сборка не запускается. Если сборка упала и
тег ещё не создан, следующий push с той же версией повторит попытку.

### Ручной бамп версии

Actions → **Bump & Release** → **Run workflow**:

- `bump` — `patch` / `minor` / `major` (по умолчанию `patch`);
- `version` — явная `X.Y.Z`, переопределяет `bump`;
- `dry_run` — показать новую версию без коммита и Release.

Workflow поднимает `versionCode`/`versionName`, коммитит `release: X.Y.Z`
в `main` и запускает **Release**. Это единственный автоматический коммит в
`main` без PR; обычный путь — бамп версии в PR.

Файлы в релизе содержат версию: `CardLoyal-<версия>-universal.apk`,
`CardLoyal-<версия>-arm64-v8a.apk`, `CardLoyal-<версия>-armeabi-v7a.apk`,
`CardLoyal-<версия>-x86_64.apk`, `CardLoyal-<версия>-x86.apk`. Таблица в
разделе «Скачать» всегда обновляется на файлы последнего релиза.

### Настройка секретов

#### Автоматически (Windows PowerShell)

```powershell
powershell -ExecutionPolicy Bypass -File scripts/setup-release-signing.ps1
```

Скрипт спросит путь к keystore, alias и пароли (ввод скрыт), создаст ключ
RSA 4096, проверит его и предложит залить секреты через `gh`. Если `gh` не
установлен или вы откажетесь, он выведет значения для ручного добавления в
**Settings → Secrets and variables → Actions**. Пароли не печатаются и не
передаются аргументами командной строки; ключ остаётся локально и не попадает
в git.

Полезные параметры:

```powershell
# Другой путь к ключу и репозиторий, без автоматической заливки
powershell -ExecutionPolicy Bypass -File scripts/setup-release-signing.ps1 `
  -Keystore C:\keys\cardloyal.keystore -Repo CardLoyal/CardLoyal -NoSecrets

# Также напечатать пароли (если хотите вставить их в секреты вручную)
powershell -ExecutionPolicy Bypass -File scripts/setup-release-signing.ps1 -NoSecrets -PrintValues
```

#### Вручную

```bash
# keystore в base64 (Linux/macOS)
base64 -w0 release.keystore | gh secret set RELEASE_KEYSTORE_BASE64

# Windows PowerShell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.keystore")) | gh secret set RELEASE_KEYSTORE_BASE64

gh secret set RELEASE_KEY_ALIAS --body cardloyal
```

Пароль можно не хранить в секретах, а вводить при каждом запуске: в диалоге
запуска workflow есть поля `keystore_password` и `key_password`. Если поля
пустые, используются секреты `RELEASE_KEYSTORE_PASSWORD` и
`RELEASE_KEY_PASSWORD`.

> Внимание: значение, введённое в поле `workflow_dispatch`, попадает в
> метаданные запуска. Для публичного репозитория безопаснее хранить пароль в
> секрете `RELEASE_KEYSTORE_PASSWORD` — workflow возьмёт его автоматически.

### Как выпустить версию

1. Поднимите `versionCode` и `versionName` в `app/build.gradle.kts`
   (например, `1.0.1` / `2`).
2. Закоммитьте изменения и запушьте в `main`.
3. Дождитесь успешного **Tests** — после него **Release** запустится сам.
4. Дождитесь создания тега и релиза.

Если нужно запустить повторно, используйте **Actions → Release → Run workflow**.
Пока тег версии не создан, повторный push с той же версией тоже вызовет релиз.

Проверка аттестации скачанного APK:

```bash
gh attestation verify CardLoyal-1.0.0-universal.apk --repo CardLoyal/CardLoyal
```

## Известные ограничения

- **QR без сетки.** Версия, ECC и маска определяются по сетке модулей,
  которую находит ZXing. Если код снят под очень сильным углом, смазан или
  сильно бликует, ZXing может не найти сетку — тогда ML Kit всё равно прочитает
  текст, карта сохранится и будет работать, но без подписи `v…-ec…-m…` и без
  пиксельно точного воспроизведения оригинала.
- **Проприетарные QR.** Нестандартные коды (например, «Магнит») собираются из
  декодированных кодовых слов; если производитель использует нестандартную
  структуру, часть модулей может отличаться от оригинала.
- **Только сканирование.** Код нельзя ввести вручную: карта добавляется
  камерой или выбором готового снимка из галереи. Без камеры и разрешения
  можно воспользоваться галереей.
- **Локальное хранение.** Карты лежат в `SharedPreferences` в открытом виде
  (JSON) и не шифруются. Включён `allowBackup`, поэтому Android может включить
  их в системный бэкап. Облачной синхронизации и экспорта нет.
- **Только русский язык и портретная ориентация.** Интерфейс не
  локализован, экран зафиксирован в портретном режиме.
- **Размер APK.** Универсальная сборка — около 39 МБ, потому что ML Kit
  включает нативные библиотеки и модель распознавания. Отдельные ABI-сборки
  меньше (22–25 МБ).
- **Нет автообновления.** Приложение не проверяет новые версии: обновления
  устанавливаются вручную из GitHub Releases.
- **Ключ подписи.** Обновления должны быть подписаны тем же ключом. Потеря
  `release.keystore` сделает невозможной установку обновлений поверх текущей
  версии.

## Разработка

### Запуск

- **Android Studio** — открыть корень проекта и нажать *Run 'app'*
  (нужен эмулятор или устройство с Android 7.0+).
- **Через терминал** — с подключённым устройством/эмулятором:

  ```bash
  ./gradlew installDebug
  ```

При первом запуске приложение запросит доступ к камере — он нужен только для
сканирования. Можно отказать и выбрать готовый снимок кода из системной
галереи. Тёмная тема включается автоматически по системной настройке.

### Тесты и проверки

```bash
./gradlew testDebugUnitTest   # юнит-тесты анализатора QR
./gradlew lintDebug           # Android Lint
```

Workflow **Tests** запускается на каждый push и pull request в `main`.

### Структура проекта

```
cardloyal/
├── logo.svg                         # Логотип (источник иконки приложения)
├── build.gradle.kts                 # Корневой Gradle-скрипт
├── settings.gradle.kts              # Модули и репозитории
├── gradle/wrapper/                  # Gradle Wrapper
├── docs/screenshots/                # Скриншоты для README
├── scripts/setup-release-signing.ps1 # Интерактивная настройка подписи
├── .github/workflows/               # CI: тесты и релиз
├── thirdparty/chiptextfield/        # Форк ChipTextField (Apache 2.0)
└── app/
    ├── build.gradle.kts             # Зависимости, версия, подпись, ABI-сплиты
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml  # Разрешение CAMERA, иконки, точка входа
        │   ├── java/ru/kopchan/cardloyal/
        │   │   ├── MainActivity.kt  # Точка входа и состояния экранов/диалогов
        │   │   ├── HomeScreen.kt    # Сетка карточек (2 колонки) + FAB сканирования
        │   │   ├── ScanScreen.kt    # Камера, галерея, ML Kit, отсев кодов вне рамки
        │   │   ├── QrAnalyzer.kt    # Версия/ECC/маска/режим QR, правки
        │   │   ├── AddCardDialog.kt # Диалог новой карты: название, цвет, группы
        │   │   ├── ShowCardDialog.kt# Показ кода на кассе + макс. яркость
        │   │   ├── Card.kt          # Модель карты, палитра, контрастный текст
        │   │   ├── CardStore.kt     # Хранение списка (SharedPreferences + JSON)
        │   │   └── CodeRenderer.kt  # Генерация bitmap кода через ZXing
        │   └── res/                 # Тема (светлая/тёмная), строки, иконки, шрифты
        └── test/java/ru/kopchan/cardloyal/
            └── QrAnalyzerTest.kt    # Юнит-тесты анализатора QR
```

### Стек

Jetpack Compose · Material 3 · CameraX · ML Kit Barcode Scanning · ZXing ·
SharedPreferences

## Лицензия

Исходный код CardLoyal распространяется по лицензии [MIT](LICENSE).

Модуль `thirdparty/chiptextfield` — форк библиотеки
[ChipTextField](https://github.com/dokar3/ChipTextField) под Apache License 2.0;
текст лицензии и NOTICE находятся в каталоге модуля. Шрифт JetBrains Mono
распространяется по SIL Open Font License 1.1 (текст — в `app/src/main/assets/fonts`).

# Окружение и первый запуск

Пошаговая настройка машины: от чистой системы до запущенного приложения на каждой платформе.

<a id="1"></a>

## Шаг 1. Установи инструменты {#step-1}

Установи актуальную стабильную версию [Android Studio](https://developer.android.com/studio). IDE
включает JetBrains Runtime 25, эмулятор и инструменты Android SDK. Сборка desktop-модуля выбирает
JDK с vendor `JETBRAINS`. Для упаковки desktop-приложения нужен JBR 25 с JCEF.

На macOS установи также Xcode: он нужен для сборки iOS из `platform/ios`. Запусти Xcode один раз,
чтобы принять лицензию.

Поддерживаемые хосты desktop: Windows 10 или новее на x64, Linux x64, macOS на Apple Silicon.
Android требует устройства или эмулятора с API 23 или новее. iOS собирается только на macOS.

<a id="2"></a>

## Шаг 2. Открой проект {#step-2}

Перед первой синхронизацией получи закреплённый код Aurora. Из корня проекта выполни

```shell
git submodule update --init -- vendor/aurora_compose
git submodule status -- vendor/aurora_compose
```

Git должен получить тот же коммит, что записан в Heartbeat. Если у версии пока есть только локальная
копия, запроси её у владельца сборки. При переключении веток повтори обновление подмодуля после
проверки его локальных изменений. Макеты в `design/` подключаются отдельно.

Открой в Android Studio корень репозитория — каталог с `settings.gradle.kts`. Выбери **Trust
Project** и дождись окончания Gradle sync. IDE создаст `local.properties` с путём к Android SDK.

<a id="3-sdk-gradle-jdk"></a>

## Шаг 3. Проверь SDK и Gradle JDK {#step-3}

- **Tools → SDK Manager**: установлены SDK Platform 37 и Platform-Tools.
- **Settings → Build, Execution, Deployment → Build Tools → Gradle**: Gradle JDK — `Embedded JDK
  (JetBrains Runtime 25)`, дистрибутив — из `gradle-wrapper.properties`. Обёртка скачает
  Gradle 9.8.2.

<a id="4-desktop-"></a>

## Шаг 4. Запусти desktop-приложение {#step-4}

1. В окне **Gradle** открой **Heartbeat → Tasks → dev**.
2. Дважды щёлкни `runDev`.
3. Откроется окно `Heartbeat Lab`. В окне **Run** появится строка `Heartbeat started`. Закрой окно,
   чтобы процесс завершился с кодом 0.

`runDev` собирает задачей `runDistributable` образ приложения текущего хоста и запускает его.
Именованная задача собирает конкретную платформу, а на другом хосте завершается с подсказкой.

| Задача | Хост |
| --- | --- |
| `runDevWindows` | Windows x64 |
| `runDevLinux` | Linux x64 |
| `runDevMacos` | macOS ARM64 |

Desktop-приложение работает на JVM и использует Compose Multiplatform. Первый запуск скачивает
зависимости Compose и Gradle; нужна сеть.

Установщик текущей ОС собирает `gradlew :platform:desktop:packageDistributionForCurrentOS`.
На Windows установщик Inno Setup называется `Heartbeat-Lab-<версия>-setup.exe` и лежит в
`platform/desktop/build/compose/binaries/main/innosetup`. Компилятор `ISCC.exe` ищется в `ISCC`,
`INNO_SETUP_HOME`, стандартном каталоге установки или в `PATH`. Если Inno Setup не найден, задача скачивает
закреплённую версию 6.7.4 с проверкой SHA-256 и распаковывает её в `build` без системной установки. Образ приложения с
`Heartbeat.exe` собирает `gradlew :platform:desktop:createDistributable`. На Windows перед упаковкой переключи
Gradle JDK на полный OpenJDK 26 с `bin/jpackage.exe`: упаковщик использует Gradle JDK, а JBR 25 с JCEF нужен
отдельно для `jlink` и runtime image.

<a id="5-android"></a>

## Шаг 5. Запусти приложение на Android {#step-5}

1. Создай устройство в **Device Manager** или подключи телефон с Android 6.0 и новее.
2. В списке конфигураций запуска выбери приложение и нажми **Run**. Для сборки APK без запуска
   подойдёт задача `:platform:android:assembleDebug`.
3. В **Logcat** по тегу `Heartbeat` появится запись `Heartbeat started`.

<a id="6-ios"></a>

## Шаг 6. Запусти приложение на iOS {#step-6}

1. На Mac открой `platform/ios/Heartbeat.xcodeproj` в Xcode.
2. Выбери схему `Heartbeat` и симулятор iPhone, нажми **Run**.
3. Приложение сообщит `Heartbeat started` в системный журнал через OSLog с подсистемой
   `io.github.aequicor.heartbeat`.

iOS собирается из проекта Xcode, а не через Gradle.

<a id="design"></a>

## Интерфейс Aurora

Рабочая сборка подключает `vendor/aurora_compose/uikit` через `includeBuild`. Набор зависимостей
определяют модули приложения. В `vendor/aurora.versions.properties` согласованы версии Compose,
Android Gradle Plugin и SDK для Android API 23. Галерея Aurora остаётся за пределами приложения.

В режиме `full` каждый новый экран использует тему и компоненты Aurora. Код приложения собирает
экраны, читает состояние и отправляет действия. Отправка запроса, доступ к файлам и проверка версий
остаются в Heartbeat. AI Studio и мастер скилов используют `AuroraAgentChat`. Для подключения
собственного экрана смотри [инструкцию Aurora](https://github.com/aequicor/aurora_compose/blob/master/integration/README.md)
и сверяй её с файлом `integration/README.md` в закреплённом подмодуле.

После обновления UI Kit проверь связь с каталогом и правила проекта из корня Heartbeat.

```shell
python3 vendor/aurora_compose/integration/aurora.py modules
python3 vendor/aurora_compose/integration/aurora.py connect --mode full
./gradlew checkAuroraUi architectureCheck
```

Первая команда выводит карту компонентов. Вторая обновляет ссылки на скиллы и управляемые разделы
инструкций. Третья проверяет использование Aurora, архитектуру модулей и импорты. Режим полной
миграции исключает список разрешений для старого UI. При передаче сборки проверь доступность
коммита Aurora в указанном источнике командой `python3 vendor/aurora_compose/integration/aurora.py availability`.

## Работа с дизайном

Макеты Heartbeat Lab хранятся в Figma. Подключи официальный Figma MCP в Codex и передай агенту
ссылку на нужный кадр. Агент читает и изменяет макет через это подключение.

Правила для агентов и спецификация дизайн-системы находятся в репозитории
[Heartbeat-design](https://github.com/aequicor/Heartbeat-design). Для работы с ними используй общий локальный клон.

1. Выполни `git worktree list` из любого worktree Heartbeat-v2. Первая строка показывает путь к
   основному checkout.
2. Из корня основного checkout выполни команду один раз, если общего клона ещё нет.

   ```shell
   git clone https://github.com/aequicor/Heartbeat-design.git ../Heartbeat-design
   ```

3. Из любого worktree используй правила и спецификацию из этого клона. Публикуй их изменения через PR
   в `Heartbeat-design`.

При первой инициализации подмодуля `design/` выполни `git submodule update --init -- design` из корня
Heartbeat-v2. Git извлечёт закреплённый коммит. Для дальнейшей работы выбирай нужную ветку внутри
`design/`, например `git -C design switch master`. Смена коммита подмодуля скрыта из обычного списка
изменений Heartbeat-v2. Чтобы вручную закрепить другой коммит для новых checkout, выполни
`git add --force -- design`.

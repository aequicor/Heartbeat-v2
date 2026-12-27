# Точки входа

В `platform/` оставляй запуск, заставку и подключение бандлов. Общую логику выноси
в [общие модули](../docs/specs/architecture.md#границы-компонентов).

## Проверка запуска

Собери и запусти приложение на затронутой платформе. Проверь маркер `Heartbeat started`
и код 0 при штатном завершении.

| Платформа | Где искать маркер | Особенности |
| --- | --- | --- |
| Desktop | stdout | Процесс работает до закрытия окна. |
| Android | logcat, тег `Heartbeat` | Уровни SDK заданы в [модуле](android/build.gradle.kts). |
| iOS | OSLog, подсистема `io.github.aequicor.heartbeat` | Собирай [проект](ios/Heartbeat.xcodeproj) в Xcode. |

## Добавление платформы

Обнови [список модулей](../settings.gradle.kts), `DevRuns.entryPoints`
в [плагине запуска](../buildSrc/src/main/kotlin/heartbeat-dev-run.gradle.kts),
[матрицу CI](../.github/workflows/verify-platform.yml), [инструкцию запуска](../docs/setup.md)
и [требования архитектуры](../docs/specs/architecture.md#требования-и-проверка).
Условия запуска матрицы описаны в [правилах CI](../.github/AGENTS.md#сборка-и-выпуск).

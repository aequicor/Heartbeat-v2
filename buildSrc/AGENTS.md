# Сборочные плагины

- Имя `src/main/kotlin/<id>.gradle.kts` задаёт ID плагина. Версии храни в
  [каталоге](../gradle/libs.versions.toml), артефакты подключай в `buildSrc`.
  В модулях указывай только ID. Общие репозитории не дублируй.
- Настройки detekt храни в [detekt.yml](../detekt.yml). Задача `installGitHooks`
  подключает [локальные проверки перед push](../.githooks/pre-push).
- Для новой точки входа следуй [инструкции платформ](../platform/AGENTS.md#добавление-платформы).
  Регистрацию проверь из корня через `./gradlew :help --task :runDev`. Для конкретной ОС
  подставь `:runDevWindows`, `:runDevLinux` или `:runDevMacos`. Запуск проверяй на целевом хосте.

## Упаковка desktop

- Для `run` нужен JBR 25, для `jlink` и образа приложения — JBR 25 с JCEF.
  [Плагин](src/main/kotlin/heartbeat-jcef-jdk.gradle.kts) проверяет SHA-512 скачанного JBRSDK.
  Он ищет `jpackage` сначала в Gradle JDK, затем в JDK для упаковки.
- Для Windows бери версию установщика из дистрибутива Compose. Задача `packageInnoSetup`
  использует [ISCC.exe](src/main/kotlin/heartbeat-inno-setup.gradle.kts). Если компилятор
  не найден, плагин загружает закреплённую версию и проверяет SHA-256.
- Различай [AppCDS](src/main/kotlin/heartbeat-app-cds.gradle.kts) для `run` и
  [обучение AOT](src/main/kotlin/heartbeat-desktop-distribution.gradle.kts) штатным лаунчером.
  Проверяй запуск с `classes.jsa` и без него до подписи на macOS или упаковки DEB.
  На Linux без дисплея нужны `xvfb-run` и `xauth`.

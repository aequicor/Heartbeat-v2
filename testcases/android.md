# Android

## TC-android-001 — Compose Preview и список задач разработки

- Источник: «Исправь ошибку Android Compose Preview и проверь, что gradlew tasks --group dev работает» (2026-12-27).
- Шаги: из корня выполнить `gradlew tasks --group dev`. Запустить `:platform:android:generateDebugComposePreviewRunfiles` и `:platform:android:generateReleaseComposePreviewRunfiles`, передав каждой задаче отдельный путь через `--compose-preview-manifest-file=<путь>`.
- Ожидание: Compose Preview получает ресурсы Android, Gradle выводит задачи группы dev и завершается с кодом 0.
- Статус: пройден. Gradle вернул код 0 и вывел `runDev`, `runDevLinux`, `runDevMacos` и `runDevWindows`. Оба манифеста Preview созданы. Для debug и release проверены `resources.arsc`, `AndroidManifest.xml` и `R.class`.

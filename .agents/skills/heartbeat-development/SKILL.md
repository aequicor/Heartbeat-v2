---
name: heartbeat-development
description: Подключай при разработке в Heartbeat Lab, когда нужно реализовать фичу, изменить Kotlin/KMP-код, Compose UI, интеграцию, схему хранения, платформенную точку входа или сборку.
---

# Разработка

До реализации сверь согласованные артефакты задачи. Недостающие шаги пройди по [бизнес-проектированию](../heartbeat-business-design/SKILL.md). Для изменений UI используй согласованный с оператором [макет и сценарии](../heartbeat-ui-design/SKILL.md). Если UI остаётся прежним, зафиксируй это при оценке влияния задачи.

Найди модуль в [settings.gradle.kts](../../../settings.gradle.kts). Общий код лежит в `src/commonMain`, платформенный — в соответствующем наборе исходников. `shell/` связывает фичи, `navigation/` задаёт контракты и адаптеры, `core/` предоставляет технические сервисы, `di/` — общие определения DI. `storage/database/` объединяет схемы и миграции. Desktop на Windows, macOS и Linux использует JVM и Compose Multiplatform. Общие модули поддерживают Kotlin/Native, а Chromium использует Kotlin/Wasm. Наборы таргетов сверяй с [платформенной спецификацией](../../../docs/specs/platforms.md).

- Для кода фичи применяй [правила архитектуры фича-модуля](references/feature-architecture.md). Когда нужен образец реализации, открой соответствующий пример ниже.
- При написании кода используй [Kent Beck Style](../kent-beck-style/SKILL.md), при проектировании границ и зависимостей — [Clean Architecture](../clean-architecture/SKILL.md). Для Kotlin, KMP и Compose выбирай профильный навык через [using-chrisbanes-skills](../using-chrisbanes-skills/SKILL.md).
- Для вызова нативного API из Kotlin или экспорта в Swift, Objective-C и C открой [kotlin-native-interop](../kotlin-native-interop/SKILL.md). При медленной компиляции Kotlin/Native или линковке для iOS используй [kotlin-tooling-native-build-performance](../kotlin-tooling-native-build-performance/SKILL.md).
- Перед запуском Gradle или при диагностике сбоя сборки открой [gradle-run](../gradle-run/SKILL.md). Для несовместимости с AGP 9 используй [навык миграции](../kotlin-tooling-agp9-migration/SKILL.md), для конфликтов транзитивных зависимостей и `NoSuchMethodError` в JVM — [dependency-conflict-resolver](https://github.com/JetBrains/skills/blob/main/dependency-conflict-resolver/SKILL.md).
- Реализуй шаги согласованного плана и проверяй их по критериям интента. Для UI проходи цикл по одному компоненту, затем проверяй композицию экрана. [Порядок работы](../../../docs/specs/agent-workflow.md) · [Тестирование](../heartbeat-testing/SKILL.md)
- При работе с PR открой draft с согласованным планом и пустым diff. После каждого проверенного коммита отправь ветку и обнови описание, для коммита с изменениями добавь пункт ревью с проверками. После итоговых проверок переведи PR в Ready for review и передай владельцу ссылку и текущий HEAD. Соблюдай [правила GitHub](../../../.github/AGENTS.md) и [договорённости о ветках и коммитах](../../../AGENTS.md#общие-договорённости).

## Примеры Kotlin

- [Публичный API, сервис, DTO, DAO и DataSource](references/api-data-example.md)
- [Домен, Store и граф DI](references/domain-store-example.md)
- [Компоненты Decompose и экраны Compose](references/ui-example.md)

---
name: heartbeat-development
description: Подключай при разработке в Heartbeat Lab, когда нужно реализовать фичу, изменить Kotlin/KMP-код, Compose UI, интеграцию, схему хранения, платформенную точку входа или сборку.
---

# Разработка

До реализации сверь [тест-кейсы](../heartbeat-testcases/SKILL.md) задачи: они выводятся только из сообщений пользователя. Если из сообщения нельзя вывести кейс, мягко уточни у пользователя. Для изменений UI используй согласованный с оператором [макет и сценарии](../heartbeat-ui-design/SKILL.md). Если UI остаётся прежним, зафиксируй это при оценке влияния задачи.

Найди модуль в [settings.gradle.kts](../../../settings.gradle.kts). Общий код лежит в `src/commonMain`, платформенный — в соответствующем наборе исходников. `shell/` связывает фичи, `navigation/` задаёт контракты и адаптеры, `core/` предоставляет технические сервисы, `di/` — общие определения DI. `storage/database/` объединяет схемы и миграции. Desktop на Windows, macOS и Linux использует JVM и Compose Multiplatform. Общие модули поддерживают Kotlin/Native, а Chromium использует Kotlin/Wasm. Наборы таргетов сверяй с [платформенной спецификацией](../../../docs/specs/platforms.md).

- Для кода фичи применяй [правила архитектуры фича-модуля](references/feature-architecture.md). Когда нужен образец реализации, открой соответствующий пример ниже.
- При написании кода соблюдай [правила репозитория](../../../AGENTS.md) и [архитектуру фича-модуля](references/feature-architecture.md).
- Перед запуском Gradle или при диагностике сбоя сборки проверь [локальную настройку](../../../docs/setup.md) и [правила Gradle](../../../buildSrc/AGENTS.md). Для конфликтов транзитивных зависимостей и `NoSuchMethodError` в JVM используй [dependency-conflict-resolver](https://github.com/JetBrains/skills/blob/main/dependency-conflict-resolver/SKILL.md).
- Реализуй шаги согласованного плана и проверяй их по тест-кейсам. Для UI проходи цикл по одному компоненту, затем проверяй композицию экрана. [Порядок работы](../../../docs/specs/agent-workflow.md) · [Тестирование](../heartbeat-testing/SKILL.md)
- При работе с PR открой draft с согласованным планом и пустым diff. После каждого проверенного коммита отправь ветку и обнови описание, для коммита с изменениями добавь пункт ревью с проверками. После итоговых проверок переведи PR в Ready for review и передай владельцу ссылку и текущий HEAD. Соблюдай [правила GitHub](../../../.github/AGENTS.md) и [договорённости о ветках и коммитах](../../../AGENTS.md#общие-договорённости).

## Примеры Kotlin

- [Публичный API, сервис, DTO, DAO и DataSource](references/api-data-example.md)
- [Домен, Store и граф DI](references/domain-store-example.md)
- [Компоненты Decompose и экраны Compose](references/ui-example.md)

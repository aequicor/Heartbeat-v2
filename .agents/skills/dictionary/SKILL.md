---
name: dictionary
description: Объясняй термины Heartbeat Lab и различай похожие сущности при выборе названий в коде, UI, промптах и тест-кейсах.
---

# Словарь Heartbeat Lab

Уточняй смысл по модулю и действию пользователя. Различай подпись в UI, имя типа и ключ хранения.
Для нового термина укажи источник в коде или тест-кейсах.

## Чат и движки

- **Чат** — [Session в AI Studio](../../../features/ai-studio/impl/src/commonMain/kotlin/io/github/aequicor/heartbeat/features/aistudio/domain/model/Session.kt) с `SessionId`, проектом и заголовком.
- **Сессия движка** — [Session в AI Engine](../../../features/ai-engine/api/src/commonMain/kotlin/io/github/aequicor/heartbeat/features/aiengine/api/session/Session.kt) с `SessionKey` для обмена запросами и событиями.
- **Движок** задаёт подключение и общие настройки. Модель и режим выбираются для конкретного чата.
  [Подготовка сессии](../../../features/ai-studio/impl/src/commonMain/kotlin/io/github/aequicor/heartbeat/features/aistudio/data/datasource/ChatSessionPreparationImpl.kt) · [TC-engines-001 и 002](../../../testcases/engines.md)

## Мастер скилов

- **Скил проекта** — инструкции в `.agents/skills/<имя>/SKILL.md`, которые читает [поиск в чате](../../../features/ai-studio/impl/src/commonMain/kotlin/io/github/aequicor/heartbeat/features/aistudio/data/datasource/PromptReferenceScanner.kt).
  `Hypothesis.files` содержит предлагаемые изменения.
- **Задача** — исходный промпт [Experiment.prompt](../../../features/skill-builder/impl/src/commonMain/kotlin/io/github/aequicor/heartbeat/features/skillbuilder/domain/model/Experiment.kt). **Ожидаемый результат** — цель пользователя (`expected`).
- **Харнесс** включает промпт, AGENTS.md, скилы, хуки, скрипты и настройки.
  [Агент исполнения](../../../features/skill-builder/impl/src/commonMain/kotlin/io/github/aequicor/heartbeat/features/skillbuilder/domain/model/PromptTemplates.kt) выполняет исходный или изменённый промпт.
- **[Гипотеза](../../../features/skill-builder/impl/src/commonMain/kotlin/io/github/aequicor/heartbeat/features/skillbuilder/domain/model/Hypothesis.kt)** — вариант изменения харнесса.
  Каждый **прогон** одной версии даёт отдельный [ExecutionResult](../../../features/skill-builder/impl/src/commonMain/kotlin/io/github/aequicor/heartbeat/features/skillbuilder/domain/model/ExecutionResult.kt).
- **[Критерий](../../../features/skill-builder/impl/src/commonMain/kotlin/io/github/aequicor/heartbeat/features/skillbuilder/domain/model/Criterion.kt)** задаёт свойство и шкалу. Вес влияет на оценку, `gate` задаёт минимальный допустимый уровень.

# Tool call card

> Маршрут: `components/tool-call-card` · Раздел: [Components](README.md) · Статус: **Adapted** · Обновлено: `2026-06-15`

Карточка вызова инструмента в агентском трейле: имя инструмента, цель, статус, аргументы и результат в одном disclosure.

<!-- Сгенерировано из registry/uikit.yaml задачей :uikit_sandbox:generateUiKitDocs. Не редактируйте вручную. -->

## Когда использовать

- Агент вызвал инструмент, и пользователь должен видеть, какой именно, с какими аргументами и с каким результатом.
- Нужно раскрыть детали вызова, не уходя со страницы диалога.
- Статус вызова меняется во времени: выполняется, готово, ошибка, ожидание.

## Когда не использовать

- Для обычного текстового сообщения ассистента: используйте сообщение, а не карточку инструмента.
- Для подтверждения опасного действия: используйте approval card, где есть явные решения.
- Для длинного файла или diff: карточка даёт ссылку или краткий результат, а не весь документ.

## Анатомия и ключевые метрики

**Анатомия**

- Строка статуса: точка тона, заголовок, имя инструмента.
- Подзаголовок: цель вызова или текст ошибки.
- Чип статуса и маркер выбора.
- Шеврон disclosure, если передан onExpandedChange.
- Тело: аргументы/результат, progress, ошибка или пустое сообщение.
- Метаданные: длительность и размер результата.

**Метрики**

- Минимальная высота заголовка: 64 dp (KitMetrics.CardMinHeight).
- Горизонтальный padding: HbSpacing.M; вертикальный: HbSpacing.S.
- Радиус: HbShapes.Medium; граница 1 dp сохраняется и при фокусе.
- Иконки: KitMetrics.IconSmall (18 dp).

## Live preview

- Приложение: `./gradlew :uikit_sandbox:runUiKitSandbox` — маршрут `components/tool-call-card`.
- Состояния и контактный лист: `./gradlew :uikit_sandbox:captureUiKit -Puikit.id=tool-call-card`.
- Артефакты: `uikit_sandbox/build/uikit-capture/` (PNG + `index.html`).
- В приложении live preview переключается вместе с состояниями на этой странице.

## Варианты и состояния

`default` (по умолчанию), `hover`, `press`, `focus`, `selected`, `disabled`, `loading`, `error`, `empty`

## API / параметры

| Сигнатура | Описание |
| --- | --- |
| `ToolCallCard(title: String, tool: String, modifier: Modifier = Modifier, status: ToolCallStatus = Succeeded, …)` | Заголовок, имя инструмента и необязательные target/summary/details/metadata. |
| `status: ToolCallStatus` | Running, Succeeded, Failed или Waiting. Тон и текст статуса берутся из этого значения. |
| `expanded: Boolean, onExpandedChange: ((Boolean) -> Unit)? = null` | Disclosure: null убирает шеврон и действие раскрытия. |
| `selected: Boolean, enabled: Boolean, loading: Boolean, errorMessage: String?, emptyMessage: String?` | Визуальные состояния; error заменяет статус и показывает retry. |
| `onRetry: (() -> Unit)? = null` | Восстановление после ошибки; кнопка появляется только при error и enabled. |
| `interactionSource: MutableInteractionSource, focusRequester: FocusRequester? = null` | Хостинг hover/press и фокуса для детерминированных скриншотов и тестов. |

### Начальные параметры

| Параметр | Тип | Значение |
| --- | --- | --- |
| `expanded` | `toggle` | `true` |
| `tool` | `text` | `"read_file"` |
| `target` | `text` | `"src/main/kotlin/…/AuroraWorkTimeline.kt"` |
| `duration` | `number` | `420` |

## Примеры кода

### Карточка вызова инструмента

```kotlin
var expanded by remember { mutableStateOf(true) }

ToolCallCard(
    title = "Чтение файла",
    tool = "read_file",
    target = "src/main/kotlin/…/AuroraWorkTimeline.kt",
    details = "fun AuroraWorkTimeline(events: List<WorkEvent>) { … }",
    metadata = "420 ms · 3.1 KB",
    expanded = expanded,
    onExpandedChange = { expanded = it },
    onRetry = { store.dispatch(RetryToolCall) },
)
```

## Клавиатура и accessibility

**Клавиатура**

- Enter или Space на заголовке раскрывают и сворачивают карточку.
- Tab переводит фокус на retry в состоянии ошибки.
- Наведение сохраняет клавиатурный фокус на заголовке.

**Accessibility**

- Заголовок — кнопка с действиями expand/collapse; состояние раскрытия объявляется.
- Статус всегда назван текстом, а не только цветом точки.
- selected объявляется через semantics; выбранное состояние дополнительно помечено глифом Check.
- loading объявляется через stateDescription «Выполняется…».

## Motion

- Hover/press: 120 ms, LinearOutSlowInEasing (HbMotions.Default.smallStateChangeMs).
- Раскрытие: fade + expand, 220 ms по умолчанию AnimatedVisibility.
- Reduced motion: переходы и раскрытие без анимации, состояние остаётся видимым.

## Desktop-особенности

- Фокус переходит на заголовок без изменения толщины и цвета рамки.
- Контекстное меню копирования результата принадлежит владельцу трейла.
- Resize: карточка тянется по ширине, длинный target переносится.
- DnD и IME: не участвует; ввод остаётся в composer.

## Источник, лицензия и статус

| Поле | Значение |
| --- | --- |
| id | `tool-call-card` |
| section | `components` |
| status | `adapted` |
| source | affectUI — Tool Call Card (free tier) |
| url | https://www.affectui.com |
| license | MIT (free tier) |
| accessed_at | `2026-06-15` |
| files | `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/ToolCallCard.kt`, `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/KitVisuals.kt`, `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt` |
| tests | `uikit_sandbox/src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/ToolCallCardTest.kt` |
| reference | `references/tool-call-card.md` |

## Известные отклонения

- affectUI — React/Tailwind; код не копировался, перенесены спецификация и поведение, реализация на Compose.
- Нет живого таймера: duration — статичные метаданные, чтобы скриншоты были детерминированными.
- Добавлены interactionSource и focusRequester для тестов и capture; в React-референсе их нет.
- Подписи локализованы на русский; метрики используют Aurora-токены, а не значения Tailwind.

## Changelog

| Дата | Изменение |
| --- | --- |
| `2026-06-15` | Создана карточка, docs-страница, preview и contract-тест. |


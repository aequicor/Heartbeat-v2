# Tree row

> Маршрут: `rows/row-tree` · Раздел: [Rows](README.md) · Статус: **Native** · Обновлено: `2026-06-15`

Строка дерева: выбор и раскрытие — независимые операции, глубина объявляется.

<!-- Сгенерировано из registry/uikit.yaml задачей :uikit_sandbox:generateUiKitDocs. Не редактируйте вручную. -->

## Когда использовать

- Иерархия файлов или разделов.
- Выбор узла не должен менять раскрытие ветки.

## Когда не использовать

- Плоский список: используйте HbListItem.
- Настройки: используйте HbSettingsRow.

## Анатомия и ключевые метрики

**Анатомия**

- Отступ по глубине.
- Шеврон раскрытия у ветки.
- Заголовок и маркер выбора.

**Метрики**

- Минимальная высота: HbSizes.minimumTarget.
- Маркер выбора — постоянная полоса цвета selection.indicator.

## Live preview

- Приложение: `./gradlew :uikit_sandbox:runUiKitSandbox` — маршрут `rows/row-tree`.
- Состояния и контактный лист: `./gradlew :uikit_sandbox:captureUiKit -Puikit.id=row-tree`.
- Артефакты: `uikit_sandbox/build/uikit-capture/` (PNG + `index.html`).
- В приложении live preview переключается вместе с состояниями на этой странице.

## Варианты и состояния

`default` (по умолчанию), `selected`, `expanded`

## API / параметры

| Сигнатура | Описание |
| --- | --- |
| `HbTreeItem(label: String, depth: Int, modifier: Modifier = Modifier, expanded: Boolean = false, onExpandedChange: ((Boolean) -> Unit)? = null, onClick: (() -> Unit)? = null, selected: Boolean = false, …)` | Leaf без onExpandedChange не получает шеврон. |

### Начальные параметры

| Параметр | Тип | Значение |
| --- | --- | --- |
| `depth` | `number` | `0` |
| `selected` | `toggle` | `false` |

## Примеры кода

### Строка дерева

```kotlin
HbTreeItem(
    label = node.name,
    depth = node.depth,
    selected = node.id == state.selectedNodeId,
    expanded = node.id in state.expandedNodes,
    onExpandedChange = { store.dispatch(NodeExpanded(node.id, it)) },
    onClick = { store.dispatch(NodeSelected(node.id)) },
)
```

## Клавиатура и accessibility

**Клавиатура**

- Enter/Space выбирают узел; стрелки принадлежат владельцу дерева.
- Шеврон — отдельная цель раскрытия.

**Accessibility**

- selected объявляется, включая явное false.
- Глубина входит в stateDescription вместе с уровнем.

## Motion

- Собственных переходов нет; reduced motion не меняет поведение.

## Desktop-особенности

- Resize: заголовок переносится, отступ сохраняется.
- Контекстное меню узла принадлежит владельцу.

## Источник, лицензия и статус

| Поле | Значение |
| --- | --- |
| id | `row-tree` |
| section | `rows` |
| status | `native` |
| source | Aurora DS — HbTreeItem |
| url | https://github.com/aequicor/Heartbeat-design/blob/master/design-system.md |
| license | Internal repository (all rights reserved) |
| accessed_at | `2026-06-15` |
| files | `designsystem/compose/components/src/commonMain/kotlin/io/github/aequicor/heartbeat/designsystem/components/HbTreeItem.kt`, `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt` |
| tests | `uikit_sandbox/src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitRowsTest.kt` |
| reference | `references/row-tree.md` |

## Известные отклонения

- Нет встроенной клавиатурной навигации по дереву: её реализует владелец.

## Changelog

| Дата | Изменение |
| --- | --- |
| `2026-06-15` | Добавлена docs-страница и preview строки дерева. |


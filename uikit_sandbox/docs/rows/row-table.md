# Table row

> Маршрут: `rows/row-table` · Раздел: [Rows](README.md) · Статус: **Native** · Обновлено: `2026-06-15`

Строка компактной таблицы с координатами ячеек и одной опциональной строковой акцией.

<!-- Сгенерировано из registry/uikit.yaml задачей :uikit_sandbox:generateUiKitDocs. Не редактируйте вручную. -->

## Когда использовать

- Ограниченный экранный набор строк и колонок.
- Нужны координаты ячеек для скринридера.

## Когда не использовать

- Большой или неограниченный набор: используйте lazy list или пагинацию.
- Простые пары ключ/значение: используйте стековый список.

## Анатомия и ключевые метрики

**Анатомия**

- Заголовок с именами колонок.
- Разделитель.
- Строки с CollectionItemInfo на каждой ячейке.

**Метрики**

- Колонки имеют ограниченную ширину; таблица прокручивается горизонтально.
- Кликабельная строка держит минимальную цель плотности.

## Live preview

- Приложение: `./gradlew :uikit_sandbox:runUiKitSandbox` — маршрут `rows/row-table`.
- Состояния и контактный лист: `./gradlew :uikit_sandbox:captureUiKit -Puikit.id=row-table`.
- Артефакты: `uikit_sandbox/build/uikit-capture/` (PNG + `index.html`).
- В приложении live preview переключается вместе с состояниями на этой странице.

## Варианты и состояния

`default` (по умолчанию)

## API / параметры

| Сигнатура | Описание |
| --- | --- |
| `HbTable(columns: List<String>, rows: List<List<String>>, modifier: Modifier = Modifier, onRowClick: ((Int) -> Unit)? = null)` | Таблица без ленивого источника: строки компонуются сразу. |

### Начальные параметры

| Параметр | Тип | Значение |
| --- | --- | --- |
| `columns` | `number` | `3` |

## Примеры кода

### Таблица файлов

```kotlin
HbTable(
    columns = listOf("Файл", "Статус", "Время"),
    rows = state.files.map { listOf(it.name, it.status, it.changedAt) },
    onRowClick = { index -> openFile(state.files[index]) },
)
```

## Клавиатура и accessibility

**Клавиатура**

- Tab достигает строковой акции; Enter/Space активируют её.

**Accessibility**

- Каждая ячейка сохраняет CollectionItemInfo; заголовок остаётся заголовком.
- Без onRowClick строка не объявляет действие.

## Motion

- Собственных переходов нет; фокусное кольцо появляется без анимации.

## Desktop-особенности

- Resize: горизонтальная прокрутка вместо сжатия ячеек.
- Hover не является действием; строка активируется кликом или клавиатурой.

## Источник, лицензия и статус

| Поле | Значение |
| --- | --- |
| id | `row-table` |
| section | `rows` |
| status | `native` |
| source | Aurora DS — HbTable |
| url | https://github.com/aequicor/Heartbeat-design/blob/master/design-system.md |
| license | Internal repository (all rights reserved) |
| accessed_at | `2026-06-15` |
| files | `designsystem/compose/components/src/commonMain/kotlin/io/github/aequicor/heartbeat/designsystem/components/HbTable.kt`, `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt` |
| tests | `uikit_sandbox/src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitRowsTest.kt` |
| reference | `references/row-table.md` |

## Известные отклонения

- Нет selected/disabled состояния строки: статус выражается ячейкой, а не фоном.
- Нет сортировки, ресайза колонок и sticky-заголовка.

## Changelog

| Дата | Изменение |
| --- | --- |
| `2026-06-15` | Добавлена docs-страница и preview таблицы. |


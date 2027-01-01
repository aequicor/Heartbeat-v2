# Command palette

> Маршрут: `components/command-palette` · Раздел: [Components](README.md) · Статус: **Adapted** · Обновлено: `2026-06-15`

Палитра команд и @файлов: поиск, активная строка, клавиатурная навигация и явные loading/error/empty.

<!-- Сгенерировано из registry/uikit.yaml задачей :uikit_sandbox:generateUiKitDocs. Не редактируйте вручную. -->

## Когда использовать

- Пользователь вызывает действие или файл с клавиатуры.
- Нужен единый вход в команды, @файлы и инструменты.
- Активная строка должна быть видна и управляться стрелками.

## Когда не использовать

- Для выбора значения в форме: используйте select или combobox.
- Для длинного дерева файлов: используйте tree view.
- Для настроек: используйте settings rows.

## Анатомия и ключевые метрики

**Анатомия**

- HbSearchField с label и clear action.
- Список строк: заголовок, подзаголовок, группа, shortcut, маркер выбора.
- Футер с подсказками клавиш.

**Метрики**

- Максимальная ширина: 720 dp (KitMetrics.CommandPaletteWidth).
- Максимальная высота: 440 dp (KitMetrics.CommandPaletteMaxHeight).
- Список прокручивается; футер остаётся видимым.

## Live preview

- Приложение: `./gradlew :uikit_sandbox:runUiKitSandbox` — маршрут `components/command-palette`.
- Состояния и контактный лист: `./gradlew :uikit_sandbox:captureUiKit -Puikit.id=command-palette`.
- Артефакты: `uikit_sandbox/build/uikit-capture/` (PNG + `index.html`).
- В приложении live preview переключается вместе с состояниями на этой странице.

## Варианты и состояния

`default` (по умолчанию), `hover`, `press`, `focus`, `selected`, `disabled`, `loading`, `error`, `empty`

## API / параметры

| Сигнатура | Описание |
| --- | --- |
| `CommandPalette(query: String, onQueryChange: (String) -> Unit, items: List<CommandPaletteItem>, …)` | Контролируемые query и items; палитра не фильтрует данные сама. |
| `selectedIndex: Int, onSelectedIndexChange: (Int) -> Unit, onRun: (CommandPaletteItem) -> Unit` | Активная строка и запуск; Escape вызывает onDismiss. |
| `loading/errorMessage/emptyMessage/onDismiss` | Состояния результата и закрытия. |
| `interactionSource/focusRequester` | Детерминированные hover/press/focus для capture. |

### Начальные параметры

| Параметр | Тип | Значение |
| --- | --- | --- |
| `query` | `text` | `"rea"` |
| `selectedIndex` | `number` | `0` |
| `maxRows` | `number` | `8` |

## Примеры кода

### Палитра команд

```kotlin
CommandPalette(
    query = state.query,
    onQueryChange = { store.dispatch(QueryChanged(it)) },
    items = state.commands,
    selectedIndex = state.selectedIndex,
    onSelectedIndexChange = { store.dispatch(ActiveCommandChanged(it)) },
    onRun = { store.dispatch(RunCommand(it.id)) },
    onDismiss = { store.dispatch(ClosePalette) },
)
```

## Клавиатура и accessibility

**Клавиатура**

- ↑/↓ перемещают активную строку по кругу.
- Enter запускает только видимую активную строку. При загрузке, ошибке и пустой выдаче запуск недоступен.
- Escape вызывает onDismiss даже при пустой выдаче, загрузке или ошибке.
- Ввод остаётся в поле поиска; палитра не перехватывает символы.

**Accessibility**

- Активная строка объявляется selected и помечена глифом Check.
- Группа и выбор входят в stateDescription строки.
- Ошибка и пустое состояние названы текстом.

## Motion

- Hover фона: 120 ms; reduced motion — мгновенно.
- Появление палитры принадлежит оверлею владельца; сама палитра не анимирует размер.

## Desktop-особенности

- Владелец может запросить фокус в поиске через focusRequester. Рамка остаётся обычной.
- Клавиатура работает без мыши; колесо прокручивает список.
- IME: composition принадлежит HbTextField; палитра не вызывает onRun во время композиции.
- Resize: ширина ограничена 720 dp, список прокручивается.

## Источник, лицензия и статус

| Поле | Значение |
| --- | --- |
| id | `command-palette` |
| section | `components` |
| status | `adapted` |
| source | BoardUI — Command Palette (free tier) |
| url | https://www.boardui.com |
| license | MIT (free tier) |
| accessed_at | `2026-06-15` |
| files | `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/CommandPalette.kt`, `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt` |
| tests | `uikit_sandbox/src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/CommandPaletteTest.kt` |
| reference | `references/command-palette.md` |

## Известные отклонения

- BoardUI — React/Tailwind; код не копировался, перенесены структура и клавиатурная модель.
- Нет нечёткого скоринга и истории: фильтрация и ранжирование принадлежат владельцу.
- Нет группировки со sticky-заголовками: группа показывается чипом строки.
- Нет multi-select и drag-and-drop файлов.

## Changelog

| Дата | Изменение |
| --- | --- |
| `2026-06-15` | Создана палитра, docs-страница и тест клавиатурной навигации. |


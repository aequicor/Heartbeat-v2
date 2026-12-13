# List row

> Маршрут: `rows/row-list` · Раздел: [Rows](README.md) · Статус: **Native** · Обновлено: `2026-06-15`

Строка списка с одним основным действием и явными вторичными контролами.

<!-- Сгенерировано из registry/uikit.yaml задачей :uikit_sandbox:generateUiKitDocs. Не редактируйте вручную. -->

## Когда использовать

- Строка списка с одним основным переходом.
- Нужны вторичные действия, не вызывающие основной переход.

## Когда не использовать

- Для настройки: используйте HbSettingsRow.
- Для выбора одного значения: используйте select/radio.

## Анатомия и ключевые метрики

**Анатомия**

- Ведущая иконка или аватар.
- Колонка заголовка и метаданных.
- Trailing-контролы.

**Метрики**

- Минимальная высота: HbSizes.settingsRowHeight.
- Padding контента: HbSpacing.S по горизонтали.

## Live preview

- Приложение: `./gradlew :uikit_sandbox:runUiKitSandbox` — маршрут `rows/row-list`.
- Состояния и контактный лист: `./gradlew :uikit_sandbox:captureUiKit -Puikit.id=row-list`.
- Артефакты: `uikit_sandbox/build/uikit-capture/` (PNG + `index.html`).
- В приложении live preview переключается вместе с состояниями на этой странице.

## Варианты и состояния

`default` (по умолчанию), `disabled`

## API / параметры

| Сигнатура | Описание |
| --- | --- |
| `HbListItem(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, trailing: @Composable RowScope.() -> Unit = {}, content: @Composable RowScope.() -> Unit)` | Кликабельная область покрывает контент, вторичные контролы остаются соседями. |

### Начальные параметры

| Параметр | Тип | Значение |
| --- | --- | --- |
| `title` | `text` | `"components"` |
| `enabled` | `toggle` | `true` |

## Примеры кода

### Строка списка

```kotlin
HbListItem(
    onClick = { navigateToWorkspace(item.id) },
    trailing = {
        HbIconButton(contentDescription = "Свойства файла", onClick = { openProperties(item) }) {
            HbIcon(glyph = HbIconGlyph.More)
        }
    },
) {
    HbIcon(glyph = HbIconGlyph.FolderOpen)
    HbText(item.name, style = HbTypography.Label)
}
```

## Клавиатура и accessibility

**Клавиатура**

- Enter/Space активируют строку; Tab достигает trailing-контролов.

**Accessibility**

- Строка — кнопка; вторичные контролы имеют собственные имена.
- disabled блокирует основное действие.

## Motion

- Hover/press обеспечивает clickable indication; строка не добавляет своих переходов.

## Desktop-особенности

- Resize: заголовок усекается или переносится по правилам владельца.
- Hover-revealed действия должны появляться и на фокусе.

## Источник, лицензия и статус

| Поле | Значение |
| --- | --- |
| id | `row-list` |
| section | `rows` |
| status | `native` |
| source | Aurora DS — HbListItem |
| url | https://github.com/aequicor/Heartbeat-design/blob/master/design-system.md |
| license | Internal repository (all rights reserved) |
| accessed_at | `2026-06-15` |
| files | `designsystem/compose/components/src/commonMain/kotlin/io/github/aequicor/heartbeat/designsystem/components/HbListItem.kt`, `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt` |
| tests | `uikit_sandbox/src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitRowsTest.kt` |
| reference | `references/row-list.md` |

## Известные отклонения

- Hover-действия не реализованы в компоненте: владелец показывает их по своему правилу.

## Changelog

| Дата | Изменение |
| --- | --- |
| `2026-06-15` | Добавлена docs-страница и preview строки списка. |


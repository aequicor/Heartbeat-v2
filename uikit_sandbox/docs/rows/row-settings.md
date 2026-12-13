# Settings row

> Маршрут: `rows/row-settings` · Раздел: [Rows](README.md) · Статус: **Native** · Обновлено: `2026-06-15`

Строка настройки: заголовок, пояснение и контрол, который получает имя строки.

<!-- Сгенерировано из registry/uikit.yaml задачей :uikit_sandbox:generateUiKitDocs. Не редактируйте вручную. -->

## Когда использовать

- Настройка с немедленным или отложенным эффектом, у которой есть контрол.
- Нужно связать видимый заголовок с доступным именем контрола.

## Когда не использовать

- Для строки списка без настройки: используйте HbListItem.
- Для иерархии: используйте HbTreeItem.

## Анатомия и ключевые метрики

**Анатомия**

- Колонка заголовка и пояснения.
- Контрол справа; вся строка может быть дополнительной целью клика.

**Метрики**

- Минимальная высота: HbSizes.settingsRowHeight.
- Padding: HbSpacing.M по горизонтали, HbSpacing.Xs по вертикали.

## Live preview

- Приложение: `./gradlew :uikit_sandbox:runUiKitSandbox` — маршрут `rows/row-settings`.
- Состояния и контактный лист: `./gradlew :uikit_sandbox:captureUiKit -Puikit.id=row-settings`.
- Артефакты: `uikit_sandbox/build/uikit-capture/` (PNG + `index.html`).
- В приложении live preview переключается вместе с состояниями на этой странице.

## Варианты и состояния

`default` (по умолчанию), `focus`, `disabled`

## API / параметры

| Сигнатура | Описание |
| --- | --- |
| `HbSettingsRow(title: String, modifier: Modifier = Modifier, description: String? = null, enabled: Boolean = true, onClick: (() -> Unit)? = null, control: @Composable (Modifier) -> Unit = {})` | Заголовок и контрол; control получает модификатор с именем строки. |
| `control: @Composable (Modifier) -> Unit` | Владелец применяет модификатор к самому интерактивному контролу. |

### Начальные параметры

| Параметр | Тип | Значение |
| --- | --- | --- |
| `title` | `text` | `"Автозапуск"` |
| `enabled` | `toggle` | `true` |

## Примеры кода

### Строка настройки

```kotlin
HbSettingsRow(
    title = "Автозапуск",
    description = "Запускать Heartbeat при входе в систему",
    control = { controlModifier ->
        HbSwitch(
            label = "",
            checked = state.autostart,
            onCheckedChange = { store.dispatch(AutostartChanged(it)) },
            modifier = controlModifier,
        )
    },
)
```

## Клавиатура и accessibility

**Клавиатура**

- Tab достигает контрола; Space/Enter меняют его состояние по правилам контрола.
- onClick делает строку дополнительной целью, но не отнимает клик у контрола.

**Accessibility**

- Заголовок передаётся контролу как contentDescription.
- disabled ослабляет текст, но не прячет пояснение.

## Motion

- Движение принадлежит контролу; строка не добавляет собственных переходов.

## Desktop-особенности

- Resize: длинный заголовок переносится, контрол сохраняет минимальную цель.
- Hover строки не обязателен; hover контрола остаётся видимым.

## Источник, лицензия и статус

| Поле | Значение |
| --- | --- |
| id | `row-settings` |
| section | `rows` |
| status | `native` |
| source | Aurora DS — HbSettingsRow |
| url | https://github.com/aequicor/Heartbeat-design/blob/master/design-system.md |
| license | Internal repository (all rights reserved) |
| accessed_at | `2026-06-15` |
| files | `designsystem/compose/components/src/commonMain/kotlin/io/github/aequicor/heartbeat/designsystem/components/HbSettingsRow.kt`, `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt` |
| tests | `uikit_sandbox/src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitRowsTest.kt` |
| reference | `references/row-settings.md` |

## Известные отклонения

- Нет hover-фона всей строки: это соответствует Aurora и не мешает контролу.

## Changelog

| Дата | Изменение |
| --- | --- |
| `2026-06-15` | Добавлена docs-страница и preview строки настройки. |


# Terminal icon

> Маршрут: `icons/icon-terminal` · Раздел: [Icons](README.md) · Статус: **Ported** · Обновлено: `2026-06-15`

Семантический глиф терминала и команд; ассет — Tabler/Lucide.

<!-- Сгенерировано из registry/uikit.yaml задачей :uikit_sandbox:generateUiKitDocs. Не редактируйте вручную. -->

## Когда использовать

- Команды, shell, инструменты разработчика.

## Когда не использовать

- Для чата: используйте Message.

## Анатомия и ключевые метрики

**Анатомия**

- Окно терминала с prompt-строкой.
- Один цвет, outline.

**Метрики**

- Размеры: 18/24/32 dp по роли.

## Live preview

- Приложение: `./gradlew :uikit_sandbox:runUiKitSandbox` — маршрут `icons/icon-terminal`.
- Состояния и контактный лист: `./gradlew :uikit_sandbox:captureUiKit -Puikit.id=icon-terminal`.
- Артефакты: `uikit_sandbox/build/uikit-capture/` (PNG + `index.html`).
- В приложении live preview переключается вместе с состояниями на этой странице.

## Варианты и состояния

`default` (по умолчанию), `muted`, `disabled`, `selected`

## API / параметры

| Сигнатура | Описание |
| --- | --- |
| `HbIcon(glyph = HbIconGlyph.Terminal, size = …, tint = …)` | Тот же контракт, что у остальных глифов. |

### Начальные параметры

| Параметр | Тип | Значение |
| --- | --- | --- |
| `glyph` | `choice` | `Terminal` |
| `size` | `number` | `18` |

## Примеры кода

### Иконка терминала

```kotlin
HbIcon(
    glyph = HbIconGlyph.Terminal,
    size = 18.dp,
    tint = HbTheme.colors.text.secondary,
)
```

## Клавиатура и accessibility

**Клавиатура**

- Глиф не фокусируется.

**Accessibility**

- Имя действия передаёт контрол.

## Motion

- Статичен.

## Desktop-особенности

- Tint из темы; платформенные различия отсутствуют.

## Источник, лицензия и статус

| Поле | Значение |
| --- | --- |
| id | `icon-terminal` |
| section | `icons` |
| status | `ported` |
| source | Tabler Icons 3.35.0 (outline) |
| url | https://tabler.io/icons |
| license | MIT |
| accessed_at | `2026-06-15` |
| files | `designsystem/compose/resources/src/commonMain/composeResources/drawable/ic_terminal.xml`, `designsystem/compose/components/src/commonMain/kotlin/io/github/aequicor/heartbeat/designsystem/components/HbIcon.kt`, `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt` |
| tests | `uikit_sandbox/src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitIconsTest.kt` |
| reference | `references/icon-terminal.md` |

## Известные отклонения

- Вендоренная версия 3.35.0.

## Changelog

| Дата | Изменение |
| --- | --- |
| `2026-06-15` | Добавлена docs-страница и проверка рендера. |


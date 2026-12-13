# Search icon

> Маршрут: `icons/icon-search` · Раздел: [Icons](README.md) · Статус: **Ported** · Обновлено: `2026-06-15`

Семантический глиф поиска; ассет — Tabler/Lucide, размер и цвет задаёт HbIcon.

<!-- Сгенерировано из registry/uikit.yaml задачей :uikit_sandbox:generateUiKitDocs. Не редактируйте вручную. -->

## Когда использовать

- Поиск или фильтр; рядом всегда есть текстовая подпись или accessible name.

## Когда не использовать

- Как единственная подпись действия без accessible name.
- Для брендового логотипа: используйте ресурс логотипа.

## Анатомия и ключевые метрики

**Анатомия**

- Квадратный viewport 24×24, stroke 2, rounded caps.
- Один цвет; заливка отсутствует.

**Метрики**

- Размеры в ките: 18 dp в контроле, 24 dp на touch, 32 dp для крупного акцента.
- Толщина штриха — часть ассета, не масштабируется отдельно.

## Live preview

- Приложение: `./gradlew :uikit_sandbox:runUiKitSandbox` — маршрут `icons/icon-search`.
- Состояния и контактный лист: `./gradlew :uikit_sandbox:captureUiKit -Puikit.id=icon-search`.
- Артефакты: `uikit_sandbox/build/uikit-capture/` (PNG + `index.html`).
- В приложении live preview переключается вместе с состояниями на этой странице.

## Варианты и состояния

`default` (по умолчанию), `muted`, `disabled`, `selected`

## API / параметры

| Сигнатура | Описание |
| --- | --- |
| `HbIcon(glyph: HbIconGlyph, modifier: Modifier = Modifier, tint: Color = text.secondary, size: Dp = HbSizes.iconSize)` | Глиф выбирается семантическим id; ассет не упоминается в UI. |

### Начальные параметры

| Параметр | Тип | Значение |
| --- | --- | --- |
| `glyph` | `choice` | `Search` |
| `size` | `number` | `18` |

## Примеры кода

### Иконка поиска

```kotlin
HbIconButton(
    contentDescription = "Найти файл",
    onClick = { focusSearch() },
) {
    HbIcon(glyph = HbIconGlyph.Search, tint = HbTheme.colors.text.secondary)
}
```

## Клавиатура и accessibility

**Клавиатура**

- Сам глиф не фокусируется; действие фокусируется на кнопке.

**Accessibility**

- contentDescription у HbIcon всегда null; имя даёт контрол-владелец.

## Motion

- Глиф статичен; смена иконки анимируется владельцем, если нужна.

## Desktop-особенности

- Tint следует теме; размер не зависит от платформы.

## Источник, лицензия и статус

| Поле | Значение |
| --- | --- |
| id | `icon-search` |
| section | `icons` |
| status | `ported` |
| source | Tabler Icons 3.35.0 (outline) |
| url | https://tabler.io/icons |
| license | MIT |
| accessed_at | `2026-06-15` |
| files | `designsystem/compose/resources/src/commonMain/composeResources/drawable/ic_search.xml`, `designsystem/compose/components/src/commonMain/kotlin/io/github/aequicor/heartbeat/designsystem/components/HbIcon.kt`, `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt` |
| tests | `uikit_sandbox/src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitIconsTest.kt` |
| reference | `references/icon-search.md` |

## Известные отклонения

- Вендоренная версия 3.35.0, не 3.58.0: обновление требует проверки всего набора.

## Changelog

| Дата | Изменение |
| --- | --- |
| `2026-06-15` | Добавлена docs-страница и проверка рендера глифа. |


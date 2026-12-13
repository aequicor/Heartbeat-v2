# String bundle

> Маршрут: `resources/resource-string-bundle` · Раздел: [Resources](README.md) · Статус: **Native** · Обновлено: `2026-06-15`

Общие строки кита (занятость, раскрытие, пустой список) с русской и английской локалями.

<!-- Сгенерировано из registry/uikit.yaml задачей :uikit_sandbox:generateUiKitDocs. Не редактируйте вручную. -->

## Когда использовать

- Общие подписи кита, которые не принадлежат фиче.

## Когда не использовать

- Продуктовые формулировки фичи: они живут в ресурсах фичи.

## Анатомия и ключевые метрики

**Анатомия**

- values/strings.xml — русский.
- values-en/strings.xml — английский.

**Метрики**

- Ключи: hb_busy, hb_no_options, hb_expand, hb_collapse, hb_tree_level.

## Live preview

- Приложение: `./gradlew :uikit_sandbox:runUiKitSandbox` — маршрут `resources/resource-string-bundle`.
- Состояния и контактный лист: `./gradlew :uikit_sandbox:captureUiKit -Puikit.id=resource-string-bundle`.
- Артефакты: `uikit_sandbox/build/uikit-capture/` (PNG + `index.html`).
- В приложении live preview переключается вместе с состояниями на этой странице.

## Варианты и состояния

`default` (по умолчанию)

## API / параметры

| Сигнатура | Описание |
| --- | --- |
| `stringResource(Res.string.hb_busy)` | Строки читаются через ресурсный API; ключи не дублируются в composable. |

### Начальные параметры

| Параметр | Тип | Значение |
| --- | --- | --- |
| `locale` | `choice` | `ru` |

## Примеры кода

### Строки кита

```kotlin
HbText(stringResource(Res.string.hb_busy))

// Для stateDescription дерева: уровень форматируется ресурсом, а не склейкой строк.
HbTreeItem(
    label = node.name,
    depth = node.depth,
    stateDescription = stringResource(Res.string.hb_tree_level, node.depth),
)
```

## Клавиатура и accessibility

**Клавиатура**

- Не применимо.

**Accessibility**

- hb_tree_level форматирует уровень дерева для stateDescription.

## Motion

- Не применимо.

## Desktop-особенности

- Локаль выбирается Compose Resources по языку хоста.

## Источник, лицензия и статус

| Поле | Значение |
| --- | --- |
| id | `resource-string-bundle` |
| section | `resources` |
| status | `native` |
| source | Aurora DS — composeResources strings |
| url | https://github.com/aequicor/Heartbeat-design/blob/master/design-system.md |
| license | Internal repository (all rights reserved) |
| accessed_at | `2026-06-15` |
| files | `designsystem/compose/resources/src/commonMain/composeResources/values/strings.xml`, `designsystem/compose/resources/src/commonMain/composeResources/values-en/strings.xml`, `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt` |
| tests | `uikit_sandbox/src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitResourcesTest.kt` |
| reference | `references/resource-string-bundle.md` |

## Известные отклонения

- Набор строк минимален; строки фич не переносятся в кит.

## Changelog

| Дата | Изменение |
| --- | --- |
| `2026-06-15` | Добавлена docs-страница и проверка обеих локалей. |


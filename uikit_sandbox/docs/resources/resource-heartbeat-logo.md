# Heartbeat logo

> Маршрут: `resources/resource-heartbeat-logo` · Раздел: [Resources](README.md) · Статус: **Native** · Обновлено: `2026-06-15`

Растровый логотип Heartbeat Lab в composeResources; внутренний ассет.

<!-- Сгенерировано из registry/uikit.yaml задачей :uikit_sandbox:generateUiKitDocs. Не редактируйте вручную. -->

## Когда использовать

- Шапка, about, пустой экран входа.

## Когда не использовать

- Как иконка действия или декоративный фон.

## Анатомия и ключевые метрики

**Анатомия**

- Горизонтальный логотип с маркой.
- Отдельная квадратная марка для компактных мест.

**Метрики**

- Превью: 200×72 dp (KitMetrics.LogoWidth/LogoHeight).
- Не растягивать непропорционально; использовать ContentScale.Fit.

## Live preview

- Приложение: `./gradlew :uikit_sandbox:runUiKitSandbox` — маршрут `resources/resource-heartbeat-logo`.
- Состояния и контактный лист: `./gradlew :uikit_sandbox:captureUiKit -Puikit.id=resource-heartbeat-logo`.
- Артефакты: `uikit_sandbox/build/uikit-capture/` (PNG + `index.html`).
- В приложении live preview переключается вместе с состояниями на этой странице.

## Варианты и состояния

`default` (по умолчанию)

## API / параметры

| Сигнатура | Описание |
| --- | --- |
| `painterResource(Res.drawable.heartbeat_lab_logo)` | Логотип не перекрашивается темой; contentDescription задаёт владелец. |

### Начальные параметры

| Параметр | Тип | Значение |
| --- | --- | --- |
| `width` | `number` | `200` |

## Примеры кода

### Логотип

```kotlin
Image(
    painter = painterResource(Res.drawable.heartbeat_lab_logo),
    contentDescription = "Heartbeat Lab",
    contentScale = ContentScale.Fit,
    modifier = Modifier.width(200.dp).height(72.dp),
)
```

## Клавиатура и accessibility

**Клавиатура**

- Не фокусируется.

**Accessibility**

- contentDescription «Heartbeat Lab»; в декоративном контексте — null.

## Motion

- Статичен.

## Desktop-особенности

- Плотности xxxhdpi/hdpi включены для Android; desktop использует базовый PNG.

## Источник, лицензия и статус

| Поле | Значение |
| --- | --- |
| id | `resource-heartbeat-logo` |
| section | `resources` |
| status | `native` |
| source | Heartbeat Lab brand asset |
| url | https://github.com/aequicor/Heartbeat-design |
| license | Internal repository (all rights reserved) |
| accessed_at | `2026-06-15` |
| files | `designsystem/compose/resources/src/commonMain/composeResources/drawable/heartbeat_lab_logo.png`, `designsystem/compose/resources/src/commonMain/composeResources/drawable/heartbeat_lab_mark.png`, `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt` |
| tests | `uikit_sandbox/src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitResourcesTest.kt` |
| reference | `references/resource-heartbeat-logo.md` |

## Известные отклонения

- Логотип не является SVG; при масштабировании выше исходного возможна мягкость.

## Changelog

| Дата | Изменение |
| --- | --- |
| `2026-06-15` | Добавлена docs-страница и preview логотипа. |


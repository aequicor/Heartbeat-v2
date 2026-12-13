# Empty workspace illustration

> Маршрут: `illustrations/illustration-empty-workspace` · Раздел: [Illustrations](README.md) · Статус: **Native** · Обновлено: `2026-06-15`

Векторная иллюстрация пустой рабочей области: окно, сайдбар и орбита пустого контента.

<!-- Сгенерировано из registry/uikit.yaml задачей :uikit_sandbox:generateUiKitDocs. Не редактируйте вручную. -->

## Когда использовать

- Пустой workspace без проектов или файлов.
- Нужно сохранить спокойный тон и не изображать ошибку.

## Когда не использовать

- Для ошибки загрузки: используйте статус ошибки и текст восстановления.
- Для загрузки: используйте progress.

## Анатомия и ключевые метрики

**Анатомия**

- Рамка окна и разделитель сайдбара.
- Три строки навигации.
- Орбита с узлами в контентной области.

**Метрики**

- Базовый размер: 220 dp (KitMetrics.IllustrationSize); масштабируется через modifier.
- Штрих: 3 dp (KitMetrics.IllustrationStroke).

## Live preview

- Приложение: `./gradlew :uikit_sandbox:runUiKitSandbox` — маршрут `illustrations/illustration-empty-workspace`.
- Состояния и контактный лист: `./gradlew :uikit_sandbox:captureUiKit -Puikit.id=illustration-empty-workspace`.
- Артефакты: `uikit_sandbox/build/uikit-capture/` (PNG + `index.html`).
- В приложении live preview переключается вместе с состояниями на этой странице.

## Варианты и состояния

`default` (по умолчанию)

## API / параметры

| Сигнатура | Описание |
| --- | --- |
| `EmptyWorkspaceIllustration(modifier: Modifier = Modifier, contentDescription: String? = null)` | Декоративна по умолчанию; описание передаётся только при самостоятельном смысле. |

### Начальные параметры

| Параметр | Тип | Значение |
| --- | --- | --- |
| `contentDescription` | `text` | `""` |

## Примеры кода

### Пустая рабочая область

```kotlin
Column(horizontalAlignment = Alignment.CenterHorizontally) {
    EmptyWorkspaceIllustration()
    HbText("Пока нет проектов", style = HbTypography.Title)
    HbText("Создайте первый проект или откройте папку.", style = HbTypography.Detail)
}
```

## Клавиатура и accessibility

**Клавиатура**

- Иллюстрация не фокусируется.

**Accessibility**

- Декоративна, если соседний текст объясняет состояние.
- При contentDescription описание не дублирует заголовок.

## Motion

- Статична; reduced motion не меняет её.

## Desktop-особенности

- Векторная отрисовка, резкая при любом масштабе окна.

## Источник, лицензия и статус

| Поле | Значение |
| --- | --- |
| id | `illustration-empty-workspace` |
| section | `illustrations` |
| status | `native` |
| source | Aurora DS — native Compose illustration |
| url | https://github.com/aequicor/Heartbeat-design/blob/master/design-system.md |
| license | Internal repository (all rights reserved) |
| accessed_at | `2026-06-15` |
| files | `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/Illustrations.kt`, `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt` |
| tests | `uikit_sandbox/src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitIllustrationsTest.kt` |
| reference | `references/illustration-empty-workspace.md` |

## Известные отклонения

- Нет растрового ассета и Lottie: только Compose Canvas.

## Changelog

| Дата | Изменение |
| --- | --- |
| `2026-06-15` | Создана иллюстрация и тест рендера. |


# Golos Text font

> Маршрут: `resources/resource-golos-text` · Раздел: [Resources](README.md) · Статус: **Ported** · Обновлено: `2026-06-15`

Основной шрифт интерфейса: TTF в composeResources, лицензия SIL OFL 1.1.

<!-- Сгенерировано из registry/uikit.yaml задачей :uikit_sandbox:generateUiKitDocs. Не редактируйте вручную. -->

## Когда использовать

- Основной текст интерфейса и заголовки.

## Когда не использовать

- Для кода: используйте codeFontFamily (Monospace).

## Анатомия и ключевые метрики

**Анатомия**

- TTF с кириллицей и латиницей.
- OFL-текст рядом с ассетом.

**Метрики**

- Файл golos_text.ttf; размер задаётся типографикой HbTypography, не шрифтом.

## Live preview

- Приложение: `./gradlew :uikit_sandbox:runUiKitSandbox` — маршрут `resources/resource-golos-text`.
- Состояния и контактный лист: `./gradlew :uikit_sandbox:captureUiKit -Puikit.id=resource-golos-text`.
- Артефакты: `uikit_sandbox/build/uikit-capture/` (PNG + `index.html`).
- В приложении live preview переключается вместе с состояниями на этой странице.

## Варианты и состояния

`default` (по умолчанию)

## API / параметры

| Сигнатура | Описание |
| --- | --- |
| `FontFamily(Font(Res.font.golos_text))` | Шрифт подключается через общий ресурсный контракт, а не по пути к файлу. |

### Начальные параметры

| Параметр | Тип | Значение |
| --- | --- | --- |
| `weight` | `choice` | `Regular` |

## Примеры кода

### Шрифт Golos Text

```kotlin
val golos = FontFamily(Font(Res.font.golos_text))

HbText(
    text = "Интерфейс агентской студии",
    style = HbTypography.Body.copy(fontFamily = golos),
)
```

## Клавиатура и accessibility

**Клавиатура**

- Не применимо.

**Accessibility**

- Не уменьшайте межстрочный интервал ниже токена: кириллица и диакритика требуют запаса.

## Motion

- Не применимо.

## Desktop-особенности

- Шрифт встроен в приложение и не зависит от системного.

## Источник, лицензия и статус

| Поле | Значение |
| --- | --- |
| id | `resource-golos-text` |
| section | `resources` |
| status | `ported` |
| source | Golos Text |
| url | https://fonts.google.com/specimen/Golos+Text |
| license | SIL Open Font License 1.1 |
| accessed_at | `2026-06-15` |
| files | `designsystem/compose/resources/src/commonMain/composeResources/font/golos_text.ttf`, `designsystem/compose/resources/src/commonMain/composeResources/files/golos-text-ofl.txt`, `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt` |
| tests | `uikit_sandbox/src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitResourcesTest.kt` |
| reference | `references/resource-golos-text.md` |

## Известные отклонения

- В ките нет курсива и отдельного SemiBold-файла: вес синтезируется? Нет — используется Medium токенами.

## Changelog

| Дата | Изменение |
| --- | --- |
| `2026-06-15` | Добавлена docs-страница ресурса и OFL-проверка. |


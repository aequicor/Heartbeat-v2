# Shield alert icon

> Маршрут: `icons/icon-shield` · Раздел: [Icons](README.md) · Статус: **Ported** · Обновлено: `2026-06-15`

Глиф риска и разрешений; используется в approval card и предупреждениях.

<!-- Сгенерировано из registry/uikit.yaml задачей :uikit_sandbox:generateUiKitDocs. Не редактируйте вручную. -->

## Когда использовать

- Риск, разрешение, предупреждение безопасности.

## Когда не использовать

- Для успеха: используйте Check или Success tone.

## Анатомия и ключевые метрики

**Анатомия**

- Щит и восклицательный знак.
- Outline, один цвет.

**Метрики**

- Размеры: 18/24/32 dp.

## Live preview

- Приложение: `./gradlew :uikit_sandbox:runUiKitSandbox` — маршрут `icons/icon-shield`.
- Состояния и контактный лист: `./gradlew :uikit_sandbox:captureUiKit -Puikit.id=icon-shield`.
- Артефакты: `uikit_sandbox/build/uikit-capture/` (PNG + `index.html`).
- В приложении live preview переключается вместе с состояниями на этой странице.

## Варианты и состояния

`default` (по умолчанию), `muted`, `disabled`, `selected`

## API / параметры

| Сигнатура | Описание |
| --- | --- |
| `HbIcon(glyph = HbIconGlyph.ShieldAlert, size = …, tint = …)` | Семантический id; ассет Lucide подключён через общий HbIcon. |

### Начальные параметры

| Параметр | Тип | Значение |
| --- | --- | --- |
| `glyph` | `choice` | `ShieldAlert` |
| `size` | `number` | `18` |

## Примеры кода

### Иконка риска

```kotlin
HbIcon(
    glyph = HbIconGlyph.ShieldAlert,
    size = 20.dp,
    tint = HbTheme.colors.status.warning.foreground,
)
```

## Клавиатура и accessibility

**Клавиатура**

- Глиф не фокусируется.

**Accessibility**

- Смысл дублируется текстом; глиф декоративный.

## Motion

- Статичен.

## Desktop-особенности

- Tint из темы.

## Источник, лицензия и статус

| Поле | Значение |
| --- | --- |
| id | `icon-shield` |
| section | `icons` |
| status | `ported` |
| source | Lucide Icons via Tabler-compatible asset set |
| url | https://lucide.dev/icons/shield-alert |
| license | ISC |
| accessed_at | `2026-06-15` |
| files | `designsystem/compose/resources/src/commonMain/composeResources/drawable/ic_lucide_shield_alert.xml`, `designsystem/compose/components/src/commonMain/kotlin/io/github/aequicor/heartbeat/designsystem/components/HbIcon.kt`, `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt` |
| tests | `uikit_sandbox/src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitIconsTest.kt` |
| reference | `references/icon-shield.md` |

## Известные отклонения

- Файл назван ic_lucide_*, но семантика — ShieldAlert; переименование затронет HbIcon.

## Changelog

| Дата | Изменение |
| --- | --- |
| `2026-06-15` | Добавлена docs-страница и проверка рендера. |


# Approval seal illustration

> Маршрут: `illustrations/illustration-approval-seal` · Раздел: [Illustrations](README.md) · Статус: **Native** · Обновлено: `2026-06-15`

Векторная печать щита с галочкой для пустой очереди подтверждений.

<!-- Сгенерировано из registry/uikit.yaml задачей :uikit_sandbox:generateUiKitDocs. Не редактируйте вручную. -->

## Когда использовать

- Очередь подтверждений пуста и это хорошая новость.

## Когда не использовать

- Для высокого риска: не используйте успешную печать.

## Анатомия и ключевые метрики

**Анатомия**

- Контур щита.
- Заливка контейнера успеха.
- Галочка отдельным штрихом.

**Метрики**

- Базовый размер: 220 dp; штрих 3 dp; галочка 1.2× штриха.

## Live preview

- Приложение: `./gradlew :uikit_sandbox:runUiKitSandbox` — маршрут `illustrations/illustration-approval-seal`.
- Состояния и контактный лист: `./gradlew :uikit_sandbox:captureUiKit -Puikit.id=illustration-approval-seal`.
- Артефакты: `uikit_sandbox/build/uikit-capture/` (PNG + `index.html`).
- В приложении live preview переключается вместе с состояниями на этой странице.

## Варианты и состояния

`default` (по умолчанию)

## API / параметры

| Сигнатура | Описание |
| --- | --- |
| `ApprovalSealIllustration(modifier: Modifier = Modifier, contentDescription: String? = null)` | Векторная иллюстрация; описание опционально. |

### Начальные параметры

| Параметр | Тип | Значение |
| --- | --- | --- |
| `contentDescription` | `text` | `""` |

## Примеры кода

### Печать подтверждения

```kotlin
Column(horizontalAlignment = Alignment.CenterHorizontally) {
    ApprovalSealIllustration()
    HbText("Все подтверждения разобраны", style = HbTypography.Title)
}
```

## Клавиатура и accessibility

**Клавиатура**

- Не фокусируется.

**Accessibility**

- Декоративна при наличии заголовка.

## Motion

- Статична.

## Desktop-особенности

- Векторная, масштабируется без потерь.

## Источник, лицензия и статус

| Поле | Значение |
| --- | --- |
| id | `illustration-approval-seal` |
| section | `illustrations` |
| status | `native` |
| source | Aurora DS — native Compose illustration |
| url | https://github.com/aequicor/Heartbeat-design/blob/master/design-system.md |
| license | Internal repository (all rights reserved) |
| accessed_at | `2026-06-15` |
| files | `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/Illustrations.kt`, `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt` |
| tests | `uikit_sandbox/src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitIllustrationsTest.kt` |
| reference | `references/illustration-approval-seal.md` |

## Известные отклонения

- Нет анимации появления: состояние пустой очереди статично.

## Changelog

| Дата | Изменение |
| --- | --- |
| `2026-06-15` | Создана иллюстрация и тест рендера. |


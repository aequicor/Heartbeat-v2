# Context meter

> Маршрут: `components/context-meter` · Раздел: [Components](README.md) · Статус: **Native** · Обновлено: `2026-06-15`

Метр контекста и токенов запуска: использовано/лимит, доля, предупреждение и критический порог.

<!-- Сгенерировано из registry/uikit.yaml задачей :uikit_sandbox:generateUiKitDocs. Не редактируйте вручную. -->

## Когда использовать

- Нужно показать расход контекстного окна или бюджета токенов.
- Пользователь приближается к порогу, после которого начнётся сжатие или обрезка.
- Метр открывает детали по клику.

## Когда не использовать

- Для неограниченного счётчика: используйте метаданные, а не шкалу.
- Для денег или квоты аккаунта: это отдельная единица и отдельный формат.
- Для нескольких рядов прогресса: используйте таблицу или список.

## Анатомия и ключевые метрики

**Анатомия**

- Заголовок и чип доли (или маркер выбора).
- HbProgress с подписью «N из M токенов».
- Пояснение под шкалой.

**Метрики**

- Ширина задаётся владельцем; внутренняя геометрия не фиксирована.
- Шкала — HbProgress: высота 4 dp, радиус скругления половина высоты.
- Проценты округляются до целого.

## Live preview

- Приложение: `./gradlew :uikit_sandbox:runUiKitSandbox` — маршрут `components/context-meter`.
- Состояния и контактный лист: `./gradlew :uikit_sandbox:captureUiKit -Puikit.id=context-meter`.
- Артефакты: `uikit_sandbox/build/uikit-capture/` (PNG + `index.html`).
- В приложении live preview переключается вместе с состояниями на этой странице.

## Варианты и состояния

`default` (по умолчанию), `hover`, `press`, `focus`, `selected`, `disabled`, `loading`, `error`, `empty`

## API / параметры

| Сигнатура | Описание |
| --- | --- |
| `ContextMeter(label: String, usedTokens: Int, limitTokens: Int, modifier: Modifier = Modifier, …)` | Метр с обязательным именем окна и двумя числами. |
| `warningFraction: Float = 0.75f, criticalFraction: Float = 0.9f` | Пороги тона; критический имеет приоритет. |
| `onClick: (() -> Unit)? = null` | Открывает детали контекста; null делает метр статичным. |
| `loading/errorMessage/emptyMessage` | Явные состояния без выдуманных нулей. |

### Начальные параметры

| Параметр | Тип | Значение |
| --- | --- | --- |
| `warningFraction` | `number` | `75` |
| `criticalFraction` | `number` | `90` |

## Примеры кода

### Метр контекста запуска

```kotlin
ContextMeter(
    label = "Контекст запуска",
    usedTokens = state.usedTokens,
    limitTokens = state.contextWindow,
    caption = "Оценка по последнему запросу · сжатие включено",
    onClick = { store.dispatch(OpenContextDetails) },
)
```

## Клавиатура и accessibility

**Клавиатура**

- Enter или Space открывают детали, если передан onClick.
- Tab достигает интерактивного метра, граница остаётся обычной.
- Стрелки не меняют значение: метр только для чтения.

**Accessibility**

- HbProgress объявляет progressBarRangeInfo и подпись.
- stateDescription сообщает долю контекста.
- error/loading объявлены текстом, а не только цветом.

## Motion

- Hover/press фона: 120 ms; reduced motion — мгновенно.
- Значение прогресса не анимируется бесконечно; индетерминированный режим использует HbProgress.

## Desktop-особенности

- Resize: метр тянется по ширине владельца, подпись переносится.
- Фокус и hover независимы; контекстное меню не добавляется.
- IME, DnD и resize окна не меняют значение.

## Источник, лицензия и статус

| Поле | Значение |
| --- | --- |
| id | `context-meter` |
| section | `components` |
| status | `native` |
| source | Aurora DS — HbProgress и семантические токены |
| url | https://github.com/aequicor/Heartbeat-design/blob/master/design-system.md |
| license | Internal repository (all rights reserved) |
| accessed_at | `2026-06-15` |
| files | `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/ContextMeter.kt`, `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt` |
| tests | `uikit_sandbox/src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/ContextMeterTest.kt` |
| reference | `references/context-meter.md` |

## Известные отклонения

- Нет оценки стоимости в деньгах: требуется прайс-лист модели, которого нет в ките.
- Пороги — параметры, а не глобальные токены: у разных моделей разный бюджет.
- Нет анимации заполнения шкалы: значение обновляется без гонки с живым стримом.

## Changelog

| Дата | Изменение |
| --- | --- |
| `2026-06-15` | Создан метр и тест порогов/пустого состояния. |


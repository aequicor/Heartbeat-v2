# Approval card

> Маршрут: `components/approval-card` · Раздел: [Components](README.md) · Статус: **Adapted** · Обновлено: `2026-06-15`

Карточка подтверждения действия агента: риск, точный запрос, параметры и два явных решения.

<!-- Сгенерировано из registry/uikit.yaml задачей :uikit_sandbox:generateUiKitDocs. Не редактируйте вручную. -->

## Когда использовать

- Агент просит разрешение на действие с побочным эффектом: запись, удаление, сеть, запуск команды.
- Решение должно быть явным и парным: разрешить или отклонить.
- Нужно показать риск и точные параметры до подтверждения.

## Когда не использовать

- Для информационного статуса без решения: используйте status row или chip.
- Для выбора одного варианта из списка: используйте select или radio group.
- Для подтверждения удаления внутри диалога: используйте HbDialog, если это не агентский запрос.

## Анатомия и ключевые метрики

**Анатомия**

- Иконка щита и заголовок запроса.
- Строка запроса: инструмент и цель.
- Чип риска и маркер выбора.
- Пояснение и таблица параметров (имя/значение).
- Пара решений: отклонение (Ghost) и разрешение (Primary).

**Метрики**

- Минимальная высота заголовка: 64 dp (KitMetrics.CardMinHeight).
- Колонки параметров: 32% / 68% ширины строки.
- Радиус HbShapes.Medium; граница 1 dp сохраняется и при фокусе.

## Live preview

- Приложение: `./gradlew :uikit_sandbox:runUiKitSandbox` — маршрут `components/approval-card`.
- Состояния и контактный лист: `./gradlew :uikit_sandbox:captureUiKit -Puikit.id=approval-card`.
- Артефакты: `uikit_sandbox/build/uikit-capture/` (PNG + `index.html`).
- В приложении live preview переключается вместе с состояниями на этой странице.

## Варианты и состояния

`default` (по умолчанию), `hover`, `press`, `focus`, `selected`, `disabled`, `loading`, `error`, `empty`

## API / параметры

| Сигнатура | Описание |
| --- | --- |
| `ApprovalCard(title: String, request: String, modifier: Modifier = Modifier, …)` | Заголовок, запрос и необязательные summary/details. |
| `risk: HbStatusTone = Warning` | Тон риска и подпись чипа; смысл всегда назван текстом. |
| `onApprove: (() -> Unit)? = null, onReject: (() -> Unit)? = null` | Решения; null убирает соответствующую кнопку. |
| `enabled: Boolean, loading: Boolean, errorMessage: String?, emptyMessage: String?` | loading блокирует оба решения и сохраняет читаемость запроса. |
| `focusRequester: FocusRequester? = null` | Фокус на основном решении для capture и тестов. |

### Начальные параметры

| Параметр | Тип | Значение |
| --- | --- | --- |
| `risk` | `choice` | `warning` |
| `approveLabel` | `text` | `"Разрешить"` |
| `rejectLabel` | `text` | `"Отклонить"` |

## Примеры кода

### Подтверждение записи в рабочую область

```kotlin
ApprovalCard(
    title = "Запись в рабочую область",
    request = "skill-builder / workspace / rules.md",
    summary = "Агент обновит правила эксперимента, старая версия останется в журнале.",
    details = listOf(
        "Инструмент" to "write_file",
        "Изменение" to "+ 14 строк · − 2 строки",
    ),
    onApprove = { store.dispatch(ApproveRequest) },
    onReject = { store.dispatch(RejectRequest) },
)
```

## Клавиатура и accessibility

**Клавиатура**

- Tab проходит по решениям в визуальном порядке: сначала отклонение, затем разрешение.
- Enter или Space активируют сфокусированное решение.
- Escape не подтверждает и не отменяет запрос: закрытие принадлежит владельцу.

**Accessibility**

- Кнопки имеют текстовые подписи; иконка щита декоративная.
- loading объявляет ожидание, кнопки недоступны и не отправляют решение повторно.
- Риск назван текстом («Средний риск»), а не только цветом.

## Motion

- Hover/press фона: 120 ms; кнопки используют движение своего варианта.
- loading: progress без изменения геометрии заголовка.
- Reduced motion: фон переключается мгновенно, progress остаётся статичным индикатором.

## Desktop-особенности

- Перевод фокуса между решениями сохраняет границу карточки.
- Resize: параметры переносятся, кнопки остаются достижимыми.
- Контекстное меню и DnD не участвуют; IME не затрагивается.

## Источник, лицензия и статус

| Поле | Значение |
| --- | --- |
| id | `approval-card` |
| section | `components` |
| status | `adapted` |
| source | affectUI — Decision Inbox (free tier) |
| url | https://www.affectui.com |
| license | MIT (free tier) |
| accessed_at | `2026-06-15` |
| files | `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/ApprovalCard.kt`, `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/KitVisuals.kt`, `uikit_sandbox/src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt` |
| tests | `uikit_sandbox/src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/ApprovalCardTest.kt` |
| reference | `references/approval-card.md` |

## Известные отклонения

- affectUI Decision Inbox — React; код не копировался, перенесены структура запроса и решения.
- Нет поля комментария к решению и массовых решений: это отдельный сценарий.
- Нет обратного отсчёта: таймаут принадлежит оркестратору, а не карточке.

## Changelog

| Дата | Изменение |
| --- | --- |
| `2026-06-15` | Создана карточка подтверждения и contract-тест блокировки повторного решения. |


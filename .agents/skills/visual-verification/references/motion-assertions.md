# Покадровые проверки движения

## Опорные длительности

`HbMotions.Default` (`designsystem/foundation/.../HbMotion.kt`):

| Признак | Мс |
| --- | --- |
| `smallStateChangeMs` | 120 |
| `ordinaryTransitionMs` | 220 |
| `deliberateTransitionMs` | 360 |
| `busyIndicatorDelayMs` | 400 |
| `copyFeedbackMs` | 1800 |
| `tooltipHoverDelayMs` | 600 |

Типовая выборка — 40 кадров после смены состояния, как в существующих проверках: её хватает, чтобы
закончился и самый длинный переход kit'а (`deliberateTransitionMs = 360`).

## Общая форма

```kotlin
@OptIn(ExperimentalTestApi::class)
class AuroraMotionTest {

    @Test
    fun workCollapseIsGradual() = runComposeUiTest {
        mainClock.autoAdvance = false
        var expanded by mutableStateOf(true)
        setContent {
            HbTheme(appearance = HbAppearance.Dark) {
                Box(Modifier.testTag("work")) {
                    AuroraReplyWork(reply = fixedReply(), expanded = expanded, touch = false, onToggle = {},
                        focus = remember { AuroraWorkAccess(false) }, reflow = null,
                        finalResize = false, onResizeEnd = {}, content = { BasicText("строка этапа") })
                }
            }
        }
        mainClock.advanceTimeBy(50)
        val full = onNodeWithTag("work").fetchSemanticsNode().size.height
        assertTrue(full > 0, "expanded work must have height")

        expanded = false
        mainClock.advanceTimeBy(100)
        val heights = List(40) {
            mainClock.advanceTimeByFrame()
            onNodeWithTag("work").fetchSemanticsNode().size.height
        }
        assertGradual(heights, "work collapse")
    }
}

/** Ни один кадр не уносит четверть изменения; между состояниями есть промежуточные значения. */
private fun assertGradual(samples: List<Int>, name: String) {
    val total = kotlin.math.abs(samples.last() - samples.first())
    val step = samples.zipWithNext { a, b -> kotlin.math.abs(b - a) }.maxOrNull() ?: 0
    val distinct = samples.distinct().size
    assertTrue(total > 0, "$name never settled on the target value (samples=$samples)")
    assertTrue(step * 4 <= total, "$name snaps: one frame carries $step of $total (samples=$samples)")
    assertTrue(distinct >= 3, "$name has no intermediate frames (distinct=$distinct)")
}
```

Порог `step * 4 <= total` объясняется так: переход kit'а размазан минимум на десяток кадров test-часов,
поэтому шаг больше четверти суммарного изменения означает мгновенную подмену. Не утверждай точную
кривую или число кадров — это дрожит на смене easing и плотности.

## Что именно доказывать

| Утверждение | Как измерить | Ловит |
| --- | --- | --- |
| Размер меняется постепенно | серия `fetchSemanticsNode().size.height` | `animateContentSize`/`AnimatedHeightElement` без анимации |
| Контент не исчез раньше фейда | флаг из `DisposableEffect(Unit) { onDispose { alive = false } }` через 100 мс после переключения | мгновенный unmount вместо `fadeOut` |
| Прозрачность нарастает | серия `captureToImage().toPixelMap()` и доля околобэкграундных пикселей по кадрам | скачок alpha 0→1 |
| Анимация доходит до цели | последний кадр выборки равен целевому значению | оборванный твин, застрявший `Animatable` |
| Кадры идут одним блоком, а не по символам | число различных значений высоты за burst токенов | пересборка масок на каждый чанк |
| `Reduced` не ломает состояние | тот же тест с `HbTheme(motion = HbMotionPreference.Reduced)`: значение приходит к целевому | схлопывание в промежуточное состояние |

Пару `Full`/`Reduced` заводят обязательно: `HbMotionPreference.Reduced` убирает переводы, пружины,
мерцание и пульсацию и укорачивает переходы (HB-DS-011), поэтому код обязан сходиться к тому же
финальному состоянию.

## Источник истины для высоты блока

`AuroraMeasuredHeight` (`features/ai-studio/ui/compose/.../AuroraHistoryReflow.kt`) хранит
`displayed` — анимируемую высоту хода работы или ответа. Её можно читать прямо из теста, не оборачивая
узел в `testTag`:

```kotlin
val anchored = AuroraMeasuredHeight()
setContent {
    HbTheme(appearance = HbAppearance.Dark) {
        AuroraReplyAnswer(reply = reply, touch = false, onAction = {}, liveText = null,
            selection = rememberSelectionState(), finalResize = true, onResizeEnd = {},
            anchoredHeight = anchored)
    }
}
```

Если высота растёт, а `anchored.displayed` стоит — анимация не запускалась, это другой дефект, чем
прыжок Layout.

## Взаимодействия

Ховер и клавиши двигают те же переходы, поэтому их тоже снимают по кадрам:

```kotlin
onNodeWithText("Триггер").performMouseInput { enter() }
waitUntil(timeoutMillis = 3_000) { onAllNodes(hasText("Подсказка")).fetchSemanticsNodes().isNotEmpty() }
onNodeWithText("Триггер").performMouseInput { click(); exit() }
```

Для задержек (`tooltipHoverDelayMs = 600`, `busyIndicatorDelayMs = 400`) не ставь `Thread.sleep`: либо
`waitUntil` с реальным таймаутом, либо `mainClock.advanceTimeBy(...)` при `autoAdvance = false`.
Фиксацию состояния после действия проверяй по семантике (`assertIsFocused`, `assertIsSelected`), а цвет
и форму индикатора — кадром.

## Чего покадровая проверка не доказывает

Ритму и «дёрганью» на реальном экране: частота обновления, вертикальная синхронизация, скролл-лист и
мышь пользователя вне тест-часов. Финальное слово — за прогоном владельца (`:designsystem:sandbox:runSandbox`
или приложение). В отчёте называй непроверенные тактильные сценарии прямо (`HB-WORK-014`).

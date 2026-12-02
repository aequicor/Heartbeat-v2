---
name: visual-verification
description: "Подключай, когда нужно проверить или зафиксировать внешний вид интерфейса Compose или его движение: визуальные регрессии, эталонные скриншоты (golden), плавность перехода, схлопывание и раскрытие блоков, hover- и фокус-состояния, а также когда надо решить, чем именно доказывать визуальное поведение в Heartbeat Lab."
---

# Автоматизация визуальной проверки

## Главный принцип

Пиксель доказывает только зафиксированное состояние. Движение доказывает серия кадров: между двумя
состояниями должно быть измеримое число промежуточных значений. Зелёная сборка и набор скриншотов не
заменяют проверку работающего UI владельцем — `HB-WORK-011`, `HB-WORK-014` в
[порядке работы](../../../docs/specs/agent-workflow.md).

## Процедура

1. Зафиксируй условия сцены до проверки: тема, `textScale`, `density`, `contrast`, `motion`, размер и
   ориентация окна, данные состояния. Без этого кадр невоспроизводим (`HB-WORK-009`).
2. Выбери доказательство по таблице ниже. Не смешивай: эталон пикселей не измеряет плавность,
   assertion геометрии не измеряет цвет.
3. Размещай проверку у существующего harness: дизайн-система — `designsystem/sandbox/src/jvmTest`,
   фича — `features/<имя>/ui/compose/src/jvmTest`.
4. Прогони через [gradle-run](../gradle-run/SKILL.md) с оверрайдом JDK (см. «Команды»).
5. Движение проверяй серией кадров и порогами из
   [покадровых проверок](references/motion-assertions.md).
6. Пересъёмка эталона меняет отслеживаемые файлы: сверяй `git status` и сами картинки, а не только
   зелёный вывод теста. Запись эталонов требует согласия оператора.
7. После проверки убери свой временный тест по [правилам тестирования](../heartbeat-testing/SKILL.md).

## Чем что доказывается

| Что нужно доказать | Механизм | Где уже есть |
| --- | --- | --- |
| Kit и адаптивные границы не поехали | `GoldenImage.verify` по PNG-эталону | [golden-images](references/golden-images.md) |
| Контент не обрезан по горизонтали | `GoldenImage.assertNoHorizontalClipping` | `designsystem/sandbox/src/jvmTest/resources/golden` |
| Высота/ширина меняется постепенно, а не прыжком | серия `fetchSemanticsNode().size` по кадрам | `features/ai-studio/ui/compose/src/jvmTest` |
| Alpha-переход вместо мгновенной подмены | серия `captureToImage().toPixelMap()` по кадрам | `designsystem/sandbox/src/jvmTest/.../KitContractTest.kt` |
| Выход не унижает контент до конца фейда | флаг из `DisposableEffect.onDispose` | [motion-assertions](references/motion-assertions.md) |
| Hover, наведение, уход курсора, клавиши | `performMouseInput { enter(); exit() }`, `performKeyInput` | `.../TooltipInteractionTest.kt` |
| Оффскрин-рендер статичной сцены без окна | `ImageComposeScene` + `render()` | `.../SandboxScreenshotTest.kt` |
| Поведение в живом приложении | запуск владельца | `:designsystem:sandbox:runSandbox`, приложение |

## Команды

Сравнение эталонов и тесты движения — обычный прогон через обёртку:

```bat
py -3 .agents/skills/gradle-run/scripts/gradle_run.py create
py -3 .agents/skills/gradle-run/scripts/gradle_run.py run --workflow <id> --scope targeted ^
  --question "Does the design-system golden still match and do the chat motion assertions pass?" ^
  -- gradlew.bat :designsystem:sandbox:jvmTest :features:ai-studio:ui:compose:jvmTest ^
     -Dorg.gradle.java.home=C:\Users\undfr\.jdks\jbr-25.0.4
```

Пересъёмка эталонов пишет отслеживаемые PNG, поэтому выполняется одной командой и отдельно от
сравнения (переменная окружения нужна процессу Gradle, а не обёртке):

```bat
set "HB_UPDATE_GOLDENS=1" && gradlew.bat :designsystem:sandbox:jvmTest -Dorg.gradle.java.home=C:\Users\undfr\.jdks\jbr-25.0.4
```

Хост с другим шрифтовым стеком или другой сборкой Skia (Linux, CI-матрица) пропускает сверку пикселей,
сохраняя рендер и интерактивные проверки: `HB_GOLDEN_MODE=render`.

## Границы автоматизации

- `ImageComposeScene` на Compose Multiplatform 1.12.2 перерисовывает только первую композицию:
  проверено 2026-11-30 тремя вариантами (внешняя запись состояния + `Snapshot.sendApplyNotifications()`,
  слив `hasInvalidations()`, `LaunchedEffect` + `animateFloatAsState` с растущими `render(nanoTime)`) —
  пиксель не менялся ни в одном. Годится для статичного эталона; всё, что реагирует на состояние,
  пиши через `runComposeUiTest` и `mainClock`.
- `waitForIdle()` не доказывает плавность: он прокручивает часы до устойчивого состояния и «съедает»
  переходы. Покадровые проверки веди с `mainClock.autoAdvance = false`.
- Живое приложение и песочницу в окне не запускай — их проверяет владелец. Агент обязан назвать
  непроверенные тактильные сценарии (частота, ощущение «дёргается/плавно», синхронизация со скроллом).

## Связанные навыки

[compose-ui-testing-patterns](../compose-ui-testing-patterns/SKILL.md) — как писать UI-тест Compose.
[compose-animations](../compose-animations/SKILL.md) — выбор API анимации.
[compose-focus-navigation](../compose-focus-navigation/SKILL.md) — фокус и клавиатура.
[gradle-run](../gradle-run/SKILL.md) — запуск и разбор сборки Gradle.

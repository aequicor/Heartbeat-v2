# Вызов инструмента

[Каталог](../docs/components/tool-call-card.md) · [Пример Compose](../snippets/tool-call-card/basic.kt) · [Демонстрация](../src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt)

## Source

[Реестр](../registry/uikit.yaml) называет образцом Tool Call Card из [affectUI](https://www.affectui.com). Поведение песочницы определяет [ToolCallCard](../src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/ToolCallCard.kt). В [макете рабочего чата](https://www.figma.com/design/ivLmgulIBIkMzOw8sgvKxj/Aurora-DS?node-id=502-138084) есть отдельный блок [команды и вывода](https://www.figma.com/design/ivLmgulIBIkMzOw8sgvKxj/Aurora-DS?node-id=502-138899).

## License

Для бесплатного варианта affectUI реестр указывает MIT. Здесь описано поведение собственной реализации Compose. Код и графику поставщика для этого примера не импортировали.

## Parity scope

Показывайте цель, инструмент и статус в одной строке заголовка с подзаголовком. Передайте `onExpandedChange`, чтобы заголовок запрашивал показ результата. Владелец подтверждает изменение через `expanded`.

[Проверка JVM — expansionFollowsOwnerForKeyboardMouseAndAccessibility](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/ToolCallCardTest.kt).

Откройте состояние `error`, нажмите «Повторить», затем заголовок. Пример возвращает локальный успешный результат и сворачивает подробности. В состоянии `loading` показывается «Выполняется» без размера результата. [Сценарий демонстрации на JVM](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitPreviewInteractionTest.kt).

## Metrics

Высота заголовка от 64 dp, поля `HbSpacing.M` по горизонтали и `S` по вертикали. Граница `KitMetrics.Border` сохраняет 1 dp. Шеврон и отметка выбора занимают по 18 dp. Для вывода применяется `HbTypography.Code`.

## States

Статусы `Running`, `Succeeded`, `Failed` и `Waiting` имеют текстовые подписи. Ошибка заменяет цель и статус, сохраняя частичный вывод. Кнопка повтора требует `onRetry` и `enabled`. Во время загрузки виден прогресс, пустой результат появляется только по окончании работы без ошибки и деталей.

## Keyboard and accessibility

Нажатие заголовка, Enter и пробел запрашивают смену состояния. Активная карточка предоставляет `Expand` или `Collapse`. При `enabled = false` оба действия недоступны. Выбор объявляется через `selected`, загрузка через `stateDescription`.

[Проверка фокуса](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/KitFocusTest.kt) различает штатный индикатор клавиатурной навигации и обычную рамку при нажатии и отпускании мыши.

## Motion

[ControlMotion.Details](../../vendor/aurora_compose/shared/uikit/motion/motion/commonMain/controls/ControlMotion.kt) совмещает изменение высоты и прозрачности за `Aurora.motion.normal`. При сокращённом движении содержимое переключается сразу. Фон при наведении и нажатии меняет `ControlMotion.tint`.

## Desktop behavior

При изменении ширины цель использует свободное место между индикатором и статусом. Tab переводит фокус к доступному повтору. Копирование, меню результата и длительность операции контролирует владелец.

## Deviations

Это отдельная карточка. В истории чата применяется более плотная строка высотой 32 dp с осью хронологии и кнопкой копирования. Открытый пример не запускает инструмент.

# Палитра команд

[Каталог](../docs/components/command-palette.md) · [Пример Compose](../snippets/command-palette/basic.kt) · [Демонстрация](../src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt)

## Source

Источником структуры [реестр](../registry/uikit.yaml) называет Command Palette из [BoardUI](https://www.boardui.com). Локальная [CommandPalette](../src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/CommandPalette.kt) собирает [HbSearchField](../../designsystem/compose/components/src/commonMain/kotlin/io/github/aequicor/heartbeat/designsystem/components/HbSearchField.kt) и [HbListItem](../../designsystem/compose/components/src/commonMain/kotlin/io/github/aequicor/heartbeat/designsystem/components/HbListItem.kt).

## License

Реестр относит бесплатный вариант к MIT. В песочнице используется собственная композиция из элементов Heartbeat. Документ не даёт разрешений на другие шаблоны BoardUI.

## Parity scope

Владелец хранит запрос, выдачу и активный индекс. Набор текста и очистка сообщают новый запрос. Нажатие строки последовательно вызывает `onSelectedIndexChange` и `onRun`. Ввод с клавиатуры запускает текущую команду.

[Проверка JVM — unavailableResultsCannotRunStaleCommandsAndEscapeStillWorks](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/CommandPaletteTest.kt).

Очистите запрос, наберите «тесты» и нажмите Enter. Песочница назовёт выбранную команду без запуска Gradle. Кнопка «Открыть палитру» вернёт список с прежним запросом, Escape закроет его. Начальная выдача взята из примера, фильтрация локальных команд начинается при редактировании. [Сценарий демонстрации на JVM](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitPreviewInteractionTest.kt).

## Metrics

Ориентиры `KitMetrics.CommandPaletteWidth` и `CommandPaletteMaxHeight` равны 720 и 440 dp. Внутри поля `HbSpacing.S`, между строками `Xxs`. Список имеет вертикальную прокрутку. Ограничения родителя влияют на фактическую ширину.

## States

Загрузка, ошибка и пустая выдача скрывают строки и блокируют запуск предыдущего результата. При выборе индекс ограничивается границами списка. Отключение палитры блокирует действия поля и списка.

## Keyboard and accessibility

Стрелки вверх и вниз циклически меняют индекс. Фокус остаётся в поиске. Enter запускает видимую активную команду. Escape вызывает `onDismiss` и без результатов. Состояние `selected` дополнено названием группы при её наличии.

[Проверка фокуса](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/KitFocusTest.kt) различает штатный индикатор клавиатурной навигации и обычную рамку при нажатии и отпускании мыши.

## Motion

Смена активной строки применяется сразу. Фон реагирует на наведение через [ControlMotion.tint](../../vendor/aurora_compose/shared/uikit/motion/motion/commonMain/controls/ControlMotion.kt) с `Aurora.motion.fast`. При нулевой длительности цвет устанавливается сразу.

## Desktop behavior

Колесо прокручивает результаты. Поле содержит кнопку «Очистить поиск» при непустом запросе. Фокус в нём сохраняет обычную рамку. Владелец отвечает за позицию слоя, его закрытие и возврат фокуса.

## Deviations

Встроенной истории, нечёткого поиска, загрузки файлов и множественного выбора нет. Доступность команд определяет владелец перед передачей списка.

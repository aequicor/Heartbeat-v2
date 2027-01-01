# Строка настройки

[Каталог](../docs/rows/row-settings.md) · [Пример Compose](../snippets/row-settings/basic.kt) · [Демонстрация](../src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt)

## Source

Раздел форм [Aurora DS](https://github.com/aequicor/Heartbeat-design/blob/master/design-system.md) и реализация [HbSettingsRow](../../designsystem/compose/components/src/commonMain/kotlin/io/github/aequicor/heartbeat/designsystem/components/HbSettingsRow.kt). В примере справа стоит [HbSwitch](../../designsystem/compose/components/src/commonMain/kotlin/io/github/aequicor/heartbeat/designsystem/components/HbSwitch.kt).

## License

В [реестре](../registry/uikit.yaml) материал обозначен как внутренний. Условия внешнего распространения в нём не указаны.

## Parity scope

Используйте для одной настройки с кратким объяснением. Передайте полученный от `control` модификатор переключателю, чтобы он сохранил имя строки. Состояние переключателя хранит владелец.

[Проверка JVM — settingsControlUsesRowTitleAndRespectsDisabledState](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitRowsTest.kt).

Нажмите на переключатель «Автозапуск» в демонстрации. Он изменит значение до следующей смены сценария. [Сценарий демонстрации на JVM](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitPreviewInteractionTest.kt).

## Metrics

Минимальная высота `HbSizes.settingsRowHeight`, поля `HbSpacing.M` и `Xs`, зазор до контрола `S`. Заголовок использует `Label`, пояснение `Detail`.

## States

Обычная строка, фокус на контроле и отключённое состояние. При отключении передайте `enabled = false` одновременно строке и вложенному контролу. Сам слот сохраняет самостоятельное управление.

## Keyboard and accessibility

Tab достигает переключателя, пробел меняет значение. `contentDescription` берётся из названия настройки. При отсутствии `onClick` текстовая область не создаёт второй цели.

## Motion

Положение бегунка [HbSwitch](../../designsystem/compose/components/src/commonMain/kotlin/io/github/aequicor/heartbeat/designsystem/components/HbSwitch.kt) передаётся в [ControlMotion.thumb](../../vendor/aurora_compose/shared/uikit/motion/motion/commonMain/controls/ControlMotion.kt). Длительность берётся из `Aurora.motion.fast`, в сокращённом режиме бегунок сразу занимает новое положение.

## Desktop behavior

Контрол сохраняет ширину, заголовок и пояснение используют остаток. При узкой ширине проверяйте переносы подписи, доступность переключателя и независимость нажатий.

## Deviations

Песочница показывает автозапуск. Изменение системной настройки и запись на диск находятся за пределами примера.

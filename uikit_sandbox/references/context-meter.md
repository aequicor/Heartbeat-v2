# Расход контекстного окна

[Каталог](../docs/components/context-meter.md) · [Пример Compose](../snippets/context-meter/basic.kt) · [Демонстрация](../src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt)

## Source

[ContextMeter](../src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/ContextMeter.kt) связывает проектную [шкалу HbProgress](../../designsystem/compose/components/src/commonMain/kotlin/io/github/aequicor/heartbeat/designsystem/components/HbProgress.kt) с данными запуска. Применение метрики в истории показано в [макете Desktop](https://www.figma.com/design/ivLmgulIBIkMzOw8sgvKxj/Aurora-DS?node-id=355-178290) и описано в [Aurora DS](https://github.com/aequicor/Heartbeat-design/blob/master/design-system.md).

## License

В [реестре](../registry/uikit.yaml) материал обозначен как внутренний. Условия внешнего распространения в нём не указаны.

## Parity scope

Передавайте потребление и лимит в токенах. Доля ограничена диапазоном от 0 до 1, подпись сохраняет исходные числа. Нажатие передаёт запрос подробностей владельцу через `onClick`.

[Проверка JVM — missingWindowLoadingAndErrorAreDistinctFromZeroUsage](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/ContextMeterTest.kt).

Нажмите «Контекст запуска» в исходном примере. Появится остаток 45 600 токенов. Повторное нажатие возвращает пояснение. В состоянии ошибки нажатие восстанавливает локальный пример. [Сценарий демонстрации на JVM](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitPreviewInteractionTest.kt).

## Metrics

Высота дорожки 4 dp, радиус торцов равен половине высоты. Горизонтальные поля `HbSpacing.M`, вертикальные `S`. В чипе показывается округлённый процент, шкала сохраняет точную долю.

## States

При доле от 0,75 действует предупреждение, от 0,90 критический тон. Пороги задаются параметрами. `loading` имеет приоритет перед ошибкой. Нулевой лимит означает отсутствие окна. Нулевой расход при известном лимите допускает шкалу 0%. Выбор заменяет чип процента отметкой «Выбрано».

## Keyboard and accessibility

Если доступен `onClick`, Enter и пробел открывают подробности. `HbProgress` объявляет диапазон и подпись в токенах. В режиме чтения стрелки не меняют расход.

[Проверка фокуса](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/KitFocusTest.kt) различает штатный индикатор клавиатурной навигации и обычную рамку при нажатии и отпускании мыши.

## Motion

Значение сразу отражает переданную долю. В неопределённом состоянии [ControlMotion.progress](../../vendor/aurora_compose/shared/uikit/motion/motion/commonMain/controls/ControlMotion.kt) меняет направление сегмента на концах дорожки. В сокращённом режиме сегмент неподвижен.

## Desktop behavior

При сужении окна заголовок делит строку с чипом. Фокус и указатель сохраняют обычную границу. Наведение изменяет фон доступного интерактивного элемента.

## Deviations

В демонстрации используется горизонтальная шкала. Компактный индикатор в шапке чата имеет собственную геометрию. Денежную стоимость и квоту аккаунта этот компонент не вычисляет.

# Пустая очередь подтверждений

[Каталог](../docs/illustrations/illustration-approval-seal.md) · [Пример Compose](../snippets/illustration-approval-seal/basic.kt) · [Демонстрация](../src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt)

## Source

[ApprovalSealIllustration](../src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/Illustrations.kt) использует контур щита и галочку в семантических цветах успеха [Aurora DS](https://github.com/aequicor/Heartbeat-design/blob/master/design-system.md).

## License

В [реестре](../registry/uikit.yaml) материал обозначен как внутренний. Условия внешнего распространения в нём не указаны.

## Parity scope

Используйте, когда в очереди нет ожидающих запросов. Щит и галочка сохраняют форму в обеих темах, а их цвет меняется вместе с палитрой.

[Проверка JVM — illustrationsUseThemeColorsAndOptInDescriptionsWithoutResizing](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitIllustrationsTest.kt).

## Metrics

Сторона `KitMetrics.IllustrationSize` равна 220 dp. Щит занимает 38% ширины. Контур толщиной 3 dp, штрих галочки в 1,2 раза толще с округлыми концами.

## States

В галерее показано одно состояние. Заливка `status.success.container`, контур и галочка `status.success.foreground`. Ошибку загрузки очереди сопровождайте пояснением.

## Keyboard and accessibility

Вместе с текстом об отсутствии запросов достаточно декоративного варианта. При самостоятельном показе передайте `contentDescription`. Нажатие и Tab не подтверждают операции.

## Motion

Обе фигуры рисуются сразу. Галочка не анимируется и не обозначает ход отправки решения. Сокращённое движение сохраняет тот же рисунок.

## Desktop behavior

Иллюстрация не принимает клавиши и события мыши. При изменении размера проверяйте, что контур остаётся видимым и галочка отделена от краёв щита.

## Deviations

Пустая очередь не подтверждает успешное выполнение конкретного запроса. Для ожидающего решения используйте [карточку подтверждения](approval-card.md).

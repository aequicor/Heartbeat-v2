# Пустая рабочая область

[Каталог](../docs/illustrations/illustration-empty-workspace.md) · [Пример Compose](../snippets/illustration-empty-workspace/basic.kt) · [Демонстрация](../src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt)

## Source

[EmptyWorkspaceIllustration](../src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/Illustrations.kt) рисует окно с боковой панелью и орбитой средствами Compose Canvas. Палитру задают роли [Aurora DS](https://github.com/aequicor/Heartbeat-design/blob/master/design-system.md).

## License

В [реестре](../registry/uikit.yaml) материал обозначен как внутренний. Условия внешнего распространения в нём не указаны.

## Parity scope

Поместите изображение рядом с объяснением, как начать работу. При смене темы состав рисунка и размер холста сохраняются, линии и акцент следуют ролям темы.

[Проверка JVM — illustrationsUseThemeColorsAndOptInDescriptionsWithoutResizing](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitIllustrationsTest.kt).

## Metrics

Холст 220 × 220 dp, отступ от края 18 dp, основной штрих 3 dp. Боковая панель занимает 28% внутренней ширины. Три узла расположены на орбите.

## States

В каталоге одно состояние пустой области. В светлом и тёмном оформлении рамка использует `border.control`, первая строка выделена `selection.indicator`.

## Keyboard and accessibility

По умолчанию рисунок декоративен. Передайте `contentDescription`, если смысл отсутствует в соседнем тексте. Рисунок не добавляет точку перехода по Tab.

## Motion

Орбита остаётся неподвижной. Отсутствие данных не означает фоновую загрузку. Настройка движения не влияет на содержимое рисунка.

## Desktop behavior

Проверяйте сохранение пропорций при изменении ширины. Кнопку создания проекта размещайте отдельно, с самостоятельным доступным именем и обработчиком.

## Deviations

Это условная схема окна без настоящих элементов навигации. Она рисуется на холсте и не требует растрового файла.

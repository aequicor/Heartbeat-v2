# Терминал

[Каталог](../docs/icons/icon-terminal.md) · [Пример Compose](../snippets/icon-terminal/basic.kt) · [Демонстрация](../src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt)

## Source

Файл подписан `Aurora-DS: tool execution glyph`. В [реестре](../registry/uikit.yaml) для семейства указан [Tabler Icons](https://tabler.io/icons). [HbIcon](../../designsystem/compose/components/src/commonMain/kotlin/io/github/aequicor/heartbeat/designsystem/components/HbIcon.kt) сопоставляет `HbIconGlyph.Terminal` и [ic_terminal.xml](../../designsystem/compose/resources/src/commonMain/composeResources/drawable/ic_terminal.xml).

## License

Вместе с набором поставляется [уведомление MIT Tabler](../../designsystem/compose/resources/LICENSE-TABLER-ICONS.txt). У конкретного XML иная маркировка. Происхождение именно этого контура для внешней публикации требует отдельного подтверждения.

## Parity scope

Показывает выполнение команды. В квадратной области сохраняются рамка терминала, приглашение и нижняя черта. Проверка использует локальную геометрию знака.

[Проверка JVM — semanticGlyphsRenderTheirOwnBundledAssetAtEveryPreviewSize](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitIconsTest.kt).

## Metrics

Сетка вектора 14 × 16, толщина обводки 1,13333 в координатах исходника. Размеры образцов `IconSmall`, `IconMedium` и `IconLarge` равны 18, 24 и 32 dp.

## States

Для `default` используется `text.primary`, для `muted` и `disabled` соответствующие роли текста. В состоянии `selected` цвет `selection.indicator` дополнен меткой «Выбран».

## Keyboard and accessibility

`HbIcon` декоративен. Когда символ используется отдельно на кнопке, задайте доступное имя действия, например «Открыть терминал». Клавиатурный фокус получает кнопка.

## Motion

Вектор статичен. Смена оттенка в образце применяется при обновлении состояния без самостоятельной анимации глифа.

## Desktop behavior

В примере размеры показаны рядом. При масштабировании окна глиф рисуется из XML с сохранением пропорций. Область нажатия задаёт родительский контрол.

## Deviations

Представление в XML отличается от стандартной квадратной сетки Tabler. Вектор нельзя растягивать по одной оси или считать точной копией внешнего оригинала.

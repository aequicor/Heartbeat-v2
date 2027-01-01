# Поиск

[Каталог](../docs/icons/icon-search.md) · [Пример Compose](../snippets/icon-search/basic.kt) · [Демонстрация](../src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt)

## Source

Контур лупы из набора [Tabler Icons](https://tabler.io/icons). Версия 3.35.0 указана в XML. [HbIcon](../../designsystem/compose/components/src/commonMain/kotlin/io/github/aequicor/heartbeat/designsystem/components/HbIcon.kt) сопоставляет `HbIconGlyph.Search` и [ic_search.xml](../../designsystem/compose/resources/src/commonMain/composeResources/drawable/ic_search.xml).

## License

Лицензия MIT и авторское уведомление находятся в [LICENSE-TABLER-ICONS.txt](../../designsystem/compose/resources/LICENSE-TABLER-ICONS.txt).

## Parity scope

Обозначает поиск по командам или диалогам. Ожидаются замкнутая окружность и ручка под углом. Проверка сопоставляет глиф с вектором во всех трёх размерах.

[Проверка JVM — semanticGlyphsRenderTheirOwnBundledAssetAtEveryPreviewSize](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitIconsTest.kt).

## Metrics

Сетка вектора 24 × 24, толщина обводки 2 в координатах исходника. Размеры образцов `IconSmall`, `IconMedium` и `IconLarge` равны 18, 24 и 32 dp.

## States

Для `default` используется `text.primary`, для `muted` и `disabled` соответствующие роли текста. В состоянии `selected` цвет `selection.indicator` дополнен меткой «Выбран».

## Keyboard and accessibility

`HbIcon` декоративен. Когда символ используется отдельно на кнопке, задайте доступное имя действия, например «Найти». Клавиатурный фокус получает кнопка.

## Motion

Вектор статичен. Смена оттенка в образце применяется при обновлении состояния без самостоятельной анимации глифа.

## Desktop behavior

В примере размеры показаны рядом. При масштабировании окна глиф рисуется из XML с сохранением пропорций. Область нажатия задаёт родительский контрол.

## Deviations

Нажатие лупы в приложении может раскрывать поле, как в [макете панели поиска](https://www.figma.com/design/ivLmgulIBIkMzOw8sgvKxj/Aurora-DS?node-id=361-201648). В галерее показан только символ.

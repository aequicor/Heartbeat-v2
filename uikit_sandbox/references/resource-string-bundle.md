# Строки состояния и навигации

[Каталог](../docs/resources/resource-string-bundle.md) · [Пример Compose](../snippets/resource-string-bundle/basic.kt) · [Демонстрация](../src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt)

## Source

В [основном словаре](../../designsystem/compose/resources/src/commonMain/composeResources/values/strings.xml) хранятся русские строки. [Английский словарь](../../designsystem/compose/resources/src/commonMain/composeResources/values-en/strings.xml) содержит те же ключи. `StringBundlePreview` получает текст через `stringResource`.

## License

В [реестре](../registry/uikit.yaml) материал обозначен как внутренний. Условия внешнего распространения в нём не указаны.

## Parity scope

Четыре строки демонстрируют занятость, раскрытие, сворачивание и отсутствие вариантов. JVM сравнивает ключи обоих словарей, форматные аргументы и фактически показанные значения выбранной среды.

[Проверка JVM — stringBundlePreviewResolvesOneCompleteLanguageAndKeepsFormatSlots](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitResourcesTest.kt).

## Metrics

Колонка ключей растёт до ширины самого длинного ключа в стиле `Code`. Минимум `KitMetrics.KeyColumnWidth` составляет 96 dp. Для значений используется `Label`. Интервал между колонками `HbSpacing.M`, между строками `Xs`.

## States

`hb_busy` используется занятой кнопкой, `hb_expand` и `hb_collapse` описывают действия, `hb_no_options` обозначает пустой выбор. Отдельный `hb_tree_level` принимает числовой аргумент `%1$d`.

## Keyboard and accessibility

Показывайте разрешённую строку пользователю, технический ключ оставляйте для отладки. В дереве подпись шеврона должна называть следующее действие с учётом текущего раскрытия.

## Motion

Смена значения не запускает собственный переход текста. Анимация занятости и раскрытия принадлежит компоненту, использующему строковый ключ.

## Desktop behavior

Демонстрация использует локаль ресурсов текущей среды. Проверьте переносы длинных подписей при сужении окна. Значения доступны для чтения без отдельного фокуса.

## Deviations

В образце показаны четыре ключа без форматных аргументов. Номер уровня проверяется в словаре. Автоматического перевода пользовательских команд и ответов агента здесь нет.

# Знак и логотип Heartbeat Lab

[Каталог](../docs/resources/resource-heartbeat-logo.md) · [Пример Compose](../snippets/resource-heartbeat-logo/basic.kt) · [Демонстрация](../src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt)

## Source

Исходные материалы [Heartbeat-design](https://github.com/aequicor/Heartbeat-design) в проекте представлены [полным логотипом](../../designsystem/compose/resources/src/commonMain/composeResources/drawable/heartbeat_lab_logo.png) и [отдельным знаком](../../designsystem/compose/resources/src/commonMain/composeResources/drawable/heartbeat_lab_mark.png).

## License

В реестре оба PNG отнесены к внутренним материалам бренда Heartbeat Lab. Уведомления сторонних библиотек иконок на эти изображения не распространяются.

## Parity scope

Для представления бренда используйте `Res.drawable.heartbeat_lab_logo`. В примере отображается полная версия, а проверка JVM дополнительно декодирует компактный знак.

[Проверка JVM — logoPreviewRendersTheNamedImageAndBothBrandAssetsDecode](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitResourcesTest.kt).

## Metrics

Область `KitMetrics.LogoWidth` × `LogoHeight` равна 200 × 72 dp. Режим `ContentScale.Fit` сохраняет соотношение сторон. Под изображением через `HbSpacing.S` помещено имя файла.

## States

Реестр предлагает состояние `default`. Тема влияет на подпись под изображением. Сам PNG сохраняет авторские цвета в обоих режимах. Для читаемости тёмного названия фон под ним выбирается из двух цветов темы по большей яркости.

## Keyboard and accessibility

Логотип объявляется как «Heartbeat Lab». Если то же название уже есть рядом и изображение декоративно, укажите `null` для `contentDescription`. Дополнительная кнопка в примере отсутствует.

## Motion

Изображение статично. При изменении темы оно не вращается и не заменяется анимированным вариантом.

## Desktop behavior

При изменении размера не растягивайте логотип по одной оси. Для компактной области предусмотрен отдельный знак. Изображение не открывает ссылок и не начинает перетаскивание.

## Deviations

Оба ресурса растровые. Увеличение сверх исходного размера может смягчить края. Выбор компактного варианта остаётся у владельца экрана.

# Предупреждение о риске

[Каталог](../docs/icons/icon-shield.md) · [Пример Compose](../snippets/icon-shield/basic.kt) · [Демонстрация](../src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt)

## Source

[Lucide Shield Alert](https://lucide.dev/icons/shield-alert) из локального комплекта Lucide 0.552.0. [HbIcon](../../designsystem/compose/components/src/commonMain/kotlin/io/github/aequicor/heartbeat/designsystem/components/HbIcon.kt) сопоставляет `HbIconGlyph.ShieldAlert` и [ic_lucide_shield_alert.xml](../../designsystem/compose/resources/src/commonMain/composeResources/drawable/ic_lucide_shield_alert.xml).

## License

[LICENSE-LUCIDE-ICONS.txt](../../designsystem/compose/resources/LICENSE-LUCIDE-ICONS.txt) содержит уведомление ISC Lucide и MIT для частей Feather.

## Parity scope

Используйте контур с восклицательным знаком рядом с подписью риска. Сопоставление с вектором различает `ShieldAlert` и обычный щит без знака.

[Проверка JVM — semanticGlyphsRenderTheirOwnBundledAssetAtEveryPreviewSize](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitIconsTest.kt).

## Metrics

Сетка вектора 24 × 24, толщина обводки 2 в координатах исходника. Размеры образцов `IconSmall`, `IconMedium` и `IconLarge` равны 18, 24 и 32 dp.

## States

Для `default` используется `text.primary`, для `muted` и `disabled` соответствующие роли текста. В состоянии `selected` цвет `selection.indicator` дополнен меткой «Выбран».

## Keyboard and accessibility

`HbIcon` декоративен. Когда символ используется отдельно на кнопке, задайте доступное имя действия, например «Проверить разрешения». Клавиатурный фокус получает кнопка.

## Motion

Вектор статичен. Смена оттенка в образце применяется при обновлении состояния без самостоятельной анимации глифа.

## Desktop behavior

В примере размеры показаны рядом. При масштабировании окна глиф рисуется из XML с сохранением пропорций. Область нажатия задаёт родительский контрол.

## Deviations

В [карточке подтверждения](approval-card.md) тон щита задаёт уровень риска, а демонстрация показывает системные оттенки обычного глифа.

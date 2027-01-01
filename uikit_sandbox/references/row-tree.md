# Ветвь дерева

[Каталог](../docs/rows/row-tree.md) · [Пример Compose](../snippets/row-tree/basic.kt) · [Демонстрация](../src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt)

## Source

Контракт [HbTreeItem](../../designsystem/compose/components/src/commonMain/kotlin/io/github/aequicor/heartbeat/designsystem/components/HbTreeItem.kt) из [Aurora DS](https://github.com/aequicor/Heartbeat-design/blob/master/design-system.md) разделяет выбор объекта и раскрытие вложенного списка.

## License

В [реестре](../registry/uikit.yaml) материал обозначен как внутренний. Условия внешнего распространения в нём не указаны.

## Parity scope

Узел с `onClick` открывает объект. С `onExpandedChange` рядом появляется управление ветвью. Без `onClick` переключать ветвь можно нажатием всей строки. Новое значение должен вернуть владелец через `expanded`.

[Проверка JVM — treeActivationAndBranchExpansionRemainIndependent](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitRowsTest.kt).

Нажмите шеврон в демонстрации. Под каталогом появится `HbButton.kt`. Нажатие названия папки меняет её выбор и сохраняет раскрытую ветвь.

## Metrics

Шаг уровня `WorkspaceSize.IndentStep` равен 16 dp, к нему добавлен `HbSpacing.Xs`. Строка имеет минимальную высоту `HbSizes.controlHeight`. Шеврон с отдельным действием занимает `HbSizes.minimumTarget`.

## States

Обычное, выбранное и раскрытое представления независимы. `selected` отвечает за фон, индикатор и состояние доступности. Отсутствие `onExpandedChange` скрывает управление ветвью.

## Keyboard and accessibility

Для ветви без активации строка предоставляет `Expand` или `Collapse`. Если задано открытие объекта, у шеврона своя кнопка с локализованной подписью. При глубине больше нуля объявляется уровень.

## Motion

Направление шеврона следует за `expanded`. Сама строка не управляет анимацией дочернего списка. При сокращённом движении значение и выбор должны оставаться читаемыми.

## Desktop behavior

Нажатие шеврона и нажатие заголовка проверяются раздельно. В режиме справа налево отступ и индикатор следуют за началом строки. Фокус не меняет глубину.

## Deviations

Переход к соседней ветви стрелками, построение дочерних узлов и хранение выбора реализует владелец дерева. Пример ограничен одной строкой.

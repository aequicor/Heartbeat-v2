# Строки таблицы

[Каталог](../docs/rows/row-table.md) · [Пример Compose](../snippets/row-table/basic.kt) · [Демонстрация](../src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt)

## Source

[HbTable](../../designsystem/compose/components/src/commonMain/kotlin/io/github/aequicor/heartbeat/designsystem/components/HbTable.kt) из раздела структурированного содержимого [Aurora DS](https://github.com/aequicor/Heartbeat-design/blob/master/design-system.md). Сценарий показывает файлы, состояние и время операции.

## License

В [реестре](../registry/uikit.yaml) материал обозначен как внутренний. Условия внешнего распространения в нём не указаны.

## Parity scope

Передайте заголовки и строки ячеек в одинаковом порядке. `onRowClick` получает индекс данных с нуля. Заголовок в индексацию действий не входит.

[Проверка JVM — tableIncludesHeaderInAccessibleCoordinatesButNotInCallbackIndex](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitRowsTest.kt).

Нажмите «Ошибка» в последней строке примера. Под таблицей появится имя `AuroraWorkTimeline.kt`.

## Metrics

На колонку отведено `WorkspaceSize.ColumnWidth` в 200 dp, горизонтальные поля ячейки `HbSpacing.S`. Высота интерактивной строки учитывает `HbSizes.minimumTarget`.

## States

Песочница показывает заполненную таблицу. При отсутствии обработчика строки доступны для чтения. Разные статусы выражаются содержимым ячеек.

## Keyboard and accessibility

`CollectionInfo` включает строку заголовков. `CollectionItemInfo` нумерует данные с первой строки после неё. Заголовки помечены `heading`. Для интерактивной строки Enter и пробел вызывают обработчик.

## Motion

У таблицы нет собственного перехода выбора. При прокрутке общий контейнер перемещает заголовок и данные вместе. Фокус сохраняет геометрию строк.

## Desktop behavior

При недостатке ширины используйте горизонтальную прокрутку. Нажатие в ячейке передаёт индекс соответствующей строки. Ширина колонки постоянна при изменении длины текста.

## Deviations

Изменение ширины колонок, закрепление шапки и сортировка отсутствуют. Данные и порядок строк задаёт владелец.

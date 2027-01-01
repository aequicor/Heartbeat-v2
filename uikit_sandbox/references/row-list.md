# Строка списка со вторичным действием

[Каталог](../docs/rows/row-list.md) · [Пример Compose](../snippets/row-list/basic.kt) · [Демонстрация](../src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt)

## Source

[HbListItem](../../designsystem/compose/components/src/commonMain/kotlin/io/github/aequicor/heartbeat/designsystem/components/HbListItem.kt) из раздела структурированного содержимого [Aurora DS](https://github.com/aequicor/Heartbeat-design/blob/master/design-system.md). Меню свойств представлено отдельной [HbIconButton](../../designsystem/compose/components/src/commonMain/kotlin/io/github/aequicor/heartbeat/designsystem/components/HbIconButton.kt).

## License

В [реестре](../registry/uikit.yaml) материал обозначен как внутренний. Условия внешнего распространения в нём не указаны.

## Parity scope

Основная область открывает объект, кнопка справа запрашивает его свойства. Эти действия имеют разные обработчики. Нажатие вспомогательной кнопки не должно открывать объект.

[Проверка JVM — listTrailingActionNeverActivatesTheMainRow](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitRowsTest.kt).

Выберите папку, затем «Свойства файла». Под заголовком по очереди появятся подтверждение открытия и сведения о составе папки.

## Metrics

Высота от `HbSizes.settingsRowHeight`, внутренние поля основной области `HbSpacing.S` и `Xs`. Значок и текст разделены промежутком `S`. Слот `trailing` измеряется отдельно.

## States

При `enabled = false` основная область отключается. Состояние отдельной кнопки задаётся вызывающим кодом. В примере обе области получают одно значение доступности.

## Keyboard and accessibility

Основная цель имеет роль кнопки. Кнопка «Свойства файла» получает собственное доступное имя и фокус. Обе доступны посредством Tab и активируются с клавиатуры.

## Motion

Сама строка сохраняет положение действий. Указатель и клавиатура используют индикацию темы. Для вторичной кнопки применяются её стандартные переходы.

## Desktop behavior

При изменении ширины свободное место отдаётся основной области. Кнопка свойств остаётся отдельной целью для мыши. Видимость кнопки в демонстрации не зависит от наведения.

## Deviations

Песочница показывает две цели без подключения к проводнику. Сортировка, выбор нескольких файлов и меню содержимого принадлежат владельцу.

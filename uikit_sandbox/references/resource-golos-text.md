# Гарнитура Golos Text

[Каталог](../docs/resources/resource-golos-text.md) · [Пример Compose](../snippets/resource-golos-text/basic.kt) · [Демонстрация](../src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt)

## Source

[Golos Text](https://fonts.google.com/specimen/Golos+Text) упакован в [golos_text.ttf](../../designsystem/compose/resources/src/commonMain/composeResources/font/golos_text.ttf). Функция `GolosPreview` в демонстрации загружает семейство через `Res.font.golos_text`.

## License

Вместе с файлом шрифта поставляется [SIL Open Font License 1.1](../../designsystem/compose/resources/src/commonMain/composeResources/files/golos-text-ofl.txt) с уведомлением The Golos Text Project Authors.

## Parity scope

Для проверки гарнитуры посмотрите заголовок, русскую фразу и ряд цифр с латиницей и кириллицей. JVM проверяет покрытие символов в TTF, затем открывает реальную страницу образца через `UiKitPreviewHost`.

[Проверка JVM — golosCoversThePreviewAlphabetAndIsDistributedWithItsNotice](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitResourcesTest.kt).

## Metrics

Используются стили `HbTypography.PageTitle`, `Body` и `Metadata` с заменой семейства на `FontFamily(Font(Res.font.golos_text))`. Между образцами оставлен интервал `HbSpacing.S`.

## States

Демонстрация имеет одно состояние. Заголовок и основной текст получают `text.primary`, строка цифр и знаков использует `text.secondary`.

## Keyboard and accessibility

Каждый образец остаётся доступным текстом. Смена гарнитуры сохраняет чтение символов и не добавляет отдельного действия при обходе клавишей Tab.

## Motion

Текст отображается без анимации начертания. Шрифт поставляется локально, демонстрация не содержит этапа загрузки из сети.

## Desktop behavior

На узкой ширине строки могут переноситься. Для проверки используйте сочетания «Æ æ Ë ë Ё ё» и числа с пробелами. Установка шрифта в операционной системе не требуется.

## Deviations

Явная замена семейства ограничена образцом. Просмотр шрифта не меняет предпочтения пользователя или моноширинный стиль окна кода.

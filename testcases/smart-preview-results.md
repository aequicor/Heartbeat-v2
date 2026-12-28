# Smart Auto-Preview — повторная проверка 28 декабря 2026

**Все 11 воспроизведённых отклонений G1–G3 исправлены.** Дополнительно исправлены клик по диаграмме после правки таблицы и потеря направления обратного выделения. Для каждого из 256 сценариев [каталога 2.0](../docs/specs/smart-auto-preview-cases.md) ниже приведены тесты либо конкретный остаток. Отдельно приведены 57 сравнений команд. Доля сценариев, полностью принятых на всех платформах, не измерялась.

Проверено в рабочем дереве на основе `2092a3be` с локальными изменениями, macOS ARM64, Compose Desktop. В тестах проверены компонент и полный экран AuroraWorkspace с тестовым получателем действий. Внешняя отправка не выполнялась. Для блока диаграммы в компонентных тестах применён контролируемый рендерер. Сборка Android проверена компиляцией. Открытые вопросы, результаты реального сенсорного ввода, других ОС и наблюдений за пользователями требуют отдельных решений или прогонов.

## Результаты

| Набор | Наблюдение |
|---|---|
| CodeMirrorComposerFieldTest | До правок 44 успешных случая и 11 ошибок. После правок 55 из 55. Точные ожидания G1–G3 активны без флага. |
| CodeMirrorMarkdownCommandTest с буквальным сравнением | 29 совпадений, 26 расхождений и 2 пропуска. Этот диагностический запуск завершился с ненулевым кодом. Исходные ожидания CM6 сохранены. |
| JVM-тесты модуля чата | 491 прошли, ошибок нет. Пропущены CM82 и CM211 с несколькими каретками. Примеры из двух строк выше пересекаются с тестами модуля. |
| Статические проверки | detektAll и architectureCheck прошли, 72 архитектурных теста. compileAndroidMain завершена успешно. |
| Экран чата | 1740 × 1250 пикселей, плотность 2, шрифт 100%, светлая Aurora, сокращённое движение. В 14 кадрах проверялись выход, подъём, перенос в коде, автопробел, цифра после точки, тройной клик, раскрытие ссылки, возврат фокуса и отправка. Кадры редактирования до ухода и после возврата совпали побайтно. |

### Изменения

- **ROW-31 / G1** — CM94, CM103, CM106, CM109, CM112, CM190, CM202, CM220. Старый код принимал любой отступ за вложенность. Теперь родитель определяется по дереву Markdown. Вводные пробелы одинокого пустого пункта исчезают вместе с маркером. Настоящий подпункт поднимается на один уровень.
- **ROW-32 / G2** — CM142. При подъёме пункта с очередным номером сдвигаются непрерывные номера родительского ряда. Добавлены проверки дочерних строк, ручного пропуска, другого разделителя, отмены и повтора.
- **CODE-22 / G3** — CM150, CM151. На открывающей строке кода и диаграммы структурная команда уступает обычному переносу. Проверены Shift и Ctrl, цитата, нумерованный список, обратные кавычки и тильды.
- **BLOCK-02** — закрытие редактора таблицы во время нажатия сдвигало соседнюю диаграмму на 62 пикселя. Геометрия сохраняется до окончания жеста. Проверена правка значения, переход на диаграмму и отображение нового значения в таблице.
- **BLOCK-14, SEL-13, CODE-13** — на Desktop перетаскивание назад могло превратиться в прямое выделение при отпускании мыши. Теперь сохранён исходный якорь. Проверены копирование обоих ограждений, направление через пустую строку кода и дальнейшее расширение с Shift в обычном тексте. Частные варианты, требующие отдельного прогона, отмечены в таблице.
- Вне каталога 2.0 повторно проверены TC-chat-029 и TC-chat-030. При вводе 1.5 цифра сохраняет позицию. Момент подтверждения списка точкой с пробелом проверяет ComposerListDecimalTest.

### Повторение

Из корня рабочего дерева на macOS выполнялись отдельные запуски.

```sh
HB_PREVIEW_CHECK_GAPS=1 ./gradlew :features:ai-studio:ui:compose:jvmTest --rerun --tests '*CodeMirrorComposerFieldTest'
HB_PREVIEW_COMPARE_CM6=1 ./gradlew :features:ai-studio:ui:compose:jvmTest --rerun --tests '*CodeMirrorMarkdownCommandTest'
./gradlew :features:ai-studio:ui:compose:jvmTest :features:ai-studio:ui:compose:compileAndroidMain detektAll architectureCheck --continue
```

Буквальный режим сравнивает только команду, до стандартной обработки клавиши. В частности, CM115, CM133 и CM205 следуют решениям чата. В CM150 и CM151 командный слой ничего не меняет, а само поле добавляет перевод строки. Нельзя трактовать все 26 различий как согласованные исключения или как дефекты чата.

## Как читать таблицу

**Тест** означает, что указанный JVM-метод прошёл и проверяет основное поведение строки. Возможно отличие текста примера или числа вариантов. **Часть** выделяет известные непроверенные условия. **Не проверено** означает отсутствие достаточного свидетельства. **Вопрос** требует продуктового решения. **Человек** предусматривает наблюдение за пользователем. Указание связанного автотеста в последних двух категориях не заменяет решение или сессию.

Поимённый перечень сверен с XML итогового запуска. Для строк с несколькими условиями одна ссылка на метод не подтверждает каждый вариант. Поэтому число связей с тестами не является процентом прохождения 256 строк. Исходные данные и полный критерий доступны по ссылке на ID.

| Категория | Тест | Часть | Не проверено | Вопрос | Человек | Всего |
|---|---:|---:|---:|---:|---:|---:|
| Правило | 179 | 8 | 0 | 0 | 0 | 187 |
| Контроль | 27 | 16 | 8 | 0 | 6 | 57 |
| Риск | 3 | 0 | 0 | 0 | 0 | 3 |
| Вопрос | 0 | 0 | 0 | 9 | 0 | 9 |
| Всего | 209 | 24 | 8 | 9 | 6 | 256 |

## Соответствие требованиям HB-PREVIEW

В таблице приведены опорные сценарии. Подробности и границы каждого прогона — в строках ниже. Номера относятся к [спецификации 2.0](../docs/specs/smart-auto-preview.md).

| HB-PREVIEW | Что сверялось | Сценарии |
|---|---|---|
| 01 | Числа, разделители, колонка | LIST-10, LIST-11, VIEW-02 |
| 02 | Продолжение и выход | LIST-12…16, ROW-31 |
| 03 | Ближайшая конструкция | IN-03…09 |
| 04 | Стабильность выделения | SEL-11…13, BLOCK-02 |
| 05 | Локальный переход к исходнику | BLOCK-01, BLOCK-02 |
| 06 | Клики, жесты, ссылки | SEL-01…10 |
| 07 | Непрерывная нумерация | LIST-19…22, ROW-32 |
| 08 | Уровни, группа и дочерние пункты | LIST-23…27, ROW-31, ROW-32 |
| 09 | Виды переноса и код | LIST-17…18, ROW-01…10, CODE-22…23 |
| 10 | Чекбоксы | LIST-14, LIST-28…30, SEL-19 |
| 11 | Текст и пространство за ним | IN-10…14 |
| 12 | Навигация по блокам | BLOCK-03…11 |
| 13 | Временный уход и возврат | FOCUS-01…05 |
| 14 | Переход к следующему слову пункта | NAV-14…16 |
| 15 | Снятие префикса | ROW-11…19 |
| 16 | Исходник в буфере | SEL-14…18, FOCUS-15 |
| 17 | Атомарное выделение блоков | BLOCK-12…18 |
| 18 | Вертикальная навигация и цель | NAV-10…13, VIEW-15 |
| 19 | Неполный блок, ошибки и восстановление | BLOCK-19…27 |
| 20 | Слова и пунктуация | NAV-04…06, DEL-01…04 |
| 21 | Идентификаторы и язык | NAV-07…09, CODE-03…08 |
| 22 | Соседние строки и границы | NAV-17…19, DEL-05…08, CODE-16…17 |
| 23 | Геометрия выделения | CODE-12…15 |
| 24 | Метрики кода | CODE-01…02, CODE-18…21, VIEW-01, VIEW-06 |
| 25 | Полоса и прокрутка | VIEW-07…12 |
| 26 | История и вставка | HIST-01…16 |
| 27 | Абзац за списком | ROW-14…16 |
| 28 | Интервалы | VIEW-02…05 |
| 29 | Удаление с пересчётом | ROW-20…30 |
| 30 | Автопробел | LIST-01…09 |
| 31 | Удаление целых строк | ROW-20…30 |
| 32 | Повторный пробел | LIST-03…05 |

## Поимённая проверка

Базовая ширина и масштаб выбираются конкретным тестом. Например, ComposerListFixture использует окно 800 × 480 и ширину 560 dp, тесты блоков — 820 × 600 и 600 dp. Путь к [исходникам проверок](../features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/).

### IN

| ID | Вид и основание | Действие | Проверка | Метод или оставшаяся работа |
|---|---|---|---|---|
| [IN-01](../docs/specs/smart-auto-preview-cases.md#IN-01) | Правило C01 | Набрать Привет | Тест | `ComposerCatalogTest.plainInputAndSequentialInlineReveals` |
| [IN-02](../docs/specs/smart-auto-preview-cases.md#IN-02) | Правило C01 Q3 | Ввести «кс» и увести каретку на «после» | Тест | `ComposerCatalogTest.editBoldAndStrikethroughInPlace` |
| [IN-03](../docs/specs/smart-auto-preview-cases.md#IN-03) | Правило C01 Q3 | Щёлкнуть внутри курсива | Тест | `ComposerCatalogTest.plainInputAndSequentialInlineReveals` |
| [IN-04](../docs/specs/smart-auto-preview-cases.md#IN-04) | Правило C01 Q3 | Щёлкнуть внутри слова и заменить «было» на «стало» | Тест | `ComposerCatalogTest.editBoldAndStrikethroughInPlace` |
| [IN-05](../docs/specs/smart-auto-preview-cases.md#IN-05) | Правило C01 Q3 | Поочерёдно щёлкнуть в заголовке и в тексте | Тест | `ComposerCatalogLayoutTest.paragraphNavigationAndHeaderClickPreserveTextMetrics` |
| [IN-06](../docs/specs/smart-auto-preview-cases.md#IN-06) | Правило C01 Q3 | Щёлкнуть между б и о | Тест | `ComposerPreviewTransitionsTest.editNestedLinkUrlAndLeaveItFormatted` |
| [IN-07](../docs/specs/smart-auto-preview-cases.md#IN-07) | Правило C01 Q3 | Дойти до границы подписи и изменить адрес на https://example.org/v2 | Тест | `ComposerPreviewTransitionsTest.editNestedLinkUrlAndLeaveItFormatted` |
| [IN-08](../docs/specs/smart-auto-preview-cases.md#IN-08) | Правило C01 Q3 | Щёлкнуть по «второе», затем по «третье» | Тест | `ComposerCatalogTest.clickingInnerThenOuterEmphasisKeepsAllLetters` |
| [IN-09](../docs/specs/smart-auto-preview-cases.md#IN-09) | Правило C01 Q3 | Пройти последовательно через три слова | Тест | `ComposerCatalogTest.plainInputAndSequentialInlineReveals` |
| [IN-10](../docs/specs/smart-auto-preview-cases.md#IN-10) | Правило C01 Q11 | Щёлкнуть по правой половине последней буквы, ввести ! | Тест | `ComposerGestureTest.clickOnLastLetterKeepsFormattingWhileClickBeyondLeavesIt` |
| [IN-11](../docs/specs/smart-auto-preview-cases.md#IN-11) | Правило C01 Q11 | Щёлкнуть в свободной области справа, ввести ! | Тест | `ComposerGestureTest.clickOnLastLetterKeepsFormattingWhileClickBeyondLeavesIt` |
| [IN-12](../docs/specs/smart-auto-preview-cases.md#IN-12) | Правило C01 Q11 | Щёлкнуть у правого края последней буквы, ввести ! | Тест | `ComposerGestureTest.clickOnLastLetterKeepsFormattingWhileClickBeyondLeavesIt` |
| [IN-13](../docs/specs/smart-auto-preview-cases.md#IN-13) | Правило C01 Q11 | Щёлкнуть справа вне подписи и ввести ! | Тест | `ComposerGestureTest.clickOnLastLetterKeepsFormattingWhileClickBeyondLeavesIt` |
| [IN-14](../docs/specs/smart-auto-preview-cases.md#IN-14) | Правило C02 Q11 | Щёлкнуть в пробеле после оформленного слова и ввести X | Тест | `ComposerGestureTest.clickInTheSpaceAfterALinkTypesOutsideTheDestination` |
| [IN-15](../docs/specs/smart-auto-preview-cases.md#IN-15) | Контроль C01 | Увести фокус и вернуться | Не проверено | Нужен цикл ухода и возврата фокуса с незакрытой парой. |
| [IN-16](../docs/specs/smart-auto-preview-cases.md#IN-16) | Контроль C01 | Перевести каретку в соседнюю строку и скопировать всё | Часть | `ComposerPreviewTransitionsTest.eitherDirectionCopiesTheCoveredLinkWithoutItsNeighbour` Обратные косые черты при копировании сохранены. Начертание текста отдельно не измерено. |
| [IN-17](../docs/specs/smart-auto-preview-cases.md#IN-17) | Контроль C01 | Перейти в код и обратно | Тест | `ComposerCatalogBoundariesTest.openingThenLeavingInlineCodeKeepsStarsLiteral` |
| [IN-18](../docs/specs/smart-auto-preview-cases.md#IN-18) | Контроль C01 | Добавить и удалить пустую строку перед --- | Тест | `ComposerCatalogBoundariesTest.setextReparseDoesNotLoseTheOriginalMarkers` |

### NAV

| ID | Вид и основание | Действие | Проверка | Метод или оставшаяся работа |
|---|---|---|---|---|
| [NAV-01](../docs/specs/smart-auto-preview-cases.md#NAV-01) | Правило C02 | →, затем ← | Тест | `ComposerCatalogTest.plainMovementAndLimits` |
| [NAV-02](../docs/specs/smart-auto-preview-cases.md#NAV-02) | Правило C02 | ←, затем ↑ | Тест | `ComposerCatalogTest.plainMovementAndLimits` |
| [NAV-03](../docs/specs/smart-auto-preview-cases.md#NAV-03) | Правило C02 | →, затем ↓ | Тест | `ComposerCatalogTest.plainMovementAndLimits` |
| [NAV-04](../docs/specs/smart-auto-preview-cases.md#NAV-04) | Правило C06 | M+← дважды | Тест | `ComposerCatalogTest.wordStopsAndIdentifiers` |
| [NAV-05](../docs/specs/smart-auto-preview-cases.md#NAV-05) | Правило C06 | M+→ дважды | Тест | `ComposerCatalogTest.wordStopsAndIdentifiers` |
| [NAV-06](../docs/specs/smart-auto-preview-cases.md#NAV-06) | Правило C06 | M+← | Тест | `ComposerCatalogTest.wordStopsAndIdentifiers` |
| [NAV-07](../docs/specs/smart-auto-preview-cases.md#NAV-07) | Правило C06 C08 | M+← и M+Shift+→ | Тест | `ComposerCatalogBoundariesTest.identifierSelectionPreservesDirection` |
| [NAV-08](../docs/specs/smart-auto-preview-cases.md#NAV-08) | Правило C06 C08 | M+Shift+← | Тест | `ComposerCatalogBoundariesTest.identifierSelectionPreservesDirection` |
| [NAV-09](../docs/specs/smart-auto-preview-cases.md#NAV-09) | Правило C06 C12 | M+→ трижды | Тест | `ComposerCatalogTest.wordStopsAndIdentifiers` |
| [NAV-10](../docs/specs/smart-auto-preview-cases.md#NAV-10) | Правило C02 Q18 | Из середины первой строки три раза ↓ | Тест | `ComposerPreviewTransitionsTest.arrowMovementRestoresTheTargetColumnAcrossShortAndEmptyLines` |
| [NAV-11](../docs/specs/smart-auto-preview-cases.md#NAV-11) | Правило C02 Q18 | Трижды Shift+↑ | Тест | `ComposerPreviewTransitionsTest.arrowMovementRestoresTheTargetColumnAcrossShortAndEmptyLines` |
| [NAV-12](../docs/specs/smart-auto-preview-cases.md#NAV-12) | Правило C02 Q18 | ↓ внутри визуального переноса | Тест | `ComposerStructureTest.aWrappedItemUsesVisualRowsWithoutInsertingMarkers` |
| [NAV-13](../docs/specs/smart-auto-preview-cases.md#NAV-13) | Правило C02 Q18 | Щёлкнуть в середине «цель», когда адрес ещё раскрыт | Тест | `ComposerPreviewTransitionsTest.hidingThePreviousUrlKeepsTheClickedRowInPlace` |
| [NAV-14](../docs/specs/smart-auto-preview-cases.md#NAV-14) | Правило C13 Q14 | M+→ | Тест | `ComposerListTest.wordShortcutsIncludeTheNextPrefixAndItsFirstWord` |
| [NAV-15](../docs/specs/smart-auto-preview-cases.md#NAV-15) | Правило C13 Q14 | M+Shift+→ | Тест | `ComposerListTest.wordShortcutsIncludeTheNextPrefixAndItsFirstWord` |
| [NAV-16](../docs/specs/smart-auto-preview-cases.md#NAV-16) | Правило C13 Q14 Q16 | M+Shift+→, копировать | Тест | `ComposerPreviewTransitionsTest.wordSelectionIncludesMarkdownUntilTheNextSpace` |
| [NAV-17](../docs/specs/smart-auto-preview-cases.md#NAV-17) | Правило C13 | M+Shift+→ | Тест | `ComposerWordNavigationTest.shiftRightSkipsBlankLinesAndIndentationBeforeTheFirstWord` |
| [NAV-18](../docs/specs/smart-auto-preview-cases.md#NAV-18) | Правило C13 | M+Shift+→ | Тест | `ComposerWordNavigationTest.shiftRightAlsoCrossesTrailingSpacesBeforeTheBreak` |
| [NAV-19](../docs/specs/smart-auto-preview-cases.md#NAV-19) | Правило C13 | M+Shift+→ | Тест | `ComposerWordNavigationTest.shiftRightSkipsBlankLinesAndIndentationBeforeTheFirstWord` |
| [NAV-20](../docs/specs/smart-auto-preview-cases.md#NAV-20) | Контроль C02 | Перейти к началу абзаца, затем к предыдущему. На Mac Option+↑, на остальных настольных платформах Ctrl+↑ | Тест | `ComposerCatalogLayoutTest.paragraphNavigationAndHeaderClickPreserveTextMetrics` |

### DEL

| ID | Вид и основание | Действие | Проверка | Метод или оставшаяся работа |
|---|---|---|---|---|
| [DEL-01](../docs/specs/smart-auto-preview-cases.md#DEL-01) | Правило C08 | M+Backspace | Тест | `ComposerCatalogTest.wordDeletionAndUndo` |
| [DEL-02](../docs/specs/smart-auto-preview-cases.md#DEL-02) | Правило C12 | M+Delete | Тест | `ComposerCatalogTest.wordDeletionAndUndo` |
| [DEL-03](../docs/specs/smart-auto-preview-cases.md#DEL-03) | Правило C08 | M+Backspace | Тест | `ComposerCatalogTest.wordDeletionAndUndo` |
| [DEL-04](../docs/specs/smart-auto-preview-cases.md#DEL-04) | Правило C12 | M+Delete | Тест | `ComposerCatalogTest.wordDeletionAndUndo` |
| [DEL-05](../docs/specs/smart-auto-preview-cases.md#DEL-05) | Правило C08 | M+Backspace | Тест | `ComposerCatalogTest.wordDeletionAndUndo` |
| [DEL-06](../docs/specs/smart-auto-preview-cases.md#DEL-06) | Правило C12 | M+Delete | Тест | `ComposerCatalogTest.wordDeletionAndUndo` |
| [DEL-07](../docs/specs/smart-auto-preview-cases.md#DEL-07) | Правило C08 C12 | Соответственно M+Backspace или M+Delete | Тест | `ComposerCatalogTest.wordDeletionAndUndo` |
| [DEL-08](../docs/specs/smart-auto-preview-cases.md#DEL-08) | Правило C08 C12 | M+Delete | Тест | `ComposerCatalogTest.wordDeletionAndUndo` |
| [DEL-09](../docs/specs/smart-auto-preview-cases.md#DEL-09) | Правило C08 C12 | M+Backspace слева, M+Delete справа | Тест | `ComposerCatalogTest.noHistoryStepAtTheEdgeAndNoStaleRedo` |
| [DEL-10](../docs/specs/smart-auto-preview-cases.md#DEL-10) | Правило C08 C12 | M+Backspace и отдельно M+Delete | Тест | `ComposerCatalogTest.reverseWordSelectionDeletesOnlyTheSelectedRange` |
| [DEL-11](../docs/specs/smart-auto-preview-cases.md#DEL-11) | Правило C08 C12 | M+Backspace в конце слова | Тест | `ComposerWordNavigationTest.wordDeletionCrossesSoftWraps` |
| [DEL-12](../docs/specs/smart-auto-preview-cases.md#DEL-12) | Правило C08 | M+Backspace | Тест | `ComposerCatalogTest.wordDeletionAndUndo` |
| [DEL-13](../docs/specs/smart-auto-preview-cases.md#DEL-13) | Правило C12 | M+Delete | Тест | `ComposerCatalogTest.wordDeletionAndUndo` |
| [DEL-14](../docs/specs/smart-auto-preview-cases.md#DEL-14) | Правило C08 | Дважды M+Backspace | Тест | `ComposerCatalogCommandsTest.directDeleteAndIndentationCommands` |
| [DEL-15](../docs/specs/smart-auto-preview-cases.md#DEL-15) | Правило C08 C12 | Удалить слово в сторону букв | Тест | `ComposerCatalogTest.wordDeletionAndUndo` |
| [DEL-16](../docs/specs/smart-auto-preview-cases.md#DEL-16) | Правило C08 C12 | Удалить слово снаружи в сторону букв | Тест | `ComposerCatalogTest.wordDeletionAndUndo` |
| [DEL-17](../docs/specs/smart-auto-preview-cases.md#DEL-17) | Контроль C08 C12 | M+Backspace, M+Delete, затем вставка | Часть | `ComposerWordNavigationTest.readOnlyDraftIgnoresWordDeletion` Проверен запрет удаления слова. Не проверена вставка с активным выделением в read-only. |

### SEL

| ID | Вид и основание | Действие | Проверка | Метод или оставшаяся работа |
|---|---|---|---|---|
| [SEL-01](../docs/specs/smart-auto-preview-cases.md#SEL-01) | Правило C18 Q6 | Один клик внутри «сайт» | Тест | `ComposerGestureTest.clickAnInlineLinkForEditingOnly` |
| [SEL-02](../docs/specs/smart-auto-preview-cases.md#SEL-02) | Правило C18 Q6 | Ctrl+клик, отдельно ⌘+клик | Тест | `ComposerGestureTest.modifiedClickOpensAnApprovedUrlOnceWithoutChangingSelection` |
| [SEL-03](../docs/specs/smart-auto-preview-cases.md#SEL-03) | Контроль C18 Q6 | Нажать и отпустить, не двигая мышь | Тест | `ComposerGestureTest.macControlClickUsesThePhysicalButtonInsteadOfOpeningTheContextMenu` |
| [SEL-04](../docs/specs/smart-auto-preview-cases.md#SEL-04) | Правило C18 Q6 | Нажать Ctrl/⌘ и протянуть мышью через подпись | Тест | `ComposerGestureTest.aModifiedDragThroughANestedLinkNeverOpensIt` |
| [SEL-05](../docs/specs/smart-auto-preview-cases.md#SEL-05) | Контроль C18 Q6 | Ctrl/⌘+клик | Тест | `ComposerGestureTest.linkWithDisallowedSchemeDoesNotOpen` |
| [SEL-06](../docs/specs/smart-auto-preview-cases.md#SEL-06) | Правило C18 Q6 | Долго нажать, затем закрыть меню | Часть | `ComposerGestureTest.touchLongPressOffersTheLinkButDoesNotOpenItImmediately` Долгое нажатие и выбор проверены в эмуляции. Нужно закрытие меню без выбора на устройстве. |
| [SEL-07](../docs/specs/smart-auto-preview-cases.md#SEL-07) | Правило C18 Q6 | Выбрать «Открыть ссылку» один раз | Тест | `ComposerGestureTest.touchLongPressOffersTheLinkButDoesNotOpenItImmediately` |
| [SEL-08](../docs/specs/smart-auto-preview-cases.md#SEL-08) | Правило C18 Q6 | Дважды щёлкнуть по первой букве | Тест | `ComposerGestureTest.doubleClickNearBeginningOfFormattedWordUsesTheOriginalGlyph` |
| [SEL-09](../docs/specs/smart-auto-preview-cases.md#SEL-09) | Правило C18 Q6 | Тройной клик во второй визуальной части | Тест | `ComposerGestureTest.tripleClickOnSecondWrappedRowSelectsOneLogicalLine` |
| [SEL-10](../docs/specs/smart-auto-preview-cases.md#SEL-10) | Правило C18 Q6 | Тройной клик по «пункт» | Тест | `ComposerGestureTest.tripleClickSelectsOneListItemWithItsOriginalSeparator` |
| [SEL-11](../docs/specs/smart-auto-preview-cases.md#SEL-11) | Правило C17 Q4 | Нажать мышь в обычном тексте, протянуть через обе конструкции и отпустить | Тест | `ComposerPreviewTransitionsTest.aDragAndContinuedShiftSelectionKeepTheInitialLayout` |
| [SEL-12](../docs/specs/smart-auto-preview-cases.md#SEL-12) | Правило C17 Q4 | Отпустить Shift, затем повторить Shift+→ | Тест | `ComposerPreviewTransitionsTest.aDragAndContinuedShiftSelectionKeepTheInitialLayout` |
| [SEL-13](../docs/specs/smart-auto-preview-cases.md#SEL-13) | Правило C17 Q4 | Сужать его с Shift до якоря | Часть | `ComposerWordNavigationTest.reversingOverTheBreakStopsAtTheAnchorBeforeExpandingAgain` Проверен возврат к якорю по словам. Нужна последовательность через скрытый URL. |
| [SEL-14](../docs/specs/smart-auto-preview-cases.md#SEL-14) | Правило C17 Q16 | Копировать, затем заменить на «рт» | Тест | `ComposerPreviewTransitionsTest.copyingPartialLabelsInBothDirectionsAndReplacingBoldLetters` |
| [SEL-15](../docs/specs/smart-auto-preview-cases.md#SEL-15) | Правило C17 Q16 | Копировать в обе стороны | Тест | `ComposerPreviewTransitionsTest.copyingPartialLabelsInBothDirectionsAndReplacingBoldLetters` |
| [SEL-16](../docs/specs/smart-auto-preview-cases.md#SEL-16) | Правило C17 Q16 | Выделить «До слово» от начала абзаца до последней буквы ссылки, копировать | Тест | `ComposerPreviewTransitionsTest.eitherDirectionCopiesTheCoveredLinkWithoutItsNeighbour` |
| [SEL-17](../docs/specs/smart-auto-preview-cases.md#SEL-17) | Правило C17 Q16 | Выделить от конца первой ссылки назад через жирное слово до начала текста | Тест | `ComposerPreviewTransitionsTest.eitherDirectionCopiesTheCoveredLinkWithoutItsNeighbour` |
| [SEL-18](../docs/specs/smart-auto-preview-cases.md#SEL-18) | Правило C17 Q16 | M+A и M+C | Тест | `ComposerPreviewTransitionsTest.selectAllCopiesTheLongDraftIncludingCrlfAndMarkdown` |
| [SEL-19](../docs/specs/smart-auto-preview-cases.md#SEL-19) | Правило C18 Q10 | Начать протягивание на квадрате и закончить на слове | Тест | `ComposerGestureTest.checkboxDragSelectsTextWithoutToggling` |
| [SEL-20](../docs/specs/smart-auto-preview-cases.md#SEL-20) | Контроль C17 Q4 | Продолжить протягивание с прокруткой, вернуться к началу | Не проверено | Требуется непрерывное протягивание за нижнюю границу с проверкой прокрутки и якоря после отпускания. |

### LIST

| ID | Вид и основание | Действие | Проверка | Метод или оставшаяся работа |
|---|---|---|---|---|
| [LIST-01](../docs/specs/smart-auto-preview-cases.md#LIST-01) | Правило C26 | Ввести 1, затем ) отдельными событиями | Тест | `ComposerListRemovalTest.closingANumberedMarkerInsertsASpaceAndStartsAList` |
| [LIST-02](../docs/specs/smart-auto-preview-cases.md#LIST-02) | Правило C26 | Напечатать ) и затем А | Тест | `ComposerListRemovalTest.closingANumberedMarkerInsertsASpaceAndStartsAList` |
| [LIST-03](../docs/specs/smart-auto-preview-cases.md#LIST-03) | Правило C26 C28 | Сразу нажать пробел, затем А | Тест | `ComposerListTest.typingSpaceRightAfterAnAutomaticSpaceKeepsOneSeparator` |
| [LIST-04](../docs/specs/smart-auto-preview-cases.md#LIST-04) | Правило C28 | Нажать пробел повторно | Тест | `ComposerListTest.automaticSpaceIsConsumedOnceAndOnlyAtTheInsertionPoint` |
| [LIST-05](../docs/specs/smart-auto-preview-cases.md#LIST-05) | Правило C28 | Напечатать пробел вручную | Тест | `ComposerCatalogBoundariesTest.automaticSpacesAreNotStickyAfterNavigationOrInCode` |
| [LIST-06](../docs/specs/smart-auto-preview-cases.md#LIST-06) | Правило C26 | Напечатать ) | Тест | `ComposerListRemovalTest.ordinaryClosingParenthesesDoNotStartLists` |
| [LIST-07](../docs/specs/smart-auto-preview-cases.md#LIST-07) | Правило C26 | Напечатать ) и пробел | Тест | `ComposerCatalogBoundariesTest.automaticSpacesAreNotStickyAfterNavigationOrInCode` |
| [LIST-08](../docs/specs/smart-auto-preview-cases.md#LIST-08) | Правило C26 | Дважды →, затем ← | Тест | `ComposerCatalogCommandsTest.movingThroughAnExistingMarkerDoesNotChangeSpacing` |
| [LIST-09](../docs/specs/smart-auto-preview-cases.md#LIST-09) | Контроль C26 | Ввести точку и 14 | Тест | `ComposerCatalogBoundariesTest.automaticSpacesAreNotStickyAfterNavigationOrInCode` |
| [LIST-10](../docs/specs/smart-auto-preview-cases.md#LIST-10) | Правило C15 Q1 | Пройти по каждому номеру, покинуть поле, отправить | Часть | `ComposerListTest.sendingPreservesBothSeparatorsAndManualGapsInTheBubble` Отправка и выравнивание проверены отдельно. Нет общего прохода с потерей фокуса при ширине 100). |
| [LIST-11](../docs/specs/smart-auto-preview-cases.md#LIST-11) | Правило C15 Q1 | Войти в текст среднего пункта, выйти без правки | Тест | `ComposerCatalogCommandsTest.blankLineAndManualNumbersSurviveReturningToTheItem` |
| [LIST-12](../docs/specs/smart-auto-preview-cases.md#LIST-12) | Правило C16 Q2 | Shift+Enter, отдельно Ctrl+Enter | Тест | `ComposerCatalogTest.continuationPrefixAndCheckbox` |
| [LIST-13](../docs/specs/smart-auto-preview-cases.md#LIST-13) | Правило C16 Q2 | Shift+Enter | Тест | `ComposerCatalogTest.continuationPrefixAndCheckbox` |
| [LIST-14](../docs/specs/smart-auto-preview-cases.md#LIST-14) | Правило C16 Q2 Q10 | Ctrl+Enter | Тест | `ComposerCatalogTest.continuationPrefixAndCheckbox` |
| [LIST-15](../docs/specs/smart-auto-preview-cases.md#LIST-15) | Правило C16 Q2 | Shift+Enter | Тест | `ComposerCatalogTest.continuationPrefixAndCheckbox` |
| [LIST-16](../docs/specs/smart-auto-preview-cases.md#LIST-16) | Правило C16 Q2 | Enter без модификатора | Тест | `ComposerListTest.sendingPreservesBothSeparatorsAndManualGapsInTheBubble` |
| [LIST-17](../docs/specs/smart-auto-preview-cases.md#LIST-17) | Правило C16 Q9 | Shift+Enter | Тест | `ComposerCatalogCommandsTest.splittingAtTheCaretCreatesOneItem` |
| [LIST-18](../docs/specs/smart-auto-preview-cases.md#LIST-18) | Правило C16 C20 Q9 | Option/Alt+Enter | Тест | `ComposerListTest.splitAndContinuationUseDistinctCommands` |
| [LIST-19](../docs/specs/smart-auto-preview-cases.md#LIST-19) | Правило C16 Q7 | Ctrl+Enter | Тест | `ComposerCatalogTest.continuousListEditRestoresSelectionAndOriginalGaps` |
| [LIST-20](../docs/specs/smart-auto-preview-cases.md#LIST-20) | Правило C16 Q7 | Shift+Enter | Тест | `ComposerListTest.aWiderNumberAlsoShiftsItsDescendantsAndStopsAtADifferentDelimiter` |
| [LIST-21](../docs/specs/smart-auto-preview-cases.md#LIST-21) | Правило C16 Q7 | Shift+Enter | Тест | `ComposerListTest.aWiderNumberAlsoShiftsItsDescendantsAndStopsAtADifferentDelimiter` |
| [LIST-22](../docs/specs/smart-auto-preview-cases.md#LIST-22) | Правило C16 Q7 | Создать промежуточный пункт, сразу Backspace | Тест | `ComposerListTest.removingANewItemPreservesAManualGapAndTextLookingLikeATask` |
| [LIST-23](../docs/specs/smart-auto-preview-cases.md#LIST-23) | Правило C16 Q8 | Tab | Тест | `ComposerCatalogCommandsTest.tabAndShiftTabMoveDescendantsExactlyOnce` |
| [LIST-24](../docs/specs/smart-auto-preview-cases.md#LIST-24) | Правило C16 Q8 | Shift+Tab | Тест | `ComposerCatalogCommandsTest.tabAndShiftTabMoveDescendantsExactlyOnce` |
| [LIST-25](../docs/specs/smart-auto-preview-cases.md#LIST-25) | Правило C16 Q8 | Tab, затем Shift+Tab | Тест | `ComposerListTest.movingAParentAlsoMovesItsChildrenOnceAndPreservesDirection` |
| [LIST-26](../docs/specs/smart-auto-preview-cases.md#LIST-26) | Правило C16 Q8 | Дважды Shift+Enter | Тест | `ComposerListTest.emptyNestedItemMovesUpBeforeExiting` |
| [LIST-27](../docs/specs/smart-auto-preview-cases.md#LIST-27) | Правило C16 Q8 | Tab и Shift+Tab в настольном приложении | Тест | `ComposerCatalogLayoutTest.resizeThemeAndTabKeepTheLogicalSelection` |
| [LIST-28](../docs/specs/smart-auto-preview-cases.md#LIST-28) | Правило C16 Q10 | Кликнуть по квадрату, затем отменить | Тест | `ComposerGestureTest.checkboxClickTogglesOnlyOneMarkerAndSupportsUndo` |
| [LIST-29](../docs/specs/smart-auto-preview-cases.md#LIST-29) | Правило C16 Q10 | Кликнуть по квадрату и отдельно по номеру | Тест | `ComposerCatalogCommandsTest.numberAndCheckboxHaveIndependentClickTargets` |
| [LIST-30](../docs/specs/smart-auto-preview-cases.md#LIST-30) | Контроль C16 Q2 | Ctrl+Enter | Тест | `ComposerListTest.quotedTasksKeepTheirPrefixAndCrLf` |

### ROW

| ID | Вид и основание | Действие | Проверка | Метод или оставшаяся работа |
|---|---|---|---|---|
| [ROW-01](../docs/specs/smart-auto-preview-cases.md#ROW-01) | Правило C20 Q9 | Option+Enter, до первого символа | Тест | `ComposerPreviewTransitionsTest.emptyContinuationCaretIsPaintedAtTheItemColumnAtTheEndAndBetweenItems` |
| [ROW-02](../docs/specs/smart-auto-preview-cases.md#ROW-02) | Правило C20 Q9 | Alt+Enter, ввести одну букву и удалить её | Тест | `ComposerCatalogCommandsTest.deletingTheOnlyLetterRestoresTheHangingColumn` |
| [ROW-03](../docs/specs/smart-auto-preview-cases.md#ROW-03) | Правило C20 Q9 | Alt+Enter, затем ← и → | Тест | `ComposerListTest.optionEnterKeepsTheTextColumnAndSkipsTheIndentInBothDirections` |
| [ROW-04](../docs/specs/smart-auto-preview-cases.md#ROW-04) | Правило C20 Q9 | Alt+Enter, щёлкнуть левее продолжения, напечатать В | Тест | `ComposerListTest.optionEnterKeepsTheTextColumnAndSkipsTheIndentInBothDirections` |
| [ROW-05](../docs/specs/smart-auto-preview-cases.md#ROW-05) | Правило C20 Q9 | Shift+← и Shift+→ | Тест | `ComposerListTest.optionEnterKeepsTheTextColumnAndSkipsTheIndentInBothDirections` |
| [ROW-06](../docs/specs/smart-auto-preview-cases.md#ROW-06) | Правило C20 Q9 | Backspace, затем Undo | Тест | `ComposerCatalogBoundariesTest.continuationJoinIsOneReversibleStep` |
| [ROW-07](../docs/specs/smart-auto-preview-cases.md#ROW-07) | Правило C20 Q9 | Delete, затем Undo | Тест | `ComposerCatalogBoundariesTest.continuationJoinIsOneReversibleStep` |
| [ROW-08](../docs/specs/smart-auto-preview-cases.md#ROW-08) | Правило C20 Q6 | Тройной клик по «текст» и ввод В | Тест | `ComposerGestureTest.replacingATripleClickedContinuationKeepsItsIndent` |
| [ROW-09](../docs/specs/smart-auto-preview-cases.md#ROW-09) | Правило C20 Q2 | Shift+Enter | Тест | `ComposerListTest.enterOnABlankHangingLineStillContinuesTheParent` |
| [ROW-10](../docs/specs/smart-auto-preview-cases.md#ROW-10) | Правило C20 Q2 Q9 | Дважды Alt+Enter, набрать А и нажать Shift+Enter | Тест | `ComposerListTest.optionEnterWorksBeforeAnyTextAndAfterSeveralBreaks` |
| [ROW-11](../docs/specs/smart-auto-preview-cases.md#ROW-11) | Правило C22 C23 Q15 | Shift+Enter, сразу Backspace | Тест | `ComposerListTest.backspaceRemovesTheWholeNewMarkerBeforeFollowingText` |
| [ROW-12](../docs/specs/smart-auto-preview-cases.md#ROW-12) | Правило C22 Q15 | Ctrl+Enter, Backspace | Тест | `ComposerCatalogCommandsTest.splittingAtTheCaretCreatesOneItem` |
| [ROW-13](../docs/specs/smart-auto-preview-cases.md#ROW-13) | Правило C22 Q15 | Ctrl+Enter, Backspace | Тест | `ComposerListTest.removingANewItemPreservesAManualGapAndTextLookingLikeATask` |
| [ROW-14](../docs/specs/smart-auto-preview-cases.md#ROW-14) | Правило C23 C22 | Создать 4) и удалить, не отпуская Shift. Затем удалить пустую строку | Тест | `ComposerCatalogTest.keepingShiftHeldAcrossEnterAndBackspaceExitsOnce` |
| [ROW-15](../docs/specs/smart-auto-preview-cases.md#ROW-15) | Контроль C23 | Вместо KeyDown подать системное удаление одного предыдущего символа | Тест | `AuroraComposerKeyboardTest.nativeBackspaceClearsANewListItemBeforeFollowingText` |
| [ROW-16](../docs/specs/smart-auto-preview-cases.md#ROW-16) | Правило C23 | Backspace | Тест | `ComposerListTest.backspaceAlsoClearsAnEmptyNumberWithoutItsTrailingSpace` |
| [ROW-17](../docs/specs/smart-auto-preview-cases.md#ROW-17) | Правило C16 Q15 | Backspace, затем второй Backspace | Тест | `ComposerCatalogTest.backspaceLeavesTextThenJoinsThePreviousItem` |
| [ROW-18](../docs/specs/smart-auto-preview-cases.md#ROW-18) | Правило C16 Q15 | Backspace | Тест | `ComposerListTest.backspaceRemovesThePrefixButAnInnerBackspaceOnlyDeletesOneCharacter` |
| [ROW-19](../docs/specs/smart-auto-preview-cases.md#ROW-19) | Правило C16 Q15 | Backspace | Тест | `ComposerCatalogTest.backspaceLeavesTextThenJoinsThePreviousItem` |
| [ROW-20](../docs/specs/smart-auto-preview-cases.md#ROW-20) | Правило C25 C27 | Delete | Тест | `ComposerCatalogCommandsTest.deletingCompleteRowsKeepsIntentionalNumbering` |
| [ROW-21](../docs/specs/smart-auto-preview-cases.md#ROW-21) | Правило C25 C27 | Backspace, отдельно M+Delete | Тест | `ComposerCatalogBoundariesTest.rowRemovalRespectsTheUserSelectionAndCrlf` |
| [ROW-22](../docs/specs/smart-auto-preview-cases.md#ROW-22) | Правило C27 | Backspace | Тест | `ComposerListRemovalTest.completeRowsWithoutTheirSeparatorsLeaveNoEmptyItem` |
| [ROW-23](../docs/specs/smart-auto-preview-cases.md#ROW-23) | Правило C25 C27 | Delete | Тест | `ComposerCatalogCommandsTest.deletingCompleteRowsKeepsIntentionalNumbering` |
| [ROW-24](../docs/specs/smart-auto-preview-cases.md#ROW-24) | Правило C25 C27 | Удалить выделение с уже включённым CRLF | Тест | `ComposerCatalogBoundariesTest.rowRemovalRespectsTheUserSelectionAndCrlf` |
| [ROW-25](../docs/specs/smart-auto-preview-cases.md#ROW-25) | Правило C25 C27 | Backspace | Тест | `ComposerCatalogBoundariesTest.rowRemovalRespectsTheUserSelectionAndCrlf` |
| [ROW-26](../docs/specs/smart-auto-preview-cases.md#ROW-26) | Правило C25 C27 | Delete | Тест | `ComposerListRemovalTest.deletingABulletClosesOnlyItsOwnRow` |
| [ROW-27](../docs/specs/smart-auto-preview-cases.md#ROW-27) | Правило C25 | Delete | Тест | `ComposerListRemovalTest.deletingOneLineClosesTheGapAndAdjustsFollowingChildren` |
| [ROW-28](../docs/specs/smart-auto-preview-cases.md#ROW-28) | Правило C25 | Backspace | Тест | `ComposerListRemovalTest.removingANestedItemLeavesParentNumbersAlone` |
| [ROW-29](../docs/specs/smart-auto-preview-cases.md#ROW-29) | Правило C25 | Delete | Тест | `ComposerCatalogCommandsTest.deletingCompleteRowsKeepsIntentionalNumbering` |
| [ROW-30](../docs/specs/smart-auto-preview-cases.md#ROW-30) | Правило C27 | Удалить полную строку | Тест | `ComposerStructureTest.deletingAWholeItemKeepsAnIndependentBlankLine` |
| [ROW-31](../docs/specs/smart-auto-preview-cases.md#ROW-31) | Риск C16 Q2 Q15 | Shift+Enter и отдельно Backspace | Тест | `ComposerStructureTest.anIndentedRootExitsButAnActualChildMovesUpOneLevel` |
| [ROW-32](../docs/specs/smart-auto-preview-cases.md#ROW-32) | Риск C16 Q7 Q8 | Shift+Enter на пустом подпункте | Тест | `ComposerStructureTest.promotionOnlyShiftsTheContinuousParentSuffixAndItsChildren` |

### CODE

| ID | Вид и основание | Действие | Проверка | Метод или оставшаяся работа |
|---|---|---|---|---|
| [CODE-01](../docs/specs/smart-auto-preview-cases.md#CODE-01) | Правило C03 | Перейти внутрь кода, затем на «После» | Тест | `ComposerFencePreviewTest.switchingToPreviewKeepsTheLineGrid` |
| [CODE-02](../docs/specs/smart-auto-preview-cases.md#CODE-02) | Правило C03 C05 | Нажать ← и → по языку | Тест | `ComposerCaretAndScrollbarTest.headerCaretFitsTheLabelAndFollowsTheArrowKeys` |
| [CODE-03](../docs/specs/smart-auto-preview-cases.md#CODE-03) | Правило C09 | M+Shift+← | Тест | `ComposerCatalogBoundariesTest.fenceAndLanguageAreSeparateDirectedSteps` |
| [CODE-04](../docs/specs/smart-auto-preview-cases.md#CODE-04) | Правило C09 | M+Shift+← дважды | Тест | `ComposerCatalogBoundariesTest.fenceAndLanguageAreSeparateDirectedSteps` |
| [CODE-05](../docs/specs/smart-auto-preview-cases.md#CODE-05) | Правило C09 C08 | M+Backspace дважды | Тест | `ComposerCatalogBoundariesTest.fenceAndLanguageAreSeparateDirectedSteps` |
| [CODE-06](../docs/specs/smart-auto-preview-cases.md#CODE-06) | Правило C09 C12 | M+Delete | Тест | `ComposerCatalogCommandsTest.directDeleteAndIndentationCommands` |
| [CODE-07](../docs/specs/smart-auto-preview-cases.md#CODE-07) | Правило C09 C12 | M+Delete | Тест | `ComposerCatalogCommandsTest.directDeleteAndIndentationCommands` |
| [CODE-08](../docs/specs/smart-auto-preview-cases.md#CODE-08) | Правило C09 | ← и → по каждому символу | Тест | `ComposerCatalogBoundariesTest.individualFenceStopsAndBothDeletionDirections` |
| [CODE-09](../docs/specs/smart-auto-preview-cases.md#CODE-09) | Правило C09 | Двойной клик по первому, второму или третьему знаку | Тест | `ComposerFenceMouseTest.doubleClickOnAnyOpeningTickSelectsTheThreeTicks` |
| [CODE-10](../docs/specs/smart-auto-preview-cases.md#CODE-10) | Правило C09 | Дважды щёлкнуть по языку, набрать kt | Тест | `ComposerFenceMouseTest.doubleClickOnLanguageInPreviewReplacesOnlyTheLanguage` |
| [CODE-11](../docs/specs/smart-auto-preview-cases.md#CODE-11) | Правило C09 | Начать внутри неё, протянуть на один знак или выполнить Shift+клик | Тест | `ComposerFenceMouseTest.clickingAndDraggingWithinTicksStillUsesIndividualCharacters` |
| [CODE-12](../docs/specs/smart-auto-preview-cases.md#CODE-12) | Правило C10 | Выделить от середины языка до первой строки, повторить в обратную сторону | Тест | `ComposerCodeSelectionTest.selectingAcrossTheHeaderDoesNotFillTheDividerOrLineNumbers` |
| [CODE-13](../docs/specs/smart-auto-preview-cases.md#CODE-13) | Правило C14 | Выделить все три строки, затем тянуть обратно | Тест | `ComposerCodeSelectionTest.selectedCodeBreaksUseOneCellEach` |
| [CODE-14](../docs/specs/smart-auto-preview-cases.md#CODE-14) | Правило C14 | Расширить выделение с Shift через обе границы | Тест | `ComposerCodeSelectionTest.selectedCrlfUsesTheSameWidthAsOneLineFeed` |
| [CODE-15](../docs/specs/smart-auto-preview-cases.md#CODE-15) | Правило C14 | Провести выделением через сгиб | Тест | `ComposerCodeSelectionTest.softWrapDoesNotAddASelectedCell` |
| [CODE-16](../docs/specs/smart-auto-preview-cases.md#CODE-16) | Правило C03 C08 C12 | На каждом из четырёх ↵ отдельно удалить вправо слева и влево справа с M | Тест | `ComposerCatalogBoundariesTest.individualFenceStopsAndBothDeletionDirections` |
| [CODE-17](../docs/specs/smart-auto-preview-cases.md#CODE-17) | Правило C13 | M+Shift+→ | Тест | `ComposerWordNavigationTest.shiftRightDoesNotSkipAnOpeningFenceAfterAnEmptyLine` |
| [CODE-18](../docs/specs/smart-auto-preview-cases.md#CODE-18) | Правило C03 | Ввести первый символ | Тест | `ComposerLivePreviewTest.firstCharacterOfANewCodeLineDoesNotMoveTheCaret` |
| [CODE-19](../docs/specs/smart-auto-preview-cases.md#CODE-19) | Правило C03 | Создать пустую строку сначала внутри, затем за закрывающей тройкой | Тест | `ComposerFencePreviewTest.previewSurfaceDistinguishesEmptyLinesInsideAndAfterTheBlock` |
| [CODE-20](../docs/specs/smart-auto-preview-cases.md#CODE-20) | Правило C03 | Добавить десятую строку в первый блок | Тест | `ComposerCatalogCommandsTest.aTenthLineOnlyWidensItsOwnGutter` |
| [CODE-21](../docs/specs/smart-auto-preview-cases.md#CODE-21) | Контроль C03 | Увести каретку, скопировать и открыть сообщение повторно | Тест | `AuroraUserMarkdownTest.openingLineCodeIsRenderedAndCopiedAfterReloadWithoutChangingSource` |
| [CODE-22](../docs/specs/smart-auto-preview-cases.md#CODE-22) | Риск C16 Q9 | Shift+Enter и Ctrl+Enter | Тест | `ComposerStructureTest.openingCodeDoesNotContinueTheSurroundingList` |
| [CODE-23](../docs/specs/smart-auto-preview-cases.md#CODE-23) | Правило C16 Q9 | Shift+Enter | Тест | `ComposerListTest.codeAndNumericTextDoNotContinue` |
| [CODE-24](../docs/specs/smart-auto-preview-cases.md#CODE-24) | Контроль C03 | Заменить a на длинное выражение и отменить | Часть | `ComposerLivePreviewTest.insertingAndEditingCodeDoesNotMoveSurroundingTextOrTheOtherGutter` Проверены соседние блоки. Не измерены две отдельные вставки встроенного кода на одной строке. |

### BLOCK

| ID | Вид и основание | Действие | Проверка | Метод или оставшаяся работа |
|---|---|---|---|---|
| [BLOCK-01](../docs/specs/smart-auto-preview-cases.md#BLOCK-01) | Правило C19 Q5 | Щёлкнуть по «два» в T | Тест | `ComposerBlockTest.cellClickTargetsTheSourceAndEscapePreservesChanges` |
| [BLOCK-02](../docs/specs/smart-auto-preview-cases.md#BLOCK-02) | Правило C19 Q5 Q12 | Перейти к D и войти в редактирование | Тест | `ComposerBlockTest.movingFromEditedTableToDiagramRestoresTheTable` |
| [BLOCK-03](../docs/specs/smart-auto-preview-cases.md#BLOCK-03) | Правило C19 Q12 | ↓, затем ещё раз ↓ | Тест | `ComposerBlockTest.arrowsFocusTheTableAndMovePastItWithoutEditing` |
| [BLOCK-04](../docs/specs/smart-auto-preview-cases.md#BLOCK-04) | Правило C19 Q12 | ↑, затем ещё раз ↑ | Тест | `ComposerBlockTest.arrowsFocusTheTableAndMovePastItWithoutEditing` |
| [BLOCK-05](../docs/specs/smart-auto-preview-cases.md#BLOCK-05) | Правило C19 Q12 | F2, изменить ячейку, Esc | Тест | `ComposerBlockTest.f2AndEscapeEditOnlyTheFocusedTable` |
| [BLOCK-06](../docs/specs/smart-auto-preview-cases.md#BLOCK-06) | Правило C19 Q12 | F2, установить каретку перед B, Esc, снова F2 | Тест | `ComposerBlockTest.diagramRemembersTheLastEditingPosition` |
| [BLOCK-07](../docs/specs/smart-auto-preview-cases.md#BLOCK-07) | Правило C19 Q12 | До блока вставить строку, затем вернуться в D | Тест | `ComposerBlockTest.diagramCaretTracksEditsBeforeTheBlock` |
| [BLOCK-08](../docs/specs/smart-auto-preview-cases.md#BLOCK-08) | Правило C19 Q12 | Щёлкнуть по числу в последнем столбце | Тест | `ComposerBlockTest.thirdRowCellTargetsItsOwnSource` |
| [BLOCK-09](../docs/specs/smart-auto-preview-cases.md#BLOCK-09) | Контроль C19 Q12 | Щёлкнуть в пустой ячейке, ввести X, Esc | Тест | `ComposerBlockTest.emptyCellAfterEscapedPipeGetsTheInsertion` |
| [BLOCK-10](../docs/specs/smart-auto-preview-cases.md#BLOCK-10) | Правило C19 Q12 | Допечатать значение перед последней границей и перейти за неё | Тест | `ComposerBlockTest.typingAtTheEndOfAnOpenTableDoesNotReplaceTheEditableSource` |
| [BLOCK-11](../docs/specs/smart-auto-preview-cases.md#BLOCK-11) | Правило C19 Q12 | Enter без модификаторов | Тест | `ComposerBlockTest.enterSendsTheFocusedTableOnce` |
| [BLOCK-12](../docs/specs/smart-auto-preview-cases.md#BLOCK-12) | Правило C19 Q17 Q16 | Shift+↓, затем копировать | Тест | `ComposerBlockTest.copyingFromAboveThroughTableExcludesItsFinalSeparator` |
| [BLOCK-13](../docs/specs/smart-auto-preview-cases.md#BLOCK-13) | Правило C19 Q17 | Shift+↓, затем отдельно Shift+↑ | Тест | `ComposerBlockTest.focusedTableSelectsExactlyOnceInEitherDirection` |
| [BLOCK-14](../docs/specs/smart-auto-preview-cases.md#BLOCK-14) | Правило C19 Q17 | Протянуть от середины «После» вверх до середины «До» | Тест | `ComposerBlockTest.backwardDiagramDragCopiesBothFencesWithoutOpening` |
| [BLOCK-15](../docs/specs/smart-auto-preview-cases.md#BLOCK-15) | Правило C19 Q17 Q4 | Начать выделение внутри ячейки и протянуть наружу | Тест | `ComposerBlockTest.replacingAValueInsideTheOpenTableDoesNotSelectTheBlock` |
| [BLOCK-16](../docs/specs/smart-auto-preview-cases.md#BLOCK-16) | Правило C19 Q17 | Расширить выделение по словам или по абзацам до таблицы | Тест | `ComposerPreviewTransitionsTest.wordSelectionAndDeletionCannotLeaveAHalfSelectedTable` |
| [BLOCK-17](../docs/specs/smart-auto-preview-cases.md#BLOCK-17) | Правило C19 Q17 | Выделить только готовую диаграмму, копировать | Тест | `ComposerBlockTest.aFinishedDiagramLeavesAnyLinkDefinitionOutsideItsSelection` |
| [BLOCK-18](../docs/specs/smart-auto-preview-cases.md#BLOCK-18) | Контроль C19 Q5 | Открыть одну ячейку, выйти, открыть диаграмму | Часть | `ComposerBlockTest.nestedBlocksKeepTheirContainerAndTargetCell` Открытие ячейки внутри списка проверено рядом с цитатой. Нет отправки после выхода из обоих блоков. |
| [BLOCK-19](../docs/specs/smart-auto-preview-cases.md#BLOCK-19) | Правило C19 Q19 | Выйти из блока | Тест | `ComposerBlockTest.invalidTableStaysEditable` |
| [BLOCK-20](../docs/specs/smart-auto-preview-cases.md#BLOCK-20) | Правило C19 Q19 | Восстановить --- в проблемной колонке и выйти | Тест | `ComposerBlockTest.repairingTheSeparatorRestoresTheTable` |
| [BLOCK-21](../docs/specs/smart-auto-preview-cases.md#BLOCK-21) | Правило C19 Q19 | Покинуть источник | Тест | `ComposerBlockTest.invalidDiagramsKeepEditableSourceAndAnExplanation` |
| [BLOCK-22](../docs/specs/smart-auto-preview-cases.md#BLOCK-22) | Правило C19 Q19 | Исправить строку и выйти | Тест | `ComposerBlockTest.failedDiagramKeepsItsSourceAndRecoversAfterEditing` |
| [BLOCK-23](../docs/specs/smart-auto-preview-cases.md#BLOCK-23) | Контроль C19 Q19 | Запросить предпросмотр для обеих версий | Часть | `ComposerBlockTest.diagramLengthIsMeasuredInUtf16AndOnlyOnTheBody` Проверена граница UTF-16. Требуется прогон граничных размеров на реальном рендерере. |
| [BLOCK-24](../docs/specs/smart-auto-preview-cases.md#BLOCK-24) | Контроль C19 Q5 | Свернуть и снова открыть | Тест | `ComposerBlockTest.aLongTableIsNotBoundByTheDiagramRendererLimit` |
| [BLOCK-25](../docs/specs/smart-auto-preview-cases.md#BLOCK-25) | Контроль C19 Q19 | Изменить D, завершить второй запрос, затем первый | Тест | `ComposerBlockTest.anEditedDiagramCannotPublishItsStaleBitmap` |
| [BLOCK-26](../docs/specs/smart-auto-preview-cases.md#BLOCK-26) | Контроль C19 Q19 | Завершить запрос, затем выполнить Undo удаления | Тест | `ComposerBlockTest.completionCannotRestoreADeletedDiagramButUndoCan` |
| [BLOCK-27](../docs/specs/smart-auto-preview-cases.md#BLOCK-27) | Контроль C19 Q5 | Клик в нижнюю ячейку, правка, выход, отправка | Часть | `ComposerBlockTest.aLongTableCanBeEditedAndSentAcrossLayoutWindows` Большая таблица и отправка проверены. Нужен клик внизу длинного прокрученного предпросмотра. |

### HIST

| ID | Вид и основание | Действие | Проверка | Метод или оставшаяся работа |
|---|---|---|---|---|
| [HIST-01](../docs/specs/smart-auto-preview-cases.md#HIST-01) | Правило C11 | Набрать по одной букве «новое», Undo, Redo | Тест | `ComposerUndoTest.undoRestoresTheReversedSelectionAfterTypingAReplacementLetterByLetter` |
| [HIST-02](../docs/specs/smart-auto-preview-cases.md#HIST-02) | Правило C11 | Заменить его вставкой многострочного Markdown, затем отменить | Тест | `ComposerUndoTest.undoRestoresTheDirectionOfTheSelectionReplacedByPaste` |
| [HIST-03](../docs/specs/smart-auto-preview-cases.md#HIST-03) | Правило C11 | Набрать ещё одну букву и отменить | Тест | `ComposerUndoTest.leavingAndReturningToTheCaretEndsTheReplacement` |
| [HIST-04](../docs/specs/smart-auto-preview-cases.md#HIST-04) | Правило C11 | Вставить одну букву из буфера, затем Undo | Тест | `ComposerUndoTest.aSinglePastedLetterDoesNotJoinThePrecedingReplacement` |
| [HIST-05](../docs/specs/smart-auto-preview-cases.md#HIST-05) | Правило C11 | Набрать тот же символ, отменить | Тест | `ComposerUndoTest.retypingTheSameLastCharacterDoesNotUndoThePreviousDeletion` |
| [HIST-06](../docs/specs/smart-auto-preview-cases.md#HIST-06) | Правило C11 Q3 | Раскрыть ссылку движением каретки, выйти и выполнить Redo | Тест | `ComposerUndoTest.revealingAndHidingSyntaxDoesNotConsumeUndoOrClearRedo` |
| [HIST-07](../docs/specs/smart-auto-preview-cases.md#HIST-07) | Правило C11 Q10 | Щёлкнуть по квадрату, Undo, Redo | Тест | `ComposerGestureTest.checkboxClickTogglesOnlyOneMarkerAndSupportsUndo` |
| [HIST-08](../docs/specs/smart-auto-preview-cases.md#HIST-08) | Правило C11 Q7 | Undo, затем Redo | Тест | `ComposerCatalogTest.continuousListEditRestoresSelectionAndOriginalGaps` |
| [HIST-09](../docs/specs/smart-auto-preview-cases.md#HIST-09) | Контроль C11 | Вставить поверх выделенного X | Часть | `ComposerUndoTest.undoRestoresTheDirectionOfTheSelectionReplacedByPaste` Отмена вставки проверена. Не проверен конкурирующий формат Markdown и HTML системного буфера. |
| [HIST-10](../docs/specs/smart-auto-preview-cases.md#HIST-10) | Контроль C11 | Ctrl/⌘+Shift+V | Тест | `WindowsRichPasteTest.explicitPlainPasteInsertsUnicodeTextVerbatimAndPlainOnlyFallsBackToCompose` |
| [HIST-11](../docs/specs/smart-auto-preview-cases.md#HIST-11) | Контроль C11 C03 | Вставить внутри абзаца | Тест | `ComposerMarkdownPasteTest.fencedLineCopiedWithWindowsLineEndingBecomesInlineAtTheSelection` |
| [HIST-12](../docs/specs/smart-auto-preview-cases.md#HIST-12) | Контроль C11 C03 | Вставить как форматированный блок между абзацами | Тест | `ComposerMarkdownPasteTest.multilineCodeKeepsIndentationAndBlankLines` |
| [HIST-13](../docs/specs/smart-auto-preview-cases.md#HIST-13) | Контроль C11 C03 | Вставить оформленный фрагмент с собственными кавычками | Тест | `ComposerMarkdownPasteTest.pastedInlineCodeInsideAnExistingFenceInsertsItsLiteralContents` |
| [HIST-14](../docs/specs/smart-auto-preview-cases.md#HIST-14) | Контроль C11 | Вставить обычной командой, затем отменить и выбрать вставку без форматирования | Часть | `WindowsRichPasteTest.ordinaryRichTextRetainsFormatting` Декодирование и вставка проверены раздельно. Нужна цепочка двух форматов через Undo в Windows. |
| [HIST-15](../docs/specs/smart-auto-preview-cases.md#HIST-15) | Контроль C11 | Вставить обычным текстом на прежнее место | Часть | `ComposerLivePreviewTest.copyingASelectionAcrossAStyledParagraphKeepsSourceLineBreaks` Есть проверка копирования Markdown. Нужно вырезание и обратная вставка без форматирования. |
| [HIST-16](../docs/specs/smart-auto-preview-cases.md#HIST-16) | Контроль C11 | Выполнить новую текстовую правку и попытаться повторить старую | Тест | `ComposerCatalogTest.noHistoryStepAtTheEdgeAndNoStaleRedo` |

### FOCUS

| ID | Вид и основание | Действие | Проверка | Метод или оставшаяся работа |
|---|---|---|---|---|
| [FOCUS-01](../docs/specs/smart-auto-preview-cases.md#FOCUS-01) | Правило C17 Q13 | Переключиться в другое приложение и вернуться | Часть | `ComposerFocusTest.temporaryFocusKeepsTheEditingPositionButAnOutsideClickShowsThePreview` Проверены элементы Compose внутри окна. Переход между приложениями ОС вручную не выполнен. |
| [FOCUS-02](../docs/specs/smart-auto-preview-cases.md#FOCUS-02) | Правило C17 Q13 | Открыть меню чата и закрыть без действия | Часть | `ComposerFocusTest.temporaryFocusKeepsTheEditingPositionButAnOutsideClickShowsThePreview` Сохранено обратное выделение при смене фокуса. Не измерена прокрутка при реальном меню чата. |
| [FOCUS-03](../docs/specs/smart-auto-preview-cases.md#FOCUS-03) | Правило C17 Q13 | Клик в свободном месте чата, затем возврат клавиатурой | Тест | `ComposerFocusTest.temporaryFocusKeepsTheEditingPositionButAnOutsideClickShowsThePreview` |
| [FOCUS-04](../docs/specs/smart-auto-preview-cases.md#FOCUS-04) | Правило C17 Q13 | Щёлкнуть по букве другого абзаца и ввести X | Тест | `ComposerFocusTest.temporaryFocusKeepsTheEditingPositionButAnOutsideClickShowsThePreview` |
| [FOCUS-05](../docs/specs/smart-auto-preview-cases.md#FOCUS-05) | Контроль C17 Q13 | Открыть Б, вернуться в А | Не проверено | Переключить два реальных чата с независимыми черновиками и разными открытыми блоками. |
| [FOCUS-06](../docs/specs/smart-auto-preview-cases.md#FOCUS-06) | Правило C16 Q2 | Удерживать Enter до повторных KeyDown и отпустить | Тест | `AuroraComposerKeyboardTest.heldEnterSendsOnceAndShiftEnterReplacesTheSelectionWithALineBreak` |
| [FOCUS-07](../docs/specs/smart-auto-preview-cases.md#FOCUS-07) | Контроль C16 | Нажать Enter, затем Shift+Enter | Тест | `AuroraComposerKeyboardTest.disabledSendStillAllowsEditing` |
| [FOCUS-08](../docs/specs/smart-auto-preview-cases.md#FOCUS-08) | Контроль C16 | ↑ либо ↓, затем удерживать Enter | Часть | `AuroraComposerKeyboardTest.heldEnterAcceptsMarkdownCompletionWithoutSending` Проверен удерживаемый Enter при одной подсказке. Нужен выбор стрелками между несколькими. |
| [FOCUS-09](../docs/specs/smart-auto-preview-cases.md#FOCUS-09) | Контроль C16 | Esc | Тест | `AuroraComposerKeyboardTest.escapeDismissesTheMenuWithoutDeletingTheQuery` |
| [FOCUS-10](../docs/specs/smart-auto-preview-cases.md#FOCUS-10) | Контроль C16 | Enter подтверждает вариант, отпустить клавишу | Тест | `AuroraComposerKeyboardTest.activeImeUsesEnterToFinishCompositionBeforeItCanSend` |
| [FOCUS-11](../docs/specs/smart-auto-preview-cases.md#FOCUS-11) | Контроль C17 Q3 | Редактировать внутри композиции, затем подтвердить | Часть | `ComposerLivePreviewTest.multilineFormattingPreservesBreaksAndImeComposition` Диапазон композиции проверен отдельно. Нужен сеанс реальной клавиатуры IME внутри Markdown. |
| [FOCUS-12](../docs/specs/smart-auto-preview-cases.md#FOCUS-12) | Контроль C23 | Имитировать удаление ровно одного пробела слева | Часть | `AuroraComposerKeyboardTest.nativeBackspaceClearsANewListItemBeforeFollowingText` Проверена системная замена буфера при удалении одного пробела. Не проверена другая системная замена после ухода. |
| [FOCUS-13](../docs/specs/smart-auto-preview-cases.md#FOCUS-13) | Контроль C01 | Допечатать символы и нажать Enter | Тест | `AuroraComposerKeyboardTest.delayedDraftEchoPreservesFollowingInputAndSendsItWithTheAttachment` |
| [FOCUS-14](../docs/specs/smart-auto-preview-cases.md#FOCUS-14) | Контроль C01 | Подтвердить вложение клавишей Enter и отпустить | Тест | `AuroraComposerKeyboardTest.attachmentOnlyDraftSendsOnAFreshEnterAfterConfirmation` |
| [FOCUS-15](../docs/specs/smart-auto-preview-cases.md#FOCUS-15) | Контроль C01 Q16 | Сравнить буфер после M+A, M+C с исходником отправки | Тест | `ComposerBlockTest.copyAndSendTheSameMixedSourceExactlyOnce` |

### VIEW

| ID | Вид и основание | Действие | Проверка | Метод или оставшаяся работа |
|---|---|---|---|---|
| [VIEW-01](../docs/specs/smart-auto-preview-cases.md#VIEW-01) | Правило C01 C03 | Сравнить пассивный черновик и отправленную копию | Часть | `ComposerLivePreviewTest.previewMatchesMessageTextAndStyles` Проверены стили и координаты на отдельных кадрах. Нет общего сравнения всех блоков при равной ширине. |
| [VIEW-02](../docs/specs/smart-auto-preview-cases.md#VIEW-02) | Правило C15 C21 C24 | Измерить X первого номера и Y четырёх строк в поле и сообщении | Тест | `ComposerListRemovalTest.paragraphAfterListHasTheSameCompactGapAsBeforeIt` |
| [VIEW-03](../docs/specs/smart-auto-preview-cases.md#VIEW-03) | Правило C15 C21 | Поставить каретку в абзац и по очереди в оба пункта | Тест | `ComposerPreviewTransitionsTest.cursorAndSelectionDoNotIncludeListMargins` |
| [VIEW-04](../docs/specs/smart-auto-preview-cases.md#VIEW-04) | Правило C24 | Уйти из последнего пункта и вернуться | Тест | `ComposerCatalogCommandsTest.blankLineAndManualNumbersSurviveReturningToTheItem` |
| [VIEW-05](../docs/specs/smart-auto-preview-cases.md#VIEW-05) | Правило C20 C23 | Изменить ширину, сравнить черновик с сообщением | Часть | `ComposerListTest.optionEnterKeepsTheTextColumnAndSkipsTheIndentInBothDirections` Проверен отступ. Не сравнены мягкие переносы с сообщением на двух ширинах. |
| [VIEW-06](../docs/specs/smart-auto-preview-cases.md#VIEW-06) | Правило C03 C05 | Переключать предпросмотр, измерить верх, разделитель и начало тела | Часть | `ComposerFencePreviewTest.switchingToPreviewKeepsTheLineGrid` Проверена сетка и линии номеров. Нужно сравнение всех границ шапки с сообщением при переносе. |
| [VIEW-07](../docs/specs/smart-auto-preview-cases.md#VIEW-07) | Правило C07 | Добавлять строки до первого превышения высоты | Тест | `ComposerCaretAndScrollbarTest.scrollbarOnlyAppearsWhenTheDraftOverflows` |
| [VIEW-08](../docs/specs/smart-auto-preview-cases.md#VIEW-08) | Правило C07 | Потянуть ползунок до начала и конца | Тест | `ComposerCaretAndScrollbarTest.scrollbarReachesBothEndsOfAVirtualizedDraft` |
| [VIEW-09](../docs/specs/smart-auto-preview-cases.md#VIEW-09) | Правило C07 | Нажать команду перехода по словам | Тест | `ComposerWordNavigationTest.wordMovementReturnsToCaretAfterScrollingTheDraftAway` |
| [VIEW-10](../docs/specs/smart-auto-preview-cases.md#VIEW-10) | Правило C07 | Сократить до одной строки | Тест | `ComposerCaretAndScrollbarTest.scrollbarReachesBothEndsOfAVirtualizedDraft` |
| [VIEW-11](../docs/specs/smart-auto-preview-cases.md#VIEW-11) | Контроль C07 Q18 | Пройти стрелками через границу окна разметки, выделить назад | Часть | `ComposerListTest.taskPrefixesRemainReachableWhenTheFirstVisibleRowIsATask` Есть переход через окно списка задач. Нет прохода по обоим краям документа из 180 строк с повторяющимися фразами. |
| [VIEW-12](../docs/specs/smart-auto-preview-cases.md#VIEW-12) | Контроль C03 C07 | Протянуть от языка к телу после прокрутки | Часть | `ComposerCodeSelectionTest.selectionTracksAScrolledHeaderAtNormalDensity` Проверен прокрученный заголовок одного блока. Не проверена обратная протяжка в последнем из нескольких. |
| [VIEW-13](../docs/specs/smart-auto-preview-cases.md#VIEW-13) | Контроль C01 C02 | Изменить ширину во время редактирования, ввести X | Тест | `ComposerCatalogLayoutTest.resizeThemeAndTabKeepTheLogicalSelection` |
| [VIEW-14](../docs/specs/smart-auto-preview-cases.md#VIEW-14) | Контроль C01 C10 | Сменить светлую тему на тёмную и обратно | Часть | `ComposerCatalogLayoutTest.resizeThemeAndTabKeepTheLogicalSelection` Размер, исходник и направление сохранены в обеих темах. Контраст выделения численно не измерен. |
| [VIEW-15](../docs/specs/smart-auto-preview-cases.md#VIEW-15) | Контроль C02 Q18 | Повторить клик по последней букве и переход через короткую строку | Часть | `ComposerCatalogLayoutTest.scalingPreservesLetterHitAndVerticalGoal` При 100%, 125%, 200% проверены попадание по букве и возврат колонки. Осталась проверка обрезки шапки. |

### EDGE

| ID | Вид и основание | Действие | Проверка | Метод или оставшаяся работа |
|---|---|---|---|---|
| [EDGE-01](../docs/specs/smart-auto-preview-cases.md#EDGE-01) | Контроль C02 | ←, затем →. С исходной позиции Backspace, Undo | Тест | `ComposerPreviewSequenceTest.graphemeNavigationAndDeletionPreserveTheSurroundingWords` |
| [EDGE-02](../docs/specs/smart-auto-preview-cases.md#EDGE-02) | Контроль C02 | Передвинуться в обе стороны, удалить знак и отменить | Тест | `ComposerPreviewSequenceTest.graphemeNavigationAndDeletionPreserveTheSurroundingWords` |
| [EDGE-03](../docs/specs/smart-auto-preview-cases.md#EDGE-03) | Вопрос C02 C08 | ← и отдельно Backspace | Вопрос | `ComposerPreviewSequenceTest.graphemeNavigationAndDeletionPreserveTheSurroundingWords` Стрелка проходит два кода. На macOS наблюдалось снятие только ударения. Решить, удалять ли всю графему. После Undo обе единицы на месте. |
| [EDGE-04](../docs/specs/smart-auto-preview-cases.md#EDGE-04) | Контроль C02 Q18 | Клик по буквам на границе направлений, ввести X, отменить | Не проверено | Нужна серия попаданий с двух сторон границы разнонаправленного текста и проверка отмены. |
| [EDGE-05](../docs/specs/smart-auto-preview-cases.md#EDGE-05) | Вопрос C06 | Двигаться по словам и повторить удаление с M | Вопрос | Сравнить границы слов ОС и редактора. Требуется выбор сегментации. Не допускать повреждения текста за пределами выбранной границы. |
| [EDGE-06](../docs/specs/smart-auto-preview-cases.md#EDGE-06) | Контроль C17 C18 | Протянуть ручку выделения через перенос и вызвать меню | Не проверено | Нужен Android с реальными маркерами выделения и долгим нажатием. |
| [EDGE-07](../docs/specs/smart-auto-preview-cases.md#EDGE-07) | Контроль C17 Q13 | Изменить ориентацию, завершить ввод, свернуть клавиатуру | Не проверено | Нужен Android с активной композицией и поворотом устройства. |
| [EDGE-08](../docs/specs/smart-auto-preview-cases.md#EDGE-08) | Контроль C17 Q4 | Потерять фокус до отпускания и вернуться | Не проверено | Требуется прерывание касания системным событием до отпускания на чекбоксе. |
| [EDGE-09](../docs/specs/smart-auto-preview-cases.md#EDGE-09) | Контроль C17 Q13 | Временно перевести фокус между окнами | Не проверено | Нужны два отдельных окна приложения и раздельная история правок. |
| [EDGE-10](../docs/specs/smart-auto-preview-cases.md#EDGE-10) | Вопрос C16 | Shift+Enter, повторить на пустой строке | Вопрос | Решить, когда добавлять &gt; и когда выходить из цитаты. См. CM49–CM61 в каталоге. |
| [EDGE-11](../docs/specs/smart-auto-preview-cases.md#EDGE-11) | Вопрос C16 | Shift+Enter | Вопрос | Есть два возможных разделителя между вторым и третьим пунктом. Сохранять ли пустую строку по образцу CM97, отдельно не решено. |
| [EDGE-12](../docs/specs/smart-auto-preview-cases.md#EDGE-12) | Вопрос C16 | Shift+Enter | Вопрос | CM46 трактует позицию как HTML. Уточнить, действует ли автоматическое продолжение списка. Текст тегов не должен исчезнуть. |
| [EDGE-13](../docs/specs/smart-auto-preview-cases.md#EDGE-13) | Вопрос C02 | Изменить уровень, вернуть назад, сравнить исходник | Вопрос | Проверить, где допустима замена табов пробелами. Посимвольное восстановление через Undo обязательно для истории. |
| [EDGE-14](../docs/specs/smart-auto-preview-cases.md#EDGE-14) | Вопрос C02 Q16 | Копировать, затем заменить | Вопрос | `ComposerMarkerSelectionTest.dragFromEndOfLinkThroughPrecedingText` Сохранить обе внешние части текста. Зафиксировать политику для непарных маркеров в буфере до утверждения точной строки результата. |
| [EDGE-15](../docs/specs/smart-auto-preview-cases.md#EDGE-15) | Вопрос C19 Q17 | Вставить поверх неё новый блок без пустой строки | Вопрос | Проверить, сливаются ли соседние таблицы. Требуется решение о неявном разделителе. Содержимое второго блока теряться не должно. |
| [EDGE-16](../docs/specs/smart-auto-preview-cases.md#EDGE-16) | Вопрос C02 | Попытаться применить одну структурную команду ко всем диапазонам | Вопрос | В текущей модели одна пара границ. Групповое выполнение не заявлено. Не имитировать его серией одиночных действий. |

### FLOW

| ID | Вид и основание | Действие | Проверка | Метод или оставшаяся работа |
|---|---|---|---|---|
| [FLOW-01](../docs/specs/smart-auto-preview-cases.md#FLOW-01) | Контроль C04 C20 C23 | Дополнить третий пункт на новой строке, создать четвёртый и передумать. Не подсказывать клавиши | Человек | `ComposerListTest.removingFourthItemAfterContinuationLeavesTheNextParagraphOutside` Нужен участник. Дополнение в третьем пункте, «Привет» у левого края, нет пустого номера. Записать, где потребовались повторные действия. |
| [FLOW-02](../docs/specs/smart-auto-preview-cases.md#FLOW-02) | Контроль C04 Q3 Q11 | Попросить добавить ! сначала в подпись, затем снаружи и изменить URL | Человек | `ComposerGestureTest.clickOnLastLetterKeepsFormattingWhileClickBeyondLeavesIt` Нужен участник. Оба знака на своих сторонах границы. Проверить исходник копированием. Не произошло лишнего перехода в браузер. |
| [FLOW-03](../docs/specs/smart-auto-preview-cases.md#FLOW-03) | Контроль C04 C14 C11 | Выделить две строки через пустую, заменить, отменить, проверить соседний абзац | Человек | `ComposerCodeSelectionTest.draggingBackwardsAcrossAnEmptyCodeLineOnlySelectsItsRealBreak` Нужен участник. Вернулся исходный код с пустой строкой и направлением выделения. Номера и разделитель не попали в буфер. |
| [FLOW-04](../docs/specs/smart-auto-preview-cases.md#FLOW-04) | Контроль C04 Q5 Q19 | Исправить значение ячейки, затем схему и проверить сообщение перед отправкой | Человек | `ComposerBlockTest.movingFromEditedTableToDiagramRestoresTheTable` Нужен участник. Обе правки сохранены. Видно, как вернуться из исходника. Записать случайные отправки и попытки исправить не тот блок. |
| [FLOW-05](../docs/specs/smart-auto-preview-cases.md#FLOW-05) | Контроль C04 C07 Q13 | Найти вторую, выделить часть, перейти в другое окно и вернуться, заменить | Человек | `ComposerCaretAndScrollbarTest.scrollbarReachesBothEndsOfAVirtualizedDraft` Нужен участник. Изменена только вторая строка. Прокрутка не потеряла цель. Записать повторный поиск и число лишних кликов. |
| [FLOW-06](../docs/specs/smart-auto-preview-cases.md#FLOW-06) | Контроль C04 C01 Q16 | Скопировать весь исходник, сравнить с отправленной тестовой репликой при той же ширине | Человек | `ComposerLivePreviewTest.submittingThePreviewSendsTheOriginalMarkdownOnce` Нужен участник. Номера и значения совпадают. Нет служебных символов, повторной отправки или пропавшей ссылки. Использовать локальный перехват отправки. |

## Примеры CodeMirror 6

В колонке «Команда» записан результат до стандартной обработки клавиши. «ОК» означает успешное выполнение активных ожиданий поля с проверкой истории. Для части строк проверяется сохранность ввода без требования совпасть со сторонним редактором. «Исправлено» отмечает переход от красного к зелёному в 11 ранее отключённых проверках. Обозначения — ¦ каретка, · пробел, ↵ перевод строки, ⇥ табуляция.

| ID | Эталон CM6 | Команда | Сравнение | Поле |
|---|---|---|---|---|
| [CM43](../docs/specs/smart-auto-preview-cases.md#CM43) | one¦ | one¦ | Совпало | ОК |
| [CM46](../docs/specs/smart-auto-preview-cases.md#CM46) | -·&lt;div¦&gt; | -·&lt;div↵-·¦&gt; | Расхождение | ОК |
| [CM49](../docs/specs/smart-auto-preview-cases.md#CM49) | &gt;·one↵&gt;·¦ | &gt;·one¦ | Расхождение | ОК |
| [CM52](../docs/specs/smart-auto-preview-cases.md#CM52) | &gt;·one↵↵¦ | &gt;·one↵&gt;↵&gt;·¦ | Расхождение | ОК |
| [CM55](../docs/specs/smart-auto-preview-cases.md#CM55) | &gt;·&gt;·one↵&gt;·↵&gt;·¦ | &gt;·&gt;·one↵&gt;·&gt;↵&gt;·&gt;·¦ | Расхождение | ОК |
| [CM58](../docs/specs/smart-auto-preview-cases.md#CM58) | &gt;·&gt;·one↵&gt;·&gt;·¦ | &gt;·&gt;·one¦ | Расхождение | ОК |
| [CM61](../docs/specs/smart-auto-preview-cases.md#CM61) | &gt;&gt;one↵&gt;&gt;¦ | &gt;&gt;one¦ | Расхождение | ОК |
| [CM64](../docs/specs/smart-auto-preview-cases.md#CM64) | ·-·one↵·-·¦ | ·-·one↵·-·¦ | Совпало | ОК |
| [CM67](../docs/specs/smart-auto-preview-cases.md#CM67) | ·&#42;··one↵·&#42;··¦ | ·&#42;··one↵·&#42;··¦ | Совпало | ОК |
| [CM70](../docs/specs/smart-auto-preview-cases.md#CM70) | +·one↵+·¦ | +·one↵+·¦ | Совпало | ОК |
| [CM73](../docs/specs/smart-auto-preview-cases.md#CM73) | ·1.·one↵·2.·¦ | ·1.·one↵·2.·¦ | Совпало | ОК |
| [CM76](../docs/specs/smart-auto-preview-cases.md#CM76) | 2)··one↵3)··¦ | 2)··one↵3)··¦ | Совпало | ОК |
| [CM79](../docs/specs/smart-auto-preview-cases.md#CM79) | &gt;·-·one↵&gt;·-·¦ | &gt;·-·one↵&gt;·-·¦ | Совпало | ОК |
| [CM82](../docs/specs/smart-auto-preview-cases.md#CM82) | &gt;·one↵&gt;·¦↵↵-·two↵-·¦ | — | Пропуск | Пропуск |
| [CM85](../docs/specs/smart-auto-preview-cases.md#CM85) | ·-·one↵····1.·two↵····2.·¦ | ·-·one↵····1.·two↵····2.·¦ | Совпало | ОК |
| [CM88](../docs/specs/smart-auto-preview-cases.md#CM88) | ·-·one↵···&gt;·quoted↵···&gt;·¦ | ·-·one↵···&gt;·quoted¦ | Расхождение | ОК |
| [CM91](../docs/specs/smart-auto-preview-cases.md#CM91) | &gt;↵&gt;·¦ | &gt;··¦ | Расхождение | ОК |
| [CM94](../docs/specs/smart-auto-preview-cases.md#CM94) | ·-·one↵↵·-·¦ | ·-·one↵¦ | Расхождение | Исправлено |
| [CM97](../docs/specs/smart-auto-preview-cases.md#CM97) | ·-·one↵↵·-·two↵↵·-·¦ | ·-·one↵↵·-·two↵·-·¦ | Расхождение | ОК |
| [CM100](../docs/specs/smart-auto-preview-cases.md#CM100) | ·-·one↵·-·two↵·-·¦ | ·-·one↵·-·two↵·-·¦ | Совпало | ОК |
| [CM103](../docs/specs/smart-auto-preview-cases.md#CM103) | ·-·one↵·-·two↵¦ | ·-·one↵·-·two↵¦ | Совпало | Исправлено |
| [CM106](../docs/specs/smart-auto-preview-cases.md#CM106) | ·-·one↵↵¦ | ·-·one↵↵¦ | Совпало | Исправлено |
| [CM109](../docs/specs/smart-auto-preview-cases.md#CM109) | ¦ | ¦ | Совпало | Исправлено |
| [CM112](../docs/specs/smart-auto-preview-cases.md#CM112) | ·1.·one↵↵·2.·¦ | ·1.·one↵¦ | Расхождение | Исправлено |
| [CM115](../docs/specs/smart-auto-preview-cases.md#CM115) | &gt;·1.·one↵&gt;↵&gt;·2.·¦ | &gt;·1.·one↵&gt;·¦ | Расхождение | ОК |
| [CM118](../docs/specs/smart-auto-preview-cases.md#CM118) | &gt;·1.·one↵&gt;↵&gt;·2.·two↵&gt;↵&gt;·3.·¦ | &gt;·1.·one↵&gt;↵&gt;·2.·two↵&gt;·3.·¦ | Расхождение | ОК |
| [CM121](../docs/specs/smart-auto-preview-cases.md#CM121) | 1.·one↵2.·¦↵3.·two | 1.·one↵2.·¦↵3.·two | Совпало | ОК |
| [CM124](../docs/specs/smart-auto-preview-cases.md#CM124) | 1.·one↵↵¦↵↵2.·three | 1.·one↵↵¦↵↵2.·three | Совпало | ОК |
| [CM127](../docs/specs/smart-auto-preview-cases.md#CM127) | 1.·one↵2.·¦↵3.·two↵4.·three↵1.·four | 1.·one↵2.·¦↵3.·two↵4.·three↵1.·four | Совпало | ОК |
| [CM130](../docs/specs/smart-auto-preview-cases.md#CM130) | -·a↵¦bc | -·a↵¦bc | Совпало | ОК |
| [CM133](../docs/specs/smart-auto-preview-cases.md#CM133) | -·a↵··b↵··¦ | -·a↵··b↵-·¦ | Расхождение | ОК |
| [CM136](../docs/specs/smart-auto-preview-cases.md#CM136) | -·hello↵hello↵¦ | -·hello↵hello¦ | Расхождение | ОК |
| [CM139](../docs/specs/smart-auto-preview-cases.md#CM139) | 1.·a↵↵···1.·b↵↵2.·¦ | 1.·a↵↵···1.·b↵↵2.·¦ | Совпало | ОК |
| [CM142](../docs/specs/smart-auto-preview-cases.md#CM142) | 1.·a↵↵···1.·b↵↵2.·¦↵↵3.·d | 1.·a↵↵···1.·b↵↵2.·¦↵↵3.·d | Совпало | Исправлено |
| [CM145](../docs/specs/smart-auto-preview-cases.md#CM145) | 1.↵2.·¦x↵3.·y | 1.·↵2.·¦x↵3.·y | Расхождение | ОК |
| [CM146](../docs/specs/smart-auto-preview-cases.md#CM146) | 1.·x↵2.↵3.·¦y | 1.·x↵2.·↵3.·¦y | Расхождение | ОК |
| [CM150](../docs/specs/smart-auto-preview-cases.md#CM150) | -·&#96;&#96;&#96;foo¦ | -·&#96;&#96;&#96;foo¦ | Совпало | Исправлено |
| [CM151](../docs/specs/smart-auto-preview-cases.md#CM151) | &gt;·-·&#96;&#96;&#96;foo¦ | &gt;·-·&#96;&#96;&#96;foo¦ | Совпало | Исправлено |
| [CM155](../docs/specs/smart-auto-preview-cases.md#CM155) | -·&#91;·&#93;·item·1↵··-·&#91;·&#93;·item·1.1↵··-·&#91;·&#93;·¦ | -·&#91;·&#93;·item·1↵··-·&#91;·&#93;·item·1.1↵··-·&#91;·&#93;·¦ | Совпало | ОК |
| [CM160](../docs/specs/smart-auto-preview-cases.md#CM160) | -·&#91;·&#93;·item·1↵··-·&#91;·&#93;·item·1.1↵····-·&#91;·&#93;·item·1.1.1↵····-·&#91;·&#93;·¦ | -·&#91;·&#93;·item·1↵··-·&#91;·&#93;·item·1.1↵····-·&#91;·&#93;·item·1.1.1↵····-·&#91;·&#93;·¦ | Совпало | ОК |
| [CM165](../docs/specs/smart-auto-preview-cases.md#CM165) | ·-·one↵⇥-·two↵⇥-·¦ | ·-·one↵⇥-·two↵⇥-·¦ | Совпало | ОК |
| [CM175](../docs/specs/smart-auto-preview-cases.md#CM175) | one¦ | one¦ | Совпало | ОК |
| [CM178](../docs/specs/smart-auto-preview-cases.md#CM178) | one↵¦ | one↵¦ | Совпало | ОК |
| [CM181](../docs/specs/smart-auto-preview-cases.md#CM181) | ¦ | &gt;·¦ | Расхождение | ОК |
| [CM184](../docs/specs/smart-auto-preview-cases.md#CM184) | &gt;·¦ | &gt;·&gt;·¦ | Расхождение | ОК |
| [CM187](../docs/specs/smart-auto-preview-cases.md#CM187) | &gt;·¦ | &gt;···¦ | Расхождение | ОК |
| [CM190](../docs/specs/smart-auto-preview-cases.md#CM190) | ·-·one↵···¦ | ·-·one↵¦ | Расхождение | Исправлено |
| [CM193](../docs/specs/smart-auto-preview-cases.md#CM193) | &gt;·-·one↵&gt;·-·¦ | &gt;·-·one↵&gt;·¦ | Расхождение | ОК |
| [CM196](../docs/specs/smart-auto-preview-cases.md#CM196) | ·-·one↵¦ | ·-·one↵···¦ | Расхождение | ОК |
| [CM199](../docs/specs/smart-auto-preview-cases.md#CM199) | -·one↵····-·two↵··¦ | -·one↵····-·two↵······¦ | Расхождение | ОК |
| [CM202](../docs/specs/smart-auto-preview-cases.md#CM202) | ¦ | ¦ | Совпало | Исправлено |
| [CM205](../docs/specs/smart-auto-preview-cases.md#CM205) | 1.·one↵···¦ | 1.·one↵¦ | Расхождение | ОК |
| [CM208](../docs/specs/smart-auto-preview-cases.md#CM208) | ·&gt;·¦ | ·&gt;·¦ | Совпало | ОК |
| [CM211](../docs/specs/smart-auto-preview-cases.md#CM211) | ¦↵¦↵¦ | — | Пропуск | Пропуск |
| [CM214](../docs/specs/smart-auto-preview-cases.md#CM214) | -·Foo↵-↵··¦Welcome | -·Foo↵-↵··¦Welcome | Совпало | ОК |
| [CM217](../docs/specs/smart-auto-preview-cases.md#CM217) | -·↵a·¦b | -·↵a·¦b | Совпало | ОК |
| [CM220](../docs/specs/smart-auto-preview-cases.md#CM220) | ··-·one↵⇥¦ | ··-·one↵¦ | Расхождение | Исправлено |

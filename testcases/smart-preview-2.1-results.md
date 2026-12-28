# Многоуровневые списки и встроенный код

[Спецификация 2.1](../docs/specs/smart-auto-preview.md#multilevel) · [Примеры](../docs/specs/smart-auto-preview-cases.md#group-ml) · [Регрессии чата](chat.md#tc-chat-031)

Проверка 28 декабря 2026 года, macOS ARM64, Compose Desktop. Для всех 80 строк приведены методы из отчёта Gradle. Включены 11 повторных сценариев и 5 решений из [TC-chat-034](chat.md#tc-chat-034). Баланс между вводом и видимой разметкой проверялся на приведённых или эквивалентных примерах. Это не оценка всех платформ.

- HB-PREVIEW-33…34. Сохранены различение десятичных чисел и пунктов, ввод без скачка. Повторно прошли проверки G1–G3.
- HB-PREVIEW-35…40. Tab и Shift+Tab изменяют выбранные ветви, а не все номера документа. Команда учитывает родителя и исходные разрывы, обновляет зависимые пути. По умолчанию используются цифры, кириллица и римские числа. Выбор арабского стиля в корне задаёт арабскую схему для новых дочерних рядов. Существующий ряд задаёт свой образец.
- HB-PREVIEW-41…44. Правый клик по маркеру открывает список стилей, смену разделителя и действие «Начать с…». Для маркеров без номера старт недоступен. Для выбора доступны девять стилей. Смысл одиночного i. по умолчанию римский. Явное решение для неоднозначного маркера сохраняется на этом устройстве для конкретного черновика, скрытые данные в сообщение не добавляются.
- HB-PREVIEW-45…46. Редактируемый встроенный код возвращается к шрифту окружающего текста. Кавычки видны, плашка исчезает. У соседнего фрагмента шрифт и фон остаются. При непустом выделении сохраняется вид на момент начала жеста.
- Правила на границах. После z и я используется aa и аа, в русском ряду учтена ё. После третьего уровня цикл повторяется. Переход за 3999 не создаёт ошибочный римский маркер. Определение буквенных маркеров по тексту не разрешает все неоднозначности естественного языка.

В AuroraWorkspace при масштабе 2× сверены по шести строкам X маркеров, X текста и обе вертикальные границы символов с тестовым сообщением. Проверены вход после test, выделение assert и выход. В области активного фрагмента число пикселей фона кода снизилось с 17 676 до нуля, затем вернулось к исходному. На соседнем фрагменте фон оставался видимым. Все 31 измерение в пределах допуска. Отправка проверена тестовым получателем, реальных отправок не было.

В обновлённом прогоне модуля выполнено 552 тестов без ошибок, две проверки нескольких кареток пропущены. Пройдены проверки модуля и архитектуры. Общий Detekt отдельно выявил замечания в трёх тестовых файлах Skill Builder. Взаимодействия с клавиатурой, мышью, буфером и фокусом проверены в Compose Desktop. Android проверен компиляцией, без физического устройства.

## ML

| ID | Вид | Покрытие | Проверка и ограничение |
|---|---|---|---|
| [ML-01](../docs/specs/smart-auto-preview-cases.md#ML-01) | Правило | Проверка | `ComposerListTreeTest.decimalModeStartsNewRowsFromOne`  |
| [ML-02](../docs/specs/smart-auto-preview-cases.md#ML-02) | Правило | Проверка | `ComposerMultilevelTest.autoRowsRestartForEachParent`  |
| [ML-03](../docs/specs/smart-auto-preview-cases.md#ML-03) | Правило | Проверка | `ComposerMultilevelTest.thirdLevelContinuesInRomanAndCheckedTasksKeepTheirFlags`  |
| [ML-04](../docs/specs/smart-auto-preview-cases.md#ML-04) | Правило | Проверка | `ComposerListTreeTest.insertingAChildContinuesTheReceivingStyle`  |
| [ML-05](../docs/specs/smart-auto-preview-cases.md#ML-05) | Правило | Проверка | `ComposerListTreeTest.insertingAChildContinuesTheReceivingStyle`  |
| [ML-06](../docs/specs/smart-auto-preview-cases.md#ML-06) | Правило | Проверка | `ComposerListTreeTest.raisingItemsRecalculatesBothRuns`  |
| [ML-07](../docs/specs/smart-auto-preview-cases.md#ML-07) | Правило | Проверка | `ComposerListTreeTest.insertingAChildContinuesTheReceivingStyle`  |
| [ML-08](../docs/specs/smart-auto-preview-cases.md#ML-08) | Правило | Проверка | `ComposerListTreeTest.raisingItemsRecalculatesBothRuns`  |
| [ML-09](../docs/specs/smart-auto-preview-cases.md#ML-09) | Правило | Проверка | `ComposerListTreeTest.movingAGroupCarriesContinuationsAndDescendantsAndRestoresDirection`  |
| [ML-10](../docs/specs/smart-auto-preview-cases.md#ML-10) | Правило | Проверка | `ComposerMultilevelTest.autoRowsRestartForEachParent`  |
| [ML-11](../docs/specs/smart-auto-preview-cases.md#ML-11) | Правило | Проверка | `ComposerMultilevelTest.continueStylesAndDisambiguateNeighbours`  |
| [ML-12](../docs/specs/smart-auto-preview-cases.md#ML-12) | Правило | Проверка | `ComposerMultilevelTest.continueStylesAndDisambiguateNeighbours`  |
| [ML-13](../docs/specs/smart-auto-preview-cases.md#ML-13) | Правило | Проверка | `ComposerMultilevelTest.continuationUsesTheSelectedAlphabetAfterWidthOrCaseChanges`  |
| [ML-14](../docs/specs/smart-auto-preview-cases.md#ML-14) | Правило | Проверка | `ComposerMultilevelTest.continueStylesAndDisambiguateNeighbours`  |
| [ML-15](../docs/specs/smart-auto-preview-cases.md#ML-15) | Правило | Проверка | `ComposerMultilevelTest.continueStylesAndDisambiguateNeighbours`  |
| [ML-16](../docs/specs/smart-auto-preview-cases.md#ML-16) | Правило | Проверка | `ComposerMultilevelTest.continuationUsesTheSelectedAlphabetAfterWidthOrCaseChanges`  |
| [ML-17](../docs/specs/smart-auto-preview-cases.md#ML-17) | Правило | Проверка | `ComposerListTreeTest.pathsAndWidthsFollowTheirParent`  |
| [ML-18](../docs/specs/smart-auto-preview-cases.md#ML-18) | Правило | Проверка | `ComposerListTreeTest.bulletLevelsAndExtendedLabelsAreIdenticalInBubbleAndComposer`  |
| [ML-19](../docs/specs/smart-auto-preview-cases.md#ML-19) | Правило | Проверка | `ComposerMultilevelTest.thirdLevelContinuesInRomanAndCheckedTasksKeepTheirFlags`  |
| [ML-20](../docs/specs/smart-auto-preview-cases.md#ML-20) | Контроль | Проверка | `ComposerListTreeTest.explicitStartUsesCanonicalLettersAndNoRomanOverflow`  |
| [ML-21](../docs/specs/smart-auto-preview-cases.md#ML-21) | Правило | Проверка | `ComposerMultilevelTest.continueStylesAndDisambiguateNeighbours`  |
| [ML-22](../docs/specs/smart-auto-preview-cases.md#ML-22) | Правило | Проверка | `ComposerMultilevelTest.continueStylesAndDisambiguateNeighbours`  |
| [ML-23](../docs/specs/smart-auto-preview-cases.md#ML-23) | Правило | Проверка | `ComposerMultilevelTest.continueStylesAndDisambiguateNeighbours`  |
| [ML-24](../docs/specs/smart-auto-preview-cases.md#ML-24) | Правило | Проверка | `ComposerListMenuTest.explicitRomanChoiceBeatsLatinNeighbours`  |
| [ML-25](../docs/specs/smart-auto-preview-cases.md#ML-25) | Решение | Проверка | `ComposerListMenuTest.explicitLetterStyleSurvivesReopeningOnlyItsOwnDraft` Явная латиница даёт j. после повторного открытия того же черновика. В новой копии без истории получается ii. Проверено также смещение маркера при вставке строки выше. |
| [ML-26](../docs/specs/smart-auto-preview-cases.md#ML-26) | Контроль | Проверка | `ComposerExtendedRowsTest.typedInitialsRemainLiteralDuringPauses` Посимвольный ввод с паузами 800 мс, включая А. Пушкин, г. Москва, см. рис. IV и ссылку. Отдельно проверено подтверждение через меню. |
| [ML-27](../docs/specs/smart-auto-preview-cases.md#ML-27) | Правило | Проверка | `ComposerListDecimalTest.decimalNeverMovesTheFirstDigitDuringTyping`  |
| [ML-28](../docs/specs/smart-auto-preview-cases.md#ML-28) | Правило | Проверка | `ComposerMultilevelTest.typedPathsDoNotBreakVersionsAndInitialsStayLiteral`  |
| [ML-29](../docs/specs/smart-auto-preview-cases.md#ML-29) | Правило | Проверка | `ComposerMultilevelTest.continuationUsesTheSelectedAlphabetAfterWidthOrCaseChanges`  |
| [ML-30](../docs/specs/smart-auto-preview-cases.md#ML-30) | Правило | Проверка | `ComposerListTreeTest.pathsAndWidthsFollowTheirParent`  |
| [ML-31](../docs/specs/smart-auto-preview-cases.md#ML-31) | Правило | Проверка | `ComposerListTreeTest.raisingItemsRecalculatesBothRuns`  |
| [ML-32](../docs/specs/smart-auto-preview-cases.md#ML-32) | Правило | Проверка | `ComposerListTreeTest.pathsAndWidthsFollowTheirParent`  |
| [ML-33](../docs/specs/smart-auto-preview-cases.md#ML-33) | Правило | Проверка | `ComposerListTreeTest.pathsAndRomanMarkersShareTheContinuationColumn`  |
| [ML-34](../docs/specs/smart-auto-preview-cases.md#ML-34) | Правило | Проверка | `ComposerListTreeTest.raisingItemsRecalculatesBothRuns`  |
| [ML-35](../docs/specs/smart-auto-preview-cases.md#ML-35) | Правило | Проверка | `ComposerListTreeTest.pathsAndWidthsFollowTheirParent`  |
| [ML-36](../docs/specs/smart-auto-preview-cases.md#ML-36) | Правило | Проверка | `ComposerMultilevelTest.undoingAFreshRomanMarkerDoesNotMoveTheParagraph`  |
| [ML-37](../docs/specs/smart-auto-preview-cases.md#ML-37) | Правило | Проверка | `ComposerListTreeTest.fullAndPartialDeletionLeaveTheOtherLevelsIntact`  |
| [ML-38](../docs/specs/smart-auto-preview-cases.md#ML-38) | Правило | Проверка | `ComposerListTreeTest.fullAndPartialDeletionLeaveTheOtherLevelsIntact`  |
| [ML-39](../docs/specs/smart-auto-preview-cases.md#ML-39) | Правило | Проверка | `ComposerListTreeTest.fullAndPartialDeletionLeaveTheOtherLevelsIntact`  |
| [ML-40](../docs/specs/smart-auto-preview-cases.md#ML-40) | Правило | Проверка | `ComposerListTreeTest.insertingAChildContinuesTheReceivingStyle`  |
| [ML-41](../docs/specs/smart-auto-preview-cases.md#ML-41) | Правило | Проверка | `ComposerListTreeTest.pathsAndWidthsFollowTheirParent`  |
| [ML-42](../docs/specs/smart-auto-preview-cases.md#ML-42) | Правило | Проверка | `ComposerListTreeTest.raisingItemsRecalculatesBothRuns`  |
| [ML-43](../docs/specs/smart-auto-preview-cases.md#ML-43) | Правило | Проверка | `ComposerListTest.aWiderNumberAlsoShiftsItsDescendantsAndStopsAtADifferentDelimiter`  |
| [ML-44](../docs/specs/smart-auto-preview-cases.md#ML-44) | Правило | Проверка | `ComposerListTreeTest.continueThenUndoAcrossRomanWidthChanges`  |
| [ML-45](../docs/specs/smart-auto-preview-cases.md#ML-45) | Правило | Проверка | `ComposerListMenuTest.rightClickOffersAllNineStylesAndPreservesTheLetter`  |
| [ML-46](../docs/specs/smart-auto-preview-cases.md#ML-46) | Правило | Проверка | `ComposerListMenuTest.escapeCancelsStyleChoiceWithoutChangingSelectionOrHistory`  |
| [ML-47](../docs/specs/smart-auto-preview-cases.md#ML-47) | Правило | Проверка | `ComposerListMenuTest.styleAppliesOnlyToSiblingsWithinOneParent`  |
| [ML-48](../docs/specs/smart-auto-preview-cases.md#ML-48) | Правило | Проверка | `ComposerListMenuTest.restartOnlyChangesTheContinuousSuffix`  |
| [ML-49](../docs/specs/smart-auto-preview-cases.md#ML-49) | Контроль | Проверка | `ComposerListMenuTest.invalidRomanStartKeepsDialogOpenUntilCorrected` В диалоге IIV отклонено без правки. После IV следующий пункт получил V. |
| [ML-50](../docs/specs/smart-auto-preview-cases.md#ML-50) | Правило | Проверка | `ComposerListMenuTest.taskContextDoesNotToggle`  |
| [ML-51](../docs/specs/smart-auto-preview-cases.md#ML-51) | Правило | Проверка | `ComposerListMenuTest.taskContextDoesNotToggle`  |
| [ML-52](../docs/specs/smart-auto-preview-cases.md#ML-52) | Правило | Проверка | `ComposerListMenuTest.rightClickOffersAllNineStylesAndPreservesTheLetter`  |
| [ML-53](../docs/specs/smart-auto-preview-cases.md#ML-53) | Правило | Проверка | `ComposerExtendedRowsTest.movingSelectedParentsKeepsBothCheckboxesAndBackwardSelection` Tab, Undo и Redo сохраняют обратное направление и оба состояния дочерних задач. |
| [ML-54](../docs/specs/smart-auto-preview-cases.md#ML-54) | Правило | Проверка | `ComposerListMenuTest.changingRomanStartMovesChildAndCaretAsOneUndoStep` VIII и IX заменены на IV и V. Проверены отступ ребёнка, каретка, отмена и повтор. |
| [ML-55](../docs/specs/smart-auto-preview-cases.md#ML-55) | Правило | Проверка | `ComposerResidualLayoutTest.eachParentKeepsItsColumnInTheBubbleAndPassiveDraft` Проверены пять координат X на двух уровнях в пассивном черновике и сообщении с допуском 1 пиксель. |
| [ML-56](../docs/specs/smart-auto-preview-cases.md#ML-56) | Правило | Проверка | `ComposerPreviewTransitionsTest.plainPasteRestoresTheCopiedMixedListIncludingContinuation` Вся строка Markdown с буквами, римскими числами, переносом и задачей вставлена в другой пустой редактор через тестовый буфер Compose. |
| [ML-57](../docs/specs/smart-auto-preview-cases.md#ML-57) | Правило | Проверка | `ComposerMultilevelTest.existingHandWrittenNumbersRemainUnchangedWhenReopened`  |
| [ML-58](../docs/specs/smart-auto-preview-cases.md#ML-58) | Правило | Проверка | `ComposerPreviewTransitionsTest.wordSelectionCopiesRomanMarkerAndBothBoldDelimiters` Проверен текст буфера с переносом, пробелами, iv. и парой двойных звёздочек для Ctrl и ⌘. |
| [ML-59](../docs/specs/smart-auto-preview-cases.md#ML-59) | Правило | Проверка | `ComposerExtendedRowsTest.allMarkerFamiliesStayLiteralInFencedCode` Для всех девяти вариантов проверены Shift+Enter, Backspace и отсутствие действий списка внутри кода. |
| [ML-60](../docs/specs/smart-auto-preview-cases.md#ML-60) | Контроль | Проверка | `ComposerListMenuTest.longPressOnTaskOffersStylesWithoutToggling` Правый клик, Shift+F10 и эмуляция долгого касания. Физический Android не проверен. |
| [ML-61](../docs/specs/smart-auto-preview-cases.md#ML-61) | Решение | Проверка | `ComposerListDecisionsTest.partialSelectionExcludesTheNextRowAndKeepsDescendantMarkers` Пересечённые пункты меняются целиком. Потомок, сосед и пункт точно на правой границе исключены. |
| [ML-62](../docs/specs/smart-auto-preview-cases.md#ML-62) | Решение | Проверка | `ComposerListDecisionsTest.middleChildTransfersItsTailAndClosesBothNumberingRuns` Порядок сохраняется. Г становится первым ребёнком В. Проверены новые номера, связи и история. |
| [ML-63](../docs/specs/smart-auto-preview-cases.md#ML-63) | Решение | Проверка | `ComposerListMenuTest.romanOverflowPromptsWithoutEditingTheSelection` На 3999 и при переполнении хвоста исходник и позиция не меняются, доступна смена стиля. |
| [ML-64](../docs/specs/smart-auto-preview-cases.md#ML-64) | Решение | Проверка | `ComposerListMenuTest.aTaskKeepsItsCheckboxUntilExplicitRemoval` Отмеченную задачу преобразовали в номерной пункт, переключили и вернули к задачам. Удаление флажка и его отмена сохраняют подзадачу. |

## IC

| ID | Вид | Покрытие | Проверка и ограничение |
|---|---|---|---|
| [IC-01](../docs/specs/smart-auto-preview-cases.md#IC-01) | Правило | Проверка | `ComposerInlineCodeEditTest.clickRemovesTheSurfaceAndFontOnlyFromTheEditedCode`  |
| [IC-02](../docs/specs/smart-auto-preview-cases.md#IC-02) | Правило | Проверка | `ComposerInlineCodeEditTest.clickRemovesTheSurfaceAndFontOnlyFromTheEditedCode`  |
| [IC-03](../docs/specs/smart-auto-preview-cases.md#IC-03) | Правило | Проверка | `ComposerInlineCodeEditTest.arrowsRevealOnlyInsideAndOutsideInsertionStaysOutside`  |
| [IC-04](../docs/specs/smart-auto-preview-cases.md#IC-04) | Правило | Проверка | `ComposerInlineCodeEditTest.arrowsRevealOnlyInsideAndOutsideInsertionStaysOutside`  |
| [IC-05](../docs/specs/smart-auto-preview-cases.md#IC-05) | Правило | Проверка | `ComposerInlineCodeEditTest.arrowsRevealOnlyInsideAndOutsideInsertionStaysOutside`  |
| [IC-06](../docs/specs/smart-auto-preview-cases.md#IC-06) | Правило | Проверка | `ComposerInlineCodeEditTest.adjacentSpansSwitchStylesWithoutAffectingTheListOrBoldText`  |
| [IC-07](../docs/specs/smart-auto-preview-cases.md#IC-07) | Правило | Проверка | `ComposerPreviewTransitionsTest.inlineCodeSelectionRemainsPaintedAndCopiesTheSourceOrLetters` Видимость выделения проверена также в ComposerPreviewTransitionsTest.inlineCodeSelectionRemainsPaintedAndCopiesTheSourceOrLetters. |
| [IC-08](../docs/specs/smart-auto-preview-cases.md#IC-08) | Правило | Проверка | `ComposerPreviewTransitionsTest.inlineCodeSelectionRemainsPaintedAndCopiesTheSourceOrLetters`  |
| [IC-09](../docs/specs/smart-auto-preview-cases.md#IC-09) | Правило | Проверка | `ComposerInlineCodeEditTest.selectionKeepsTheModeUntilItCollapses` Копирование ex и замена на X проверены в двух отдельных сценариях. |
| [IC-10](../docs/specs/smart-auto-preview-cases.md#IC-10) | Правило | Проверка | `ComposerInlineCodeEditTest.clickRemovesTheSurfaceAndFontOnlyFromTheEditedCode`  |
| [IC-11](../docs/specs/smart-auto-preview-cases.md#IC-11) | Правило | Проверка | `ComposerInlineCodeEditTest.adjacentSpansSwitchStylesWithoutAffectingTheListOrBoldText`  |
| [IC-12](../docs/specs/smart-auto-preview-cases.md#IC-12) | Правило | Проверка | `ComposerInlineCodeEditTest.replacingTheLetterBetweenLiteralStarsNeverProducesBold` Вместо x введена Ж. Обе пары звёздочек остались буквальными. |
| [IC-13](../docs/specs/smart-auto-preview-cases.md#IC-13) | Контроль | Проверка | `ComposerInlineCodeEditTest.nestedDoubleAndAdjacentCodeKeepTheirOwnBounds`  |
| [IC-14](../docs/specs/smart-auto-preview-cases.md#IC-14) | Контроль | Проверка | `ComposerInlineCodeEditTest.anUnclosedSpanDoesNotStyleTheNextParagraphOrTheFence`  |
| [IC-15](../docs/specs/smart-auto-preview-cases.md#IC-15) | Правило | Проверка | `ComposerResidualLayoutTest.editingAnInlineSpanLeavesTheCodeCardIntact` Проверены язык, положение тела, шрифт, пиксели фона и колонки номера у одного и того же import в двух видах кода. |
| [IC-16](../docs/specs/smart-auto-preview-cases.md#IC-16) | Контроль | Проверка | `ComposerFocusTest.aScrolledCodeSpanSurvivesAMenuInLightAndDarkThemes` Светлая и тёмная темы. Проверены положение прокрутки, фокус, возврат исходника и явный выход в предпросмотр. |

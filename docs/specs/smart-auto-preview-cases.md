---
title: Сценарии Smart Auto-Preview
description: Исходный Markdown, клавиши, жесты и проверяемые результаты для поля сообщения в Heartbeat Lab. Сценарии сгруппированы по типу правки.
---

# Сценарии Smart Auto-Preview {#catalog}

[Спецификация 2.1](smart-auto-preview.md) · [Руководство](../smart-auto-preview-input-field.md) · [Как считать покрытие](smart-auto-preview.md#coverage)

**336 сценариев чата** и отдельная выборка **57 примеров CodeMirror 6**. Выберите раздел в оглавлении или найдите строку по действию, например «Backspace», «пустой пункт» или «IME». Ссылка на номер открывает конкретную проверку. При отключённом JavaScript доступны полные таблицы и поиск браузера.

Новое в 2.1 — [64 проверки многоуровневых списков](#group-ml) · [16 проверок встроенного кода](#group-ic). Введите в фильтр `ML-01` для примера с шестью строками или `IC-02` для фона при правке.

- **Правило** — следствие решения пользователя. **Контроль** — проверка реализации или предложенный стресс-сценарий. Это не новые требования.
- **Риск** — в аудите выявлено отклонение. **Вопрос** — точное поведение не согласовано. **Эталон** — результат сравнения с конкретной сторонней командой. Метка не означает успешный прогон.
- `C07` означает [TC-chat-007](https://github.com/aequicor/Heartbeat-v2/blob/master/testcases/chat.md#tc-chat-007). `Q7` означает [седьмое решение](smart-auto-preview.md#decisions). `CM121` — номер строки вызова в [тестах CodeMirror](https://github.com/codemirror/lang-markdown/blob/8f73fd5013a1aaa3d3319f9165fff3100d159124/test/test-commands.ts#L121).

<details markdown="1" open>
<summary>Обозначения и порядок выполнения</summary>

`¦` — каретка. `⟦текст⟧` — выделение вправо, `⟦текст⟧←` — влево, якорь справа. `·` — один пробел, обычный пробел тоже значим. `↵` — LF, `␍␊` — CRLF, `⇥` — табуляция. В колонках с исходником обратные кавычки буквальные. В служебных обозначениях примеров CM знак `ˋ` также означает обратную кавычку.

`M` означает Ctrl и отдельный повтор с ⌘ на macOS. `Undo` — Ctrl/⌘+Z, `Redo` — Ctrl/⌘+Shift+Z. Для тестов одного и того же действия с разными клавишами каждый раз восстановите начальное состояние. Шаги «затем» выполняйте последовательно без перезагрузки. Если граница не задана явно, положение определяется описанным действием.

Начните с отдельного пустого тестового чата. Перехватите отправку и открытие URL в тестовом окружении. Воспроизводите начальный Markdown буквальной вставкой. Если проверяется автодополнение, вводите символы по одному. Фиксируйте исходник, активный конец, видимую позицию и побочные действия. Для каждого изменения проверьте отмену и повтор. Если указан только изменённый фрагмент, остальной текст сохраняется. Для сценариев с ошибкой сохраняйте результат до исправления.

</details>

<details markdown="1">
<summary>Заготовки T и D для блоков</summary>

**T** — таблица из двух столбцов.

```text
До
| Имя | Дата |
| --- | --- |
| раз | два |
После
```

**D** — диаграмма Mermaid между абзацами.

````text
До
```mermaid
graph LR
A-->B
```
После
````

</details>

<div id="preview-catalog" markdown="1">

<div class="case-set" markdown="1">

## Набор и раскрытие разметки {#group-in}

Связанные тесты — [ComposerLivePreviewTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerLivePreviewTest.kt), [ComposerPreviewTransitionsTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerPreviewTransitionsTest.kt), [AuroraUserMarkdownTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/AuroraUserMarkdownTest.kt).

| Сценарий | Исходник или условие | Действие | Что проверить |
| --- | --- | --- | --- |
| <a id="IN-01" href="#IN-01">IN-01</a><br><span>Правило</span><br><small>C01</small> | Пустое поле ¦ | Набрать Привет | Привет¦, обычная строка. Ни одна служебная буква не добавлена. |
| <a id="IN-02" href="#IN-02">IN-02</a><br><span>Правило</span><br><small>C01 Q3</small> | До &#42;&#42;те¦т&#42;&#42; после | Ввести «кс» и увести каретку на «после» | Исходник До &#42;&#42;текст&#42;&#42; после. После ухода видна жирная надпись без звёздочек. |
| <a id="IN-03" href="#IN-03">IN-03</a><br><span>Правило</span><br><small>C01 Q3</small> | До &#42;текст&#42; и &#42;&#42;слово&#42;&#42; | Щёлкнуть внутри курсива | Открыта одна пара одиночных звёздочек, жирное слово не меняется. |
| <a id="IN-04" href="#IN-04">IN-04</a><br><span>Правило</span><br><small>C01 Q3</small> | До &#126;&#126;было&#126;&#126; после | Щёлкнуть внутри слова и заменить «было» на «стало» | До &#126;&#126;стало&#126;&#126; после. Обе пары тильд сохраняются до и после ухода. |
| <a id="IN-05" href="#IN-05">IN-05</a><br><span>Правило</span><br><small>C01 Q3</small> | ## Заголовок↵Текст | Поочерёдно щёлкнуть в заголовке и в тексте | Префикс доступен при правке заголовка. Размер текста заголовка при переключении не меняется. |
| <a id="IN-06" href="#IN-06">IN-06</a><br><span>Правило</span><br><small>C01 Q3</small> | 1) &#91;&#42;&#42;сборка&#42;&#42;&#93;(https://example.org) и &#42;тест&#42; | Щёлкнуть между б и о | Каретка между б и о, видны &#42;&#42; вокруг слова. URL скрыт, 1) и курсив на месте. |
| <a id="IN-07" href="#IN-07">IN-07</a><br><span>Правило</span><br><small>C01 Q3</small> | 1) &#91;&#42;&#42;сбо¦рка&#42;&#42;&#93;(https://example.org) и &#42;тест&#42; | Дойти до границы подписи и изменить адрес на https://example.org/v2 | В исходнике изменён только адрес. После выхода видна жирная ссылка с той же подписью. |
| <a id="IN-08" href="#IN-08">IN-08</a><br><span>Правило</span><br><small>C01 Q3</small> | &#42;&#42;первое &#42;второе&#42; третье&#42;&#42; | Щёлкнуть по «второе», затем по «третье» | Сначала доступна внутренняя пара, затем внешняя. При обоих переходах буквы и вложенность сохранены. |
| <a id="IN-09" href="#IN-09">IN-09</a><br><span>Правило</span><br><small>C01 Q3</small> | &#42;&#42;один&#42;&#42; &#42;два&#42; &#91;три&#93;(https://example.org) | Пройти последовательно через три слова | У каждого слова раскрывается только своя конструкция. После ухода предыдущая снова оформлена. |
| <a id="IN-10" href="#IN-10">IN-10</a><br><span>Правило</span><br><small>C01 Q11</small> | &#42;&#42;слово&#42;&#42; в конце строки | Щёлкнуть по правой половине последней буквы, ввести ! | &#42;&#42;слово!¦&#42;&#42;. Восклицательный знак жирный. |
| <a id="IN-11" href="#IN-11">IN-11</a><br><span>Правило</span><br><small>C01 Q11</small> | &#42;&#42;слово&#42;&#42; в конце строки | Щёлкнуть в свободной области справа, ввести ! | &#42;&#42;слово&#42;&#42;!¦. Восклицательный знак обычный. |
| <a id="IN-12" href="#IN-12">IN-12</a><br><span>Правило</span><br><small>C01 Q11</small> | &#91;слово&#93;(https://example.org) | Щёлкнуть у правого края последней буквы, ввести ! | &#91;слово!¦&#93;(https://example.org). URL не изменился. |
| <a id="IN-13" href="#IN-13">IN-13</a><br><span>Правило</span><br><small>C01 Q11</small> | &#91;слово&#93;(https://example.org) | Щёлкнуть справа вне подписи и ввести ! | &#91;слово&#93;(https://example.org)!¦. Ссылка оканчивается перед знаком. |
| <a id="IN-14" href="#IN-14">IN-14</a><br><span>Правило</span><br><small>C02 Q11</small> | &#42;&#42;слово&#42;&#42; после | Щёлкнуть в пробеле после оформленного слова и ввести X | Введённый X находится вне пары &#42;&#42;. Слово «после» сохранилось. |
| <a id="IN-15" href="#IN-15">IN-15</a><br><span>Контроль</span><br><small>C01</small> | До &#42;&#42;нет пары¦ | Увести фокус и вернуться | Незакрытый фрагмент остаётся доступным. Нет потери исходника, чужого закрывающего маркера или зависания. |
| <a id="IN-16" href="#IN-16">IN-16</a><br><span>Контроль</span><br><small>C01</small> | Экранированная строка &#92;&#42;текст&#92;&#42; | Перевести каретку в соседнюю строку и скопировать всё | Текст не становится курсивом. В полном исходнике обе обратные косые черты. |
| <a id="IN-17" href="#IN-17">IN-17</a><br><span>Контроль</span><br><small>C01</small> | До &#96;&#42;&#42;x&#42;&#42;&#96; после | Перейти в код и обратно | Звёздочки внутри встроенного кода остаются буквальными. Обычный текст вокруг не получает стиль кода. |
| <a id="IN-18" href="#IN-18">IN-18</a><br><span>Контроль</span><br><small>C01</small> | &#42;&#42;жирный&#42;&#42;↵---↵После | Добавить и удалить пустую строку перед --- | Переразбор затрагивает соседние строки. Исходник после отмены совпадает побайтно, маркеры не теряются. |

</div>

<div class="case-set" markdown="1">

## Движение по тексту и словам {#group-nav}

Связанные тесты — [ComposerWordNavigationTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerWordNavigationTest.kt), [ComposerMarkerSelectionTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerMarkerSelectionTest.kt), [ComposerPreviewTransitionsTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerPreviewTransitionsTest.kt).

| Сценарий | Исходник или условие | Действие | Что проверить |
| --- | --- | --- | --- |
| <a id="NAV-01" href="#NAV-01">NAV-01</a><br><span>Правило</span><br><small>C02</small> | раз¦два | →, затем ← | разд¦ва, затем раз¦два. Источник не изменён. |
| <a id="NAV-02" href="#NAV-02">NAV-02</a><br><span>Правило</span><br><small>C02</small> | ¦начало | ←, затем ↑ | Каретка не выходит за нулевую позицию. Фокус остаётся в поле. |
| <a id="NAV-03" href="#NAV-03">NAV-03</a><br><span>Правило</span><br><small>C02</small> | конец¦ | →, затем ↓ | Каретка после последней буквы. Вставка дописывает в конец. |
| <a id="NAV-04" href="#NAV-04">NAV-04</a><br><span>Правило</span><br><small>C06</small> | раз два¦ три | M+← дважды | Сначала раз ¦два три, затем ¦раз два три. Первое нажатие не ведёт в начало документа. |
| <a id="NAV-05" href="#NAV-05">NAV-05</a><br><span>Правило</span><br><small>C06</small> | раз ¦два три | M+→ дважды | Сначала раз два¦ три, затем раз два три¦. |
| <a id="NAV-06" href="#NAV-06">NAV-06</a><br><span>Правило</span><br><small>C06</small> | раз,··¦два | M+← | ¦раз,··два. Разделители проходятся вместе с предыдущим словом. |
| <a id="NAV-07" href="#NAV-07">NAV-07</a><br><span>Правило</span><br><small>C06 C08</small> | Код user&#95;id¦ | M+← и M+Shift+→ | Сначала ¦user&#95;id, затем ⟦user&#95;id⟧. Подчёркивание не разделяет идентификатор. |
| <a id="NAV-08" href="#NAV-08">NAV-08</a><br><span>Правило</span><br><small>C06 C08</small> | Код getUserName¦ | M+Shift+← | ⟦getUserName⟧←. Смена регистра не дробит слово. |
| <a id="NAV-09" href="#NAV-09">NAV-09</a><br><span>Правило</span><br><small>C06 C12</small> | Код ¦kotlin.math.PI | M+→ трижды | Остановки после kotlin, math, PI. Отправки и изменения исходника нет. |
| <a id="NAV-10" href="#NAV-10">NAV-10</a><br><span>Правило</span><br><small>C02 Q18</small> | Длинная строка, короткая «Я», пустая, снова длинная | Из середины первой строки три раза ↓ | Сначала конец короткой, затем пустая, затем исходная позиция X на длинной с учётом доступных букв. |
| <a id="NAV-11" href="#NAV-11">NAV-11</a><br><span>Правило</span><br><small>C02 Q18</small> | Та же последовательность, каретка внизу | Трижды Shift+↑ | Якорь внизу, активный конец на исходной колонке первой строки. Направление обратное. |
| <a id="NAV-12" href="#NAV-12">NAV-12</a><br><span>Правило</span><br><small>C02 Q18</small> | Один длинный пункт в узком поле | ↓ внутри визуального переноса | Следующая видимая строка того же пункта. В Markdown нет нового перевода или второго номера. |
| <a id="NAV-13" href="#NAV-13">NAV-13</a><br><span>Правило</span><br><small>C02 Q18</small> | Длинная ссылка над видимой строкой «цель» | Щёлкнуть в середине «цель», когда адрес ещё раскрыт | После скрытия адреса ввод попадает в выбранный промежуток. Строка сохраняет Y, если запас прокрутки позволяет. |
| <a id="NAV-14" href="#NAV-14">NAV-14</a><br><span>Правило</span><br><small>C13 Q14</small> | 1) один¦↵2) два три | M+→ | 1) один↵2) два¦ три. Номер остаётся доступен обычными стрелками. |
| <a id="NAV-15" href="#NAV-15">NAV-15</a><br><span>Правило</span><br><small>C13 Q14</small> | 1) один¦↵- &#91;x&#93; два три | M+Shift+→ | 1) один⟦↵- &#91;x&#93; два⟧ три. Чекбокс не переключается. |
| <a id="NAV-16" href="#NAV-16">NAV-16</a><br><span>Правило</span><br><small>C13 Q14 Q16</small> | 1) один¦↵2) &#42;&#42;два&#42;&#42; три | M+Shift+→, копировать | Захвачены перевод, 2), пробел и обе пары звёздочек вокруг слова. За «два» лишний пробел не выбран. |
| <a id="NAV-17" href="#NAV-17">NAV-17</a><br><span>Правило</span><br><small>C13</small> | ⟦первый⟧↵↵··второй дальше | M+Shift+→ | ⟦первый↵↵··второй⟧ дальше. Первоначальный якорь не сдвинут. |
| <a id="NAV-18" href="#NAV-18">NAV-18</a><br><span>Правило</span><br><small>C13</small> | раз¦··↵··два три | M+Shift+→ | раз⟦··↵··два⟧ три. Пробелы до перевода не требуют второго нажатия. |
| <a id="NAV-19" href="#NAV-19">NAV-19</a><br><span>Правило</span><br><small>C13</small> | раз¦␍␊два три | M+Shift+→ | раз⟦␍␊два⟧ три. Нет остановки между CR и LF. |
| <a id="NAV-20" href="#NAV-20">NAV-20</a><br><span>Контроль</span><br><small>C02</small> | До↵длинная строка↵После | Перейти к началу абзаца, затем к предыдущему. На Mac Option+↑, на остальных настольных платформах Ctrl+↑ | Сначала начало текущей логической строки, затем предыдущей. Фиктивные пробелы представления не становятся остановками. |

</div>

<div class="case-set" markdown="1">

## Удаление и защита границ {#group-del}

Связанные тесты — [ComposerWordNavigationTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerWordNavigationTest.kt), [ComposerUndoTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerUndoTest.kt).

| Сценарий | Исходник или условие | Действие | Что проверить |
| --- | --- | --- | --- |
| <a id="DEL-01" href="#DEL-01">DEL-01</a><br><span>Правило</span><br><small>C08</small> | раз два¦три | M+Backspace | раз ¦три. Удалена только левая часть слова. |
| <a id="DEL-02" href="#DEL-02">DEL-02</a><br><span>Правило</span><br><small>C12</small> | раз два¦три | M+Delete | раз два¦. Удалена только правая часть. |
| <a id="DEL-03" href="#DEL-03">DEL-03</a><br><span>Правило</span><br><small>C08</small> | раз два!··¦ | M+Backspace | раз ¦. Слово, ! и пробелы справа удалены за один шаг. |
| <a id="DEL-04" href="#DEL-04">DEL-04</a><br><span>Правило</span><br><small>C12</small> | раз¦,··два три | M+Delete | раз¦ три. Знаки и пробелы перед следующим словом удалены вместе с ним. |
| <a id="DEL-05" href="#DEL-05">DEL-05</a><br><span>Правило</span><br><small>C08</small> | А↵¦Б | M+Backspace | А¦Б. Буквы с обеих сторон сохранены. |
| <a id="DEL-06" href="#DEL-06">DEL-06</a><br><span>Правило</span><br><small>C12</small> | А¦↵Б | M+Delete | А¦Б. Одна логическая граница удалена. |
| <a id="DEL-07" href="#DEL-07">DEL-07</a><br><span>Правило</span><br><small>C08 C12</small> | А␍␊¦Б либо А¦␍␊Б | Соответственно M+Backspace или M+Delete | А¦Б. Не осталось одиночного CR или LF. |
| <a id="DEL-08" href="#DEL-08">DEL-08</a><br><span>Правило</span><br><small>C08 C12</small> | А¦↵↵Б | M+Delete | А¦↵Б. Вторая граница остаётся, Б не удалена. |
| <a id="DEL-09" href="#DEL-09">DEL-09</a><br><span>Правило</span><br><small>C08 C12</small> | ¦начало или конец¦ | M+Backspace слева, M+Delete справа | Текст и положение прежние. Не создаётся пустой шаг отмены. |
| <a id="DEL-10" href="#DEL-10">DEL-10</a><br><span>Правило</span><br><small>C08 C12</small> | До ⟦один два⟧← после | M+Backspace и отдельно M+Delete | До ¦ после. Не захватывается следующее слово. Отмена возвращает обратное выделение. |
| <a id="DEL-11" href="#DEL-11">DEL-11</a><br><span>Правило</span><br><small>C08 C12</small> | Мягкий перенос в середине длинного слова | M+Backspace в конце слова | Удалено одно слово целиком, перенос экрана никак не меняет границу. |
| <a id="DEL-12" href="#DEL-12">DEL-12</a><br><span>Правило</span><br><small>C08</small> | Код kotlin.math.PI¦ | M+Backspace | kotlin.math.¦. Путь и последняя точка остаются. |
| <a id="DEL-13" href="#DEL-13">DEL-13</a><br><span>Правило</span><br><small>C12</small> | Код kotlin.¦math.PI | M+Delete | kotlin.¦.PI. Удалено только math, сохранены обе точки. |
| <a id="DEL-14" href="#DEL-14">DEL-14</a><br><span>Правило</span><br><small>C08</small> | В коде отдельная строка ····}¦ | Дважды M+Backspace | Сначала остаётся отступ, затем удаляется отступ. Предыдущая строка цела. |
| <a id="DEL-15" href="#DEL-15">DEL-15</a><br><span>Правило</span><br><small>C08 C12</small> | &#42;&#42;слово¦&#42;&#42; либо &#42;&#42;¦слово&#42;&#42; | Удалить слово в сторону букв | Буквы исчезают внутри оболочки. Оба маркера остаются в исходнике. |
| <a id="DEL-16" href="#DEL-16">DEL-16</a><br><span>Правило</span><br><small>C08 C12</small> | До &#42;&#42;слово&#42;&#42;¦ либо До ¦&#42;&#42;слово&#42;&#42; | Удалить слово снаружи в сторону букв | Вместе со словом убираются обе половины его разметки. В соседнем тексте нет обрывка &#42;&#42;. |
| <a id="DEL-17" href="#DEL-17">DEL-17</a><br><span>Контроль</span><br><small>C08 C12</small> | Поле только для чтения с активным выделением | M+Backspace, M+Delete, затем вставка | Нет изменения текста, автоматического переименования пунктов или отправки. |

</div>

<div class="case-set" markdown="1">

## Жесты, выделение и копирование {#group-sel}

Связанные тесты — [ComposerGestureTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerGestureTest.kt), [ComposerMarkerSelectionTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerMarkerSelectionTest.kt), [ComposerPreviewTransitionsTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerPreviewTransitionsTest.kt), [ComposerLivePreviewTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerLivePreviewTest.kt).

| Сценарий | Исходник или условие | Действие | Что проверить |
| --- | --- | --- | --- |
| <a id="SEL-01" href="#SEL-01">SEL-01</a><br><span>Правило</span><br><small>C18 Q6</small> | До &#91;сайт&#93;(https://example.org) после | Один клик внутри «сайт» | Одна каретка в подписи. Переходов по ссылке 0. |
| <a id="SEL-02" href="#SEL-02">SEL-02</a><br><span>Правило</span><br><small>C18 Q6</small> | Ссылка с адресом https://example.org | Ctrl+клик, отдельно ⌘+клик | В обработчик передан ровно один ожидаемый адрес. Исходник и старая позиция не изменены. |
| <a id="SEL-03" href="#SEL-03">SEL-03</a><br><span>Контроль</span><br><small>C18 Q6</small> | Mac, Ctrl+основная кнопка мыши на ссылке | Нажать и отпустить, не двигая мышь | Нативное вторичное нажатие не приводит ко второму действию. Обработчик вызван один раз. |
| <a id="SEL-04" href="#SEL-04">SEL-04</a><br><span>Правило</span><br><small>C18 Q6</small> | Ссылка в пункте с вложенным жирным словом | Нажать Ctrl/⌘ и протянуть мышью через подпись | Есть текстовое выделение, адрес не открыт. После отпускания не срабатывает отложенный клик. |
| <a id="SEL-05" href="#SEL-05">SEL-05</a><br><span>Контроль</span><br><small>C18 Q6</small> | Неподдерживаемая схема или адрес с управляющим символом | Ctrl/⌘+клик | Обработчик внешней ссылки не вызывается. Исходник по-прежнему доступен. |
| <a id="SEL-06" href="#SEL-06">SEL-06</a><br><span>Правило</span><br><small>C18 Q6</small> | Сенсорный экран, адрес в подписи | Долго нажать, затем закрыть меню | Доступно «Открыть ссылку». До выбора команды переходов нет. Закрытие сохраняет черновик. |
| <a id="SEL-07" href="#SEL-07">SEL-07</a><br><span>Правило</span><br><small>C18 Q6</small> | Открыто меню ссылки на сенсорном экране | Выбрать «Открыть ссылку» один раз | Открывается адрес именно этой ссылки. Флаг соседней задачи не меняется. |
| <a id="SEL-08" href="#SEL-08">SEL-08</a><br><span>Правило</span><br><small>C18 Q6</small> | До &#42;&#42;слово&#42;&#42; после, маркеры скрыты | Дважды щёлкнуть по первой букве | Выбрано слово под первым нажатием. Появившаяся звёздочка не перехватывает второй клик. |
| <a id="SEL-09" href="#SEL-09">SEL-09</a><br><span>Правило</span><br><small>C18 Q6</small> | Длинная строка между «До» и «После» разбита по ширине на 3 видимые строки | Тройной клик во второй визуальной части | Выбрана целая логическая строка без перехода к следующей. Соседние абзацы не выбраны. |
| <a id="SEL-10" href="#SEL-10">SEL-10</a><br><span>Правило</span><br><small>C18 Q6</small> | 1) А↵2) пункт &#42;&#42;два&#42;&#42;↵3) В | Тройной клик по «пункт» | Выбрано 2) пункт &#42;&#42;два&#42;&#42; целиком, включая разделитель, без последующего ↵. |
| <a id="SEL-11" href="#SEL-11">SEL-11</a><br><span>Правило</span><br><small>C17 Q4</small> | Обычный текст, скрытые &#42;&#42;слово&#42;&#42; и ссылка | Нажать мышь в обычном тексте, протянуть через обе конструкции и отпустить | До снятия выделения остаётся тот вид, в котором начат жест. Под мышью не возникает строка URL. |
| <a id="SEL-12" href="#SEL-12">SEL-12</a><br><span>Правило</span><br><small>C17 Q4</small> | Выделение начато в раскрытой ссылке | Отпустить Shift, затем повторить Shift+→ | Адрес виден по-прежнему. Первый якорь не переезжает. Активный конец сдвинут на один доступный шаг. |
| <a id="SEL-13" href="#SEL-13">SEL-13</a><br><span>Правило</span><br><small>C17 Q4</small> | Выделение пересекает ссылку справа налево | Сужать его с Shift до якоря | До сворачивания вид неизменен. В точке схлопывания одна каретка, затем раскрытие определяется её положением. |
| <a id="SEL-14" href="#SEL-14">SEL-14</a><br><span>Правило</span><br><small>C17 Q16</small> | До &#42;&#42;ма⟦ма⟧&#42;&#42; после | Копировать, затем заменить на «рт» | Буфер «ма». В поле До &#42;&#42;март¦&#42;&#42; после. Звёздочки не удалены. |
| <a id="SEL-15" href="#SEL-15">SEL-15</a><br><span>Правило</span><br><small>C17 Q16</small> | До &#91;по⟦дпи⟧сь&#93;(https://example.org) | Копировать в обе стороны | В обоих направлениях буфер «дпи» без квадратных скобок и адреса. |
| <a id="SEL-16" href="#SEL-16">SEL-16</a><br><span>Правило</span><br><small>C17 Q16</small> | До &#91;слово&#93;(https://example.org) после | Выделить «До слово» от начала абзаца до последней буквы ссылки, копировать | В буфере До &#91;слово&#93;(https://example.org). Пробела после URL нет. |
| <a id="SEL-17" href="#SEL-17">SEL-17</a><br><span>Правило</span><br><small>C17 Q16</small> | До &#42;&#42;важно&#42;&#42; &#91;один&#93;(https://a.example) &#91;два&#93;(https://b.example) | Выделить от конца первой ссылки назад через жирное слово до начала текста | Включены полные конструкции в исходном порядке. Вторая ссылка и её адрес отсутствуют. |
| <a id="SEL-18" href="#SEL-18">SEL-18</a><br><span>Правило</span><br><small>C17 Q16</small> | Черновик длиннее видимого окна, есть таблица, скрытые URL, код и CRLF | M+A и M+C | В буфере весь исходник в исходном порядке. Номера строк кода и служебные символы предпросмотра отсутствуют. |
| <a id="SEL-19" href="#SEL-19">SEL-19</a><br><span>Правило</span><br><small>C18 Q10</small> | Незавершённая задача перед ссылкой | Начать протягивание на квадрате и закончить на слове | Выделен текст, число переключений чекбокса и открытий ссылки равно нулю. |
| <a id="SEL-20" href="#SEL-20">SEL-20</a><br><span>Контроль</span><br><small>C17 Q4</small> | Выделение пересекает низ видимого поля | Продолжить протягивание с прокруткой, вернуться к началу | Исходный якорь сохранён, диапазон в тексте согласован с последней видимой позицией. Отпускание не открывает ссылку. |

</div>

<div class="case-set" markdown="1">

## Создание, продолжение и вложенность {#group-list}

Связанные тесты — [ComposerListTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerListTest.kt), [ComposerListRemovalTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerListRemovalTest.kt), [ComposerPreviewSequenceTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerPreviewSequenceTest.kt).

| Сценарий | Исходник или условие | Действие | Что проверить |
| --- | --- | --- | --- |
| <a id="LIST-01" href="#LIST-01">LIST-01</a><br><span>Правило</span><br><small>C26</small> | ¦ в начале документа | Ввести 1, затем ) отдельными событиями | 1)·¦. Смещение в исходнике 3. Первый символ пункта вводится после единственного пробела. |
| <a id="LIST-02" href="#LIST-02">LIST-02</a><br><span>Правило</span><br><small>C26</small> | Выводы↵1¦ | Напечатать ) и затем А | Выводы↵1)·А¦. Пробел добавлен до буквы. |
| <a id="LIST-03" href="#LIST-03">LIST-03</a><br><span>Правило</span><br><small>C26 C28</small> | Только что напечатано 1), виден 1)·¦ | Сразу нажать пробел, затем А | 1)·А¦. Лишнего пробела и второго шага смещения нет. |
| <a id="LIST-04" href="#LIST-04">LIST-04</a><br><span>Правило</span><br><small>C28</small> | После автопробела в 1)·¦ уже нажали пробел один раз | Нажать пробел повторно | Второй ручной ввод действует как обычный пробел. Защита не подавляет дальнейшее редактирование. |
| <a id="LIST-05" href="#LIST-05">LIST-05</a><br><span>Правило</span><br><small>C28</small> | В 1)·А отвести каретку и вернуться перед А | Напечатать пробел вручную | 1)··¦А. Сработало обычное редактирование, прежнее автодополнение уже не активно. |
| <a id="LIST-06" href="#LIST-06">LIST-06</a><br><span>Правило</span><br><small>C26</small> | Текст «вызов(1¦» или «пример 1¦» | Напечатать ) | вызов(1)¦ либо пример 1)¦ без автопробела. |
| <a id="LIST-07" href="#LIST-07">LIST-07</a><br><span>Правило</span><br><small>C26</small> | Открыто ограждение кода, внутри 1¦ | Напечатать ) и пробел | После ) нет неявного пробела. После ручного ввода ровно один, номер не создаёт список. |
| <a id="LIST-08" href="#LIST-08">LIST-08</a><br><span>Правило</span><br><small>C26</small> | Уже существующая строка ¦1) | Дважды →, затем ← | Текст остаётся 1). Навигация не вставляет пробел. |
| <a id="LIST-09" href="#LIST-09">LIST-09</a><br><span>Контроль</span><br><small>C26</small> | Версия 3¦ | Ввести точку и 14 | Версия 3.14¦ без автопробела или перенумерации. |
| <a id="LIST-10" href="#LIST-10">LIST-10</a><br><span>Правило</span><br><small>C15 Q1</small> | 1) А↵7) Б↵100) В | Пройти по каждому номеру, покинуть поле, отправить | Все три числа и скобки сохранены. X начала букв одинаков на одном уровне и стабилен между режимами. |
| <a id="LIST-11" href="#LIST-11">LIST-11</a><br><span>Правило</span><br><small>C15 Q1</small> | 1. А↵1. Б↵4. В | Войти в текст среднего пункта, выйти без правки | Повтор 1 и ручной пропуск 4 остаются. Просмотр не запускает пересчёт. |
| <a id="LIST-12" href="#LIST-12">LIST-12</a><br><span>Правило</span><br><small>C16 Q2</small> | 2) два¦ | Shift+Enter, отдельно Ctrl+Enter | 2) два↵3)·¦. Подготовлен следующий номер с тем же разделителем. |
| <a id="LIST-13" href="#LIST-13">LIST-13</a><br><span>Правило</span><br><small>C16 Q2</small> | Строка «- А¦», затем варианты с &#42; и + | Shift+Enter | Новый маркер совпадает с введённым в исходнике, после него один пробел. В предпросмотре может быть точка-маркер. |
| <a id="LIST-14" href="#LIST-14">LIST-14</a><br><span>Правило</span><br><small>C16 Q2 Q10</small> | - &#91;x&#93; готово¦ | Ctrl+Enter | - &#91;x&#93; готово↵- &#91; &#93;·¦. Предыдущий флаг сохраняется. |
| <a id="LIST-15" href="#LIST-15">LIST-15</a><br><span>Правило</span><br><small>C16 Q2</small> | 1) А↵2)·¦ | Shift+Enter | 1) А↵¦. Пустой верхний пункт завершён за один шаг. |
| <a id="LIST-16" href="#LIST-16">LIST-16</a><br><span>Правило</span><br><small>C16 Q2</small> | Обычный пункт заполнен, отправка доступна | Enter без модификатора | Чат получает исходник один раз. Следующий префикс не добавлен. |
| <a id="LIST-17" href="#LIST-17">LIST-17</a><br><span>Правило</span><br><small>C16 Q9</small> | 2) часть¦вторая | Shift+Enter | 2) часть↵3)·¦вторая. Слова справа не теряются. |
| <a id="LIST-18" href="#LIST-18">LIST-18</a><br><span>Правило</span><br><small>C16 C20 Q9</small> | 2) часть¦вторая | Option/Alt+Enter | 2) часть↵···¦вторая. Счётчик следующего пункта не меняется. |
| <a id="LIST-19" href="#LIST-19">LIST-19</a><br><span>Правило</span><br><small>C16 Q7</small> | 1) А¦↵2) Б↵3) В↵10) Г | Ctrl+Enter | 1) А↵2)·¦↵3) Б↵4) В↵10) Г. Правки заканчиваются перед ручным пропуском. |
| <a id="LIST-20" href="#LIST-20">LIST-20</a><br><span>Правило</span><br><small>C16 Q7</small> | 1) А¦↵2. Б↵3. В | Shift+Enter | Вставлен 2)·¦. Ряд с точками остаётся 2. Б, 3. В. |
| <a id="LIST-21" href="#LIST-21">LIST-21</a><br><span>Правило</span><br><small>C16 Q7</small> | 8) А¦↵9) Б↵···- ребёнок↵10) В | Shift+Enter | Получаются 8), 9), 10), 11). У ребёнка Б четыре пробела отступа. Отмена возвращает три. |
| <a id="LIST-22" href="#LIST-22">LIST-22</a><br><span>Правило</span><br><small>C16 Q7</small> | 1) А¦↵2) Б↵4) Г | Создать промежуточный пункт, сразу Backspace | 1) А↵¦↵2) Б↵4) Г. Закрывшийся на время пропуск не даёт пересчитать вручную введённую четвёрку. |
| <a id="LIST-23" href="#LIST-23">LIST-23</a><br><span>Правило</span><br><small>C16 Q8</small> | - А↵- Б¦↵··- В↵- Г | Tab | - А↵··- Б¦↵····- В↵- Г. В сдвинут один раз. |
| <a id="LIST-24" href="#LIST-24">LIST-24</a><br><span>Правило</span><br><small>C16 Q8</small> | - А↵··- Б¦↵····- В | Shift+Tab | - А↵- Б¦↵··- В. Б и В переместились вместе. |
| <a id="LIST-25" href="#LIST-25">LIST-25</a><br><span>Правило</span><br><small>C16 Q8</small> | Выделение назад от конца Г до начала Б, внутри дочерний В | Tab, затем Shift+Tab | Сначала сдвинута вся группа, затем восстановлены текст, якорь в Г и активный конец в Б. |
| <a id="LIST-26" href="#LIST-26">LIST-26</a><br><span>Правило</span><br><small>C16 Q8</small> | - А↵··- Б↵··-·¦ | Дважды Shift+Enter | Сначала - А↵··- Б↵-·¦, затем - А↵··- Б↵¦. Вложенность снята по уровню. |
| <a id="LIST-27" href="#LIST-27">LIST-27</a><br><span>Правило</span><br><small>C16 Q8</small> | Обычный абзац без списка | Tab и Shift+Tab в настольном приложении | Фокус переходит между контролами, отступы и Markdown не меняются. |
| <a id="LIST-28" href="#LIST-28">LIST-28</a><br><span>Правило</span><br><small>C16 Q10</small> | - &#91; &#93; А | Кликнуть по квадрату, затем отменить | Состояния &#91; &#93; → &#91;x&#93; → &#91; &#93;. Текст А и каретка на прежних местах. |
| <a id="LIST-29" href="#LIST-29">LIST-29</a><br><span>Правило</span><br><small>C16 Q10</small> | 12) &#91;x&#93; задача | Кликнуть по квадрату и отдельно по номеру | Квадрат меняет только x. Цифры и скобка доступны по отдельности, клик по цифре не меняет флаг. |
| <a id="LIST-30" href="#LIST-30">LIST-30</a><br><span>Контроль</span><br><small>C16 Q2</small> | &gt; - &#91;X&#93; А␍␊&gt; - &#91;x&#93; Б¦ | Ctrl+Enter | Новая строка ␍␊&gt; - &#91; &#93;·¦. Тип переноса и префикс цитаты сохранены. |

</div>

<div class="case-set" markdown="1">

## Продолжение и удаление строк списка {#group-row}

Связанные тесты — [ComposerListRemovalTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerListRemovalTest.kt), [ComposerListTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerListTest.kt), [AuroraComposerKeyboardTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/AuroraComposerKeyboardTest.kt).

| Сценарий | Исходник или условие | Действие | Что проверить |
| --- | --- | --- | --- |
| <a id="ROW-01" href="#ROW-01">ROW-01</a><br><span>Правило</span><br><small>C20 Q9</small> | 1) А¦↵2) Б | Option+Enter, до первого символа | 1) А↵···¦↵2) Б. На кадре X каретки совпадает с X буквы А, второй номер на прежнем уровне. |
| <a id="ROW-02" href="#ROW-02">ROW-02</a><br><span>Правило</span><br><small>C20 Q9</small> | 100. текст¦ в конце документа | Alt+Enter, ввести одну букву и удалить её | Сразу и после удаления пустая строка выровнена по «текст». При вводе буквы высота каретки не меняется. |
| <a id="ROW-03" href="#ROW-03">ROW-03</a><br><span>Правило</span><br><small>C20 Q9</small> | - &#91;x&#93; дело¦ | Alt+Enter, затем ← и → | Новый чекбокс не добавлен. ← возвращает к «дело», → сразу под первую букву. Внутри шести служебных пробелов нет остановки. |
| <a id="ROW-04" href="#ROW-04">ROW-04</a><br><span>Правило</span><br><small>C20 Q9</small> | - А↵··- Б¦ | Alt+Enter, щёлкнуть левее продолжения, напечатать В | В начинается под Б. Отступ родителя и префикс дочернего пункта целы. |
| <a id="ROW-05" href="#ROW-05">ROW-05</a><br><span>Правило</span><br><small>C20 Q9</small> | 1) А↵···¦Б | Shift+← и Shift+→ | Сначала 1) А⟦↵···⟧←Б, затем исходная каретка перед Б. Нет половины служебного отступа. |
| <a id="ROW-06" href="#ROW-06">ROW-06</a><br><span>Правило</span><br><small>C20 Q9</small> | 1) А↵···¦Б | Backspace, затем Undo | 1) А¦Б. Отмена возвращает перенос, три пробела и позицию перед Б. |
| <a id="ROW-07" href="#ROW-07">ROW-07</a><br><span>Правило</span><br><small>C20 Q9</small> | 1) А¦␍␊···Б | Delete, затем Undo | 1) А¦Б. Возвращается один CRLF вместе с отступом. Отдельного CR нет. |
| <a id="ROW-08" href="#ROW-08">ROW-08</a><br><span>Правило</span><br><small>C20 Q6</small> | 1) А↵···текст↵2) Б | Тройной клик по «текст» и ввод В | 1) А↵···В¦↵2) Б. Служебный отступ остаётся в начале продолжения. |
| <a id="ROW-09" href="#ROW-09">ROW-09</a><br><span>Правило</span><br><small>C20 Q2</small> | 2) А↵···¦ | Shift+Enter | 2) А↵···↵3)·¦. Создан соседний пункт исходного уровня, предыдущий номер остался. |
| <a id="ROW-10" href="#ROW-10">ROW-10</a><br><span>Правило</span><br><small>C20 Q2 Q9</small> | 1) А↵2)·¦ | Дважды Alt+Enter, набрать А и нажать Shift+Enter | А остаётся в пункте 2, создаётся 3)·¦. Наличие текста проверяется во всём пункте. |
| <a id="ROW-11" href="#ROW-11">ROW-11</a><br><span>Правило</span><br><small>C22 C23 Q15</small> | 1) А¦↵После | Shift+Enter, сразу Backspace | 1) А↵¦↵После. Удалён весь 2) с пробелом. Позиция на освободившейся строке. |
| <a id="ROW-12" href="#ROW-12">ROW-12</a><br><span>Правило</span><br><small>C22 Q15</small> | 1) А¦··↵После | Ctrl+Enter, Backspace | 1) А↵¦··↵После. Сохранены оба исходных пробела справа от каретки. |
| <a id="ROW-13" href="#ROW-13">ROW-13</a><br><span>Правило</span><br><small>C22 Q15</small> | 1) А¦&#91;x&#93; хвост | Ctrl+Enter, Backspace | 1) А↵¦&#91;x&#93; хвост. Скобки справа принадлежали тексту до вставки. |
| <a id="ROW-14" href="#ROW-14">ROW-14</a><br><span>Правило</span><br><small>C23 C22</small> | 3) А↵···Б¦↵Привет | Создать 4) и удалить, не отпуская Shift. Затем удалить пустую строку | Сначала исчезает целиком 4), затем остаётся 3) А↵···Б↵Привет. «Привет» у левого края в обеих версиях. |
| <a id="ROW-15" href="#ROW-15">ROW-15</a><br><span>Контроль</span><br><small>C23</small> | Только что создано 4)·¦ перед абзацем | Вместо KeyDown подать системное удаление одного предыдущего символа | Исчезает префикс целиком. Не остаётся 4), не выполняется повторное удаление абзаца. |
| <a id="ROW-16" href="#ROW-16">ROW-16</a><br><span>Правило</span><br><small>C23</small> | 3) А↵4)¦↵↵После, четвёртый номер без пробела | Backspace | 3) А↵¦↵↵После. Пустой номер очищен одним действием. |
| <a id="ROW-17" href="#ROW-17">ROW-17</a><br><span>Правило</span><br><small>C16 Q15</small> | 1) А↵2)·¦текст | Backspace, затем второй Backspace | Сначала 1) А↵¦текст, затем 1) А¦текст. На первом шаге склейки нет. |
| <a id="ROW-18" href="#ROW-18">ROW-18</a><br><span>Правило</span><br><small>C16 Q15</small> | 10¦) текст | Backspace | 1¦) текст. Только цифра 0 удалена. Остальные пункты не сдвинулись. |
| <a id="ROW-19" href="#ROW-19">ROW-19</a><br><span>Правило</span><br><small>C16 Q15</small> | 1) А↵···-·¦Б | Backspace | 1) А↵-·¦Б. Снят ровно один уровень. Б сохранена. |
| <a id="ROW-20" href="#ROW-20">ROW-20</a><br><span>Правило</span><br><small>C25 C27</small> | ⟦1) А⟧↵2) Б↵3) В | Delete | ¦1) Б↵2) В. В начале документа нет пустой строки. |
| <a id="ROW-21" href="#ROW-21">ROW-21</a><br><span>Правило</span><br><small>C25 C27</small> | 1) А↵⟦2) Б⟧←↵3) В | Backspace, отдельно M+Delete | 1) А↵¦2) В. Выбранная строка исчезла вместе с одним переводом. Отмена возвращает обратное направление. |
| <a id="ROW-22" href="#ROW-22">ROW-22</a><br><span>Правило</span><br><small>C27</small> | 1) А↵2) Б↵⟦3) В⟧ в конце файла | Backspace | 1) А↵2) Б¦. Убран предшествующий перевод, так как следующего нет. |
| <a id="ROW-23" href="#ROW-23">ROW-23</a><br><span>Правило</span><br><small>C25 C27</small> | 1) А↵⟦2) Б↵3) В⟧↵4) Г↵8) Д | Delete | 1) А↵¦2) Г↵8) Д. Ручной номер 8 сохранён. |
| <a id="ROW-24" href="#ROW-24">ROW-24</a><br><span>Правило</span><br><small>C25 C27</small> | 1) А␍␊⟦2) Б␍␊⟧3) В | Удалить выделение с уже включённым CRLF | 1) А␍␊¦2) В. Вторая граница не удаляется автоматически. |
| <a id="ROW-25" href="#ROW-25">ROW-25</a><br><span>Правило</span><br><small>C25 C27</small> | 1) А↵2) ⟦Б⟧↵3) В | Backspace | 1) А↵2)·¦↵3) В. Маркер и обе границы на месте. |
| <a id="ROW-26" href="#ROW-26">ROW-26</a><br><span>Правило</span><br><small>C25 C27</small> | - А↵⟦- Б⟧↵- В | Delete | - А↵¦- В. Без промежуточной пустой строки. Обычная строка ниже не затронута. |
| <a id="ROW-27" href="#ROW-27">ROW-27</a><br><span>Правило</span><br><small>C25</small> | 8. А↵⟦9. Б⟧↵10. В↵····- Г↵11. Д↵12) Е | Delete | 9. В занимает место Б. У Г три пробела. Далее 10. Д и неизменённое 12) Е. |
| <a id="ROW-28" href="#ROW-28">ROW-28</a><br><span>Правило</span><br><small>C25</small> | 1) А↵···1. Б↵⟦···2. В↵⟧···3. Г↵2) Д | Backspace | Г становится дочерним 2. Г. Верхние номера 1) и 2) не меняются. |
| <a id="ROW-29" href="#ROW-29">ROW-29</a><br><span>Правило</span><br><small>C25</small> | Ограждённый код с буквальными 1) А↵⟦2) Б↵⟧3) В | Delete | 1) А↵3) В внутри кода. Автопересчёта нет. |
| <a id="ROW-30" href="#ROW-30">ROW-30</a><br><span>Правило</span><br><small>C27</small> | 1) А↵⟦2) Б⟧↵↵После | Удалить полную строку | 1) А↵¦↵После. Пустая строка, набранная отдельно, сохраняется. |
| <a id="ROW-31" href="#ROW-31">ROW-31</a><br><span>Риск</span><br><small>C16 Q2 Q15</small> | ·-·¦ в начале файла без родителя | Shift+Enter и отдельно Backspace | G1. Проверяем выход за один шаг. Аудит обнаружил оставшийся маркер. Уточнить, считать ли вводные пробелы уровнем. |
| <a id="ROW-32" href="#ROW-32">ROW-32</a><br><span>Риск</span><br><small>C16 Q7 Q8</small> | 1. А↵↵···1. Б↵↵···2.·¦↵↵2. В | Shift+Enter на пустом подпункте | G2. При подъёме целевой ряд 1, 2, 3, при аудите получился 1, 2, 2. Не пересчитывать ручной пропуск. |

</div>

<div class="case-set" markdown="1">

## Код, ограждения и шапка {#group-code}

Связанные тесты — [ComposerFencePreviewTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerFencePreviewTest.kt), [ComposerFenceMouseTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerFenceMouseTest.kt), [ComposerCodeSelectionTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerCodeSelectionTest.kt), [AuroraCodeLineNumbersTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/AuroraCodeLineNumbersTest.kt).

| Сценарий | Исходник или условие | Действие | Что проверить |
| --- | --- | --- | --- |
| <a id="CODE-01" href="#CODE-01">CODE-01</a><br><span>Правило</span><br><small>C03</small> | До↵&#96;&#96;&#96;kt↵val a = 1↵&#96;&#96;&#96;↵После | Перейти внутрь кода, затем на «После» | Левый край и ширина обоих абзацев прежние. Номер 1 стоит левее кода, вне области редактирования. |
| <a id="CODE-02" href="#CODE-02">CODE-02</a><br><span>Правило</span><br><small>C03 C05</small> | &#96;&#96;&#96;авав¦↵import x↵&#96;&#96;&#96; | Нажать ← и → по языку | Каретка имеет высоту строки подписи, остаётся в шапке, не перекрывает разделитель. Тело не двигается. |
| <a id="CODE-03" href="#CODE-03">CODE-03</a><br><span>Правило</span><br><small>C09</small> | До↵&#96;&#96;&#96;¦kotlin↵x↵&#96;&#96;&#96; | M+Shift+← | До↵⟦&#96;&#96;&#96;⟧←kotlin↵x↵&#96;&#96;&#96;. Ни один символ предыдущей строки не захвачен. |
| <a id="CODE-04" href="#CODE-04">CODE-04</a><br><span>Правило</span><br><small>C09</small> | &#96;&#96;&#96;kotlin¦↵x↵&#96;&#96;&#96; | M+Shift+← дважды | Сначала выделен kotlin, затем вся открывающая строка. Перевод перед строкой ещё не выбран. |
| <a id="CODE-05" href="#CODE-05">CODE-05</a><br><span>Правило</span><br><small>C09 C08</small> | &#96;&#96;&#96;kotlin¦↵x↵&#96;&#96;&#96; | M+Backspace дважды | Сначала исчезает kotlin, затем только открывающая тройка. Закрывающая остаётся в исходнике. |
| <a id="CODE-06" href="#CODE-06">CODE-06</a><br><span>Правило</span><br><small>C09 C12</small> | ¦&#96;&#96;&#96;kt↵x↵&#96;&#96;&#96; | M+Delete | ¦kt↵x↵&#96;&#96;&#96;. Язык не удалён вместе с тройкой. |
| <a id="CODE-07" href="#CODE-07">CODE-07</a><br><span>Правило</span><br><small>C09 C12</small> | &#96;&#96;&#96;¦kt↵x↵&#96;&#96;&#96; | M+Delete | &#96;&#96;&#96;¦↵x↵&#96;&#96;&#96;. Язык удалён, маркеры остались. |
| <a id="CODE-08" href="#CODE-08">CODE-08</a><br><span>Правило</span><br><small>C09</small> | Раскрытая открывающая тройка | ← и → по каждому символу | Все четыре позиции вокруг трёх знаков достижимы. Посимвольное движение не выделяет весь блок. |
| <a id="CODE-09" href="#CODE-09">CODE-09</a><br><span>Правило</span><br><small>C09</small> | Видима открывающая либо закрывающая тройка | Двойной клик по первому, второму или третьему знаку | Выбраны ровно три кавычки. У закрывающей тройки следующая строка не выбрана. |
| <a id="CODE-10" href="#CODE-10">CODE-10</a><br><span>Правило</span><br><small>C09</small> | &#96;&#96;&#96;kotlin↵x↵&#96;&#96;&#96; | Дважды щёлкнуть по языку, набрать kt | &#96;&#96;&#96;kt¦↵x↵&#96;&#96;&#96;. Обе тройки и код сохранены. |
| <a id="CODE-11" href="#CODE-11">CODE-11</a><br><span>Правило</span><br><small>C09</small> | Видима тройка в прокрученном блоке | Начать внутри неё, протянуть на один знак или выполнить Shift+клик | Посимвольная граница учитывает прокрутку. Имя языка не выбирается целиком. |
| <a id="CODE-12" href="#CODE-12">CODE-12</a><br><span>Правило</span><br><small>C10</small> | &#96;&#96;&#96;kt↵val a = 1↵&#96;&#96;&#96; | Выделить от середины языка до первой строки, повторить в обратную сторону | Шапка и код подсвечены по высоте своих кареток. Разделитель, поля и номер 1 чисты. |
| <a id="CODE-13" href="#CODE-13">CODE-13</a><br><span>Правило</span><br><small>C14</small> | A↵↵B в коде | Выделить все три строки, затем тянуть обратно | У средней строки одна ячейка выделения шириной с символ кода. Её X совпадает с началом кода. |
| <a id="CODE-14" href="#CODE-14">CODE-14</a><br><span>Правило</span><br><small>C14</small> | А␍␊␍␊Б вне кода | Расширить выделение с Shift через обе границы | На каждый логический переход по одной видимой ячейке. Ширина CRLF равна ширине LF в этом шрифте. |
| <a id="CODE-15" href="#CODE-15">CODE-15</a><br><span>Правило</span><br><small>C14</small> | Строка кода перенеслась по ширине без LF | Провести выделением через сгиб | Нет фиктивной ячейки перевода, второго порядкового номера или отступа внутри скопированного кода. |
| <a id="CODE-16" href="#CODE-16">CODE-16</a><br><span>Правило</span><br><small>C03 C08 C12</small> | До↵&#96;&#96;&#96;kt↵x↵&#96;&#96;&#96;↵После | На каждом из четырёх ↵ отдельно удалить вправо слева и влево справа с M | Ни в одном месте код не склеивается с языком, соседним текстом или закрывающим маркером. |
| <a id="CODE-17" href="#CODE-17">CODE-17</a><br><span>Правило</span><br><small>C13</small> | А¦↵↵&#96;&#96;&#96;kt↵x↵&#96;&#96;&#96; | M+Shift+→ | Сначала А⟦↵↵⟧&#96;&#96;&#96;kt, при повторе А⟦↵↵&#96;&#96;&#96;⟧kt. Тело не захвачено. |
| <a id="CODE-18" href="#CODE-18">CODE-18</a><br><span>Правило</span><br><small>C03</small> | Последняя строка незакрытого кода пуста | Ввести первый символ | Остаются тот же номер, X начала кода и высота строки. Не появляется дополнительная пустая строка. |
| <a id="CODE-19" href="#CODE-19">CODE-19</a><br><span>Правило</span><br><small>C03</small> | Готовый блок в конце документа | Создать пустую строку сначала внутри, затем за закрывающей тройкой | Внутренняя строка имеет номер и фон, внешняя — обычная строка без фона и номера. |
| <a id="CODE-20" href="#CODE-20">CODE-20</a><br><span>Правило</span><br><small>C03</small> | Два отдельных блока кода и текст между ними | Добавить десятую строку в первый блок | Расширяется только его колонка номеров. У второго блока и обычного абзаца X не меняется. |
| <a id="CODE-21" href="#CODE-21">CODE-21</a><br><span>Контроль</span><br><small>C03</small> | &#96;&#96;&#96;val n = compute()↵&#96;&#96;&#96; | Увести каретку, скопировать и открыть сообщение повторно | Присваивание показано как код, не потеряно в названии языка. В исходнике оно осталось на первой строке. |
| <a id="CODE-22" href="#CODE-22">CODE-22</a><br><span>Риск</span><br><small>C16 Q9</small> | Открытие -·&#96;&#96;&#96;foo¦ либо &gt;·-·&#96;&#96;&#96;foo¦ | Shift+Enter и Ctrl+Enter | G3. В начале строки кода нет нового маркера списка. В аудите появился лишний -·. |
| <a id="CODE-23" href="#CODE-23">CODE-23</a><br><span>Правило</span><br><small>C16 Q9</small> | &#96;&#96;&#96;text↵1) задача¦↵&#96;&#96;&#96; | Shift+Enter | Внутри кода добавлен простой переход. Строки 2) нет. |
| <a id="CODE-24" href="#CODE-24">CODE-24</a><br><span>Контроль</span><br><small>C03</small> | До &#96;a&#96; после &#96;b&#96; | Заменить a на длинное выражение и отменить | Сохраняются границы обоих встроенных фрагментов. Изменение ширины не добавляет отступ абзаца. |

</div>

<div class="case-set" markdown="1">

## Таблицы, диаграммы и ошибки {#group-block}

Связанные тесты — [ComposerBlockTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerBlockTest.kt), [ComposerPreviewTransitionsTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerPreviewTransitionsTest.kt).

| Сценарий | Исходник или условие | Действие | Что проверить |
| --- | --- | --- | --- |
| <a id="BLOCK-01" href="#BLOCK-01">BLOCK-01</a><br><span>Правило</span><br><small>C19 Q5</small> | Таблица T и диаграмма D через пустую строку | Щёлкнуть по «два» в T | Виден исходник только T. Каретка перед «два». D по-прежнему отрисована. |
| <a id="BLOCK-02" href="#BLOCK-02">BLOCK-02</a><br><span>Правило</span><br><small>C19 Q5 Q12</small> | Открыта T, исправлено «два» на «три» | Перейти к D и войти в редактирование | T свёрнута с новым значением «три». Исходник D доступен, правки T не потеряны. |
| <a id="BLOCK-03" href="#BLOCK-03">BLOCK-03</a><br><span>Правило</span><br><small>C19 Q12</small> | T, каретка в «До» | ↓, затем ещё раз ↓ | Сначала фокус и рамка вокруг T, исходник закрыт. Затем каретка в начале «После». |
| <a id="BLOCK-04" href="#BLOCK-04">BLOCK-04</a><br><span>Правило</span><br><small>C19 Q12</small> | T, каретка в «После» | ↑, затем ещё раз ↑ | Промежуточный шаг на T. Затем доступна строка «До». Ни разу не открывается источник. |
| <a id="BLOCK-05" href="#BLOCK-05">BLOCK-05</a><br><span>Правило</span><br><small>C19 Q12</small> | T в фокусе | F2, изменить ячейку, Esc | Открывается исходник T. После Esc таблица показывает новую ячейку. Не произошло отправки или отката. |
| <a id="BLOCK-06" href="#BLOCK-06">BLOCK-06</a><br><span>Правило</span><br><small>C19 Q12</small> | D в фокусе | F2, установить каретку перед B, Esc, снова F2 | Каретка перед B в том же блоке. Лишнего символа в исходнике нет. |
| <a id="BLOCK-07" href="#BLOCK-07">BLOCK-07</a><br><span>Правило</span><br><small>C19 Q12</small> | Сохранена позиция внутри D | До блока вставить строку, затем вернуться в D | Смещение документа изменено, относительная позиция в D у той же буквы. |
| <a id="BLOCK-08" href="#BLOCK-08">BLOCK-08</a><br><span>Правило</span><br><small>C19 Q12</small> | Готовая T, третья строка данных в длинном варианте | Щёлкнуть по числу в последнем столбце | Каретка в исходнике выбранной ячейки. Не перепутаны заголовок и строка дефисов. |
| <a id="BLOCK-09" href="#BLOCK-09">BLOCK-09</a><br><span>Контроль</span><br><small>C19 Q12</small> | Таблица с пустой средней ячейкой и экранированной вертикальной чертой в первой | Щёлкнуть в пустой ячейке, ввести X, Esc | Меняется только пустая ячейка. Экранированная черта не создаёт дополнительную колонку. |
| <a id="BLOCK-10" href="#BLOCK-10">BLOCK-10</a><br><span>Правило</span><br><small>C19 Q12</small> | Редактируется последняя строка T | Допечатать значение перед последней границей и перейти за неё | Последняя правка присутствует в тексте. Блок не заменил исходник во время набора. |
| <a id="BLOCK-11" href="#BLOCK-11">BLOCK-11</a><br><span>Правило</span><br><small>C19 Q12</small> | T в фокусе, отправка доступна | Enter без модификаторов | Ровно одна отправка всего Markdown. Не создаётся новая строка таблицы. |
| <a id="BLOCK-12" href="#BLOCK-12">BLOCK-12</a><br><span>Правило</span><br><small>C19 Q17 Q16</small> | В T каретка перед первым символом «До» | Shift+↓, затем копировать | Выделены «До», перевод и вся таблица до последней вертикальной черты. «После» и его перевод вне диапазона. |
| <a id="BLOCK-13" href="#BLOCK-13">BLOCK-13</a><br><span>Правило</span><br><small>C19 Q17</small> | Таблица в фокусе без выделения | Shift+↓, затем отдельно Shift+↑ | В обоих случаях подсвечен только блок целиком. Направление активного конца различается. |
| <a id="BLOCK-14" href="#BLOCK-14">BLOCK-14</a><br><span>Правило</span><br><small>C19 Q17</small> | Текст над и под D | Протянуть от середины «После» вверх до середины «До» | Блок подсвечен целиком без раскрытия. В буфере оба ограждения D и только выбранные части абзацев. |
| <a id="BLOCK-15" href="#BLOCK-15">BLOCK-15</a><br><span>Правило</span><br><small>C19 Q17 Q4</small> | Исходник T уже открыт | Начать выделение внутри ячейки и протянуть наружу | До снятия выделения источник остаётся открыт. Можно выбрать часть текста ячейки, маркеры не схлопываются. |
| <a id="BLOCK-16" href="#BLOCK-16">BLOCK-16</a><br><span>Правило</span><br><small>C19 Q17</small> | Закрытая таблица между словами | Расширить выделение по словам или по абзацам до таблицы | Если диапазон входит в T, он включает весь блок. Удаление и Undo не оставляют половину таблицы. |
| <a id="BLOCK-17" href="#BLOCK-17">BLOCK-17</a><br><span>Правило</span><br><small>C19 Q17</small> | D, за ней определение ссылки в исходнике | Выделить только готовую диаграмму, копировать | В буфере D до закрывающего ограждения. Определение ссылки вне выделения. |
| <a id="BLOCK-18" href="#BLOCK-18">BLOCK-18</a><br><span>Контроль</span><br><small>C19 Q5</small> | Таблица в списке и диаграмма в цитате | Открыть одну ячейку, выйти, открыть диаграмму | Префикс контейнера не задвоен, исходный уровень вложенности сохранён. Выбрана правильная ячейка. |
| <a id="BLOCK-19" href="#BLOCK-19">BLOCK-19</a><br><span>Правило</span><br><small>C19 Q19</small> | В строке разделителей T заменить второй набор дефисов на одно двоеточие | Выйти из блока | Виден весь текст, включая «раз» и «два», и подсказка о разделителях. Можно редактировать соседний абзац и отправлять. |
| <a id="BLOCK-20" href="#BLOCK-20">BLOCK-20</a><br><span>Правило</span><br><small>C19 Q19</small> | T, вторая колонка разделителя содержит : без дефисов | Восстановить --- в проблемной колонке и выйти | Появляется готовая T, старая подсказка исчезает. Данные ячеек сохранены. |
| <a id="BLOCK-21" href="#BLOCK-21">BLOCK-21</a><br><span>Правило</span><br><small>C19 Q19</small> | D без закрывающей тройки или с пустым телом | Покинуть источник | Исходник доступен. Подсказка указывает на незакрытый блок либо отсутствие текста. Редактор принимает исправления. |
| <a id="BLOCK-22" href="#BLOCK-22">BLOCK-22</a><br><span>Правило</span><br><small>C19 Q19</small> | Рендерер вернул ошибку для строки 2 диаграммы | Исправить строку и выйти | До исправления виден номер проблемной строки, затем актуальная схема. Остальные блоки не исчезают. |
| <a id="BLOCK-23" href="#BLOCK-23">BLOCK-23</a><br><span>Контроль</span><br><small>C19 Q19</small> | Диаграмма содержит 32 768 единиц UTF-16, затем 32 769 | Запросить предпросмотр для обеих версий | У первой нет отказа только по длине. У второй виден исходник и подсказка о длине. Возможны другие ошибки синтаксиса. |
| <a id="BLOCK-24" href="#BLOCK-24">BLOCK-24</a><br><span>Контроль</span><br><small>C19 Q5</small> | Корректная таблица длиннее 32 768 знаков | Свернуть и снова открыть | Ограничение длины диаграмм не применяется к таблице. Исходник сохраняется целиком. |
| <a id="BLOCK-25" href="#BLOCK-25">BLOCK-25</a><br><span>Контроль</span><br><small>C19 Q19</small> | Первый запрос рендера D ещё не завершён | Изменить D, завершить второй запрос, затем первый | На экране результат второй версии. Опоздавший ответ не меняет каретку и не восстанавливает старый текст. |
| <a id="BLOCK-26" href="#BLOCK-26">BLOCK-26</a><br><span>Контроль</span><br><small>C19 Q19</small> | Рендер в работе, блок удалён целиком | Завершить запрос, затем выполнить Undo удаления | До отмены блок не возникает сам. После отмены восстановлена именно удалённая версия. |
| <a id="BLOCK-27" href="#BLOCK-27">BLOCK-27</a><br><span>Контроль</span><br><small>C19 Q5</small> | Таблица на 180 строк | Клик в нижнюю ячейку, правка, выход, отправка | Передаются все 180 строк и поправка. Окно редактирования не отсекает невидимые строки. |

</div>

<div class="case-set" markdown="1">

## Вставка, замена и история правок {#group-hist}

Связанные тесты — [ComposerMarkdownPasteTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerMarkdownPasteTest.kt), [WindowsRichPasteTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/WindowsRichPasteTest.kt), [ComposerUndoTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerUndoTest.kt).

| Сценарий | Исходник или условие | Действие | Что проверить |
| --- | --- | --- | --- |
| <a id="HIST-01" href="#HIST-01">HIST-01</a><br><span>Правило</span><br><small>C11</small> | До ⟦старое⟧← после | Набрать по одной букве «новое», Undo, Redo | Сначала До новое¦ после. Одна отмена возвращает старое с исходным направлением. Повтор возвращает «новое». |
| <a id="HIST-02" href="#HIST-02">HIST-02</a><br><span>Правило</span><br><small>C11</small> | В обратном направлении выделено слово | Заменить его вставкой многострочного Markdown, затем отменить | Вернулись прежний текст и активный конец слева. Оба добавленных разделителя удалены. |
| <a id="HIST-03" href="#HIST-03">HIST-03</a><br><span>Правило</span><br><small>C11</small> | Введена замена, затем каретка ушла и вернулась | Набрать ещё одну букву и отменить | Отменена только последняя буква. Завершённая замена не сливается с новой правкой. |
| <a id="HIST-04" href="#HIST-04">HIST-04</a><br><span>Правило</span><br><small>C11</small> | Только что набрана замена выделенного фрагмента | Вставить одну букву из буфера, затем Undo | Отменена именно вставка, ранее набранная замена сохранена. |
| <a id="HIST-05" href="#HIST-05">HIST-05</a><br><span>Правило</span><br><small>C11</small> | Только что удалена буква | Набрать тот же символ, отменить | Отменяется повторный ввод, предыдущее удаление не исчезает из истории. |
| <a id="HIST-06" href="#HIST-06">HIST-06</a><br><span>Правило</span><br><small>C11 Q3</small> | После Undo доступен Redo | Раскрыть ссылку движением каретки, выйти и выполнить Redo | Предпросмотр не занял шаг истории и не очистил повтор. |
| <a id="HIST-07" href="#HIST-07">HIST-07</a><br><span>Правило</span><br><small>C11 Q10</small> | - &#91;x&#93; А | Щёлкнуть по квадрату, Undo, Redo | Пустой, отмеченный, пустой. Маркер списка, пробел и А прежние. |
| <a id="HIST-08" href="#HIST-08">HIST-08</a><br><span>Правило</span><br><small>C11 Q7</small> | В непрерывную серию добавлен пункт со сдвигом нескольких номеров | Undo, затем Redo | Вся серия вместе с отступами и кареткой восстанавливается за один шаг в каждом направлении. |
| <a id="HIST-09" href="#HIST-09">HIST-09</a><br><span>Контроль</span><br><small>C11</small> | Есть буфер Markdown с кодом и альтернативный HTML | Вставить поверх выделенного X | Приоритет у Markdown. В поле один экземпляр содержимого, позиция после фрагмента до разделителя справа. |
| <a id="HIST-10" href="#HIST-10">HIST-10</a><br><span>Контроль</span><br><small>C11</small> | Буфер с форматированным HTML и обычным текстом | Ctrl/⌘+Shift+V | Вставлен обычный текст. Оформление HTML не добавляет скрытых маркеров. Undo возвращает прежнее выделение. |
| <a id="HIST-11" href="#HIST-11">HIST-11</a><br><span>Контроль</span><br><small>C11 C03</small> | Скопирован ограждённый блок из одной непустой строки с CRLF | Вставить внутри абзаца | При форматированной вставке появляется встроенный код. Значимые крайние пробелы внутри выражения сохранены. |
| <a id="HIST-12" href="#HIST-12">HIST-12</a><br><span>Контроль</span><br><small>C11 C03</small> | Буфер содержит несколько строк кода, пустую строку и отступы | Вставить как форматированный блок между абзацами | Отступы и внутренняя пустая строка сохранены. Соседние слова не приклеены к ограждениям. Ветка форматированной вставки нормализует CRLF в LF. |
| <a id="HIST-13" href="#HIST-13">HIST-13</a><br><span>Контроль</span><br><small>C11 C03</small> | Каретка или выделение внутри готового кода | Вставить оформленный фрагмент с собственными кавычками | Вставлено буквальное содержимое. Чужое ограждение не завершило внешний блок. Исходник вне выделения не изменился. |
| <a id="HIST-14" href="#HIST-14">HIST-14</a><br><span>Контроль</span><br><small>C11</small> | Буфер с HTML и текстом, который отличается по смыслу | Вставить обычной командой, затем отменить и выбрать вставку без форматирования | Разные представления не смешаны в одной вставке. Вторая команда берёт ровно вариант без форматирования. |
| <a id="HIST-15" href="#HIST-15">HIST-15</a><br><span>Контроль</span><br><small>C11</small> | Вырезан фрагмент с форматированием и ссылкой | Вставить обычным текстом на прежнее место | Буфер содержит весь выбранный исходник. Сохранились парные маркеры, URL и порядок строк. Повторное появление форматирования не дублирует маркеры. |
| <a id="HIST-16" href="#HIST-16">HIST-16</a><br><span>Контроль</span><br><small>C11</small> | После отката каретка перед ранее удалённой строкой | Выполнить новую текстовую правку и попытаться повторить старую | Старая ветка Redo не применяется поверх нового текста. Так же проверить после вставки одинаковых букв. |

</div>

<div class="case-set" markdown="1">

## Фокус, подсказки, IME и отправка {#group-focus}

Связанные тесты — [AuroraComposerKeyboardTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/AuroraComposerKeyboardTest.kt), [ComposerFocusTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerFocusTest.kt), [ComposerPreviewTransitionsTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerPreviewTransitionsTest.kt).

| Сценарий | Исходник или условие | Действие | Что проверить |
| --- | --- | --- | --- |
| <a id="FOCUS-01" href="#FOCUS-01">FOCUS-01</a><br><span>Правило</span><br><small>C17 Q13</small> | Каретка внутри раскрытой ссылки в прокрученном черновике | Переключиться в другое приложение и вернуться | Та же ссылка раскрыта, та же позиция в подписи, прокрутка и видимая строка прежние. |
| <a id="FOCUS-02" href="#FOCUS-02">FOCUS-02</a><br><span>Правило</span><br><small>C17 Q13</small> | Обратное выделение в большом черновике | Открыть меню чата и закрыть без действия | Оба конца выделения и порядок сохранены. Следующая Shift+стрелка продолжает прежний диапазон. |
| <a id="FOCUS-03" href="#FOCUS-03">FOCUS-03</a><br><span>Правило</span><br><small>C17 Q13</small> | Отредактирован адрес ссылки | Клик в свободном месте чата, затем возврат клавиатурой | При уходе полный предпросмотр. При возврате активна прежняя позиция с внесёнными изменениями. |
| <a id="FOCUS-04" href="#FOCUS-04">FOCUS-04</a><br><span>Правило</span><br><small>C17 Q13</small> | Поле в пассивном режиме после явного выхода | Щёлкнуть по букве другого абзаца и ввести X | X у новой буквы. Восстановление старой позиции не перехватывает явный клик. |
| <a id="FOCUS-05" href="#FOCUS-05">FOCUS-05</a><br><span>Контроль</span><br><small>C17 Q13</small> | Два разных черновика A и Б | Открыть Б, вернуться в А | Вставка в А не затрагивает Б. Позиция и раскрытый блок чужого черновика не переносятся. |
| <a id="FOCUS-06" href="#FOCUS-06">FOCUS-06</a><br><span>Правило</span><br><small>C16 Q2</small> | Разрешена отправка, есть текст | Удерживать Enter до повторных KeyDown и отпустить | Одна отправка до KeyUp. Следующее физическое нажатие обрабатывается отдельно. |
| <a id="FOCUS-07" href="#FOCUS-07">FOCUS-07</a><br><span>Контроль</span><br><small>C16</small> | Разрешено редактирование, отправка недоступна | Нажать Enter, затем Shift+Enter | Нет отправки. Новый разрешённый перенос не теряет текст. |
| <a id="FOCUS-08" href="#FOCUS-08">FOCUS-08</a><br><span>Контроль</span><br><small>C16</small> | Открыты подсказки команды или ссылки | ↑ либо ↓, затем удерживать Enter | Вставлен выбранный вариант один раз. Повтор того же нажатия не отправляет черновик. |
| <a id="FOCUS-09" href="#FOCUS-09">FOCUS-09</a><br><span>Контроль</span><br><small>C16</small> | Открыт список подсказок, есть запрос | Esc | Меню закрыто, запрос остаётся редактируемым. Черновик не отправлен и не очищен. |
| <a id="FOCUS-10" href="#FOCUS-10">FOCUS-10</a><br><span>Контроль</span><br><small>C16</small> | Активна незавершённая композиция IME | Enter подтверждает вариант, отпустить клавишу | Сначала фиксируется ввод без отправки. Только следующее отдельное нажатие может отправить. |
| <a id="FOCUS-11" href="#FOCUS-11">FOCUS-11</a><br><span>Контроль</span><br><small>C17 Q3</small> | В составе IME сейчас вводятся символы Markdown | Редактировать внутри композиции, затем подтвердить | Диапазон IME не схлопывается и не сдвигается скрытыми маркерами. После завершения пересчитывается предпросмотр. |
| <a id="FOCUS-12" href="#FOCUS-12">FOCUS-12</a><br><span>Контроль</span><br><small>C23</small> | Новый пункт перед текстом, системная служба ввода заменяет весь буфер | Имитировать удаление ровно одного пробела слева | Исчезает созданный префикс целиком. При другой замене или перемещённой каретке обычная правка не поглощается. |
| <a id="FOCUS-13" href="#FOCUS-13">FOCUS-13</a><br><span>Контроль</span><br><small>C01</small> | Сообщение оформлено, ответ хранилища на предыдущую правку ещё не пришёл | Допечатать символы и нажать Enter | В отправленном тексте последняя версия без отката к запоздалому состоянию. |
| <a id="FOCUS-14" href="#FOCUS-14">FOCUS-14</a><br><span>Контроль</span><br><small>C01</small> | К черновику прикреплён файл, подтверждение ещё открыто | Подтвердить вложение клавишей Enter и отпустить | Первое действие не отправляет сообщение одновременно с подтверждением. Следующее разрешённое нажатие отправляет один раз. |
| <a id="FOCUS-15" href="#FOCUS-15">FOCUS-15</a><br><span>Контроль</span><br><small>C01 Q16</small> | Ссылка, чекбокс и готовая таблица в одном черновике | Сравнить буфер после M+A, M+C с исходником отправки | Сохранены адрес, состояние задачи, исходные строки таблицы. В тексте нет UI-подсказок или дублирования документа. |

</div>

<div class="case-set" markdown="1">

## Геометрия, прокрутка и сообщение {#group-view}

Связанные тесты — [ComposerCaretAndScrollbarTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerCaretAndScrollbarTest.kt), [ComposerPreviewTransitionsTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerPreviewTransitionsTest.kt), [AuroraCodeLineNumbersTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/AuroraCodeLineNumbersTest.kt), [ComposerLivePreviewTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerLivePreviewTest.kt).

| Сценарий | Исходник или условие | Действие | Что проверить |
| --- | --- | --- | --- |
| <a id="VIEW-01" href="#VIEW-01">VIEW-01</a><br><span>Правило</span><br><small>C01 C03</small> | Одинаковые ширина текста, шрифт, масштаб и тема. Заголовок, список, код и абзац | Сравнить пассивный черновик и отправленную копию | Относительно начала текста совпадают переносы, отступы, типографика, фон и колонки кода. Отдельно исключить служебное время сообщения. |
| <a id="VIEW-02" href="#VIEW-02">VIEW-02</a><br><span>Правило</span><br><small>C15 C21 C24</small> | До↵1) А↵2) Б↵После | Измерить X первого номера и Y четырёх строк в поле и сообщении | Отступ перед номером видим. Зазоры до и после списка одинаковы. При размере 15 sp и плотности 1 контрольные шаги 28, 22, 26 px. |
| <a id="VIEW-03" href="#VIEW-03">VIEW-03</a><br><span>Правило</span><br><small>C15 C21</small> | Вводный абзац, затем 1) А и 2) Б | Поставить каретку в абзац и по очереди в оба пункта | Каретка не захватывает зазор. При контрольной плотности 2 и стандартной шкале высоты 44, 40, 40 px соответственно. |
| <a id="VIEW-04" href="#VIEW-04">VIEW-04</a><br><span>Правило</span><br><small>C24</small> | Один пустой абзац введён после списка | Уйти из последнего пункта и вернуться | Введённый перевод остаётся. Автоматический зазор не поглощает пустую строку. Текст снизу не становится продолжением. |
| <a id="VIEW-05" href="#VIEW-05">VIEW-05</a><br><span>Правило</span><br><small>C20 C23</small> | 1) А↵···длинное продолжение↵После | Изменить ширину, сравнить черновик с сообщением | Мягкие переносы продолжения под А. «После» начинается от поля обычного абзаца, без сдвига под номер. |
| <a id="VIEW-06" href="#VIEW-06">VIEW-06</a><br><span>Правило</span><br><small>C03 C05</small> | Код с одной строкой и подписью, затем длинный перенос | Переключать предпросмотр, измерить верх, разделитель и начало тела | Одна высота шапки в обоих режимах. Базовая линия номера совпадает с первым видимым сегментом соответствующей строки. |
| <a id="VIEW-07" href="#VIEW-07">VIEW-07</a><br><span>Правило</span><br><small>C07</small> | Короткий черновик с одной строкой | Добавлять строки до первого превышения высоты | До переполнения полосы нет. Когда содержимое выше области, справа появляется полоса, последняя буква не перекрыта. |
| <a id="VIEW-08" href="#VIEW-08">VIEW-08</a><br><span>Правило</span><br><small>C07</small> | Длинное сообщение, выделены несколько строк | Потянуть ползунок до начала и конца | Доступны обе границы документа. Выделение и исходник не изменились, фокус у поля. |
| <a id="VIEW-09" href="#VIEW-09">VIEW-09</a><br><span>Правило</span><br><small>C07</small> | Прокрутка вручную увела каретку за экран | Нажать команду перехода по словам | Видимая область возвращается к фактической каретке. Вставка не попадает в случайную видимую строку. |
| <a id="VIEW-10" href="#VIEW-10">VIEW-10</a><br><span>Правило</span><br><small>C07</small> | Черновик был длинным, полоса видна | Сократить до одной строки | Полоса пропала, текст у своего края. Нет отрицательного смещения или пустого экрана. |
| <a id="VIEW-11" href="#VIEW-11">VIEW-11</a><br><span>Контроль</span><br><small>C07 Q18</small> | Более 180 строк с повторяющимися словами и задачами | Пройти стрелками через границу окна разметки, выделить назад | Не пропущены и не продублированы соседние строки. Индекс выделения относится ко всему документу. |
| <a id="VIEW-12" href="#VIEW-12">VIEW-12</a><br><span>Контроль</span><br><small>C03 C07</small> | Несколько блоков кода, частично видна шапка | Протянуть от языка к телу после прокрутки | Место начала выделения соответствует видимому символу. Отступ прокрутки учтён один раз. |
| <a id="VIEW-13" href="#VIEW-13">VIEW-13</a><br><span>Контроль</span><br><small>C01 C02</small> | Узкое и широкое поле, раскрыта длинная ссылка | Изменить ширину во время редактирования, ввести X | Логическая позиция сохранилась. Переносы могут измениться, исходник до ввода прежний. |
| <a id="VIEW-14" href="#VIEW-14">VIEW-14</a><br><span>Контроль</span><br><small>C01 C10</small> | Выделение через код и обычный текст | Сменить светлую тему на тёмную и обратно | Выделение и каретка различимы на обоих фонах. Координаты текста, символы и направление выделения сохраняются. |
| <a id="VIEW-15" href="#VIEW-15">VIEW-15</a><br><span>Контроль</span><br><small>C02 Q18</small> | Масштаб шрифта 100%, 125%, 200% | Повторить клик по последней букве и переход через короткую строку | Одна и та же буква принимает ввод. Шапка не обрезает текст. Сверять относительные метрики текущего масштаба. |

</div>

<div class="case-set" markdown="1">

## Языки, устройства и неопределённые границы {#group-edge}

Связанные тесты — [ComposerPreviewSequenceTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerPreviewSequenceTest.kt), [ComposerGestureTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerGestureTest.kt), [AuroraComposerKeyboardTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/AuroraComposerKeyboardTest.kt).

| Сценарий | Исходник или условие | Действие | Что проверить |
| --- | --- | --- | --- |
| <a id="EDGE-01" href="#EDGE-01">EDGE-01</a><br><span>Контроль</span><br><small>C02</small> | до 👩🏽‍💻¦ после | ←, затем →. С исходной позиции Backspace, Undo | Стрелка проходит весь видимый знак. После удаления нет одинокого модификатора или соединителя. Undo возвращает строку. |
| <a id="EDGE-02" href="#EDGE-02">EDGE-02</a><br><span>Контроль</span><br><small>C02</small> | до 🇯🇵¦ после, отдельно 👍🏾, 𝑥 и семейный эмодзи | Передвинуться в обе стороны, удалить знак и отменить | Флаг не распадается на отдельные буквы. Суррогатные пары остаются валидными, соседние пробелы целы. |
| <a id="EDGE-03" href="#EDGE-03">EDGE-03</a><br><span>Вопрос</span><br><small>C02 C08</small> | до е́¦ после, буква U+0435 и U+0301 | ← и отдельно Backspace | Стрелка проходит два кода. На macOS наблюдалось снятие только ударения. Решить, удалять ли всю графему. После Undo обе единицы на месте. |
| <a id="EDGE-04" href="#EDGE-04">EDGE-04</a><br><span>Контроль</span><br><small>C02 Q18</small> | Смешанная строка «версия שלום 1.2» | Клик по буквам на границе направлений, ввести X, отменить | Вставка у выбранной буквы, порядок кодовых единиц после отмены исходный. Проверить ведущую и замыкающую стороны отдельно. |
| <a id="EDGE-05" href="#EDGE-05">EDGE-05</a><br><span>Вопрос</span><br><small>C06</small> | Слитная строка на китайском или тайском языке | Двигаться по словам и повторить удаление с M | Сравнить границы слов ОС и редактора. Требуется выбор сегментации. Не допускать повреждения текста за пределами выбранной границы. |
| <a id="EDGE-06" href="#EDGE-06">EDGE-06</a><br><span>Контроль</span><br><small>C17 C18</small> | Android, выделена часть подписи ссылки | Протянуть ручку выделения через перенос и вызвать меню | Выделение не прыгает после отпускания. Долгое касание не открывает адрес само. Требуется физическое устройство. |
| <a id="EDGE-07" href="#EDGE-07">EDGE-07</a><br><span>Контроль</span><br><small>C17 Q13</small> | Активен IME и открывается системная клавиатура | Изменить ориентацию, завершить ввод, свернуть клавиатуру | После завершения композиции нет дублирования или отправки. Точка правки видна при доступной высоте. |
| <a id="EDGE-08" href="#EDGE-08">EDGE-08</a><br><span>Контроль</span><br><small>C17 Q4</small> | Мышь нажата на чекбоксе или ссылке | Потерять фокус до отпускания и вернуться | Отменённый жест не меняет флаг и не открывает адрес. Следующее обычное нажатие обрабатывается один раз. |
| <a id="EDGE-09" href="#EDGE-09">EDGE-09</a><br><span>Контроль</span><br><small>C17 Q13</small> | Два окна с черновиками и разные позиции полосы | Временно перевести фокус между окнами | Правка и история одного редактора не применяются в другом. Возврат сохраняет активную позицию своего черновика. |
| <a id="EDGE-10" href="#EDGE-10">EDGE-10</a><br><span>Вопрос</span><br><small>C16</small> | Markdown-цитата &gt;·слово¦ без номера | Shift+Enter, повторить на пустой строке | Решить, когда добавлять &gt; и когда выходить из цитаты. См. CM49–CM61 в каталоге. |
| <a id="EDGE-11" href="#EDGE-11">EDGE-11</a><br><span>Вопрос</span><br><small>C16</small> | 1) А↵↵2) Б¦ | Shift+Enter | Есть два возможных разделителя между вторым и третьим пунктом. Сохранять ли пустую строку по образцу CM97, отдельно не решено. |
| <a id="EDGE-12" href="#EDGE-12">EDGE-12</a><br><span>Вопрос</span><br><small>C16</small> | Внутри пункта текст -·&lt;div¦&gt; | Shift+Enter | CM46 трактует позицию как HTML. Уточнить, действует ли автоматическое продолжение списка. Текст тегов не должен исчезнуть. |
| <a id="EDGE-13" href="#EDGE-13">EDGE-13</a><br><span>Вопрос</span><br><small>C02</small> | Источник с табуляцией перед вложенным маркером | Изменить уровень, вернуть назад, сравнить исходник | Проверить, где допустима замена табов пробелами. Посимвольное восстановление через Undo обязательно для истории. |
| <a id="EDGE-14" href="#EDGE-14">EDGE-14</a><br><span>Вопрос</span><br><small>C02 Q16</small> | Выделение пересекает часть одной ссылки и часть другой | Копировать, затем заменить | Сохранить обе внешние части текста. Зафиксировать политику для непарных маркеров в буфере до утверждения точной строки результата. |
| <a id="EDGE-15" href="#EDGE-15">EDGE-15</a><br><span>Вопрос</span><br><small>C19 Q17</small> | Готовая таблица выделена целиком, рядом ещё одна таблица | Вставить поверх неё новый блок без пустой строки | Проверить, сливаются ли соседние таблицы. Требуется решение о неявном разделителе. Содержимое второго блока теряться не должно. |
| <a id="EDGE-16" href="#EDGE-16">EDGE-16</a><br><span>Вопрос</span><br><small>C02</small> | Несколько кареток из CM82 или CM211 | Попытаться применить одну структурную команду ко всем диапазонам | В текущей модели одна пара границ. Групповое выполнение не заявлено. Не имитировать его серией одиночных действий. |

</div>

<div class="case-set" markdown="1">

## Сквозные задания для человека {#group-flow}

Связанные тесты — [ComposerPreviewSequenceTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerPreviewSequenceTest.kt), [ComposerFocusTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerFocusTest.kt), [ComposerLivePreviewTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/ComposerLivePreviewTest.kt).

| Сценарий | Исходник или условие | Действие | Что проверить |
| --- | --- | --- | --- |
| <a id="FLOW-01" href="#FLOW-01">FLOW-01</a><br><span>Контроль</span><br><small>C04 C20 C23</small> | Набран список из трёх пунктов и абзац «Привет» ниже | Дополнить третий пункт на новой строке, создать четвёртый и передумать. Не подсказывать клавиши | Дополнение в третьем пункте, «Привет» у левого края, нет пустого номера. Записать, где потребовались повторные действия. |
| <a id="FLOW-02" href="#FLOW-02">FLOW-02</a><br><span>Контроль</span><br><small>C04 Q3 Q11</small> | Ссылка с жирным словом в пункте | Попросить добавить ! сначала в подпись, затем снаружи и изменить URL | Оба знака на своих сторонах границы. Проверить исходник копированием. Не произошло лишнего перехода в браузер. |
| <a id="FLOW-03" href="#FLOW-03">FLOW-03</a><br><span>Контроль</span><br><small>C04 C14 C11</small> | Два блока кода, между ними пояснение | Выделить две строки через пустую, заменить, отменить, проверить соседний абзац | Вернулся исходный код с пустой строкой и направлением выделения. Номера и разделитель не попали в буфер. |
| <a id="FLOW-04" href="#FLOW-04">FLOW-04</a><br><span>Контроль</span><br><small>C04 Q5 Q19</small> | Готовая таблица и диаграмма с ошибкой | Исправить значение ячейки, затем схему и проверить сообщение перед отправкой | Обе правки сохранены. Видно, как вернуться из исходника. Записать случайные отправки и попытки исправить не тот блок. |
| <a id="FLOW-05" href="#FLOW-05">FLOW-05</a><br><span>Контроль</span><br><small>C04 C07 Q13</small> | Длинный черновик с двумя похожими строками | Найти вторую, выделить часть, перейти в другое окно и вернуться, заменить | Изменена только вторая строка. Прокрутка не потеряла цель. Записать повторный поиск и число лишних кликов. |
| <a id="FLOW-06" href="#FLOW-06">FLOW-06</a><br><span>Контроль</span><br><small>C04 C01 Q16</small> | Черновик с задачами, ссылкой и таблицей в тестовом чате | Скопировать весь исходник, сравнить с отправленной тестовой репликой при той же ширине | Номера и значения совпадают. Нет служебных символов, повторной отправки или пропавшей ссылки. Использовать локальный перехват отправки. |

</div>

<div class="case-set" markdown="1">

## Многоуровневые списки {#group-ml}

[Спецификация и границы проверки](smart-auto-preview.md#multilevel). TC-chat-031, TC-chat-032. Режим «Авто» для новых нумерованных уровней — 1. → а) → i. В ML-01 для всех уровней явно задан десятичный стиль. Сравнивать номера в пределах одного родителя. При повторении на плоском списке начинать с исходных шести строк. Метки в этом разделе описывают целевое поведение. Результаты прогона 2.0 не распространяются на новые строки.

| Сценарий | Исходник или условие | Действие | Что проверить |
| --- | --- | --- | --- |
| <a id="ML-01" href="#ML-01">ML-01</a><br><span>Правило</span><br><small>C31 Q8</small> | 1. А↵2. Б↵3. В↵4. Г↵5. Д↵6.·¦, везде арабские | Вложить Б и В под А, затем шестой под Д | 1. А↵···1. Б↵···2. В↵2. Г↵3. Д↵···1.·¦. В корне 1, 2, 3. У А дети 1 и 2, у Д ребёнок 1. |
| <a id="ML-02" href="#ML-02">ML-02</a><br><span>Правило</span><br><small>C31 C32</small> | Те же шесть строк, включено «Авто» | Выполнить те же два перемещения | Корень 1. А, 2. Г, 3. Д. У А подпункты а) Б и б) В. Под Д пустой а)·¦. |
| <a id="ML-03" href="#ML-03">ML-03</a><br><span>Правило</span><br><small>C32 Q8</small> | 1. А, под А пункт а) Б и следующий б) В | Поставить каретку в В и нажать Tab | В стал первым ребёнком Б с i. В. Shift+Enter создаёт ii. в том же ряду. |
| <a id="ML-04" href="#ML-04">ML-04</a><br><span>Правило</span><br><small>C31 Q8</small> | 1. А с детьми 1. Б, 2. В, затем 2. Г¦ и 3. Д | Вложить Г под А | Г получает 3. среди детей, Д становится 2. в корне. Б и В остаются на месте. |
| <a id="ML-05" href="#ML-05">ML-05</a><br><span>Правило</span><br><small>C31 Q8</small> | 1. А¦↵2. Б | Tab при отсутствии предыдущего соседа | Не появляется осиротевший уровень. Оба номера и позиция неизменны. |
| <a id="ML-06" href="#ML-06">ML-06</a><br><span>Правило</span><br><small>C31 Q8</small> | 1. А↵···1. Б↵···2. В¦↵2. Г | Поднять последнего ребёнка В через Shift+Tab | А сохраняет ребёнка Б. В становится 2. В в корне, Г получает 3. Г. |
| <a id="ML-07" href="#ML-07">ML-07</a><br><span>Правило</span><br><small>C32 Q8</small> | Родитель с дочерним рядом A) Б, B) В. Следом верхний пункт Г | Вложить Г под этого родителя | Г становится C) Г. Существующий стиль важнее автоматического а). |
| <a id="ML-08" href="#ML-08">ML-08</a><br><span>Правило</span><br><small>C31 Q8</small> | Пункт корня 2. Б¦ с дочерней строкой и без собственного родителя | Shift+Tab | Текст, потомки и номера прежние. Не появляется отрицательный отступ. |
| <a id="ML-09" href="#ML-09">ML-09</a><br><span>Правило</span><br><small>C31 Q8</small> | А, Б с продолжением и ребёнком В, Г, Д. Выделено от конца Г назад до Б | Tab и Undo | Б и Г вместе под А, В и продолжение сдвинуты один раз. Undo возвращает отступы и обратное выделение. |
| <a id="ML-10" href="#ML-10">ML-10</a><br><span>Правило</span><br><small>C31 Q8</small> | 1. А↵⟦2. Б↵3. В↵⟧4. Г | Tab | Переносятся Б и В. Г не попадает в группу, остаётся в корне и становится 2. Г. |
| <a id="ML-11" href="#ML-11">ML-11</a><br><span>Правило</span><br><small>C32 Q1</small> | Арабский стиль 9) А¦, отдельно 007. Б¦ | Продолжить ряд | 10)·¦, отдельно 008.·¦. Числовая ширина меняется только при необходимости, разделитель прежний. |
| <a id="ML-12" href="#ML-12">ML-12</a><br><span>Правило</span><br><small>C32 Q2</small> | a) план¦, латинское a | Shift+Enter, набрать тест | b) тест¦. Обе буквы латинские, разделитель сохранён. |
| <a id="ML-13" href="#ML-13">ML-13</a><br><span>Правило</span><br><small>C32 Q2</small> | A. План¦, латинское A | Ctrl+Enter | B.·¦. Верхний регистр сохранён. |
| <a id="ML-14" href="#ML-14">ML-14</a><br><span>Правило</span><br><small>C32 Q2</small> | а) план¦, кириллическое а | Создать два следующих пункта с текстом | б) тест и в) итог. Ни одна буква не заменена латинской. |
| <a id="ML-15" href="#ML-15">ML-15</a><br><span>Правило</span><br><small>C32 Q2</small> | iii. три¦, затем ix. девять¦ | Shift+Enter в каждом примере | iv.·¦ и x.·¦. Маркер — римское число целиком. |
| <a id="ML-16" href="#ML-16">ML-16</a><br><span>Правило</span><br><small>C32 Q2</small> | IX) девять¦ | Ctrl+Enter | X)·¦. Латинский регистр и скобка сохранены. |
| <a id="ML-17" href="#ML-17">ML-17</a><br><span>Правило</span><br><small>C32 Q2</small> | 1. А с дочерним 1.1. Б¦, включены числовые пути | Продолжить, ввести В, затем Tab | Сначала 1.2. В, затем 1.1.1. В. Родитель Б остаётся 1.1. |
| <a id="ML-18" href="#ML-18">ML-18</a><br><span>Правило</span><br><small>C32 Q8</small> | - А с ребёнком - Б и его ребёнком - В | Выйти из правки и сравнить с пузырём | Видны •, ◦, ▪ по уровням. В исходнике те же символы - и корректные отступы. |
| <a id="ML-19" href="#ML-19">ML-19</a><br><span>Правило</span><br><small>C32 Q10</small> | - &#91;x&#93; А¦ | Создать пустую задачу и вложить её под А | У А флаг остаётся установлен, у ребёнка пустой квадрат. Уровень меняется без потери состояния. |
| <a id="ML-20" href="#ML-20">ML-20</a><br><span>Контроль</span><br><small>C32</small> | Выбран латинский, затем русский ряд у последней буквы алфавита | Продолжить z), Z., я) | Рабочий вариант aa), AA., аа). Проверить расширение колонки. Алфавит и переход после я требуют подтверждения. |
| <a id="ML-21" href="#ML-21">ML-21</a><br><span>Правило</span><br><small>C32</small> | h. один↵i. два¦ | Продолжить ряд | j.·¦. Контекст латинского h. определяет буквенное i. |
| <a id="ML-22" href="#ML-22">ML-22</a><br><span>Правило</span><br><small>C32</small> | i. один↵ii. два¦ | Продолжить ряд | iii.·¦. Первое i. трактуется как римское. Никакой подмены на j. |
| <a id="ML-23" href="#ML-23">ML-23</a><br><span>Правило</span><br><small>C32</small> | H) один↵I) два¦, обе буквы латинские | Продолжить ряд | J)·¦. В явно римском ряду после I) появится II). |
| <a id="ML-24" href="#ML-24">ML-24</a><br><span>Правило</span><br><small>C32</small> | Латинский ряд h), i). В меню выбран римский старт i) для нового ряда | Ввести следующий пункт | В новом ряду ii), предыдущий латинский h) не переписан. Явное начало создаёт границу. |
| <a id="ML-25" href="#ML-25">ML-25</a><br><span>Вопрос</span><br><small>C32</small> | Одинокое i. слово¦ без соседей | Продолжить и повторно открыть черновик | Предлагается ii. с возможностью выбрать j. Уточнить восстановление выбора, пока в исходнике только один неоднозначный знак. |
| <a id="ML-26" href="#ML-26">ML-26</a><br><span>Контроль</span><br><small>C32</small> | А. Пушкин, г. Москва, см. рис. IV, текст в ссылке | Печатать с паузами, затем перейти на соседнюю строку | Не создавать неожиданный список. Проверить подтверждение неоднозначной первой строки через меню. |
| <a id="ML-27" href="#ML-27">ML-27</a><br><span>Правило</span><br><small>C29 C30</small> | Пустая строка | Набрать 1, точку, сделать паузу, затем 5. Повторить для 12.34 и 1.5.2 | Исходник 1.5, 12.34 или 1.5.2. Ни один кадр не сдвигает первую цифру вправо. Следующий перенос без списка. |
| <a id="ML-28" href="#ML-28">ML-28</a><br><span>Правило</span><br><small>C29 C30 C32</small> | Пустая строка и отдельно существующий числовой путь | Ввести 1. и явный пробел перед 5 минут. Для пути ввести 1.2. и разделитель | В первом случае обычный пункт 1. 5 минут, во втором путь 1.2. в соответствующем ряду. У 1.2 без завершения нет отступа. |
| <a id="ML-29" href="#ML-29">ML-29</a><br><span>Правило</span><br><small>C32 Q2</small> | б) готово¦ | Shift+Enter и отдельно Ctrl+Enter | в)·¦. Создан один пункт, отправок нет. |
| <a id="ML-30" href="#ML-30">ML-30</a><br><span>Правило</span><br><small>C32 Q9</small> | IV. ле¦во | Shift+Enter | IV. ле↵V. ¦во. Текст правее каретки не потерян. |
| <a id="ML-31" href="#ML-31">ML-31</a><br><span>Правило</span><br><small>C32 Q8</small> | 1. А, под ним а) Б и пустой б)·¦, затем 2. Г | Shift+Enter на пустом пункте | Пустой пункт поднимается в корень как 2.·¦. Г становится 3. Г. |
| <a id="ML-32" href="#ML-32">ML-32</a><br><span>Правило</span><br><small>C32 Q2</small> | i. А↵ii.·¦, римский верхний ряд | Повторить Shift+Enter на пустом пункте | Остаётся i. А↵¦. Нет iii. или повторного изменения предыдущей строки. |
| <a id="ML-33" href="#ML-33">ML-33</a><br><span>Правило</span><br><small>C32 C20</small> | VIII. пункт¦ и отдельно 2.3.4. пункт¦ | Alt/Option+Enter, ←, →, набрать В | В под первой буквой «пункт». Ни у отступа, ни у отдельных цифр пути нет дополнительных остановок на продолжении. |
| <a id="ML-34" href="#ML-34">ML-34</a><br><span>Правило</span><br><small>C32 Q15</small> | 1. А с единственным ребёнком а)·¦Б | Backspace | В корне 1. А и 2. ¦Б. Следующий Backspace снимает маркер, сохраняя текст. |
| <a id="ML-35" href="#ML-35">ML-35</a><br><span>Правило</span><br><small>C32 Q15</small> | Раскрыто IV¦. текст | Один Backspace внутри номера | Удалён только V. Изменение содержимого маркера не должно удалить текст пункта или всю строку. |
| <a id="ML-36" href="#ML-36">ML-36</a><br><span>Правило</span><br><small>C32 C22</small> | ii. тест¦↵После | Shift+Enter, сразу Backspace | Появляется iii. и затем снимается весь новый префикс. Абзац «После» сохраняется, каретка на свободной строке. |
| <a id="ML-37" href="#ML-37">ML-37</a><br><span>Правило</span><br><small>C32 C27</small> | a) А↵⟦b) Б⟧↵c) В | Delete | a) А↵¦b) В. Без пустой строки. Отмена восстанавливает выделение и прежний c). |
| <a id="ML-38" href="#ML-38">ML-38</a><br><span>Правило</span><br><small>C32 C27</small> | I. А↵II. ⟦Б⟧↵III. В | Backspace | II.·¦ остаётся пустым пунктом. Номера I. и III. не меняются. |
| <a id="ML-39" href="#ML-39">ML-39</a><br><span>Правило</span><br><small>C31 C25 C27</small> | 1. А↵···а) Б↵···б) В↵···в) Г↵2. Д | Удалить строку б) В целиком в обратном направлении, в том числе с CRLF | Г становится б) Г. Родители остаются 1. А и 2. Д. Undo возвращает исходные переводы и направление. |
| <a id="ML-40" href="#ML-40">ML-40</a><br><span>Правило</span><br><small>C31 Q7</small> | 1. А↵2. Б¦↵3. В↵10. Г | Tab | У А новый первый ребёнок. В получает 2. в корне, 10. Г остаётся ручным стартом. |
| <a id="ML-41" href="#ML-41">ML-41</a><br><span>Правило</span><br><small>C31 C32 Q7</small> | В числовой иерархии 1. А, 2. Б с ребёнком 2.1. В, 3. Г | Вставить новый корневой пункт после А | Б становится 3. Б, В получает путь 3.1. В, Г становится 4. Г. Одна отмена возвращает всю ветку. |
| <a id="ML-42" href="#ML-42">ML-42</a><br><span>Правило</span><br><small>C31 C32 Q7</small> | 1. А с 1.1. Б и 1.2. В, затем 2. Г | Поднять последний дочерний В в корень | Путь В становится 2. В, Г — 3. Г. Б сохраняет путь 1.1. |
| <a id="ML-43" href="#ML-43">ML-43</a><br><span>Правило</span><br><small>C31 Q7</small> | 8) А, 9) Б с ребёнком, 10) В, 11. Г | Вставить новый 9) перед Б | Б получает 10), его потомок сохраняет уровень и номер. В получает 11), соседний ряд с точкой не меняется. |
| <a id="ML-44" href="#ML-44">ML-44</a><br><span>Правило</span><br><small>C32 Q7</small> | viii. А↵ix. Б↵x. В↵xx. Г | Вставить перед Б, затем удалить новый пункт | При вставке Б становится x., В — xi., Г остаётся xx. Обратная операция восстанавливает исходный ряд. |
| <a id="ML-45" href="#ML-45">ML-45</a><br><span>Правило</span><br><small>C32</small> | Курсор в тексте II. Б, есть соседние пункты | Правый клик точно по II. | В меню видны текущий стиль, примеры всех девяти вариантов и начальное значение. Текст ещё не изменён. |
| <a id="ML-46" href="#ML-46">ML-46</a><br><span>Правило</span><br><small>C32</small> | Открыто меню числового ряда, исходно выделение справа налево | Просмотреть варианты и нажать Esc | Без правки и без шага Undo, вернулись фокус и исходные границы выделения. |
| <a id="ML-47" href="#ML-47">ML-47</a><br><span>Правило</span><br><small>C32</small> | Один родитель с пунктами а), б), в) | В меню сменить стиль ряда на латинские прописные, выбрать точку | A., B., C. в исходнике и в представлении. У соседнего родителя всё без изменений. |
| <a id="ML-48" href="#ML-48">ML-48</a><br><span>Правило</span><br><small>C32</small> | 1) А↵2) Б↵3) В↵10) Г | На Б выбрать «Начать с…» и 5 | 1) А↵5) Б↵6) В↵10) Г. До Б и начиная с ручного пропуска ничего не переписано. |
| <a id="ML-49" href="#ML-49">ML-49</a><br><span>Контроль</span><br><small>C32</small> | Открыта смена старта для римского стиля | Ввести неканоническое IIV, затем допустимое IV | До исправления текст не изменён. Рабочий вариант — показать причину в меню. После подтверждения значение IV, следующий сосед V. |
| <a id="ML-50" href="#ML-50">ML-50</a><br><span>Правило</span><br><small>C32 Q10</small> | Чекбокс или маркер • в ненумерованном ряду | Открыть контекстное меню | Доступен выбор стиля. Изменение числового старта не применяется, задача не переключена. |
| <a id="ML-51" href="#ML-51">ML-51</a><br><span>Правило</span><br><small>C32 Q10</small> | Задача с отмеченным флагом | По очереди одиночный клик, Undo, протягивание, правый клик | Только первое действие меняет флаг. Протягивание выделяет, правый клик открывает меню. |
| <a id="ML-52" href="#ML-52">ML-52</a><br><span>Правило</span><br><small>C32 Q11</small> | VIII. сло¦во с курсором внутри слова | Сменить стиль на арабский, напечатать X | Каретка остаётся между «о» и «в». Текст слоXво, длина номера не сдвигает позицию в слове. |
| <a id="ML-53" href="#ML-53">ML-53</a><br><span>Правило</span><br><small>C31 C32 C11</small> | Обратное выделение двух пунктов с дочерними задачами | Tab, Undo, Redo | Каждая команда — один шаг. Вернулись номера, флаги, исходные отступы и направление выделения, затем повторена вся правка. |
| <a id="ML-54" href="#ML-54">ML-54</a><br><span>Правило</span><br><small>C32 C11</small> | Ряд с длинными римскими номерами и дочерним пунктом | Сменить начальное значение или стиль, Undo, Redo | После отмены исходник и позиция равны исходным. Повтор меняет весь затронутый ряд целиком. |
| <a id="ML-55" href="#ML-55">ML-55</a><br><span>Правило</span><br><small>C31 C32 C01</small> | Один родитель с i., ii., viii. и другой с а), б) | Сравнить пассивное поле и тестовое сообщение | У каждого ряда своя ширина маркера, буквы выровнены. Широкий viii. не расширяет соседний ряд. |
| <a id="ML-56" href="#ML-56">ML-56</a><br><span>Правило</span><br><small>C32 Q16</small> | Смешанный список с буквами, римскими числами, чекбоксом и продолжением | Выделить всё, скопировать, вставить как текст в пустой черновик | Сохранены реальные маркеры, регистр, отступы, флаг и порядок. Служебные символы и нарисованные номера не добавлены. |
| <a id="ML-57" href="#ML-57">ML-57</a><br><span>Правило</span><br><small>C31 C32 Q1</small> | Вставлены вручную 1. А, дочерние 2. Б и 3. В, затем 4. Г | Несколько раз войти в правку, выйти и открыть сообщение заново | Нет незапрошенной нормализации существующих номеров. Только структурная правка или команда меню меняет ряд. |
| <a id="ML-58" href="#ML-58">ML-58</a><br><span>Правило</span><br><small>C32 C13 Q14</small> | 1. А¦↵···iv. &#42;&#42;тест&#42;&#42; далее | M+Shift+→ | Одно нажатие включает перевод, отступ, весь iv., пробел и полное жирное слово. При копировании обе пары звёздочек сохранены. |
| <a id="ML-59" href="#ML-59">ML-59</a><br><span>Правило</span><br><small>C32 C16</small> | Внутри кода строки i. цикл, а) пример, 1.2. тест и - &#91;x&#93; А | Shift+Enter и Backspace в конце строки | Нет нового маркера, пересчёта и меню списка внутри кода. Текст остаётся буквальным. |
| <a id="ML-60" href="#ML-60">ML-60</a><br><span>Контроль</span><br><small>C32</small> | В фокусе маркер, отдельно сенсорный экран | Проверить клавишу меню или Shift+F10 и долгое нажатие | Предлагается доступ к тем же стилям без мыши. Отклонённый жест не меняет исходник. |
| <a id="ML-61" href="#ML-61">ML-61</a><br><span>Вопрос</span><br><small>C32</small> | Выделены два средних пункта из пяти соседей | Сменить стиль через меню | Рабочее предложение — менять только выбранную группу без пересчёта чужого ряда. Подтвердить границы действия для частичного выделения. |
| <a id="ML-62" href="#ML-62">ML-62</a><br><span>Вопрос</span><br><small>C31 C32</small> | У А три ребёнка Б, В и Г | Shift+Tab на среднем В | Зафиксировать, остаётся ли Г у А с перестановкой или меняет родителя при сохранении порядка. Не терять Г. Undo возвращает дерево. |
| <a id="ML-63" href="#ML-63">ML-63</a><br><span>Вопрос</span><br><small>C32</small> | Включён римский стиль со стартом MMMCMXCIX | Продолжить на границе 3999 | Решить политику переполнения. Не допускать потери текста, пустого неверного маркера или молчаливой смены стиля. |
| <a id="ML-64" href="#ML-64">ML-64</a><br><span>Вопрос</span><br><small>C32 Q10</small> | В отмеченной задаче есть текст и подзадачи | Выбрать другой стиль, затем вернуться к задачам | Определить сохранение флагов при явном преобразовании. Запрещено неявно терять текст или флаг при простом перемещении. |

</div>

<div class="case-set" markdown="1">

## Встроенный код без подложки при правке {#group-ic}

[Спецификация и границы проверки](smart-auto-preview.md#inline-code-edit). TC-chat-033. Сравнивать отдельно фон встроенного кода и подсветку выделения. В этом разделе знак обратной кавычки означает буквальный символ U+0060. Метки в этом разделе описывают целевое поведение. Результаты прогона 2.0 не распространяются на новые строки.

| Сценарий | Исходник или условие | Действие | Что проверить |
| --- | --- | --- | --- |
| <a id="IC-01" href="#IC-01">IC-01</a><br><span>Правило</span><br><small>C33 C01</small> | До &#96;import kotlin.test.assertFailsWith&#96; после¦ | Остановиться после «после» | Кавычки скрыты, видны подложка и шрифт встроенного кода. Остальной текст обычный. |
| <a id="IC-02" href="#IC-02">IC-02</a><br><span>Правило</span><br><small>C33 Q3</small> | До &#96;import kotlin.test.assertFailsWith&#96; после | Щёлкнуть между test и точкой | Видны обе кавычки, у фрагмента нет фоновой плашки и собственного моноширинного стиля. Каретка после test. |
| <a id="IC-03" href="#IC-03">IC-03</a><br><span>Правило</span><br><small>C33 Q11</small> | До &#96;text&#96; после | Стрелкой справа войти перед закрывающей кавычкой | Видно &#96;text¦&#96; на обычном фоне. Следующая буква попадает внутрь. |
| <a id="IC-04" href="#IC-04">IC-04</a><br><span>Правило</span><br><small>C33 Q11</small> | До &#96;text&#96; после | Войти стрелкой слева за открывающую кавычку | Видно &#96;¦text&#96; без фона кода. Ввод X даёт &#96;X¦text&#96;. |
| <a id="IC-05" href="#IC-05">IC-05</a><br><span>Правило</span><br><small>C33 Q11</small> | Видно &#96;text¦&#96; без подложки | Выйти вправо за закрывающую кавычку, ввести ! | &#96;text&#96;!¦ в исходнике. Подложка вернулась только под text, ! находится снаружи. |
| <a id="IC-06" href="#IC-06">IC-06</a><br><span>Правило</span><br><small>C33 Q3</small> | До &#96;один&#96; и &#96;два&#96; | Перевести каретку из слова «один» в «два» | У первого вернулся готовый вид. Только второе раскрыто без фона кода. Никакой общей плашки между ними. |
| <a id="IC-07" href="#IC-07">IC-07</a><br><span>Правило</span><br><small>C33 Q4</small> | Каретка внутри раскрытого &#96;text&#96; | Выделить ex через Shift, отпустить Shift | Подложки кода нет, видна обычная подсветка ex. Кавычки остаются видимыми. |
| <a id="IC-08" href="#IC-08">IC-08</a><br><span>Правило</span><br><small>C33 Q4 Q16</small> | Каретка в обычном тексте перед оформленным кодом | Протянуть выделение снаружи через весь фрагмент, скопировать | До снятия выделения вид сохраняется, подсветка не спрятана под фоном. Буфер содержит обе кавычки. |
| <a id="IC-09" href="#IC-09">IC-09</a><br><span>Правило</span><br><small>C33 Q16</small> | Каретка внутри &#96;text&#96; | Выделить ex, скопировать и заменить на X | В буфере ex. В исходнике &#96;tX¦t&#96;. После выхода только tXt оформлен как код. |
| <a id="IC-10" href="#IC-10">IC-10</a><br><span>Правило</span><br><small>C33 C11</small> | До &#96;import kotlin.test.assertFailsWith&#96; после | Кликнуть сразу после test, вставить X, уйти из кода и отменить | X стоял перед точкой. Один Undo восстанавливает текст. Смена фона и шрифта не заняла шаг истории. |
| <a id="IC-11" href="#IC-11">IC-11</a><br><span>Правило</span><br><small>C33 Q3</small> | 1) Сверить &#96;versionName&#96; и &#42;&#42;тег&#42;&#42; | Щёлкнуть в versionName | Убрано только оформление встроенного кода. Номер и жирный тег на месте, текст не превращается в новый пункт. |
| <a id="IC-12" href="#IC-12">IC-12</a><br><span>Правило</span><br><small>C33 Q3</small> | До &#96;&#42;&#42;x&#42;&#42;&#96; после | Войти, исправить x, выйти | Звёздочки буквальны в обоих состояниях. Снятие фона не включает вложенное жирное форматирование. |
| <a id="IC-13" href="#IC-13">IC-13</a><br><span>Контроль</span><br><small>C33</small> | Встроенный код ограничен парой двойных обратных кавычек и содержит одиночную | Войти в середину и выйти | Открываются обе пары, внутренняя кавычка не разрывает фрагмент. Подложка исчезает у всего локального диапазона. |
| <a id="IC-14" href="#IC-14">IC-14</a><br><span>Контроль</span><br><small>C33</small> | &#96;text¦ без закрывающего знака | Ввести закрывающую кавычку, выйти, вернуться и удалить её | В незавершённом фрагменте нет зависшей подложки. Следующий абзац не поглощён, исходник не потерян. |
| <a id="IC-15" href="#IC-15">IC-15</a><br><span>Правило</span><br><small>C33 C03</small> | Ограждённый Kotlin с тем же import и обычный &#96;text&#96; рядом | Войти в тело блока, затем во встроенный фрагмент | У блока остаются фон, подсветка, номера и шапка. Только встроенный код переходит к обычному фону во время правки. |
| <a id="IC-16" href="#IC-16">IC-16</a><br><span>Контроль</span><br><small>C33 Q13</small> | Каретка в &#96;te¦xt&#96; без подложки, поле прокручено | Временно уйти в меню, вернуться, затем щёлкнуть вне поля | После меню исходник всё ещё раскрыт на том же месте. Явный выход возвращает готовое оформление. Повторить на тёмной и светлой темах. |

</div>

<div class="case-set" markdown="1">

## Сравнение с CodeMirror 6 {#group-cm}

**Историческая выборка.** В [повторном прогоне 2.0](https://github.com/aequicor/Heartbeat-v2/blob/master/testcases/smart-preview-results.md) исправлены G1–G3, исходные наблюдения ниже сохранены для сравнения. Показаны исходные ожидания и [наблюдения аудита](https://github.com/aequicor/Heartbeat-v2/blob/master/testcases/smart-preview.md) от 28 декабря 2026 года. Нельзя складывать число различий команды с числом отличий в поле. В CM165 и CM220 в эталоне используется шаг табуляции 4 и отступ через Tab. Примеры адаптированы из [lang-markdown 6.5.0](https://github.com/codemirror/lang-markdown/blob/8f73fd5013a1aaa3d3319f9165fff3100d159124/test/test-commands.ts) по [лицензии MIT](../assets/smart-auto-preview/codemirror-license.txt).

Связанные тесты — [CodeMirrorMarkdownCommandTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/CodeMirrorMarkdownCommandTest.kt), [CodeMirrorComposerFieldTest](https://github.com/aequicor/Heartbeat-v2/blob/master/features/ai-studio/ui/compose/src/jvmTest/kotlin/io/github/aequicor/heartbeat/features/aistudio/ui/components/CodeMirrorComposerFieldTest.kt).

| Сценарий | Исходник или условие | Действие | Сравнение и вывод |
| --- | --- | --- | --- |
| <a id="CM43" href="#CM43">CM43</a><br><span>Эталон</span><br><small>=</small> | one¦ | Продолжение / Shift+Enter | CM6 → one¦<br>Команда чата → one¦<br>Поле → one↵¦<br>Команды совпали. |
| <a id="CM46" href="#CM46">CM46</a><br><span>Эталон</span><br><small>H</small> | -·&lt;div¦&gt; | Продолжение / Shift+Enter | CM6 → -·&lt;div¦&gt;<br>Команда чата → -·&lt;div↵-·¦&gt;<br>Поле → -·&lt;div↵-·¦&gt;<br>Нужно решить, когда применяется синтаксис HTML. |
| <a id="CM49" href="#CM49">CM49</a><br><span>Эталон</span><br><small>B</small> | &gt;·one¦ | Продолжение / Shift+Enter | CM6 → &gt;·one↵&gt;·¦<br>Команда чата → &gt;·one¦<br>Поле → &gt;·one↵¦<br>Открыт вопрос о продолжении цитат. |
| <a id="CM52" href="#CM52">CM52</a><br><span>Эталон</span><br><small>B</small> | &gt;·one↵&gt;↵&gt;·¦ | Продолжение / Shift+Enter | CM6 → &gt;·one↵↵¦<br>Команда чата → &gt;·one↵&gt;↵&gt;·¦<br>Поле → &gt;·one↵&gt;↵&gt;·↵¦<br>Открыт вопрос о продолжении цитат. |
| <a id="CM55" href="#CM55">CM55</a><br><span>Эталон</span><br><small>B</small> | &gt;·&gt;·one↵&gt;·&gt;↵&gt;·&gt;·¦ | Продолжение / Shift+Enter | CM6 → &gt;·&gt;·one↵&gt;·↵&gt;·¦<br>Команда чата → &gt;·&gt;·one↵&gt;·&gt;↵&gt;·&gt;·¦<br>Поле → &gt;·&gt;·one↵&gt;·&gt;↵&gt;·&gt;·↵¦<br>Открыт вопрос о продолжении цитат. |
| <a id="CM58" href="#CM58">CM58</a><br><span>Эталон</span><br><small>B</small> | &gt;·&gt;·one¦ | Продолжение / Shift+Enter | CM6 → &gt;·&gt;·one↵&gt;·&gt;·¦<br>Команда чата → &gt;·&gt;·one¦<br>Поле → &gt;·&gt;·one↵¦<br>Открыт вопрос о продолжении цитат. |
| <a id="CM61" href="#CM61">CM61</a><br><span>Эталон</span><br><small>B</small> | &gt;&gt;one¦ | Продолжение / Shift+Enter | CM6 → &gt;&gt;one↵&gt;&gt;¦<br>Команда чата → &gt;&gt;one¦<br>Поле → &gt;&gt;one↵¦<br>Открыт вопрос о продолжении цитат. |
| <a id="CM64" href="#CM64">CM64</a><br><span>Эталон</span><br><small>=</small> | ·-·one¦ | Продолжение / Shift+Enter | CM6 → ·-·one↵·-·¦<br>Команда чата → ·-·one↵·-·¦<br>Поле → ·-·one↵·-·¦<br>Команды совпали. |
| <a id="CM67" href="#CM67">CM67</a><br><span>Эталон</span><br><small>=</small> | ·&#42;··one¦ | Продолжение / Shift+Enter | CM6 → ·&#42;··one↵·&#42;··¦<br>Команда чата → ·&#42;··one↵·&#42;··¦<br>Поле → ·&#42;··one↵·&#42;··¦<br>Команды совпали. |
| <a id="CM70" href="#CM70">CM70</a><br><span>Эталон</span><br><small>=</small> | +·one¦ | Продолжение / Shift+Enter | CM6 → +·one↵+·¦<br>Команда чата → +·one↵+·¦<br>Поле → +·one↵+·¦<br>Команды совпали. |
| <a id="CM73" href="#CM73">CM73</a><br><span>Эталон</span><br><small>=</small> | ·1.·one¦ | Продолжение / Shift+Enter | CM6 → ·1.·one↵·2.·¦<br>Команда чата → ·1.·one↵·2.·¦<br>Поле → ·1.·one↵·2.·¦<br>Команды совпали. |
| <a id="CM76" href="#CM76">CM76</a><br><span>Эталон</span><br><small>=</small> | 2)··one¦ | Продолжение / Shift+Enter | CM6 → 2)··one↵3)··¦<br>Команда чата → 2)··one↵3)··¦<br>Поле → 2)··one↵3)··¦<br>Команды совпали. |
| <a id="CM79" href="#CM79">CM79</a><br><span>Эталон</span><br><small>=</small> | &gt;·-·one¦ | Продолжение / Shift+Enter | CM6 → &gt;·-·one↵&gt;·-·¦<br>Команда чата → &gt;·-·one↵&gt;·-·¦<br>Поле → &gt;·-·one↵&gt;·-·¦<br>Команды совпали. |
| <a id="CM82" href="#CM82">CM82</a><br><span>Эталон</span><br><small>M</small> | &gt;·one¦↵↵-·two¦ | Продолжение / Shift+Enter | CM6 → &gt;·one↵&gt;·¦↵↵-·two↵-·¦<br>Команда чата → —<br>Поле → —<br>Несколько кареток. Пример пропущен. |
| <a id="CM85" href="#CM85">CM85</a><br><span>Эталон</span><br><small>=</small> | ·-·one↵····1.·two¦ | Продолжение / Shift+Enter | CM6 → ·-·one↵····1.·two↵····2.·¦<br>Команда чата → ·-·one↵····1.·two↵····2.·¦<br>Поле → ·-·one↵····1.·two↵····2.·¦<br>Команды совпали. |
| <a id="CM88" href="#CM88">CM88</a><br><span>Эталон</span><br><small>B</small> | ·-·one↵···&gt;·quoted¦ | Продолжение / Shift+Enter | CM6 → ·-·one↵···&gt;·quoted↵···&gt;·¦<br>Команда чата → ·-·one↵···&gt;·quoted¦<br>Поле → ·-·one↵···&gt;·quoted↵¦<br>Открыт вопрос о продолжении цитат. |
| <a id="CM91" href="#CM91">CM91</a><br><span>Эталон</span><br><small>B</small> | &gt;··¦ | Продолжение / Shift+Enter | CM6 → &gt;↵&gt;·¦<br>Команда чата → &gt;··¦<br>Поле → &gt;··↵¦<br>Открыт вопрос о продолжении цитат. |
| <a id="CM94" href="#CM94">CM94</a><br><span>Эталон</span><br><small>G1</small> | ·-·one↵·-·¦ | Продолжение / Shift+Enter | CM6 → ·-·one↵↵·-·¦<br>Команда чата → ·-·one↵-·¦<br>Поле → ·-·one↵-·¦<br>Проверить выход без родителя, см. ROW-31. |
| <a id="CM97" href="#CM97">CM97</a><br><span>Эталон</span><br><small>L</small> | ·-·one↵↵·-·two¦ | Продолжение / Shift+Enter | CM6 → ·-·one↵↵·-·two↵↵·-·¦<br>Команда чата → ·-·one↵↵·-·two↵·-·¦<br>Поле → ·-·one↵↵·-·two↵·-·¦<br>Открыт вопрос о повторении пустой строки. |
| <a id="CM100" href="#CM100">CM100</a><br><span>Эталон</span><br><small>=</small> | ·-·one↵·-·two¦ | Продолжение / Shift+Enter | CM6 → ·-·one↵·-·two↵·-·¦<br>Команда чата → ·-·one↵·-·two↵·-·¦<br>Поле → ·-·one↵·-·two↵·-·¦<br>Команды совпали. |
| <a id="CM103" href="#CM103">CM103</a><br><span>Эталон</span><br><small>G1</small> | ·-·one↵·-·two↵·-·¦ | Продолжение / Shift+Enter | CM6 → ·-·one↵·-·two↵¦<br>Команда чата → ·-·one↵·-·two↵-·¦<br>Поле → ·-·one↵·-·two↵-·¦<br>Проверить выход без родителя, см. ROW-31. |
| <a id="CM106" href="#CM106">CM106</a><br><span>Эталон</span><br><small>G1</small> | ·-·one↵↵·-·¦ | Продолжение / Shift+Enter | CM6 → ·-·one↵↵¦<br>Команда чата → ·-·one↵↵-·¦<br>Поле → ·-·one↵↵-·¦<br>Проверить выход без родителя, см. ROW-31. |
| <a id="CM109" href="#CM109">CM109</a><br><span>Эталон</span><br><small>G1</small> | ·-·¦ | Продолжение / Shift+Enter | CM6 → ¦<br>Команда чата → -·¦<br>Поле → -·¦<br>Проверить выход без родителя, см. ROW-31. |
| <a id="CM112" href="#CM112">CM112</a><br><span>Эталон</span><br><small>G1</small> | ·1.·one↵·2.·¦ | Продолжение / Shift+Enter | CM6 → ·1.·one↵↵·2.·¦<br>Команда чата → ·1.·one↵2.·¦<br>Поле → ·1.·one↵2.·¦<br>Проверить выход без родителя, см. ROW-31. |
| <a id="CM115" href="#CM115">CM115</a><br><span>Эталон</span><br><small>Q2</small> | &gt;·1.·one↵&gt;·2.·¦ | Продолжение / Shift+Enter | CM6 → &gt;·1.·one↵&gt;↵&gt;·2.·¦<br>Команда чата → &gt;·1.·one↵&gt;·¦<br>Поле → &gt;·1.·one↵&gt;·¦<br>Отличие чата согласовано. |
| <a id="CM118" href="#CM118">CM118</a><br><span>Эталон</span><br><small>L</small> | &gt;·1.·one↵&gt;↵&gt;·2.·two¦ | Продолжение / Shift+Enter | CM6 → &gt;·1.·one↵&gt;↵&gt;·2.·two↵&gt;↵&gt;·3.·¦<br>Команда чата → &gt;·1.·one↵&gt;↵&gt;·2.·two↵&gt;·3.·¦<br>Поле → &gt;·1.·one↵&gt;↵&gt;·2.·two↵&gt;·3.·¦<br>Открыт вопрос о повторении пустой строки. |
| <a id="CM121" href="#CM121">CM121</a><br><span>Эталон</span><br><small>=</small> | 1.·one¦↵2.·two | Продолжение / Shift+Enter | CM6 → 1.·one↵2.·¦↵3.·two<br>Команда чата → 1.·one↵2.·¦↵3.·two<br>Поле → 1.·one↵2.·¦↵3.·two<br>Команды совпали. |
| <a id="CM124" href="#CM124">CM124</a><br><span>Эталон</span><br><small>=</small> | 1.·one↵↵2.·¦↵↵3.·three | Продолжение / Shift+Enter | CM6 → 1.·one↵↵¦↵↵2.·three<br>Команда чата → 1.·one↵↵¦↵↵2.·three<br>Поле → 1.·one↵↵¦↵↵2.·three<br>Команды совпали. |
| <a id="CM127" href="#CM127">CM127</a><br><span>Эталон</span><br><small>=</small> | 1.·one¦↵2.·two↵3.·three↵1.·four | Продолжение / Shift+Enter | CM6 → 1.·one↵2.·¦↵3.·two↵4.·three↵1.·four<br>Команда чата → 1.·one↵2.·¦↵3.·two↵4.·three↵1.·four<br>Поле → 1.·one↵2.·¦↵3.·two↵4.·three↵1.·four<br>Команды совпали. |
| <a id="CM130" href="#CM130">CM130</a><br><span>Эталон</span><br><small>=</small> | -·a↵¦bc | Продолжение / Shift+Enter | CM6 → -·a↵¦bc<br>Команда чата → -·a↵¦bc<br>Поле → -·a↵↵¦bc<br>Команды совпали. |
| <a id="CM133" href="#CM133">CM133</a><br><span>Эталон</span><br><small>Q9</small> | -·a↵··b¦ | Продолжение / Shift+Enter | CM6 → -·a↵··b↵··¦<br>Команда чата → -·a↵··b↵-·¦<br>Поле → -·a↵··b↵-·¦<br>Отличие чата согласовано. |
| <a id="CM136" href="#CM136">CM136</a><br><span>Эталон</span><br><small>F</small> | -·hello↵hello¦ | Продолжение / Shift+Enter | CM6 → -·hello↵hello↵¦<br>Команда чата → -·hello↵hello¦<br>Поле → -·hello↵hello↵¦<br>Итог совпал после обычной обработки клавиши. |
| <a id="CM139" href="#CM139">CM139</a><br><span>Эталон</span><br><small>=</small> | 1.·a↵↵···1.·b↵↵···2.·¦ | Продолжение / Shift+Enter | CM6 → 1.·a↵↵···1.·b↵↵2.·¦<br>Команда чата → 1.·a↵↵···1.·b↵↵2.·¦<br>Поле → 1.·a↵↵···1.·b↵↵2.·¦<br>Команды совпали. |
| <a id="CM142" href="#CM142">CM142</a><br><span>Эталон</span><br><small>G2</small> | 1.·a↵↵···1.·b↵↵···2.·¦↵↵2.·d | Продолжение / Shift+Enter | CM6 → 1.·a↵↵···1.·b↵↵2.·¦↵↵3.·d<br>Команда чата → 1.·a↵↵···1.·b↵↵2.·¦↵↵2.·d<br>Поле → 1.·a↵↵···1.·b↵↵2.·¦↵↵2.·d<br>Проверить нумерацию после подъёма, см. ROW-32. |
| <a id="CM145" href="#CM145">CM145</a><br><span>Эталон</span><br><small>W</small> | 1.·¦x↵2.·y | Продолжение / Shift+Enter | CM6 → 1.↵2.·¦x↵3.·y<br>Команда чата → 1.·↵2.·¦x↵3.·y<br>Поле → 1.·↵2.·¦x↵3.·y<br>Открыт вопрос о пробелах и отступах. |
| <a id="CM146" href="#CM146">CM146</a><br><span>Эталон</span><br><small>W</small> | 1.·x↵2.·¦y | Продолжение / Shift+Enter | CM6 → 1.·x↵2.↵3.·¦y<br>Команда чата → 1.·x↵2.·↵3.·¦y<br>Поле → 1.·x↵2.·↵3.·¦y<br>Открыт вопрос о пробелах и отступах. |
| <a id="CM150" href="#CM150">CM150</a><br><span>Эталон</span><br><small>G3</small> | -·ˋˋˋfoo¦ | Продолжение / Shift+Enter | CM6 → -·ˋˋˋfoo¦<br>Команда чата → -·ˋˋˋfoo↵-·¦<br>Поле → -·ˋˋˋfoo↵-·¦<br>Не создавать второй маркер в коде, см. CODE-22. |
| <a id="CM151" href="#CM151">CM151</a><br><span>Эталон</span><br><small>G3</small> | &gt;·-·ˋˋˋfoo¦ | Продолжение / Shift+Enter | CM6 → &gt;·-·ˋˋˋfoo¦<br>Команда чата → &gt;·-·ˋˋˋfoo↵&gt;·-·¦<br>Поле → &gt;·-·ˋˋˋfoo↵&gt;·-·¦<br>Не создавать второй маркер в коде, см. CODE-22. |
| <a id="CM155" href="#CM155">CM155</a><br><span>Эталон</span><br><small>=</small> | -·&#91;·&#93;·item·1↵··-·&#91;·&#93;·item·1.1¦ | Продолжение / Shift+Enter | CM6 → -·&#91;·&#93;·item·1↵··-·&#91;·&#93;·item·1.1↵··-·&#91;·&#93;·¦<br>Команда чата → -·&#91;·&#93;·item·1↵··-·&#91;·&#93;·item·1.1↵··-·&#91;·&#93;·¦<br>Поле → -·&#91;·&#93;·item·1↵··-·&#91;·&#93;·item·1.1↵··-·&#91;·&#93;·¦<br>Команды совпали. |
| <a id="CM160" href="#CM160">CM160</a><br><span>Эталон</span><br><small>=</small> | -·&#91;·&#93;·item·1↵··-·&#91;·&#93;·item·1.1↵····-·&#91;·&#93;·item·1.1.1¦ | Продолжение / Shift+Enter | CM6 → -·&#91;·&#93;·item·1↵··-·&#91;·&#93;·item·1.1↵····-·&#91;·&#93;·item·1.1.1↵····-·&#91;·&#93;·¦<br>Команда чата → -·&#91;·&#93;·item·1↵··-·&#91;·&#93;·item·1.1↵····-·&#91;·&#93;·item·1.1.1↵····-·&#91;·&#93;·¦<br>Поле → -·&#91;·&#93;·item·1↵··-·&#91;·&#93;·item·1.1↵····-·&#91;·&#93;·item·1.1.1↵····-·&#91;·&#93;·¦<br>Команды совпали. |
| <a id="CM165" href="#CM165">CM165</a><br><span>Эталон</span><br><small>=</small> | ·-·one↵⇥-·two¦ | Продолжение / Shift+Enter | CM6 → ·-·one↵⇥-·two↵⇥-·¦<br>Команда чата → ·-·one↵⇥-·two↵⇥-·¦<br>Поле → ·-·one↵⇥-·two↵⇥-·¦<br>Команды совпали. |
| <a id="CM175" href="#CM175">CM175</a><br><span>Эталон</span><br><small>=</small> | one¦ | Снятие разметки / Backspace | CM6 → one¦<br>Команда чата → one¦<br>Поле → on¦<br>Команды совпали. |
| <a id="CM178" href="#CM178">CM178</a><br><span>Эталон</span><br><small>=</small> | one↵¦ | Снятие разметки / Backspace | CM6 → one↵¦<br>Команда чата → one↵¦<br>Поле → one¦<br>Команды совпали. |
| <a id="CM181" href="#CM181">CM181</a><br><span>Эталон</span><br><small>F</small> | &gt;·¦ | Снятие разметки / Backspace | CM6 → ¦<br>Команда чата → &gt;·¦<br>Поле → ¦<br>Итог совпал после обычной обработки клавиши. |
| <a id="CM184" href="#CM184">CM184</a><br><span>Эталон</span><br><small>F</small> | &gt;·&gt;·¦ | Снятие разметки / Backspace | CM6 → &gt;·¦<br>Команда чата → &gt;·&gt;·¦<br>Поле → &gt;·¦<br>Итог совпал после обычной обработки клавиши. |
| <a id="CM187" href="#CM187">CM187</a><br><span>Эталон</span><br><small>B</small> | &gt;···¦ | Снятие разметки / Backspace | CM6 → &gt;·¦<br>Команда чата → &gt;···¦<br>Поле → &gt;··¦<br>Открыт вопрос о продолжении цитат. |
| <a id="CM190" href="#CM190">CM190</a><br><span>Эталон</span><br><small>G1</small> | ·-·one↵·-·¦ | Снятие разметки / Backspace | CM6 → ·-·one↵···¦<br>Команда чата → ·-·one↵-·¦<br>Поле → ·-·one↵-·¦<br>Проверить выход без родителя, см. ROW-31. |
| <a id="CM193" href="#CM193">CM193</a><br><span>Эталон</span><br><small>W</small> | &gt;·-·one↵&gt;·-····¦ | Снятие разметки / Backspace | CM6 → &gt;·-·one↵&gt;·-·¦<br>Команда чата → &gt;·-·one↵&gt;·¦<br>Поле → &gt;·-·one↵&gt;·¦<br>Открыт вопрос о пробелах и отступах. |
| <a id="CM196" href="#CM196">CM196</a><br><span>Эталон</span><br><small>W</small> | ·-·one↵···¦ | Снятие разметки / Backspace | CM6 → ·-·one↵¦<br>Команда чата → ·-·one↵···¦<br>Поле → ·-·one¦<br>Открыт вопрос о пробелах и отступах. |
| <a id="CM199" href="#CM199">CM199</a><br><span>Эталон</span><br><small>W</small> | -·one↵····-·two↵······¦ | Снятие разметки / Backspace | CM6 → -·one↵····-·two↵··¦<br>Команда чата → -·one↵····-·two↵······¦<br>Поле → -·one↵····-·two¦<br>Открыт вопрос о пробелах и отступах. |
| <a id="CM202" href="#CM202">CM202</a><br><span>Эталон</span><br><small>G1</small> | ·-·¦ | Снятие разметки / Backspace | CM6 → ¦<br>Команда чата → -·¦<br>Поле → -·¦<br>Проверить выход без родителя, см. ROW-31. |
| <a id="CM205" href="#CM205">CM205</a><br><span>Эталон</span><br><small>Q15</small> | 1.·one↵2.·¦ | Снятие разметки / Backspace | CM6 → 1.·one↵···¦<br>Команда чата → 1.·one↵¦<br>Поле → 1.·one↵¦<br>Отличие чата согласовано. |
| <a id="CM208" href="#CM208">CM208</a><br><span>Эталон</span><br><small>=</small> | ·&gt;·-·¦ | Снятие разметки / Backspace | CM6 → ·&gt;·¦<br>Команда чата → ·&gt;·¦<br>Поле → ·&gt;·¦<br>Команды совпали. |
| <a id="CM211" href="#CM211">CM211</a><br><span>Эталон</span><br><small>M</small> | &gt;·¦↵&gt;·¦↵&gt;·¦ | Снятие разметки / Backspace | CM6 → ¦↵¦↵¦<br>Команда чата → —<br>Поле → —<br>Несколько кареток. Пример пропущен. |
| <a id="CM214" href="#CM214">CM214</a><br><span>Эталон</span><br><small>=</small> | -·Foo↵-↵··¦Welcome | Снятие разметки / Backspace | CM6 → -·Foo↵-↵··¦Welcome<br>Команда чата → -·Foo↵-↵··¦Welcome<br>Поле → -·Foo↵-¦Welcome<br>Команды совпали. |
| <a id="CM217" href="#CM217">CM217</a><br><span>Эталон</span><br><small>=</small> | -·↵a·¦b | Снятие разметки / Backspace | CM6 → -·↵a·¦b<br>Команда чата → -·↵a·¦b<br>Поле → -·↵a¦b<br>Команды совпали. |
| <a id="CM220" href="#CM220">CM220</a><br><span>Эталон</span><br><small>G1</small> | ··-·one↵··-·¦ | Снятие разметки / Backspace | CM6 → ··-·one↵⇥¦<br>Команда чата → ··-·one↵-·¦<br>Поле → ··-·one↵-·¦<br>Проверить выход без родителя, см. ROW-31. |

</div>

</div>

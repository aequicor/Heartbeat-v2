# Эталонные скриншоты (golden)

## Что где лежит

| Путь | Содержимое |
| --- | --- |
| `designsystem/sandbox/src/jvmTest/resources/golden/<name>.png` | отслеживаемые эталоны (22 файла на 2026-11-30) |
| `designsystem/sandbox/src/jvmTest/kotlin/.../GoldenImage.kt` | сравнение, допуски, переменные окружения |
| `designsystem/sandbox/src/jvmTest/kotlin/.../SandboxScreenshotTest.kt` | каталог kit'а: темы, `textScale` 1.5 и 2.0, `HbDensity.Touch`, высокий контраст, короткая высота |
| `designsystem/sandbox/src/jvmTest/kotlin/.../KitMatrixScreenshotTest.kt` | границы адаптивности: ширины 320, 390, 719, 720, 834, 1199, 1200, 1440, 1920; высоты 480, 639; `Comfortable`; RTL |
| `designsystem/sandbox/src/jvmTest/kotlin/.../AdaptiveSandboxScreenshotTest.kt` | адаптивная композиция одним кадром |
| `designsystem/sandbox/build/sandbox/*.png` | отрендеренные кадры для просмотра (в `.gitignore`) |

Сгенерированные файлы `build/` не видны через `glob`/`grep` — они исключены `.gitignore`. Смотри их
`dir`/`ls` и читай по абсолютному пути.

## Допуски сравнения

Константы `GoldenImage`:

| Константа | Значение | Смысл |
| --- | --- | --- |
| `ChannelTolerance` | 10 | канал ARGB считается изменённым при большем расхождении |
| `MaxDifferentFraction` | 0.0005 | бюджет отличий по всему кадру (0.05%) |
| `RegionSize` | 128 | сторона тайла локальной проверки |
| `MaxRegionDifferentFraction` | 0.01 | бюджет внутри тайла (1%), чтобы маленький исчезнувший индикатор не растворился в большом кадре |
| `EdgeMargin` | 2 | отступ правого края для `assertNoHorizontalClipping` |

Размер кадра сверяется до пикселей: изменившаяся ширина или высота — отдельная ошибка
(`Size of <name> changed`).

## Сценарий проверки

1. Сначала сравнение: прогон без переменных окружения. Падение с `Visual regression in <name>` или
   `Golden image <name> is missing` называет конкретный кадр.
2. Если изменение задумано — перезапиши эталоны (`HB_UPDATE_GOLDENS=1`) отдельным запуском.
3. Проверь запись отдельно от сравнения: `git status --porcelain designsystem/sandbox/src/jvmTest/resources/golden`
   и визуальный diff картинок. Зелёный прогон сам по себе не доказывает, что файл перезаписан.
4. Верни переменную и повтори сравнение без неё — так подтверждается, что новый эталон стабилен.

`designsystem/sandbox/build.gradle.kts` объявляет `inputs.property("goldenMode"|"updateGoldens")` для
`jvmTest`, поэтому смена переменной окружения не даёт задаче остаться `UP-TO-DATE`. Если задача всё же
`UP-TO-DATE`, ничего не записалось — проверь окружение запуска, а не вывод теста.

## Переменные

| Переменная | Эффект |
| --- | --- |
| `HB_UPDATE_GOLDENS=1` | записать эталоны вместо сравнения |
| `HB_GOLDEN_MODE=render` | отрендерить сцены и выполнить интерактивные проверки, пропустив сверку пикселей |

## CI

`.github/workflows/static-analysis.yml` ведет обе проверки одним заданием `:designsystem:sandbox:jvmTest`:

| Job | Runner | Режим |
| --- | --- | --- |
| `sandbox-tests` | `ubuntu-24.04` | `HB_GOLDEN_MODE=render` |
| `sandbox-goldens` | `windows-latest` | сравнение пикселей |

Эталоны получены на Windows, поэтому пиксельный гейт живёт на том же образе; на Linux свёрку включать
нельзя — она падает из-за другого растрирования текста, а не из-за дефекта.

## Новый эталон для экрана фичи

Два ограничения, прежде чем заводить кадр вне песочницы:

| Ограничение | Что делать |
| --- | --- |
| `GoldenImage` — `internal object` модуля `designsystem/sandbox` | для одного экрана продублировать сверку в `features/<имя>/ui/compose/src/jvmTest/.../GoldenImage.kt` с теми же константами; когда кадров фич больше двух-трёх — вынести в общий test-fixtures модуль, это решает оператор |
| `inputs.property("goldenMode"|"updateGoldens")` объявлен только в `designsystem/sandbox/build.gradle.kts` | в новом модуле добавить то же в блок `tasks.named<Test>("jvmTest")`, иначе прогон с `HB_UPDATE_GOLDENS=1` останется `UP-TO-DATE` и ничего не запишет |

Сама сцена: компоненты панелей `internal`, поэтому тест живёт в том же модуле (`features/ai-studio/ui/compose/src/jvmTest`),
а состояние собирается до первого кадра — `ImageComposeScene` перерисовывает только первую композицию
(проверено на Compose Multiplatform 1.12.2).

```kotlin
@OptIn(ExperimentalComposeUiApi::class)
class AuroraQuestionsGoldenTest {

    @Test
    fun rendersAnsweredFirstQuestion() {
        val request = AiStudioScreenState.Request.Questions(
            id = "q1",
            questions = listOf(
                AiStudioScreenState.Question(id = "mode", title = "Какой режим?",
                    options = listOf("Пошаговый", "Все сразу")),
            ),
            answers = mapOf("mode" to AiStudioScreenState.Answer(options = setOf("Пошаговый"))),
        )
        val scene = ImageComposeScene(width = 720, height = 260, density = Density(1f)) {
            HbTheme(appearance = HbAppearance.Dark) {
                AuroraRequestPanel(request = request, touch = false, onAction = {})
            }
        }
        try {
            val png = checkNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)).bytes
            GoldenImage.verify(name = "aurora-questions-answered", png = png)
            GoldenImage.assertNoHorizontalClipping(name = "aurora-questions-answered", png = png)
        } finally {
            scene.close()
        }
    }
}
```

Эталоны модуля складывают в его же `src/jvmTest/resources/golden` и добавляют в CI рядом с
`sandbox-goldens` на `windows-latest`.

Правила, иначе кадр дрожит: фиксированные данные вместо времени и счётчиков; никакой анимации в кадре
(для переходов — [motion-assertions](motion-assertions.md)); имя кадра описывает состояние, а не тест;
`textScale` и `density` варьировать отдельными кейсами, как в `SandboxScreenshotTest`.

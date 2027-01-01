# Подтверждение действия агента

[Каталог](../docs/components/approval-card.md) · [Пример Compose](../snippets/approval-card/basic.kt) · [Демонстрация](../src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/preview/UiKitPreviewHost.kt)

## Source

В [реестре](../registry/uikit.yaml) указан Decision Inbox из [affectUI](https://www.affectui.com). В песочнице используется [ApprovalCard](../src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/ApprovalCard.kt) с парой действий [HbButton](../../designsystem/compose/components/src/commonMain/kotlin/io/github/aequicor/heartbeat/designsystem/components/HbButton.kt).

Требования к рабочему чату приведены в разделе [«Исполнение агента и согласие»](https://github.com/aequicor/Heartbeat-design/blob/master/design-system.md#исполнение-агента-и-согласие). Запрос создаётся из типизированных данных приложения. Область решения должна быть видна до нажатия кнопки. После ответа владелец отключает прежние кнопки и оставляет результат доступным.

## License

Реестр указывает MIT для бесплатного варианта. Компонент вручную реализован в Compose. Сведения о варианте лицензии не распространяются на другие материалы сервиса.

## Parity scope

Перед запросом решения покажите операцию, точную цель, степень риска и параметры. Свяжите разрешение и отказ с разными обработчиками. После выбора владелец выставляет `loading`, чтобы блокировать повторную отправку.

[Проверка JVM — pendingDecisionBlocksBothActionsAndFailureAllowsRecovery](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/ApprovalCardTest.kt).

Выберите «Отклонить». В примере останется подтверждение отказа, обе кнопки станут недоступны. При переходе в `empty` прежнее решение сбрасывается, параметры заменяет сообщение «Детали запроса недоступны». [Сценарий демонстрации на JVM](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/UiKitPreviewInteractionTest.kt).

## Metrics

Заголовок от 64 dp с иконкой 24 dp. Строка параметра отдаёт 32% доступной ширины имени и 68% значению после вычета промежутка `HbSpacing.M`. Кнопки выровнены по концу строки.

## States

Высокий и средний риск, информационный, безопасный и нейтральный варианты подписаны текстом. В ожидании виден прогресс, при ошибке остаются детали. Сообщение о пустом запросе показывается без описания, параметров и ошибки.

## Keyboard and accessibility

Tab проходит от отказа к разрешению. Enter и пробел активируют текущую кнопку. Escape не отправляет решение. Обработчик `null` скрывает соответствующую кнопку. Во время отправки обе кнопки недоступны.

[Проверка фокуса](../src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit/KitFocusTest.kt) различает штатный индикатор клавиатурной навигации и обычную рамку при нажатии и отпускании мыши.

## Motion

Занятость объявляется сразу. [HbButton](../../designsystem/compose/components/src/commonMain/kotlin/io/github/aequicor/heartbeat/designsystem/components/HbButton.kt) откладывает появление индикатора на `busyIndicatorDelayMs`, сохраняя положение текста. [HbProgress](../../designsystem/compose/components/src/commonMain/kotlin/io/github/aequicor/heartbeat/designsystem/components/HbProgress.kt) останавливает движение в сокращённом режиме.

## Desktop behavior

При сужении окна длинные значения переносятся в своей колонке. Фокус может быть запрошен на разрешении через `focusRequester`. Рамка сохраняет обычный цвет и толщину при смене фокуса.

## Deviations

Карточка демонстрирует одно решение. Здесь нет таймера, массового подтверждения и комментария. Запись файла, контроль разрешений и восстановление после ответа выполняет приложение.

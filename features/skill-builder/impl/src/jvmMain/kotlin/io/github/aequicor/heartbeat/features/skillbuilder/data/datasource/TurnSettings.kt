package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.session.Session
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings.Value
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.additionalOptions
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.profileValue
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.isReadMode
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path

internal fun supportsProjectWrite(settings: SessionSettings): Boolean =
    settings.securityMode?.choices.orEmpty().any { !it.id.isReadMode() }

private fun SessionSettings.Selector.targetMode(
    requested: String,
    preview: Boolean,
    isolatedReview: Boolean,
): String {
    if (requested.isNotBlank()) {
        check(choices.any { it.id == requested } || choices.isEmpty() && current == requested && current.isReadMode()) {
            "Выбранный режим доступа больше недоступен. Проверьте настройки агента."
        }
        return requested
    }
    val target = choices.firstOrNull { it.id.isReadMode() }?.id
        ?: current.takeIf { choices.isEmpty() && it.isReadMode() }
        ?: choices.firstOrNull { (preview || isolatedReview) && it.id == "default" }?.id
    check(target != null || preview && choices.isNotEmpty()) { "Выберите режим доступа в параметрах агента." }
    return target.orEmpty()
}

internal suspend fun Session.configureProfile(
    profile: EngineProfile,
    preview: Boolean,
    isolatedReview: Boolean = false,
): SessionSettings {
    val initial = state.value.settings
    val mode = initial.securityMode
    val target = mode?.targetMode(profile.mode, preview, isolatedReview).orEmpty()
    var settings = if (mode == null) {
        check(preview || profile.mode.isBlank()) {
            "Движок не поддерживает выбранный режим доступа. Выберите настройки агента."
        }
        initial
    } else {
        select(initial, mode, target)
    }
    settings = select(settings, settings.model, profile.model)
    settings = select(settings, settings.reasoning, profile.effort)
    // A profile can outlive an advertised option. Let the settings dialog load the current catalogue.
    val requested = if (preview) {
        profile.options.filterKeys { id -> settings.additionalOptions().any { it.id == id } }
    } else profile.options
    for ((id, value) in requested) {
        val option = checkNotNull(settings.additionalOptions().singleOrNull { it.id == id }) {
            "Список настроек агента изменился. Выберите параметры ещё раз."
        }
        val wanted = option.requested(value)
        if (!option.currentConfirmed || option.current != wanted) settings = selectSetting(id, wanted)
    }
    if (mode == null) {
        check(settings.securityMode == null) { "Движок изменил режим доступа. Выберите настройки агента." }
    } else {
        check(settings.securityMode?.id == mode.id && settings.securityMode.confirmed(target)) {
            "Движок не подтвердил выбранный режим. Проверьте настройки агента."
        }
    }
    check(settings.model.confirmed(profile.model)) { "Движок не подтвердил выбранную модель" }
    check(settings.reasoning.confirmed(profile.effort)) { "Движок не подтвердил уровень рассуждения" }
    val options = settings.additionalOptions().associateBy { it.id }
    check(requested.all { (id, value) -> options[id]?.confirmed(value) == true }) {
        "Движок не подтвердил дополнительные настройки."
    }
    return settings
}

private fun SessionSettings.Option.confirmed(requested: String): Boolean =
    currentConfirmed && current.profileValue() == requested

private fun SessionSettings.Selector?.confirmed(requested: String): Boolean =
    if (this == null) requested.isBlank() else currentConfirmed && (requested.isBlank() || current == requested)

private suspend fun Session.select(
    settings: SessionSettings,
    selector: SessionSettings.Selector?,
    wanted: String,
): SessionSettings {
    if (wanted.isBlank() || selector.confirmed(wanted)) return settings
    check(selector != null && selector.choices.any { it.id == wanted }) {
        "Значение параметра больше недоступно. Выберите его ещё раз."
    }
    return selectSetting(selector.id, wanted)
}

private fun SessionSettings.Option.requested(value: String): Value = when (current) {
    is Value.Toggle -> Value.Toggle(checkNotNull(value.toBooleanStrictOrNull()) { "Тип параметра изменился." })
    is Value.ChoiceId -> {
        check(choices.any { it.id == value } || choices.isEmpty() && current.profileValue() == value) {
            "Значение параметра «${name}» больше недоступно."
        }
        Value.ChoiceId(value)
    }
}

internal fun verifyTurnSettings(state: SessionState, expected: SessionSettings) {
    val target = expected.securityMode
    if (target == null) {
        check(state.settings.securityMode == null) { "Движок изменил режим доступа. Исполнение остановлено." }
        return
    }
    val mode = checkNotNull(state.settings.securityMode) { "Движок перестал подтверждать режим." }
    check(mode.id == target.id && mode.currentConfirmed && mode.current == target.current) {
        "Режим изменился. Исполнение остановлено."
    }
    check(mode.choices.any { it.id == mode.current } || mode.choices.isEmpty() && mode.current.isReadMode()) {
        "Условия доступа к проекту изменились. Исполнение остановлено."
    }
}

/** The catalogue resolves the selected project to a canonical path before the repeat starts. */
internal fun verifyProjectDirectory(workingDirectory: String?, directory: String) {
    val project = Path.of(directory)
    check(project.isAbsolute && Files.isDirectory(project, NOFOLLOW_LINKS) && project.toRealPath() == project) {
        "Рабочая папка проекта изменилась. Исполнение остановлено."
    }
    val actual = workingDirectory?.let { Path.of(it) }
    check(actual != null && actual.isAbsolute && actual.toRealPath() == project) {
        "Движок не подтвердил рабочую папку выбранного проекта. Исполнение остановлено."
    }
}

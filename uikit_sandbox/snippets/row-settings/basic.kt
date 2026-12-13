HbSettingsRow(
    title = "Автозапуск",
    description = "Запускать Heartbeat при входе в систему",
    control = { controlModifier ->
        HbSwitch(
            label = "",
            checked = state.autostart,
            onCheckedChange = { store.dispatch(AutostartChanged(it)) },
            modifier = controlModifier,
        )
    },
)

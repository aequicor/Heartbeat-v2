CommandPalette(
    query = state.query,
    onQueryChange = { store.dispatch(QueryChanged(it)) },
    items = state.commands,
    selectedIndex = state.selectedIndex,
    onSelectedIndexChange = { store.dispatch(ActiveCommandChanged(it)) },
    onRun = { store.dispatch(RunCommand(it.id)) },
    onDismiss = { store.dispatch(ClosePalette) },
)

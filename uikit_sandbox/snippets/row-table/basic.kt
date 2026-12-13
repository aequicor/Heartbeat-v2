HbTable(
    columns = listOf("Файл", "Статус", "Время"),
    rows = state.files.map { listOf(it.name, it.status, it.changedAt) },
    onRowClick = { index -> openFile(state.files[index]) },
)

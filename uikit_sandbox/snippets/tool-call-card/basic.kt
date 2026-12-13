var expanded by remember { mutableStateOf(true) }

ToolCallCard(
    title = "Чтение файла",
    tool = "read_file",
    target = "src/main/kotlin/…/AuroraWorkTimeline.kt",
    details = "fun AuroraWorkTimeline(events: List<WorkEvent>) { … }",
    metadata = "420 ms · 3.1 KB",
    expanded = expanded,
    onExpandedChange = { expanded = it },
    onRetry = { store.dispatch(RetryToolCall) },
)

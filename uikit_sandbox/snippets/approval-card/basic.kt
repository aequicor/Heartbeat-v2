ApprovalCard(
    title = "Запись в рабочую область",
    request = "skill-builder / workspace / rules.md",
    summary = "Агент обновит правила эксперимента, старая версия останется в журнале.",
    details = listOf(
        "Инструмент" to "write_file",
        "Изменение" to "+ 14 строк · − 2 строки",
    ),
    onApprove = { store.dispatch(ApproveRequest) },
    onReject = { store.dispatch(RejectRequest) },
)

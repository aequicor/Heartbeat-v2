ContextMeter(
    label = "Контекст запуска",
    usedTokens = state.usedTokens,
    limitTokens = state.contextWindow,
    caption = "Оценка по последнему запросу · сжатие включено",
    onClick = { store.dispatch(OpenContextDetails) },
)

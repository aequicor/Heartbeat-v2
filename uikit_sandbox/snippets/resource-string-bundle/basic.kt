HbText(stringResource(Res.string.hb_busy))

// Для stateDescription дерева: уровень форматируется ресурсом, а не склейкой строк.
HbTreeItem(
    label = node.name,
    depth = node.depth,
    stateDescription = stringResource(Res.string.hb_tree_level, node.depth),
)

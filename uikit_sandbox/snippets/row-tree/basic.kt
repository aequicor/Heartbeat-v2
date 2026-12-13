HbTreeItem(
    label = node.name,
    depth = node.depth,
    selected = node.id == state.selectedNodeId,
    expanded = node.id in state.expandedNodes,
    onExpandedChange = { store.dispatch(NodeExpanded(node.id, it)) },
    onClick = { store.dispatch(NodeSelected(node.id)) },
)

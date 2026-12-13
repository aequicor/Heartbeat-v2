HbListItem(
    onClick = { navigateToWorkspace(item.id) },
    trailing = {
        HbIconButton(contentDescription = "Свойства файла", onClick = { openProperties(item) }) {
            HbIcon(glyph = HbIconGlyph.More)
        }
    },
) {
    HbIcon(glyph = HbIconGlyph.FolderOpen)
    HbText(item.name, style = HbTypography.Label)
}

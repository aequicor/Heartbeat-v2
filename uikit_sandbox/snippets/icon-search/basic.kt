HbIconButton(
    contentDescription = "Найти файл",
    onClick = { focusSearch() },
) {
    HbIcon(glyph = HbIconGlyph.Search, tint = HbTheme.colors.text.secondary)
}

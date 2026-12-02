package io.github.aequicor.heartbeat.features.aistudio.ui.components

import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plant_uml_bookmark
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plant_uml_center
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plant_uml_color
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plant_uml_copy
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plant_uml_delete
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plant_uml_file_code
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plant_uml_layers
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plant_uml_left_panel
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plant_uml_link
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plant_uml_maximize
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plant_uml_order
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plant_uml_redo
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plant_uml_rename
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plant_uml_right_panel
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plant_uml_undo
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.plant_uml_wrap
import org.jetbrains.compose.resources.DrawableResource

internal enum class PlantUmlIcon(val resource: DrawableResource, val width: Float = 16f, val height: Float = width) {

    Bookmark(Res.drawable.plant_uml_bookmark),
    Center(Res.drawable.plant_uml_center, 32f),
    Color(Res.drawable.plant_uml_color),
    Copy(Res.drawable.plant_uml_copy, 17f),
    Delete(Res.drawable.plant_uml_delete),
    FileCode(Res.drawable.plant_uml_file_code, 26.8666f, 21.3278f),
    Layers(Res.drawable.plant_uml_layers, 14f),
    LeftPanel(Res.drawable.plant_uml_left_panel, 20f),
    Link(Res.drawable.plant_uml_link),
    Maximize(Res.drawable.plant_uml_maximize),
    Order(Res.drawable.plant_uml_order),
    Redo(Res.drawable.plant_uml_redo, 20f),
    Rename(Res.drawable.plant_uml_rename),
    RightPanel(Res.drawable.plant_uml_right_panel, 20f),
    Undo(Res.drawable.plant_uml_undo, 20f),
    Wrap(Res.drawable.plant_uml_wrap, 14.3438f, 13.6355f),
}

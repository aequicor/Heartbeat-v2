package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.ui.platform.UriHandler

/** Agent output is untrusted. Only explicit web links are handed to the platform. */
internal fun openSkillChatLink(url: String, handler: UriHandler) {
    if (MarkdownMedia.web(url) != null) handler.openUri(url)
}

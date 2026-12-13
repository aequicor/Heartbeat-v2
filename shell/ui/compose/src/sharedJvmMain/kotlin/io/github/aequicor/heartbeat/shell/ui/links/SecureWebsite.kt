package io.github.aequicor.heartbeat.shell.ui.links

import java.net.URI
import java.net.URISyntaxException

private const val MaxAddress = 8192
private const val LastPort = 65535

/** No request is sent to generate the preview. Launch the exact ASCII address shown to the user. */
internal fun secureWebsite(url: String, launch: suspend (String, OpenAction) -> Unit): OpenPreview? {
    val target = checkedAddress(url) ?: return null
    val address = target.toASCIIString()
    return OpenPreview(target.host, address, "HTTPS") { action ->
        require(action != OpenAction.Reveal)
        launch(address, action)
    }
}

private fun checkedAddress(value: String): URI? = try {
    val uri = URI(value)
    val allowed = value.length <= MaxAddress && uri.scheme.equals("https", true) && !uri.host.isNullOrBlank()
    val exact = uri.rawUserInfo == null && !uri.rawAuthority.orEmpty().endsWith(':') && !uri.isOpaque
    val validPort = uri.port == -1 || uri.port in 1..LastPort
    val unsafe = listOfNotNull(value, uri.path, uri.query, uri.fragment).any {
        it.unsafeDisplay() || '\\' in it
    }
    uri.takeIf { allowed && exact && validPort && !unsafe }
} catch (_: URISyntaxException) {
    null
}

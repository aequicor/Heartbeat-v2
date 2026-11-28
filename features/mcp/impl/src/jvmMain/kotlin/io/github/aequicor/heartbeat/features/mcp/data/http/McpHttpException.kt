package io.github.aequicor.heartbeat.features.mcp.data.http

import java.io.IOException
import okhttp3.Challenge

internal sealed class McpHttpException(message: String, cause: Throwable? = null) : Exception(message, cause) {

    class InvalidEndpoint : McpHttpException("The MCP endpoint URL is invalid")

    class DestinationDenied : McpHttpException("The MCP endpoint address is not permitted")

    class DispatchDenied : McpHttpException("The MCP request is no longer permitted")

    class InvalidHeader : McpHttpException("An MCP request header is invalid or reserved")

    class Redirect : McpHttpException("The MCP endpoint returned a redirect")

    class AuthorizationRequired(val challenges: List<Challenge>) : McpHttpException("The MCP endpoint requires authorization")

    class HttpStatus(val status: Int) : McpHttpException("The MCP endpoint returned HTTP $status")

    class InvalidResponse : McpHttpException("The endpoint did not return a valid MCP response")

    class LimitExceeded : McpHttpException("The MCP message exceeded its size limit")

    class UnsupportedVersion : McpHttpException("The endpoint does not support MCP 2026-07-28")

    class RpcError(val code: Int) : McpHttpException("The MCP endpoint returned error $code")

    class TimedOut : McpHttpException("The MCP request timed out")

    class Network(cause: IOException? = null) : McpHttpException("The MCP network request failed", cause)
}

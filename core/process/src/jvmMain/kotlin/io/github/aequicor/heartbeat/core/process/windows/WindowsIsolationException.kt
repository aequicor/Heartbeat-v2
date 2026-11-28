package io.github.aequicor.heartbeat.core.process.windows

internal class WindowsIsolationException(operation: String, nativeCode: Int) :
    IllegalStateException("$operation failed (Windows status 0x${nativeCode.toUInt().toString(16)})")

package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.PointerByReference
import kotlin.uuid.Uuid

internal class WindowsAppContainerProfile private constructor(
    private val api: WindowsAppContainerApi,
    private val sidApi: WindowsSidApi,
    val name: String,
    private var sid: Pointer?,
) : AutoCloseable {

    private var removed = false

    @Synchronized
    fun <T> withSid(action: (Pointer) -> T): T = action(checkNotNull(sid))

    @Synchronized
    @Throws(WindowsIsolationException::class)
    override fun close() {
        var deletionFailure: WindowsIsolationException? = null
        if (!removed) {
            val result = api.DeleteAppContainerProfile(WString(name))
            if (result < 0) {
                deletionFailure = WindowsIsolationException("DeleteAppContainerProfile", result)
            } else {
                removed = true
            }
        }
        sid?.let { address ->
            if (sidApi.FreeSid(address) != null) {
                val freeFailure = WindowsIsolationException("FreeSid", Native.getLastError())
                if (deletionFailure == null) throw freeFailure
                deletionFailure.addSuppressed(freeFailure)
            } else {
                sid = null
            }
        }
        deletionFailure?.let { throw it }
    }

    companion object {

        @Throws(WindowsIsolationException::class)
        fun create(
            api: WindowsAppContainerApi = WindowsAppContainerApi.load(),
            sidApi: WindowsSidApi = WindowsSidApi.load(),
        ): WindowsAppContainerProfile {
            val name = "Heartbeat.Mcp.${Uuid.random()}"
            val sid = PointerByReference()
            val status = api.CreateAppContainerProfile(
                WString(name), WString("Heartbeat MCP"), WString("Isolated Heartbeat MCP process"),
                null, 0, sid,
            )
            if (status < 0) throw WindowsIsolationException("CreateAppContainerProfile", status)
            val profile = WindowsAppContainerProfile(api, sidApi, name, sid.value)
            val address = sid.value
            if (address == null || !sidApi.IsValidSid(address)) {
                val failure = WindowsIsolationException("Verify AppContainer SID", 0)
                try {
                    profile.close()
                } catch (cleanup: WindowsIsolationException) {
                    failure.addSuppressed(cleanup)
                }
                throw failure
            }
            return profile
        }
    }
}

package io.github.aequicor.heartbeat.features.aistudio.data.dao

import kotlin.uuid.Uuid

internal interface NativeOwnerLock {

    fun release()
}

internal expect fun createNativeOwnerLock(database: String, owner: Uuid): NativeOwnerLock?

internal expect fun nativeOwnerEnded(database: String, owner: Uuid): Boolean

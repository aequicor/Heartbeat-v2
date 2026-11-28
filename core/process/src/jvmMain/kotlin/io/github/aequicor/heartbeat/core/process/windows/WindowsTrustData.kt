package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.WString

@Structure.FieldOrder(
    "byteSize", "policyData", "sipData", "uiChoice", "revocationChecks", "unionChoice", "subject",
    "stateAction", "stateData", "urlReference", "providerFlags", "uiContext", "signatureSettings",
)
internal class WindowsTrustData : Structure() {

    @JvmField var byteSize: Int = 0

    @JvmField var policyData: Pointer? = null

    @JvmField var sipData: Pointer? = null

    @JvmField var uiChoice: Int = 0

    @JvmField var revocationChecks: Int = 0

    @JvmField var unionChoice: Int = 0

    @JvmField var subject: Pointer? = null

    @JvmField var stateAction: Int = 0

    @JvmField var stateData: Pointer? = null

    @JvmField var urlReference: WString? = null

    @JvmField var providerFlags: Int = 0

    @JvmField var uiContext: Int = 0

    @JvmField var signatureSettings: Pointer? = null
}

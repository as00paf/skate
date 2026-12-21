package com.pafoid.skate.mcp

import com.pafoid.skate.templates.AiKitManifest
import kotlin.test.Test
import kotlin.test.assertTrue

class AiKitToolsTest {
    @Test
    fun AiKit_ReadOnlySessionToolsExist() {
        assertTrue(SESSION_TOOLS.containsAll(AiKitManifest.readOnlySessionTools), "${AiKitManifest.readOnlySessionTools} not in $SESSION_TOOLS")
    }
}

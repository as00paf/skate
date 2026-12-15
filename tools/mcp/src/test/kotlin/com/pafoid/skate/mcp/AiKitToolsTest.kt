package com.pafoid.skate.mcp

import com.pafoid.skate.templates.AiKitManifest
import kotlin.test.Test
import kotlin.test.assertTrue

/** The project AI kit allows read-only agents these server tools by name. */
class AiKitToolsTest {
    @Test
    fun AiKit_ReadOnlySessionToolsExist() {
        assertTrue(SESSION_TOOLS.containsAll(AiKitManifest.readOnlySessionTools), "${AiKitManifest.readOnlySessionTools} not in $SESSION_TOOLS")
    }
}

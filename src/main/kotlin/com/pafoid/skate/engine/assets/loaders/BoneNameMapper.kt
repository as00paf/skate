package com.pafoid.skate.engine.assets.loaders

object BoneNameMapper {
    fun map(originalName: String): String {
        var name = originalName

        val prefixes = listOf("mixamorig:", "mixamorig9_", "mixamorig9:", "mixamorig_", "mixamorig", "9:")

        for (prefix in prefixes) {
            if (name.startsWith(prefix, ignoreCase = true)) {
                name = name.substring(prefix.length)
                break
            }
        }


        if (name.contains("_\$AssimpFbx\$")) {
            name = name.substringBefore("_\$AssimpFbx\$")
        }

        // Drop underscore suffixes only when they look like extra identifiers.
        if (name.contains("_")) {
            val parts = name.split("_")
            if (parts.size > 1) {
                val suffix = parts.drop(1).joinToString("_")
                if (suffix.matches(Regex("[0-9]+.*"))) { // numeric suffix
                    name = parts[0]
                } else {
                    // "Left_Arm_Part" -> "Left_Arm", not just "Left"
                    name = parts.take(2).joinToString("_")
                }
            }
        }

        return name
    }
}
package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.assets.project.AssetFolder

/**
 * Marks a component `String` field that holds the path (or `engine:` reference) of an asset of type [kind]. The
 * generic inspector shows such fields as a text field plus a picker filtered to that type, accepts dragged files, and
 * flags a path whose file does not exist.
 *
 * [endsWith] narrows the type to file names with that ending, for kinds that hold several formats: e.g.
 * `@AssetRef(AssetFolder.DATA, endsWith = ".character.json")` offers only character configs. Empty = every file of
 * [kind]. Matched case-insensitively ([acceptsName]).
 */
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
@MustBeDocumented
annotation class AssetRef(val kind: AssetFolder, val endsWith: String = "")

fun AssetRef.acceptsName(path: String): Boolean = endsWith.isEmpty() || path.endsWith(endsWith, ignoreCase = true)

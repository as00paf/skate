package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.assets.project.AssetFolder

/**
 * Marks a component `String` field that holds the path (or `engine:` reference) of an asset of type [kind], e.g. a
 * particle texture or a `.skmat` material. The generic inspector shows such fields as a text field plus a picker
 * filtered to that type, accepts files dragged from the Asset Browser or the Project window, and flags a path whose
 * file does not exist. Next to [GameObjectRef], which does the same for scene objects.
 *
 * [endsWith] narrows the type to file names with that ending (ECS-39), for kinds that hold several formats: e.g.
 * `@AssetRef(AssetFolder.DATA, endsWith = ".character.json")` offers only character configs. Empty = every file of
 * [kind]. Matched case-insensitively ([acceptsName]).
 */
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
@MustBeDocumented
annotation class AssetRef(val kind: AssetFolder, val endsWith: String = "")

/** True when [path] (a path or `engine:` reference) ends with [AssetRef.endsWith], ignoring case; always without one. */
fun AssetRef.acceptsName(path: String): Boolean = endsWith.isEmpty() || path.endsWith(endsWith, ignoreCase = true)

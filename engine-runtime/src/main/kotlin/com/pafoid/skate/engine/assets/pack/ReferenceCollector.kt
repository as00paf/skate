package com.pafoid.skate.engine.assets.pack

import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.foliage.FoliageImpostors
import com.pafoid.skate.engine.assets.foliage.FoliageMasks
import com.pafoid.skate.engine.assets.loaders.GltfReferences
import com.pafoid.skate.engine.assets.meta.AssetId
import java.io.File

/**
 * Follows string values in JSON-like asset files: a string is a reference when it is a path of an existing project
 * file or a GUID known to [registry]. `engine:` references go to [engineReferences]. A model brings the files it names
 * (glTF URIs, `.mtl` maps, `.dae` images), not every image in its folder. In files of [codeExtensions] a reference is
 * whatever stands between two quote marks of a line, in comments too.
 */
class ReferenceCollector(
    private val projectDir: File,
    private val registry: AssetRegistry? = null,
    private val scanExtensions: Set<String> = SCANNED,
    private val engineDefaults: EngineDefaultResolver? = null,
    private val codeExtensions: Set<String> = emptySet(),
) {
    private val root = projectDir.canonicalFile

    val engineReferences = LinkedHashSet<String>()

    /** [onFile] gets the files followed so far, the files found so far, and the next file. */
    fun collect(roots: Collection<File>, onFile: (Int, Int, File) -> Unit = { _, _, _ -> }): Set<File> {
        engineReferences.clear()
        val found = LinkedHashSet<File>()
        val queue = ArrayDeque<File>()
        val add = { file: File ->
            if (found.add(file)) queue.add(file)
        }
        roots.filter { it.isFile }.forEach { add(it.canonicalFile) }
        while (queue.isNotEmpty()) {
            val file = queue.removeFirst()
            onFile(found.size - queue.size - 1, found.size, file)
            direct(file, file::readText, { true }, add)
        }
        return found
    }

    /**
     * The files [file] itself names. [text] stands in for its saved content, and only strings that [isCandidate]
     * accepts are looked up on disk.
     */
    fun referencesOf(
        file: File,
        text: String? = null,
        isCandidate: (String) -> Boolean = { true },
    ): Set<File> = LinkedHashSet<File>().also { found ->
        direct(file, { text ?: file.readText() }, isCandidate) { found.add(it) }
    }

    private fun direct(file: File, text: () -> String, isCandidate: (String) -> Boolean, add: (File) -> Unit) {
        companions(file).mapNotNull { resolveRelative(file, it) }
            .filter { it.isFile && it.canonicalFile.path.startsWith(root.path) }
            .forEach { add(it.canonicalFile) }
        when (file.extension.lowercase()) {
            in scanExtensions -> text().let { json ->
                val implied = EngineDefaults.IMPLIED_BY_COMPONENT.filterKeys { "\"$it\"" in json }
                implied.values.flatten().forEach(::addEngine)
                follow(STRING_LITERAL.findAll(json).map { it.groupValues[1] }, isCandidate, add)
            }
            in codeExtensions -> follow(quoted(text()), isCandidate, add)
        }
    }

    private fun follow(tokens: Sequence<String>, isCandidate: (String) -> Boolean, add: (File) -> Unit) {
        for (token in tokens.map(::unescape).filter(isCandidate)) {
            if (EngineDefaults.isReference(token)) {
                addEngine(token)
            } else {
                (resolve(token)?.let(::listOf) ?: resolveFolderAsset(token)).orEmpty().forEach(add)
            }
        }
    }

    private fun addEngine(reference: String) {
        if (EngineDefaults.isBuiltIn(reference)) return // resolved in code, nothing to pack
        val resolver = engineDefaults ?: return
        val logical = EngineDefaults.logicalPath(reference) ?: return
        if (reference in engineReferences) return
        val file = resolver.resolve(reference) ?: return
        engineReferences += reference
        val dir = logical.substringBeforeLast('/', "")
        companions(file).forEach { name ->
            val companion = normalizeLogical(if (dir.isEmpty()) name else "$dir/$name") ?: return@forEach
            addEngine(EngineDefaults.reference(companion))
        }
        if (file.extension.lowercase() in scanExtensions) {
            STRING_LITERAL.findAll(file.readText())
                .map { unescape(it.groupValues[1]) }
                .filter(EngineDefaults::isReference)
                .forEach(::addEngine)
        }
    }

    private fun companions(file: File): List<String> = when (file.extension.lowercase()) {
        "gltf" -> GltfReferences.uris(file.readText())
        "obj" -> OBJ_MTLLIB.findAll(file.readText()).flatMap { m ->
            val mtl = m.groupValues[1].trim()
            listOf(mtl) + resolveRelative(file, mtl)?.takeIf { it.isFile }?.let { materialMaps(it, mtl) }.orEmpty()
        }.toList()
        "mtl" -> materialMaps(file, file.name)
        "skfoliage" -> listOf(file.name + FoliageImpostors.SUFFIX)
        "scene" -> File(file.parentFile, file.name + FoliageMasks.FOLDER_SUFFIX).takeIf { it.isDirectory }?.let { dir ->
            dir.walkTopDown().filter { it.isFile && !it.name.endsWith(".part") }.map { it.relativeTo(file.parentFile).invariantSeparatorsPath }.toList()
        }.orEmpty()
        "dae" -> DAE_IMAGE.findAll(file.readText()).map { it.groupValues[1].trim().removePrefix("file://").removePrefix("./") }
            .filter { !it.contains("://") }.toList()
        else -> emptyList()
    }

    /** Relative to the model. */
    private fun materialMaps(mtl: File, mtlName: String): List<String> {
        val prefix = mtlName.replace('\\', '/').substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
        return MTL_MAP.findAll(mtl.readText()).map { prefix + it.groupValues[1].trim().split(Regex("\\s+")).last() }.toList()
    }

    private fun resolveRelative(model: File, name: String): File? {
        if (name.isBlank() || name.contains(':')) return null
        return File(model.parentFile, name.replace('\\', '/'))
    }

    private fun resolve(token: String): File? {
        if (token.isBlank() || token.length > 512 || token.contains("://")) return null
        registry?.resolve(token)?.takeUnless(EngineDefaults::isReference)?.let { rel ->
            File(root, rel).takeIf { it.isFile }?.let { return it.canonicalFile }
        }
        if (token.indexOf(':') > 1) return null
        val direct = File(token)
        val candidates = if (direct.isAbsolute) listOf(direct) else listOf(File(root, token))
        return candidates.firstOrNull { it.isFile && it.canonicalFile.path.startsWith(root.path) }?.canonicalFile
    }

    /** `terrain.json` is scanned in turn, so its materials, prefabs and scatter models are packed too. */
    private fun resolveFolderAsset(token: String): List<File>? {
        if (token.isBlank() || token.length > 512 || token.contains("://")) return null
        val rel = registry?.resolve(token)?.takeUnless(EngineDefaults::isReference)
        val dir = (rel?.let { File(root, it) } ?: if (token.indexOf(':') > 1) null else File(token).let { if (it.isAbsolute) it else File(root, token) })
            ?.takeIf { AssetRegistry.isFolderAsset(it) && it.canonicalFile.path.startsWith(root.path) } ?: return null
        return dir.walkTopDown().filter { it.isFile && !it.name.endsWith(".tmp") }.map { it.canonicalFile }.toList()
    }

    companion object {
        /** The formats whose strings are followed unless the caller names others. */
        val SCANNED = setOf(
            "scene", "prefab", "json", "mat", "material", "skmat", "skfracture", "skfoliage", "skateproject",
        )

        /** Possessive, because Java's regex recurses per repetition of a group it may backtrack into. */
        private val STRING_LITERAL = Regex(""""((?:[^"\\]++|\\.)*+)"""")
        private val OBJ_MTLLIB = Regex("""(?m)^\s*mtllib\s+(.+)$""")
        private val MTL_MAP = Regex("""(?m)^\s*(?:map_\w+|bump|disp|decal)\s+(.+)$""")
        private val DAE_IMAGE = Regex("""<init_from>\s*([^<]+?)\s*</init_from>""")

        /** Null when it leaves the engine assets folder. */
        private fun normalizeLogical(path: String): String? {
            val out = ArrayList<String>()
            for (part in path.replace('\\', '/').split('/')) {
                when (part) {
                    "", "." -> Unit
                    ".." -> if (out.isEmpty()) return null else out.removeAt(out.size - 1)
                    else -> out += part
                }
            }
            return out.joinToString("/").takeIf { it.isNotEmpty() }
        }
    }
}

private fun unescape(s: String) = s.replace("\\\\", "\\").replace("\\/", "/")

private val QUOTES = listOf(Regex("\""), Regex("'"), Regex("`"), Regex("""\[\[|]]"""))
private val NAMES_A_FILE = Regex("""\.\w+$""")

/** Pairing the quotes would lose its place at a `'"'` or an apostrophe in a comment. */
private fun quoted(code: String): Sequence<String> = code.lineSequence()
    .flatMap { line -> QUOTES.asSequence().flatMap { line.split(it) } }
    .map { it.trim() }
    .filter { NAMES_A_FILE.containsMatchIn(it) || AssetId.parseOrNull(it) != null }
    .distinct()

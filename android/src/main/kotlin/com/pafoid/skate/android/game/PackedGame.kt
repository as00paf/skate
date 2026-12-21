package com.pafoid.skate.android.game

import com.pafoid.skate.engine.assets.pack.PackBuilder
import com.pafoid.skate.engine.assets.pack.PackSource
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.fileExtension
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.utils.Atlas
import java.nio.ByteBuffer

class PackedGame(val pack: PackSource, val atlas: Atlas, val headerSize: Int, val project: Project) {
    fun readBytes(path: String): ByteArray? =
        atlas[path.fileExtension()]?.firstOrNull { it.path == path }?.let { entry ->
            PackBuilder.unpack(pack.read(entry.position.toLong() + headerSize, entry.size), entry.compressed)
        }

    companion object {
        fun read(pack: PackSource, serializer: Serializer): PackedGame {
            val headerSize = ByteBuffer.wrap(pack.read(0, Int.SIZE_BYTES)).int + Int.SIZE_BYTES
            val index = pack.read(Int.SIZE_BYTES.toLong(), headerSize - Int.SIZE_BYTES).toString(Charsets.UTF_8)
            val atlas = serializer.decode<Atlas>(index)
            val entry = atlas.entries.firstOrNull { (type, _) -> type in FileType.PROJECT_FILE.extensions }?.value?.firstOrNull()
                ?: error("the pack has no project file")
            val text = PackBuilder.unpack(pack.read(entry.position.toLong() + headerSize, entry.size), entry.compressed)
                .toString(Charsets.UTF_8)
            return PackedGame(pack, atlas, headerSize, serializer.decodeFile<Project>(FileKind.PROJECT, text))
        }
    }
}

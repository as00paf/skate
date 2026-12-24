package com.pafoid.skate.editor.project

import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.AclEntry
import java.nio.file.attribute.AclEntryPermission
import java.nio.file.attribute.AclEntryType
import java.nio.file.attribute.AclFileAttributeView

class WriteDenied(private val folder: File) : AutoCloseable {
    private val view = Files.getFileAttributeView(folder.toPath(), AclFileAttributeView::class.java)
    private val before = view?.acl

    init {
        if (view == null || before == null) {
            folder.setWritable(false)
        } else {
            val user = folder.toPath().fileSystem.userPrincipalLookupService
                .lookupPrincipalByName(System.getProperty("user.name"))
            val denied = AclEntry.newBuilder().setType(AclEntryType.DENY).setPrincipal(user)
                .setPermissions(AclEntryPermission.WRITE_DATA, AclEntryPermission.APPEND_DATA).build()
            view.acl = listOf(denied) + before
        }
    }

    override fun close() {
        if (view == null || before == null) folder.setWritable(true) else view.acl = before
    }
}

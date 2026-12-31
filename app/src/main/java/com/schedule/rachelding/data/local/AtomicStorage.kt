package com.schedule.rachelding.data.local

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** A failed encode, flush or rename leaves the previous snapshot in place. */
internal fun File.replaceTextAtomically(text: String) {
    val staged = File.createTempFile(".$name-", ".tmp", parentFile)
    try {
        staged.outputStream().use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
        Files.move(staged.toPath(), toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally {
        staged.delete()
    }
}

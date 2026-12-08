package com.example.model

enum class FileOpenTarget { DIRECTORY, DEB_PACKAGE, ZIP_ARCHIVE, IMAGE, TEXT_EDITOR }

/**
 * Single source of truth for "what opens this file" when the user opens it (double-click or tap)
 * from the file manager or the desktop. The code editor is never chosen automatically: it is
 * reached explicitly through the "Éditeur de code" context-menu entry or the `code` command.
 */
object FileOpenResolver {
    private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "bmp")

    /** Commands that ask for a file to be edited and are routed to the text editor. */
    val TEXT_EDIT_COMMANDS = setOf("xed", "editeur", "nano", "vi", "vim", "edit", "gedit", "micro")

    fun resolve(fileName: String, isDirectory: Boolean): FileOpenTarget {
        if (isDirectory) return FileOpenTarget.DIRECTORY
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "deb" -> FileOpenTarget.DEB_PACKAGE
            "zip" -> FileOpenTarget.ZIP_ARCHIVE
            in IMAGE_EXTENSIONS -> FileOpenTarget.IMAGE
            else -> FileOpenTarget.TEXT_EDITOR
        }
    }
}

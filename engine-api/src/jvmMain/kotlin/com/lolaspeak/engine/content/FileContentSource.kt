package com.lolaspeak.engine.content

import java.io.File

class FileContentSource(private val root: File) : ContentSource {
    override fun read(path: String): String = File(root, path).readText(Charsets.UTF_8)
}

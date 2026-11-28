package io.github.aequicor.heartbeat.core.process.windows

import java.nio.file.Path
import java.util.Collections

internal class WindowsReadOnlyProjectFiles(
    val root: Path,
    relativeFiles: Set<Path>,
) {

    val relativeFiles: Set<Path> = Collections.unmodifiableSet(relativeFiles.toSet())

    init {
        require(root.isAbsolute && root.nameCount > 0 && root == root.normalize())
        require(this.relativeFiles.isNotEmpty() && this.relativeFiles.size <= maxProjectFiles)
        require(this.relativeFiles.all { path ->
            path.root == null && path.toString().isNotEmpty() && path.normalize() == path &&
                path.none {
                    val segment = it.toString()
                    segment.endsWith('.') || segment.endsWith(' ') || ':' in segment ||
                        reservedDeviceName.matches(segment.substringBefore('.'))
                }
        })
    }

    private companion object {

        const val maxProjectFiles = 1024

        val reservedDeviceName = Regex("CON|PRN|AUX|NUL|COM[1-9¹²³]|LPT[1-9¹²³]", RegexOption.IGNORE_CASE)
    }
}

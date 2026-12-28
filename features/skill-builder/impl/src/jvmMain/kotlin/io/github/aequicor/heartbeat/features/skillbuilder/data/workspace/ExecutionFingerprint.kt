package io.github.aequicor.heartbeat.features.skillbuilder.data.workspace

import java.nio.channels.Channels
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.READ
import java.security.MessageDigest
import java.util.HexFormat

/** Identify the live checkout and its revision without indexing the working tree. */
internal class ExecutionFingerprint(
    private val root: Path,
    key: Any,
    private val read: (Path) -> ByteArray,
) {

    private val directory = "$root/$key".toByteArray()
    private val head = file(".git/HEAD")?.let(read)
    private val ref = head?.decodeToString()?.trim()?.takeIf { it.startsWith("ref: refs/") }
        ?.removePrefix("ref: ")?.takeUnless { ".." in it || '\\' in it }
    private val loose = ref?.let { file(".git/$it") }?.let(read)
    private val settings = listOf(".heartbeat/pub/skill-builder.json", ".heartbeat/private/skill-builder.json")
        .associateWith { file(it)?.let(read) }

    fun calculate(previous: String?): String {
        if (previous != null && !previous.startsWith(Version)) return legacy(previous)
        val revision = if (ref == null) head else loose ?: packedRevision(ref)
        return digest(Version) {
            // An unborn branch has no commit yet. Retain HEAD until the ref resolves.
            include(".git/HEAD", revision?.decodeToString()?.trim()?.toByteArray() ?: head)
        }
    }

    private fun packedRevision(name: String): ByteArray? {
        val packed = file(".git/packed-refs") ?: return null
        return Files.newInputStream(packed, NOFOLLOW_LINKS).bufferedReader().useLines { lines ->
            lines.firstOrNull { it.substringAfter(' ', "") == name }?.substringBefore(' ')?.toByteArray()
        }
    }

    // Existing snapshots hashed the literal HEAD, loose ref path and bytes, or packed-refs timestamp.
    private fun legacy(previous: String): String {
        val current = digest("view:") {
            include(".git/HEAD", head)
            if (ref != null) {
                include(".git/$ref", loose)
                if (loose == null) file(".git/packed-refs")?.let {
                    update(Files.getLastModifiedTime(it).toString().toByteArray())
                }
            }
        }
        if (current == previous || ref == null || !ref.startsWith("refs/heads/")) return current
        val commit = (loose ?: packedRevision(ref))?.decodeToString()?.trim()
        return if (commit != null && matchesPreviousName(ref, commit, previous)) previous else current
    }

    private fun matchesPreviousName(name: String, commit: String, previous: String): Boolean =
        previousNames(name, commit).any { old ->
            // Only the name comes from the log. Recheck the current revision, directory and both settings files.
            digest("view:") {
                include(".git/HEAD", "ref: $old\n".toByteArray())
                include(".git/$old", "$commit\n".toByteArray())
            } == previous
        }

    private fun previousNames(name: String, commit: String): List<String> {
        val log = file(".git/logs/$name") ?: return listOf()
        val lines = Files.newByteChannel(log, READ, NOFOLLOW_LINKS).use { channel ->
            channel.position((channel.size() - ReflogTailBytes).coerceAtLeast(0))
            Channels.newInputStream(channel).readNBytes(ReflogTailBytes).decodeToString().lines()
        }
        val names = mutableListOf<String>()
        var target = name
        for (line in lines.asReversed().filterNot(String::isEmpty)) {
            val action = line.substringAfter('\t', "")
            val renamed = line.startsWith("$commit $commit ") &&
                action.startsWith("Branch: renamed refs/heads/") && action.endsWith(" to $target")
            if (!renamed) break
            target = action.removePrefix("Branch: renamed ").removeSuffix(" to $target")
            names.add(target)
        }
        return names
    }

    private fun file(name: String): Path? = root.resolve(name).takeIf {
        Files.isRegularFile(it, NOFOLLOW_LINKS) && it.toRealPath().startsWith(root)
    }

    private fun digest(prefix: String, git: MessageDigest.() -> Unit): String {
        val hash = MessageDigest.getInstance("SHA-256")
        hash.update(directory)
        hash.git()
        settings.forEach { (name, bytes) -> hash.include(name, bytes) }
        return prefix + HexFormat.of().formatHex(hash.digest())
    }

    private fun MessageDigest.include(name: String, bytes: ByteArray?) {
        if (bytes == null) return
        update(Path.of(name).toString().toByteArray())
        update(0.toByte())
        update(bytes)
        update(0.toByte())
    }

    private companion object {
        const val Version = "view:2:"
        const val ReflogTailBytes = 16 * 1024
    }
}

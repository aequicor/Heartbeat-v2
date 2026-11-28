package io.github.aequicor.heartbeat.features.mcp.api

public class McpDelegatedLaunchDetails(
    public val executable: String,
    public val prefix: Prefix,
    public val target: String,
    public val arguments: List<String>,
    public val engineIds: Set<String>,
    public val environmentNames: List<String>,
) {

    public enum class Prefix(public val flags: List<String>) {
        Executable(emptyList()),
        Npx(emptyList()),
        NpxYes(listOf("-y")),
        Uvx(emptyList()),
        JavaJar(listOf("-jar")),
        DockerRun(listOf("run", "-i")),
    }

    public val argv: List<String>
        get() = if (prefix == Prefix.Executable) arguments else prefix.flags + target + arguments
}

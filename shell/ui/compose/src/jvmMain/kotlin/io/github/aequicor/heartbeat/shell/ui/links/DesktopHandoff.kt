package io.github.aequicor.heartbeat.shell.ui.links

import java.awt.Desktop
import java.awt.EventQueue
import java.awt.GraphicsEnvironment
import java.awt.KeyboardFocusManager
import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import javax.swing.JOptionPane

/** Invoked on the IO dispatcher only after the user selects an external action. */
internal object DesktopHandoff {

    private val os = System.getProperty("os.name").orEmpty()
    private val windows = os.startsWith("Windows")
    private val linux = os.startsWith("Linux")
    private val desktop by lazy { if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null }
    private val launchers = setOf(
        "app", "appimage", "application", "bat", "cmd", "com", "command", "cpl", "desktop", "dll", "dmg", "exe",
        "hta", "jar", "lnk", "msc", "msi", "msp", "pkg", "reg", "scf", "scr", "url", "webloc", "wsf", "wsh",
    )

    fun open(target: URI, action: OpenAction) {
        val path = validate(target, action)
        check(!GraphicsEnvironment.isHeadless()) { "Графическое окружение недоступно" }
        try {
            when (action) {
                OpenAction.Default -> openDefault(target, path)
                OpenAction.Choose -> choose(target, path)
                OpenAction.Reveal -> reveal(requireNotNull(path))
            }
        } catch (missing: LinkageError) {
            throw IOException("Недоступен компонент системы", missing)
        }
    }

    /** The caller also enforces origin, MIME and file signature policy. Recheck before dispatch. */
    internal fun validate(target: URI, action: OpenAction): Path? {
        if (target.scheme.equals("https", true)) {
            require(action != OpenAction.Reveal && !target.host.isNullOrEmpty() && target.rawUserInfo == null)
            return null
        }
        require(target.scheme.equals("file", true) && target.rawAuthority == null)
        require(!target.isOpaque && !target.path.replace('\\', '/').startsWith("//"))
        val path = Path.of(target)
        require(path.isAbsolute && !path.toString().any(Char::isISOControl))
        require(path == path.toRealPath() && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
        if (action != OpenAction.Reveal) {
            val name = path.fileName.toString().trimEnd(' ', '.')
            val extension = name.substringAfterLast('.', "").lowercase()
            require(extension !in launchers)
            if (windows) require(extension !in setOf("js", "jse", "vbs", "vbe", "ps1", "psc1"))
            require(windows || !Files.isExecutable(path))
        }
        return path
    }

    private fun openDefault(target: URI, path: Path?) {
        val action = if (path == null) Desktop.Action.BROWSE else Desktop.Action.OPEN
        val system = desktop
        when {
            system?.isSupported(action) == true ->
                if (path == null) system.browse(target) else system.open(path.toFile())
            linux -> command(listOf("/usr/bin/xdg-open", path?.toString() ?: target.toASCIIString()), quick = true)
            else -> throw IOException("В системе нет приложения для открытия")
        }
    }

    private fun choose(target: URI, path: Path?) {
        when {
            windows -> WindowsHandoff.choose(target, path)
            linux -> LinuxHandoff.choose(target, path)
            os.startsWith("Mac") -> MacHandoff.choose(target)
            else -> throw IOException("Выбор приложения недоступен")
        }
    }

    private fun reveal(path: Path) {
        val system = desktop
        when {
            system?.isSupported(Desktop.Action.BROWSE_FILE_DIR) == true -> system.browseFileDirectory(path.toFile())
            windows -> WindowsHandoff.reveal(path)
            linux -> revealLinux(path)
            os.startsWith("Mac") -> command(listOf("/usr/bin/open", "-R", path.toString()))
            else -> throw IOException("Показ файла в папке недоступен")
        }
    }

    private fun revealLinux(path: Path) {
        val uri = path.toUri().toASCIIString().replace("'", "%27")
        try {
            command(listOf(
                "/usr/bin/gdbus", "call", "--session", "--dest", "org.freedesktop.FileManager1",
                "--object-path", "/org/freedesktop/FileManager1", "--method", "org.freedesktop.FileManager1.ShowItems",
                "['$uri']", "''",
            ))
        } catch (_: IOException) {
            openDefault(path.parent.toUri(), path.parent)
        }
    }

    internal fun command(args: List<String>, quick: Boolean = false) {
        require(args.first() in setOf("/usr/bin/open", "/usr/bin/xdg-open", "/usr/bin/gdbus"))
        val process = ProcessBuilder(args)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .start()
        try {
            // xdg-open can stay alive as long as the document's viewer is running.
            val exited = process.waitFor(if (quick) QuickTimeout else CommandTimeout, TimeUnit.MILLISECONDS)
            val failed = if (exited) process.exitValue() != 0 else !quick
            if (failed) throw IOException("Ошибка открытия")
        } finally {
            if (!quick && process.isAlive) process.destroyForcibly()
        }
    }

    private const val QuickTimeout = 500L
    private const val CommandTimeout = 5000L
}

/** Never allow a typed command or app path. Accept only a selected member of the registered handler list. */
internal fun <T : Any> chooseHandler(apps: Map<String, T>): T? {
    if (apps.isEmpty()) throw IOException("Подходящие приложения не найдены")
    val names = apps.keys.sortedWith(String.CASE_INSENSITIVE_ORDER).toTypedArray()
    var selection: Any? = null
    val prompt = Runnable {
        val window = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
        selection = JOptionPane.showInputDialog(
            window, "Выберите приложение", "Открыть с помощью",
            JOptionPane.PLAIN_MESSAGE, null, names, names.first(),
        )
    }
    if (EventQueue.isDispatchThread()) prompt.run() else EventQueue.invokeAndWait(prompt)
    return selection?.let { apps[it.toString()] }
}

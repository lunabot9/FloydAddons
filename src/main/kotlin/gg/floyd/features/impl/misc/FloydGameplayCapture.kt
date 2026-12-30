package gg.floyd.features.impl.misc

import com.mojang.blaze3d.platform.InputConstants
import com.mojang.logging.LogUtils
import gg.floyd.Branding
import gg.floyd.FloydAddonsMod
import gg.floyd.capture.CommandJobs
import gg.floyd.capture.GameplayCapture
import gg.floyd.capture.archive.CaptureFiles
import gg.floyd.clickgui.HudSizeRegistry
import gg.floyd.clickgui.settings.impl.ActionSetting
import gg.floyd.clickgui.settings.impl.BooleanSetting
import gg.floyd.clickgui.settings.impl.KeybindSetting
import gg.floyd.features.Category
import gg.floyd.features.Module
import gg.floyd.features.ModuleManager
import gg.floyd.utils.FloydPlatform
import gg.floyd.utils.modComponent
import net.minecraft.ChatFormatting
import net.minecraft.SharedConstants
import net.minecraft.client.gui.*
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.MutableComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.lang.ProcessBuilder.Redirect.DISCARD
import java.nio.file.Files
import java.nio.file.FileAlreadyExistsException
import java.nio.file.LinkOption
import java.nio.file.Path
import java.util.Locale
import java.util.concurrent.CancellationException
import java.util.concurrent.Executor
import java.util.concurrent.Semaphore
import java.util.function.BooleanSupplier
import kotlin.concurrent.thread
import kotlin.coroutines.CoroutineContext

/** The only close reason a player's own stop produces; game exit saves without a chat message. */
private const val USER_STOP = "user_toggle"
private const val CAPTURES_LABEL = "floydaddons/captures"
private val logger = LogUtils.getLogger()

/**
 * The client command a capture's chat link runs: the Open Captures Folder button's opening, through
 * [CommandJobs.runIfOpen]. Vanilla's `OpenFile` would hand the request to Minecraft's I/O pool on 26.3, where client
 * close can neither drop nor wait for it.
 */
internal const val OPEN_FOLDER_COMMAND = "/floyd capture open"

internal const val ENABLE_CAPTURE_COMMAND = "/floyd capture enable"

internal fun captureInvitation(): Component = Component.literal(
    "We are working on a new project called Sky Agent. If you're open to recording gameplay to help build it, "
).append(Component.literal("click here to enable local capture").withStyle {
    it.withColor(ChatFormatting.AQUA).withUnderlined(true)
        .withClickEvent(ClickEvent.RunCommand(ENABLE_CAPTURE_COMMAND))
}).append(". Records movement, camera, inputs, held item and nearby blocks; never chat or player names. " +
    "Stays on your PC. Nothing is uploaded.")

internal fun markCaptureInvitationSeen(config: Path): Boolean = try {
    Files.createFile(config.resolve("capture-invitation-seen"))
    true
} catch (_: FileAlreadyExistsException) {
    false
} catch (failure: IOException) {
    logger.warn("Could not save the Gameplay Capture invitation state", failure)
    false
}

/**
 * Chat for finished recordings. File errors name absolute paths under the account's home folder, so chat shows only
 * a file name or fixed text; [GameplayCapture] writes the error itself to the local log.
 */
internal class CaptureChat(private val say: (Component) -> Unit) : GameplayCapture.Listener {
    override fun saved(file: Path, compressedBytes: Long, reason: String) {
        if (reason == USER_STOP) say(Component.literal("Saved capture (${formatSize(compressedBytes)}): ").append(fileLink(file)))
    }

    override fun failed(file: Path, failure: Throwable) {
        say(Component.literal("§eCapture stopped: the file could not be saved. Details are in the game log."))
    }
}

/**
 * How capture chat reaches the screen. A line is queued on the [client] thread and inserted there through
 * [CommandJobs.runIfOpen]: once shutdown has begun, a line queued earlier, such as a command result delivered just
 * before client close, is dropped, and shutdown waits for a line already being inserted, so none is inserted after it.
 */
internal class CaptureMessages(
    private val client: Executor,
    private val jobs: CommandJobs,
    private val insert: (Component) -> Unit,
) {
    fun say(message: Component) = client.execute { jobs.runIfOpen { insert(message) } }

    fun say(message: String) = say(Component.literal(message))
}

/** Creates the captures folder. On failure [chat] gets fixed text; the error, which names the path, goes to the local log. */
internal fun createCapturesFolder(directory: Path, chat: (String) -> Unit): Boolean =
    runCatching { Files.createDirectories(directory) }.onFailure { folderProblem("create", it, chat) }.isSuccess

/**
 * Complete captures read by [read], newest first. On failure: null, fixed text for [chat] and the error for the local log.
 * A read stopped by cancellation reports nothing: its [CancellationException] is thrown on.
 */
internal fun readCaptures(
    directory: Path,
    chat: (String) -> Unit,
    read: (Path) -> List<CaptureFiles.Entry> = CaptureFiles::list,
): List<CaptureFiles.Entry>? = runCatching { read(directory) }.onFailure {
    if (it is CancellationException) throw it
    folderProblem("read", it, chat)
}.getOrNull()

/**
 * How many file managers [openInFileManager] may have running at once. `xdg-open` can keep running for as long as the
 * file manager window it opened, so each click on Open Captures Folder could otherwise leave one more process, and the
 * thread that watches it, running without end. More than one, so the folder can still be opened again while an earlier
 * `xdg-open` stays attached to its window.
 */
internal const val RUNNING_FILE_MANAGERS = 4

/** One permit for each file manager [openInFileManager] may still start; see [RUNNING_FILE_MANAGERS]. */
private val fileManagerSlots = Semaphore(RUNNING_FILE_MANAGERS)

/**
 * Asks the platform to show [directory] and returns once [start] has started its file manager, all on the calling
 * thread, so a caller's [CommandJobs.runIfOpen] covers the whole request. Starting a process is safe on any thread;
 * 26.3's own opener, `SDL_OpenURL`, may only run on the main thread. The file manager is given the real folder: with a
 * game directory such as `alias/../instance`, captures go where `alias/..` leads, which dropping `alias/..` from the
 * name alone does not find. Right before the start, that folder is checked to still be a directory, so one already
 * replaced by a file starts nothing, since a file manager opens a file with its program. The check does not pin the
 * folder: one replaced after it, before the file manager looks the folder up itself, is not caught.
 *
 * Each start takes one of [slots] before it begins and holds it until the file manager exits, see [watch], so no
 * more file managers than [slots] has permits run at once. With none left a request starts nothing; it never waits
 * for one. The file manager's input is closed right after the start. One that started but cannot be watched, because
 * its input cannot be closed or the thread that watches it, or what that thread reads into, cannot be made, is ended
 * and waited for, through interrupts, before its slot is given back, so none runs outside [slots]; the failure is then
 * thrown, or for an [IOException] reaches [warn]. A folder that cannot be resolved or is no directory, a request with
 * no slot left, a file manager that cannot be started and one that fails only reach [warn].
 */
internal fun openInFileManager(
    directory: Path,
    os: FloydPlatform.OS = FloydPlatform.os,
    systemRoot: String? = System.getenv("SystemRoot"),
    warn: (String, Throwable?) -> Unit = { message, failure -> logger.warn(message, failure) },
    slots: Semaphore = fileManagerSlots,
    start: (ProcessBuilder) -> Process = ProcessBuilder::start,
) {
    try {
        val real = directory.toRealPath()
        if (!Files.isDirectory(real, LinkOption.NOFOLLOW_LINKS)) {
            warn("Gameplay capture did not open its folder: it is not a directory", null)
            return
        }
        if (!slots.tryAcquire()) {
            warn("Gameplay capture did not open its folder: the file managers it started earlier are still running", null)
            return
        }
        val process = try {
            start(fileManager(real, os, systemRoot))
        } catch (failure: Throwable) {
            slots.release()
            throw failure
        }
        try {
            process.outputStream.close()
            watch(process, slots, warn)
        } catch (failure: Throwable) {
            process.destroyForcibly()
            exitStatus(process)
            slots.release()
            throw failure
        }
    } catch (failure: IOException) {
        warn("Gameplay capture could not open its folder", failure)
    }
}

/** How much of a failed file manager's error output reaches the log. */
private const val REPORTED_ERROR_BYTES = 4096

/**
 * Watches [process], a file manager start holding one of [slots], on a daemon thread that gives the slot back once the
 * process has exited. It reads the error output to its end, keeping the first [REPORTED_ERROR_BYTES], so the start
 * never stalls on a full pipe, then waits for the exit; a status other than 0 reaches [warn] with that output. What the
 * thread reads into is made before it starts, so making it can fail only where [openInFileManager] ends the process,
 * and the thread makes nothing before the read that its catch covers. Reading that fails, even with an [Error], ends
 * neither the thread nor its wait: the failure reaches [warn] after the exit status. An interrupt does not end the
 * wait, which would lose that report and give the slot back while the process still runs: the thread waits on, and
 * sets its interrupt status again. Nothing waits for that thread: a start that is slow to exit holds neither
 * [CommandJobs.runIfOpen], client close nor JVM exit.
 */
private fun watch(process: Process, slots: Semaphore, warn: (String, Throwable?) -> Unit) {
    val errors = ByteArrayOutputStream()
    val buffer = ByteArray(1024)
    thread(isDaemon = true, name = "floydaddons-capture-file-manager") {
        val unread = try {
            process.errorStream.use { stream ->
                while (true) {
                    val read = stream.read(buffer)
                    if (read < 0) break
                    errors.write(buffer, 0, read.coerceAtMost(REPORTED_ERROR_BYTES - errors.size()))
                }
            }
            null
        } catch (failure: Throwable) {
            failure
        }
        val status = exitStatus(process)
        slots.release()
        val output = errors.toString(Charsets.UTF_8).trim().let { if (it.isEmpty()) "" else ": $it" }
        if (status != 0) warn("Gameplay capture's file manager exited with status $status$output", null)
        if (unread != null) warn("Gameplay capture could not read its file manager's error output", unread)
    }
}

/** Waits for [process] to exit and returns its status. An interrupt does not end the wait; it is set again after it. */
private fun exitStatus(process: Process): Int {
    var interrupted = false
    try {
        while (true) {
            try {
                return process.waitFor()
            } catch (interrupt: InterruptedException) {
                interrupted = true
            }
        }
    } finally {
        if (interrupted) Thread.currentThread().interrupt()
    }
}

/**
 * The file manager start that shows [folder] on [os], with its output discarded; the caller closes its input, so only
 * its error output, which [watch] reads, stays open. Programs are named by full path, except `xdg-open`, which
 * Linux distributions keep in different places; `PATH` lookup on Linux searches the working directory only when `PATH`
 * names it. `xdg-open` can hand its error output to a file manager it starts, which can outlive it: Java closes its end
 * of that pipe once `xdg-open` exits, and the file manager's next error line would then end it with `SIGPIPE`. So on
 * Linux the error output is discarded too, and a failure is reported by its status alone. Neither `xdg-open` nor
 * `/usr/bin/open` can be told to open folders only; [openInFileManager] checks for a directory before the start.
 */
internal fun fileManager(folder: Path, os: FloydPlatform.OS, systemRoot: String?): ProcessBuilder = when (os) {
    FloydPlatform.OS.WINDOWS -> windowsFileManager(folder.toString(), systemRoot)
    FloydPlatform.OS.MACOS -> ProcessBuilder("/usr/bin/open", folder.toUri().toString())
    FloydPlatform.OS.LINUX -> ProcessBuilder("xdg-open", folder.toUri().toString()).redirectError(DISCARD)
}.redirectOutput(DISCARD)

/** The environment variable that hands Windows PowerShell the folder to show; see [windowsFileManager]. */
internal const val FOLDER_VARIABLE = "FLOYD_CAPTURE_FOLDER"

/**
 * Shows [folder] on Windows without putting it on a command line. `rundll32 url.dll,FileProtocolHandler` would read
 * it in the ANSI code page, losing every character outside it, and would split it at commas. Windows PowerShell,
 * named by its full path under [systemRoot] so the working directory is never searched for it, reads [folder] from
 * [FOLDER_VARIABLE] instead, and `Invoke-Item` hands it unchanged, as UTF-16, to `ShellExecuteEx`, which opens the
 * folder in Explorer. Right before that, `Test-Path` checks again that a directory is there, and otherwise PowerShell
 * opens nothing and exits with status 1. Like [openInFileManager]'s, this is a check before the opening: `Test-Path`
 * and `Invoke-Item` are separate steps, so a folder replaced between them is not caught. Both are cmdlets, which run
 * in the ConstrainedLanguage mode an AppLocker or WDAC policy starts PowerShell in, where a .NET method such as
 * `Process.Start` may not be called. A [systemRoot] that is not a fully qualified folder throws.
 */
internal fun windowsFileManager(folder: String, systemRoot: String?): ProcessBuilder {
    val root = windowsRoot(systemRoot) ?: throw IOException("SystemRoot is not a fully qualified folder")
    return ProcessBuilder(
        "$root\\System32\\WindowsPowerShell\\v1.0\\powershell.exe",
        "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden",
        "-Command", "if (-not (Test-Path -LiteralPath \$env:$FOLDER_VARIABLE -PathType Container)) { exit 1 }; " +
            "Invoke-Item -LiteralPath \$env:$FOLDER_VARIABLE",
    ).apply { environment()[FOLDER_VARIABLE] = folder }
}

/** How a fully qualified Windows path begins: a drive and a separator, or the two separators before a UNC server. */
private val WINDOWS_ROOT = Regex("""[A-Za-z]:[\\/]|[\\/]{2}""")

/** A name in a Windows path: no character Windows refuses in one and no dot or space at its end, so not `.` or `..`. */
private val WINDOWS_NAME = Regex("""[^\\/<>:"|?*\x00-\x1F]*[^\\/<>:"|?*\x00-\x1F. ]""")

/**
 * [systemRoot], trimmed and without a trailing separator, when it is a fully qualified Windows folder such as
 * `C:\Windows` or `\\server\share\Windows`; null otherwise. Below an unset, blank or relative one, `.` among them,
 * powershell.exe would be looked for from the working directory or the current drive, and below one with a `.` or
 * `..` name, outside the folder it names.
 */
private fun windowsRoot(systemRoot: String?): String? {
    val root = systemRoot?.trim() ?: return null
    val start = WINDOWS_ROOT.matchAt(root, 0) ?: return null
    val names = root.substring(start.value.length).split('\\', '/').dropLastWhile(String::isEmpty)
    // A UNC path names a server and a share first.
    val required = if (start.value.length == 2) 2 else 0
    return root.trimEnd('\\', '/').takeIf { names.size >= required && names.all(WINDOWS_NAME::matches) }
}

/**
 * Capture commands work off the client thread: checking a capture inflates it, creating or showing a folder and
 * loading what recording needs read files, and asking the platform to show a folder can block. [jobs] tracks every
 * scan, so [GameplayCapture.shutdown] cancels the ones still running: a scan stops reading at its next file or
 * inflating step, and one that was cancelled, or overtaken by shutdown, delivers nothing; that is checked before its
 * result is handed to the client thread and again on it. A folder opening makes its platform call through
 * [CommandJobs.runIfOpen], so shutdown waits for one already under way and none is made once shutdown has begun.
 */
internal class CaptureScans(
    private val scope: CoroutineScope,
    private val io: CoroutineContext,
    private val client: CoroutineContext,
    private val jobs: CommandJobs = GameplayCapture.commands(),
    private val list: (Path, Int, BooleanSupplier) -> List<CaptureFiles.Entry> = CaptureFiles::list,
    private val openFolder: (Path) -> Unit = ::openInFileManager,
    private val load: (Path) -> Unit = GameplayCapture::initialize,
) {
    /** The load [initialize] started last; it is not started again while it runs. Used on the client thread only. */
    private var loading: Job? = null

    /**
     * Loads what recording needs for captures in [directory], see [GameplayCapture.initialize], on [io], so the client
     * thread never reads the allow-list or lists the folder. Recording is refused until a load succeeds. A load that
     * fails gives [chat] fixed text and the local log its error, and the next call loads again.
     */
    fun initialize(directory: Path, chat: (String) -> Unit): Job =
        loading?.takeIf { it.isActive } ?: scope.launch(io) {
            runCatching { load(directory) }.onFailure { failure ->
                logger.warn("Gameplay capture could not load what recording needs", failure)
                chat("Gameplay Capture could not start. Details are in the game log; switch it off and on to try again.")
            }
        }.also { loading = it }

    /**
     * Reads up to [limit] complete captures in [directory], newest first, then on the client thread runs [action] with
     * them, or gives [chat] fixed text when the folder cannot be read. Null, reading nothing, once shutdown has begun.
     */
    fun launch(directory: Path, limit: Int, chat: (String) -> Unit, action: (List<CaptureFiles.Entry>) -> Unit): Job? {
        val job = scope.launch(io, CoroutineStart.LAZY) {
            val problems = ArrayList<String>(1)
            val stopped = BooleanSupplier { !isActive || jobs.closed() }
            val captures = readCaptures(directory, problems::add) { list(it, limit, stopped) }
            if (stopped.asBoolean) return@launch
            withContext(client) {
                if (!isActive || jobs.closed()) return@withContext
                problems.forEach(chat)
                captures?.let(action)
            }
        }
        val cancel = Runnable { job.cancel() }
        if (!jobs.admit(cancel)) {
            job.cancel()
            return null
        }
        job.invokeOnCompletion { jobs.finished(cancel) }
        job.start()
        return job
    }

    /**
     * Creates [directory] and asks the platform to show it, both on [io], since either can block; [chat] gets fixed
     * text when the folder cannot be created. Once shutdown has begun the folder is neither created nor shown. The
     * request is made through [CommandJobs.runIfOpen], so it is dropped once shutdown has begun, even when it was
     * still waiting for a worker, and shutdown waits for it while it is being made. The job ends once the request was
     * made or dropped.
     */
    fun open(directory: Path, chat: (String) -> Unit): Job = scope.launch(io) {
        if (!jobs.closed() && createCapturesFolder(directory, chat)) jobs.runIfOpen { openFolder(directory) }
    }
}

private fun folderProblem(verb: String, failure: Throwable, chat: (String) -> Unit) {
    logger.warn("Gameplay capture could not {} its folder", verb, failure)
    chat("Could not $verb the captures folder. Details are in the game log.")
}

/** Only the file name is shown, never the full path with the account's home folder; a click runs [OPEN_FOLDER_COMMAND]. */
private fun fileLink(file: Path): MutableComponent = Component.literal(file.fileName.toString()).withStyle { style ->
    style.withUnderlined(true).withColor(ChatFormatting.AQUA)
        .withClickEvent(ClickEvent.RunCommand(OPEN_FOLDER_COMMAND))
        .withHoverEvent(HoverEvent.ShowText(Component.literal("Open the captures folder")))
}

internal fun formatSize(bytes: Long): String =
    if (bytes < 1024 * 1024) String.format(Locale.ROOT, "%.0f KB", bytes / 1024.0)
    else String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0))

/**
 * Read-only local gameplay capture. The toggle key starts or stops a recording and the bookmark key marks a moment;
 * finished captures stay in the local captures folder until the player shares them. Recording never sends anything,
 * presses keys or changes the game, and never stores chat, names, UUIDs, server addresses, scoreboard, coins, custom
 * item names or lore, or menu text.
 */
object FloydGameplayCapture : Module(
    name = "Gameplay Capture",
    key = null,
    category = Category.MISC,
    description = "Records your movement, camera, inputs and nearby blocks to a private local file. " +
        "Never records chat, names, UUIDs, server addresses, scoreboard, coins or item lore, and never sends anything.",
) {
    private const val LISTED_CAPTURES = 5
    private const val BADGE_HEIGHT = 13
    private const val BADGE_BACKGROUND = 0x90000000.toInt()
    private const val DOT_ON = 0xFFFF3B30.toInt()
    private const val DOT_OFF = 0xFF7A1D18.toInt()
    private const val TEXT = 0xFFFFFFFF.toInt()

    private val showBadge by BooleanSetting(
        "REC Badge",
        true,
        desc = "Shows REC with the elapsed time and file size while a capture is recording.",
    )

    private val badgeHud by HUD(
        "Capture Badge",
        "Shows REC with the elapsed time and file size while a capture is recording.",
        false,
        8,
        8,
        2f,
    ) { example -> drawBadge(example) }

    private val toggleKey by KeybindSetting(
        "Toggle Recording",
        InputConstants.KEY_F9,
        desc = "Starts or stops a capture.",
    ).onPress(repeat = false) { if (enabled) toggleRecording() }

    private val bookmarkKey by KeybindSetting(
        "Drop Bookmark",
        InputConstants.KEY_F10,
        desc = "Marks the current moment in the running capture.",
    ).onPress(repeat = false) { if (enabled) dropBookmark() }

    private val openFolder by ActionSetting(
        "Open Captures Folder",
        "Opens the folder that holds your finished captures, ready to share.",
    ) { openCapturesFolder() }

    // Built on first use: ModuleCatalog constructs every module object, including where no Minecraft client exists.
    private val messages by lazy { CaptureMessages(mc, GameplayCapture.commands()) { mc.gui.chat.addClientSystemMessage(it) } }
    private val listener by lazy { CaptureChat(::say) }
    private val scans by lazy { CaptureScans(FloydAddonsMod.scope, Dispatchers.IO, mc.asCoroutineDispatcher()) }

    private var shownSecond = -1L
    private var shownStep = -1L
    private var badgeLabel = ""
    private var checkedInvitation = false

    init {
        HudSizeRegistry.register("Capture Badge") { badgeSize(badgeLabel.ifEmpty { badgeText(0L, 0L) }) }
    }

    /**
     * Starts loading the allow-lists and existing capture names off the client thread when the module is switched on,
     * so neither switching it on nor F9 reads files; recording is refused until they are loaded.
     */
    override fun onEnable() {
        scans.initialize(capturesDirectory(), ::fail)
        super.onEnable()
    }

    override fun onDisable() {
        GameplayCapture.stop(USER_STOP)
        super.onDisable()
    }

    private fun say(message: Component) = messages.say(modComponent(message))

    private fun say(message: String) = say(Component.literal(message))

    private fun fail(message: String) = say("§c$message")

    fun capturesDirectory(): Path = CaptureFiles.directory(mc.gameDirectory.toPath())


    internal fun offerOptIn() {
        if (checkedInvitation) return
        checkedInvitation = true
        if (!enabled && markCaptureInvitationSeen(FloydAddonsMod.configFile.toPath())) say(captureInvitation())
    }

    internal fun enableFromCommand() {
        if (!enabled) {
            toggle(notify = false)
            ModuleManager.saveConfigurations()
        }
        say("Local Gameplay Capture is enabled. Press ${keyName(toggleKey)} to start or stop a recording. " +
            "Files are saved in $CAPTURES_LABEL in your Minecraft instance. Nothing is uploaded.")
    }

    internal fun state() = mapOf(
        "enabled" to enabled,
        "recording" to GameplayCapture.recording(),
        "file" to GameplayCapture.activeFile()?.fileName?.toString(),
        "compressedBytes" to GameplayCapture.compressedBytes(),
    )
    fun toggleRecording() {
        if (GameplayCapture.stop(USER_STOP)) return
        if (!GameplayCapture.ready()) {
            // Still loading, or the last load failed: load again, unless a load is still running.
            scans.initialize(capturesDirectory(), ::fail)
            say("§7Gameplay Capture is still loading. Press ${keyName(toggleKey)} again in a moment.")
            return
        }
        val recorderVersion = "${Branding.VERSION}+${SharedConstants.getCurrentVersion().id()}"
        val file = GameplayCapture.start(mc, capturesDirectory(), recorderVersion, listener) ?: return
        say("Recording ${file.fileName}. Press ${keyName(toggleKey)} to stop, ${keyName(bookmarkKey)} to bookmark.")
    }

    fun dropBookmark() {
        val index = GameplayCapture.bookmark(mc)
        if (index == 0) say("§7Not recording. Press ${keyName(toggleKey)} to start a capture.")
        else say("Bookmark $index at ${clock(GameplayCapture.elapsedNanos())}")
    }

    /** `/floyd capture toggle`: the module must be on, so the keys and the command share one switch. */
    fun toggleFromCommand() {
        if (requireEnabled()) toggleRecording()
    }

    fun bookmarkFromCommand() {
        if (requireEnabled()) dropBookmark()
    }

    fun status() {
        val active = GameplayCapture.activeFile()
        if (active != null) {
            say(Component.literal("Recording ${clock(GameplayCapture.elapsedNanos())}, " +
                "${formatSize(GameplayCapture.compressedBytes())}: ").append(fileLink(active)))
            return
        }
        val hint = if (enabled) "Press ${keyName(toggleKey)} or run /floyd capture toggle to start."
        else "Enable $name in the Misc category to start."
        say("Not recording. $hint")
        withCaptures(limit = 1) { captures -> captures.firstOrNull()?.let { say(latestLine(it)) } }
    }

    fun listCaptures() = withCaptures { captures ->
        if (captures.isEmpty()) {
            say("No captures yet. They are saved in $CAPTURES_LABEL.")
            return@withCaptures
        }
        say("Captures in $CAPTURES_LABEL (newest first, ${captures.size} total):")
        for (capture in captures.take(LISTED_CAPTURES)) {
            say(Component.literal(" - ").append(fileLink(capture.file())).append(Component.literal(" (${formatSize(capture.bytes())})")))
        }
    }

    /**
     * `/floyd capture export`: finishes a running capture (its saved message links the file) or links the latest
     * finished capture and opens the captures folder so it can be shared.
     */
    fun exportLatest() {
        if (GameplayCapture.stop(USER_STOP)) {
            say("Finishing the current capture; it is linked here once saved.")
            return
        }
        val none = "No finished captures yet. Press ${keyName(toggleKey)} to record one."
        withCaptures(limit = 1) { captures ->
            val latest = captures.firstOrNull()
            if (latest == null) say(none)
            else {
                say(latestLine(latest))
                openCapturesFolder()
            }
        }
    }

    /** The folder is created and shown off the client thread, and never once client close has begun; see [CaptureScans.open]. */
    fun openCapturesFolder() {
        scans.open(capturesDirectory(), ::fail)
    }

    private fun requireEnabled(): Boolean {
        if (!enabled) fail("Enable $name in the Misc category first.")
        return enabled
    }

    /**
     * Checking that a capture is complete inflates it, so up to [limit] captures are read off the client thread and
     * [action] runs back on it; client close cancels a scan still running, and it then reports nothing. The recording
     * in progress is still a partial file, so it is never among them.
     */
    private fun withCaptures(limit: Int = Int.MAX_VALUE, action: (List<CaptureFiles.Entry>) -> Unit) {
        scans.launch(capturesDirectory(), limit, ::fail, action)
    }

    private fun latestLine(capture: CaptureFiles.Entry): MutableComponent =
        Component.literal("Latest capture (${formatSize(capture.bytes())}): ").append(fileLink(capture.file()))

    private fun keyName(key: InputConstants.Key): String = key.displayName.string

    private fun GuiGraphics.drawBadge(example: Boolean): Pair<Int, Int> {
        if (!showBadge) return 0 to 0
        val elapsed = GameplayCapture.elapsedNanos()
        val label = when {
            elapsed >= 0 -> {
                val second = elapsed / 1_000_000_000L
                val bytes = GameplayCapture.compressedBytes()
                val step = bytes / (64 * 1024)
                if (second != shownSecond || step != shownStep) {
                    shownSecond = second
                    shownStep = step
                    badgeLabel = badgeText(elapsed, bytes)
                }
                badgeLabel
            }
            example -> badgeText(0L, 0L)
            else -> return 0 to 0
        }
        val (width, height) = badgeSize(label)
        fill(0, 0, width, height, BADGE_BACKGROUND)
        val dotOn = elapsed < 0 || ((elapsed / 1_000_000_000L) and 1L) == 0L
        fill(4, 4, 9, 9, if (dotOn) DOT_ON else DOT_OFF)
        drawString(mc.font, label, 13, 3, TEXT, true)
        return width to height
    }

    private fun badgeSize(label: String): Pair<Int, Int> = (14 + mc.font.width(label) + 4) to BADGE_HEIGHT

    private fun badgeText(elapsedNanos: Long, bytes: Long): String = "REC ${clock(elapsedNanos)}  ${formatSize(bytes)}"

    internal fun clock(nanos: Long): String {
        val seconds = nanos.coerceAtLeast(0L) / 1_000_000_000L
        return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60)
    }
}

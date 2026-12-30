package gg.floyd.features.impl.misc

import gg.floyd.capture.CommandJobs
import gg.floyd.capture.GameplayCapture
import gg.floyd.capture.archive.CaptureFiles
import gg.floyd.capture.archive.TestArchives
import gg.floyd.utils.FloydPlatform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.io.TempDir
import org.objectweb.asm.ClassReader
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.MethodInsnNode
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CancellationException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import java.util.function.BooleanSupplier
import kotlin.concurrent.thread
import kotlin.coroutines.CoroutineContext
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Capture commands scan the captures folder and open it off the client thread. Once the client closes, or a scan is
 * cancelled, the command must not report back: no chat line may be inserted and no folder opened afterwards, and close
 * waits for a chat line or folder opening already under way.
 */
class CaptureScansTest {
    @TempDir
    lateinit var game: Path

    private val scope = CoroutineScope(SupervisorJob())

    /** Stands in for the client thread: what is handed to it runs on the test thread, when the test runs it. */
    private val clientTasks = LinkedBlockingQueue<Runnable>()
    private val client = Executor { clientTasks.add(it) }.asCoroutineDispatcher()

    /** Listings and chat lines that reached the client thread, and the threads they reached. */
    private val delivered = CopyOnWriteArrayList<Any>()
    private val deliveredOn = CopyOnWriteArrayList<Thread>()
    private val scanning = CountDownLatch(1)
    private val release = CountDownLatch(1)

    /** The real folder scan, held at its start until [release]. */
    private val pausedList: (Path, Int, BooleanSupplier) -> List<CaptureFiles.Entry> = { directory, limit, cancelled ->
        scanning.countDown()
        check(release.await(10, TimeUnit.SECONDS)) { "the paused scan was never released" }
        CaptureFiles.list(directory, limit, cancelled)
    }

    /** Folders the platform was asked to open, and what happened, in order, across the client and closing threads. */
    private val opened = CopyOnWriteArrayList<Path>()
    private val events = CopyOnWriteArrayList<String>()

    /** A busy I/O worker: a folder opening handed to it waits there until [freeWorker]. */
    private val workerHeld = CountDownLatch(1)
    private val freeWorker = CountDownLatch(1)
    private val heldIo = Executor { task ->
        thread(name = "held-io") {
            workerHeld.countDown()
            freeWorker.await(10, TimeUnit.SECONDS)
            task.run()
        }
    }.asCoroutineDispatcher()

    @AfterTest
    fun stopScans() {
        release.countDown()
        freeWorker.countDown()
        fileManagers.forEach { it.exit.countDown() }
        scope.cancel()
    }

    private fun folderWithOneCapture(): Path {
        val folder = Files.createDirectories(CaptureFiles.directory(game))
        Files.write(folder.resolve(CaptureFiles.fileName(Instant.parse("2026-12-10T12:00:00Z"), UUID.randomUUID())), TestArchives.finished(0))
        return folder
    }

    private fun scans(
        jobs: CommandJobs = GameplayCapture.commands(),
        list: (Path, Int, BooleanSupplier) -> List<CaptureFiles.Entry> = CaptureFiles::list,
        io: CoroutineContext = Dispatchers.IO,
        openFolder: (Path) -> Unit = { opened.add(it) },
        load: (Path) -> Unit = { error("nothing here switches the module on") },
    ) = CaptureScans(scope, io, client, jobs, list, openFolder, load)

    private fun CaptureScans.report(folder: Path): Job? = launch(folder, Int.MAX_VALUE, { deliver(it) }) { deliver(it) }

    /** Chat about the captures folder from folder openings, which none of the opening tests expects. */
    private val folderChat = CopyOnWriteArrayList<String>()

    private fun CaptureScans.open(folder: Path): Job = open(folder, folderChat::add)

    /** Chat lines that were actually inserted into the chat, as opposed to callbacks that merely ran. */
    private val inserted = CopyOnWriteArrayList<String>()

    private fun messages(jobs: CommandJobs) = CaptureMessages(Executor { clientTasks.add(it) }, jobs) { inserted += it.string }

    /**
     * The client thread inserting the chat line "in flight": it has passed close's check and stays inside the insertion
     * until [finish]. Lines said later queue behind it on the same thread; every insertion is recorded in [events].
     */
    private inner class InsertionInFlight(jobs: CommandJobs) {
        private val clientThread = Executors.newSingleThreadExecutor()
        private val inserting = CountDownLatch(1)
        private val finishing = CountDownLatch(1)
        val chat = CaptureMessages(clientThread, jobs) {
            if (inserting.count > 0) {
                inserting.countDown()
                check(finishing.await(10, TimeUnit.SECONDS)) { "the insertion was never finished" }
            }
            events += "inserted ${it.string}"
        }

        init {
            chat.say("in flight")
            assertTrue(inserting.await(10, TimeUnit.SECONDS), "the client thread starts inserting the line")
        }

        /** Lets the insertion finish, then runs every line queued behind it. */
        fun finish() {
            finishing.countDown()
            clientThread.shutdown()
            assertTrue(clientThread.awaitTermination(10, TimeUnit.SECONDS))
        }
    }

    /**
     * Runs [close] on a second thread, recording in [events] when it returns, and returns that thread once close has
     * begun and is either waiting or done. A close that does not wait has returned by then.
     */
    private fun closeOnSecondThread(jobs: CommandJobs, close: () -> Unit): Thread {
        val closer = thread(name = "client-close") {
            close()
            events += "shutdown returned"
        }
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!jobs.closed() || (closer.isAlive && closer.state != Thread.State.WAITING)) {
            assertTrue(System.nanoTime() < deadline, "close never began")
            Thread.sleep(1)
        }
        closer.join(100)
        return closer
    }

    private fun awaitDone(job: Job) = runBlocking { withTimeout(10_000) { job.join() } }

    private fun deliver(result: Any) {
        delivered += result
        deliveredOn += Thread.currentThread()
    }

    /** Runs client-thread work until every one of [jobs] is over and nothing is left to run. */
    private fun runClientUntilDone(vararg jobs: Job) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (jobs.any { !it.isCompleted }) {
            assertTrue(System.nanoTime() < deadline, "a scan never finished")
            clientTasks.poll(10, TimeUnit.MILLISECONDS)?.run()
        }
        while (true) (clientTasks.poll() ?: break).run()
    }

    /**
     * A folder that cannot be read and a folder with a capture: each scan has already delivered its result on the
     * client thread, which queued its chat line as a second client task that has not run yet. Returns how many lines
     * are queued; chat goes through [messages] guarded by the same flag shutdown sets.
     */
    private fun chatQueuedByFinishedScans(readable: Path, jobs: CommandJobs = GameplayCapture.commands()): Int {
        val chat = messages(jobs)
        val unreadable = Files.writeString(game.resolve("not-a-folder"), "a file where the folder belongs")
        val scansToRun = listOf(
            scans(jobs).launch(unreadable, Int.MAX_VALUE, chat::say) { chat.say("unexpected listing") },
            scans(jobs).launch(readable, Int.MAX_VALUE, chat::say) { chat.say("Captures: ${it.size}") },
        ).map { assertNotNull(it) }
        // Each scan queues one hand-off to the client thread; running it queues the chat line. Both hand-offs are
        // waiting before either runs, so a chat line queued by the first is never mistaken for the second hand-off.
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (clientTasks.size < scansToRun.size) {
            assertTrue(System.nanoTime() < deadline, "a finished scan hands over to the client thread")
            Thread.sleep(5)
        }
        repeat(scansToRun.size) { clientTasks.poll()!!.run() }
        return clientTasks.size
    }

    /** What the shutdown test stops: with the client open, the same two lines are inserted. */
    @Test
    fun `chat from finished scans is inserted while the client is open`() {
        val jobs = CommandJobs()
        assertEquals(2, chatQueuedByFinishedScans(folderWithOneCapture(), jobs))
        runClientUntilDone()

        assertEquals(setOf("Could not read the captures folder. Details are in the game log.", "Captures: 1"), inserted.toSet())
        assertEquals(2, inserted.size)
    }

    /** What the other tests stop: an undisturbed scan reports its listing on the client thread. */
    @Test
    fun `a scan reports its listing on the client thread`() {
        val folder = folderWithOneCapture()
        val job = assertNotNull(scans(CommandJobs()).report(folder))
        runClientUntilDone(job)

        val listing = CaptureFiles.list(folder)
        assertEquals(1, listing.size)
        assertEquals(listOf<Any>(listing), delivered.toList())
        assertEquals(listOf(Thread.currentThread()), deliveredOn.toList())
    }

    /**
     * Client close while one scan is still reading the folder, another has its listing waiting for the client thread,
     * two chat lines wait for the client thread, one chat line is being inserted and a folder opening waits for a busy
     * worker: shutdown returns only once that insertion is done, and nothing reports, inserts or opens afterwards.
     */
    @Test
    fun `commands in flight at client close never reach the player after it`() {
        val folder = folderWithOneCapture()
        val waiting = assertNotNull(scans().report(folder))
        val handOff = assertNotNull(clientTasks.poll(10, TimeUnit.SECONDS), "the finished scan hands its listing to the client thread")
        val reading = assertNotNull(scans(list = pausedList).report(folder))
        assertTrue(scanning.await(10, TimeUnit.SECONDS))
        val queued = chatQueuedByFinishedScans(folder)
        val opening = scans(io = heldIo).open(folder)
        assertTrue(workerHeld.await(10, TimeUnit.SECONDS))
        val insertion = InsertionInFlight(GameplayCapture.commands())

        val closer = closeOnSecondThread(GameplayCapture.commands()) { GameplayCapture.shutdown("client_close") }
        assertTrue(closer.isAlive, "shutdown returned while a chat line was still being inserted")
        insertion.chat.say("queued after close began")
        insertion.finish()
        closer.join(10_000)
        assertEquals(listOf("inserted in flight", "shutdown returned"), events.toList())
        assertEquals(2, queued)
        assertEquals(queued, clientTasks.size, "each finished scan's chat line is still waiting for the client thread")
        freeWorker.countDown()
        awaitDone(opening)
        release.countDown()
        handOff.run()
        runClientUntilDone(waiting, reading)

        assertEquals(emptyList(), delivered.toList())
        assertEquals(emptyList(), inserted.toList(), "no chat line may be inserted after client close")
        assertEquals(emptyList(), opened.toList(), "no folder may be opened after client close")
        assertTrue(waiting.isCancelled && reading.isCancelled)
        var listed = false
        assertNull(scans(list = { _, _, _ -> listed = true; emptyList() }).report(folder))
        assertFalse(listed)
        awaitDone(scans().open(folder))
        assertEquals(emptyList(), opened.toList())
    }

    /** What the close tests stop: with the client open, a folder opening asks the platform exactly once. */
    @Test
    fun `a folder opening asks the platform once while the client is open`() {
        val folder = folderWithOneCapture()
        awaitDone(scans(CommandJobs()).open(folder))

        assertEquals(listOf(folder), opened.toList())
    }

    /**
     * The client thread has passed close's check and is inserting a chat line when close begins on another thread:
     * close returns only after that insertion, and no line, queued behind it or delivered elsewhere, is inserted later.
     */
    @Test
    fun `close waits for a chat line being inserted and inserts none after it begins`() {
        val jobs = CommandJobs()
        val insertion = InsertionInFlight(jobs)

        val closer = closeOnSecondThread(jobs, jobs::close)
        assertTrue(closer.isAlive, "close returned while a chat line was still being inserted")
        insertion.chat.say("queued after close began")
        val elsewhere = thread { jobs.runIfOpen { events += "delivered elsewhere after close began" } }
        insertion.finish()
        closer.join(10_000)
        elsewhere.join(10_000)

        assertEquals(listOf("inserted in flight", "shutdown returned"), events.toList())
    }

    /**
     * Three admitted commands whose cancellations throw [failure] of their number, closed while a chat line is being
     * inserted: close must still run every cancellation and wait for the insertion before it returns or throws.
     * Returns what close threw and the failures in the order the cancellations threw them.
     */
    private fun closeWithThrowingCancellations(failure: (Int) -> Throwable): Pair<Throwable, List<Throwable>> {
        val jobs = CommandJobs()
        val failures = CopyOnWriteArrayList<Throwable>()
        repeat(3) { n -> assertTrue(jobs.admit { throw failure(n).also { failures += it } }) }
        val insertion = InsertionInFlight(jobs)
        val thrown = AtomicReference<Throwable>()

        val closer = closeOnSecondThread(jobs) { thrown.set(runCatching(jobs::close).exceptionOrNull()) }
        assertTrue(closer.isAlive, "close returned while a chat line was still being inserted")
        insertion.finish()
        closer.join(10_000)

        assertEquals(listOf("inserted in flight", "shutdown returned"), events.toList())
        assertEquals(3, failures.size, "a cancellation that threw stopped the others")
        return assertNotNull(thrown.get(), "close hid the cancellations' failure") to failures.toList()
    }

    /** Each cancellation throws its own exception: close throws the first, with the other two suppressed in it. */
    @Test
    fun `close cancels every command and waits for a chat line being inserted even when a cancellation throws`() {
        val (thrown, failures) = closeWithThrowingCancellations { IllegalStateException("cancellation $it failed") }

        assertSame(failures[0], thrown)
        assertEquals(failures.drop(1), thrown.suppressed.toList())
    }

    /** One exception thrown by every cancellation: suppressing it in itself would throw and skip the cancellations left. */
    @Test
    fun `close runs every cancellation when they all throw the same exception`() {
        val failure = IllegalStateException("cancellation failed")
        val (thrown, _) = closeWithThrowingCancellations { failure }

        assertSame(failure, thrown)
        assertEquals(emptyList(), thrown.suppressed.toList())
    }

    /** Errors, not only exceptions: each cancellation throws its own, and close throws the first with the others in it. */
    @Test
    fun `close runs every cancellation when they throw errors`() {
        val (thrown, failures) = closeWithThrowingCancellations { AssertionError("cancellation $it failed") }

        assertSame(failures[0], thrown)
        assertEquals(failures.drop(1), thrown.suppressed.toList())
    }

    @Test
    fun `close runs every cancellation when they all throw the same error`() {
        val failure = AssertionError("cancellation failed")
        val (thrown, _) = closeWithThrowingCancellations { failure }

        assertSame(failure, thrown)
        assertEquals(emptyList(), thrown.suppressed.toList())
    }

    /** Runs [block] on another thread and returns its result; fails if [what] is still waiting after 10 seconds. */
    private fun <T> promptly(what: String, block: () -> T): T {
        val result = AtomicReference<Result<T>>()
        val worker = thread(name = "admission") { result.set(runCatching(block)) }
        worker.join(10_000)
        assertFalse(worker.isAlive, "$what waited for a close")
        return result.get().getOrThrow()
    }

    /**
     * Close begins on a first thread, whose first of three cancellations is still running, while a chat line is being
     * inserted, and a second close overlaps it. The second close returns only once all three cancellations have run
     * and the insertion is done; the cancellations finish first unless [insertionFirst]. Meanwhile neither close holds
     * what admission needs: commands and deliveries are refused at once, and a command reports finishing at once.
     */
    private fun overlappingClose(insertionFirst: Boolean) {
        val jobs = CommandJobs()
        val cancelling = CountDownLatch(1)
        val finishCancelling = CountDownLatch(1)
        val cancellations = AtomicInteger()
        repeat(3) {
            assertTrue(jobs.admit {
                val n = cancellations.incrementAndGet()
                if (n == 1) {
                    cancelling.countDown()
                    check(finishCancelling.await(10, TimeUnit.SECONDS)) { "the first cancellation was never finished" }
                }
                events += "cancellation $n ran"
            })
        }
        val insertion = InsertionInFlight(jobs)
        val first = thread(name = "first-close") { jobs.close() }
        assertTrue(cancelling.await(10, TimeUnit.SECONDS), "the first close never began cancelling")
        assertFalse(promptly("a delivery") { jobs.runIfOpen { events += "delivered after close began" } })

        val second = closeOnSecondThread(jobs, jobs::close)
        assertTrue(second.isAlive, "the second close returned while the first cancellation was still running")
        assertFalse(promptly("admission") { jobs.admit { events += "cancelled a command admitted after close began" } })
        promptly("a command finishing") { jobs.finished {} }
        if (insertionFirst) {
            insertion.finish()
            second.join(200)
            assertTrue(second.isAlive, "the second close returned before every cancellation had run")
            finishCancelling.countDown()
        } else {
            finishCancelling.countDown()
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while ("cancellation 3 ran" !in events) {
                assertTrue(System.nanoTime() < deadline, "the cancellations never finished")
                Thread.sleep(1)
            }
            second.join(200)
            assertTrue(second.isAlive, "the second close returned while a chat line was still being inserted")
            insertion.finish()
        }
        second.join(10_000)
        first.join(10_000)

        val cancelled = listOf("cancellation 1 ran", "cancellation 2 ran", "cancellation 3 ran")
        val inserted = listOf("inserted in flight")
        assertEquals((if (insertionFirst) inserted + cancelled else cancelled + inserted) + "shutdown returned", events.toList())
        assertFalse(first.isAlive || second.isAlive)
    }

    @Test
    fun `a close overlapping another returns only after every cancellation that one runs`() = overlappingClose(insertionFirst = true)

    @Test
    fun `a close overlapping another waits for a chat line being inserted after the cancellations`() =
        overlappingClose(insertionFirst = false)

    /**
     * Close is running the first of three cancellations, which calls close again on its own thread, while a chat line is
     * being inserted, and a close on another thread overlaps it. The close on the cancelling thread is refused at once:
     * it could wait neither for the cancellation it is running nor for those after it. The close on the other thread
     * returns only once all three cancellations have run and the insertion is done, as the first close does.
     */
    @Test
    fun `close called from its own cancellation is refused while one on another thread waits for every cancellation`() {
        val jobs = CommandJobs()
        val cancelling = CountDownLatch(1)
        val finishCancelling = CountDownLatch(1)
        val cancellations = AtomicInteger()
        repeat(3) {
            assertTrue(jobs.admit {
                val n = cancellations.incrementAndGet()
                if (n == 1) {
                    val refused = runCatching(jobs::close).exceptionOrNull()
                    events += "close on the cancelling thread " + (refused?.let { "threw ${it.javaClass.simpleName}" } ?: "returned")
                    cancelling.countDown()
                    check(finishCancelling.await(10, TimeUnit.SECONDS)) { "the first cancellation was never finished" }
                }
                events += "cancellation $n ran"
            })
        }
        val insertion = InsertionInFlight(jobs)
        val first = thread(name = "first-close") {
            jobs.close()
            events += "first close returned"
        }
        assertTrue(cancelling.await(10, TimeUnit.SECONDS), "the close on the cancelling thread never came back")

        val second = closeOnSecondThread(jobs, jobs::close)
        assertTrue(second.isAlive, "the close on another thread returned while the first cancellation was still running")
        finishCancelling.countDown()
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while ("cancellation 3 ran" !in events) {
            assertTrue(System.nanoTime() < deadline, "the cancellations never finished")
            Thread.sleep(1)
        }
        second.join(200)
        assertTrue(first.isAlive && second.isAlive, "a close returned while a chat line was still being inserted")
        insertion.finish()
        first.join(10_000)
        second.join(10_000)

        val cancelled = listOf("cancellation 1 ran", "cancellation 2 ran", "cancellation 3 ran")
        val refused = "close on the cancelling thread threw IllegalStateException"
        assertEquals(listOf(refused) + cancelled + "inserted in flight", events.take(5))
        assertEquals(setOf("first close returned", "shutdown returned"), events.drop(5).toSet())
        assertEquals(7, events.size)
    }

    /**
     * A delivery that calls close on its own thread: close is refused at once rather than waiting for the delivery it
     * is called from, which would never end. The client stays open until a close outside any delivery.
     */
    @Test
    fun `close called from a delivery on its own thread is refused`() {
        val jobs = CommandJobs()
        val thrown = AtomicReference<Throwable>()
        val delivering = thread(name = "delivery", isDaemon = true) {
            jobs.runIfOpen { thrown.set(runCatching(jobs::close).exceptionOrNull()) }
        }
        delivering.join(10_000)

        assertFalse(delivering.isAlive, "close waited for the delivery it was called from")
        assertIs<IllegalStateException>(thrown.get())
        assertFalse(jobs.closed(), "a refused close closed the client")
        assertTrue(jobs.runIfOpen {})
        jobs.close()
        assertFalse(jobs.runIfOpen { error("delivered after close") })
    }

    /**
     * A folder opening handed to a worker that is still busy when close runs, like a request queued on a held I/O pool:
     * once the worker is free, the platform is asked nothing.
     */
    @Test
    fun `a folder opening held on its worker across close asks the platform nothing`() {
        val folder = folderWithOneCapture()
        val jobs = CommandJobs()
        val opening = scans(jobs, io = heldIo).open(folder)
        assertTrue(workerHeld.await(10, TimeUnit.SECONDS))

        jobs.close()
        freeWorker.countDown()
        awaitDone(opening)

        assertEquals(emptyList(), opened.toList())
    }

    /**
     * A file manager started by the opener; it must not be left holding an open pipe. It exits with [status] after
     * writing [errors] to its error output.
     */
    private class StartedProcess(private val status: Int = 0, errors: ByteArray = ByteArray(0)) : Process() {
        @Volatile
        var inputClosed = false

        private val errorOutput = ByteArrayInputStream(errors)

        /** Whether its error output was read to the end, as a real pipe must be for the process to finish writing it. */
        val errorsRead get() = errorOutput.available() == 0

        override fun getOutputStream(): OutputStream = object : OutputStream() {
            override fun write(b: Int) = Unit

            override fun close() {
                inputClosed = true
            }
        }

        override fun getInputStream(): InputStream = InputStream.nullInputStream()

        override fun getErrorStream(): InputStream = errorOutput

        override fun waitFor() = status

        override fun exitValue() = status

        override fun destroy() = Unit
    }

    /** Every [RunningProcess] a test started; each is ended after the test. */
    private val fileManagers = CopyOnWriteArrayList<RunningProcess>()

    /**
     * A file manager that keeps running until [exit], like `xdg-open` attached to the window it opened, then exits with
     * [status]; its error output is [errors] and its input [input]. Ending it counts [ended] down and, unless it is
     * [slowToEnd], makes it exit at once. Each wait for it, which an interrupt ends as it ends a real one, is recorded
     * in [waits] by its thread.
     */
    private class RunningProcess(
        private val status: Int = 0,
        private val errors: InputStream = InputStream.nullInputStream(),
        private val input: OutputStream = OutputStream.nullOutputStream(),
        private val slowToEnd: Boolean = false,
    ) : Process() {
        val exit = CountDownLatch(1)
        val ended = CountDownLatch(1)
        val waits = LinkedBlockingQueue<Thread>()

        override fun getOutputStream(): OutputStream = input

        override fun getInputStream(): InputStream = InputStream.nullInputStream()

        override fun getErrorStream(): InputStream = errors

        override fun waitFor(): Int {
            waits += Thread.currentThread()
            exit.await()
            return status
        }

        override fun exitValue() = if (exit.count == 0L) status else throw IllegalThreadStateException("still running")

        override fun destroy() {
            ended.countDown()
            if (!slowToEnd) exit.countDown()
        }
    }

    /** [builder] shows [real], the folder as the file system resolves it, on this platform. */
    private fun assertShows(real: Path, builder: ProcessBuilder) = when (FloydPlatform.os) {
        FloydPlatform.OS.WINDOWS -> assertEquals(real.toString(), builder.environment()[FOLDER_VARIABLE])
        FloydPlatform.OS.MACOS -> assertEquals(listOf("/usr/bin/open", real.toUri().toString()), builder.command())
        FloydPlatform.OS.LINUX -> assertEquals(listOf("xdg-open", real.toUri().toString()), builder.command())
    }

    /**
     * A folder opening starts the platform's file manager itself, on the worker inside the gate, and leaves no pipe
     * open. A file manager that cannot be started fails nothing, and a folder that is gone starts none.
     */
    @Test
    fun `a folder opening starts the platform file manager on its worker`() {
        val folder = folderWithOneCapture()
        val started = CopyOnWriteArrayList<ProcessBuilder>()
        val startedOn = CopyOnWriteArrayList<Thread>()
        val process = StartedProcess()
        awaitDone(scans(CommandJobs(), openFolder = { directory ->
            openInFileManager(directory) { builder ->
                started += builder
                startedOn += Thread.currentThread()
                process
            }
        }).open(folder))

        val builder = started.single()
        assertShows(folder.toRealPath(), builder)
        assertEquals(ProcessBuilder.Redirect.DISCARD, builder.redirectOutput())
        val errors = if (FloydPlatform.os == FloydPlatform.OS.LINUX) ProcessBuilder.Redirect.DISCARD else ProcessBuilder.Redirect.PIPE
        assertEquals(errors, builder.redirectError())
        assertTrue(process.inputClosed, "the file manager's input pipe was left open")
        assertNotEquals(Thread.currentThread(), startedOn.single())

        val failed = scans(CommandJobs(), openFolder = { openInFileManager(it) { throw IOException("no file manager") } }).open(folder)
        awaitDone(failed)
        assertFalse(failed.isCancelled, "a file manager that could not be started failed the opening")
        openInFileManager(game.resolve("gone")) { error("a file manager was started for a folder that does not exist") }
    }

    /**
     * The captures folder is replaced by a regular file after its opening was requested, before the worker runs it: a
     * file manager would open the file with its program, so the worker starts none and says why. Creating the folder
     * on the worker already fails there; the file manager start checks again right before it starts, for a folder
     * replaced after that.
     */
    @Test
    fun `a folder replaced by a file before its worker runs starts no file manager`() {
        val folder = folderWithOneCapture()
        val started = CopyOnWriteArrayList<ProcessBuilder>()
        val warnings = CopyOnWriteArrayList<String>()
        val startOrWarn = { directory: Path ->
            openInFileManager(directory, warn = { message, _ -> warnings += message }) { started += it; StartedProcess() }
        }
        val opening = scans(CommandJobs(), io = heldIo, openFolder = startOrWarn).open(folder)
        assertTrue(workerHeld.await(10, TimeUnit.SECONDS))
        assertTrue(folder.toFile().deleteRecursively())
        Files.writeString(folder, "a file where the captures folder was")
        freeWorker.countDown()
        awaitDone(opening)

        assertEquals(listOf("Could not create the captures folder. Details are in the game log."), folderChat.toList())
        startOrWarn(folder)
        assertEquals(emptyList(), started.toList(), "a file manager was started for a regular file")
        assertEquals(listOf("Gameplay capture did not open its folder: it is not a directory"), warnings.toList())
    }

    /**
     * A file manager start that fails, such as Windows PowerShell refused by a policy, exits with a status other than 0
     * and says why on its error output: both reach the log, the output cut to its first 4096 bytes. The output is read
     * to its end all the same, so the start never stalls on a full pipe.
     */
    @Test
    fun `a file manager start that fails is logged with the start of its error output`() {
        val folder = folderWithOneCapture()
        val reason = "Invoke-Item : Access is denied."
        val process = StartedProcess(status = 1, errors = "$reason\r\n${"x".repeat(100_000)}".toByteArray())
        val warnings = LinkedBlockingQueue<Pair<String, Throwable?>>()
        openInFileManager(folder, warn = { message, failure -> warnings += message to failure }) { process }

        val (warning, failure) = assertNotNull(warnings.poll(10, TimeUnit.SECONDS), "the failed start was not logged")
        val expected = "Gameplay capture's file manager exited with status 1: $reason"
        assertTrue(warning.startsWith(expected), warning.take(200))
        assertEquals(expected.length - reason.length + 4096, warning.length, "the error output was not cut to its first 4096 bytes")
        assertNull(failure)
        assertTrue(process.errorsRead, "the error output was not read to its end")
        assertTrue(process.inputClosed)
    }

    /**
     * Twelve quick folder openings while every file manager they start keeps running, as `xdg-open` does while it stays
     * attached to the window it opened: no more than [RUNNING_FILE_MANAGERS] are started, each watched by one thread,
     * and the other openings only log why they started none. A file manager that exits frees its place for the next
     * opening. Close returns at once with the others still running.
     */
    @Test
    fun `repeated folder openings run at most a few file managers at once and never hold close`() {
        val folder = folderWithOneCapture()
        val jobs = CommandJobs()
        val slots = Semaphore(RUNNING_FILE_MANAGERS)
        val warnings = CopyOnWriteArrayList<String>()
        val opener = scans(jobs, openFolder = { directory ->
            openInFileManager(directory, warn = { message, _ -> warnings += message }, slots = slots) {
                RunningProcess().also(fileManagers::add)
            }
        })
        val refused = "Gameplay capture did not open its folder: the file managers it started earlier are still running"

        List(12) { opener.open(folder) }.forEach(::awaitDone)
        val watchers = fileManagers.map { assertNotNull(it.waits.poll(10, TimeUnit.SECONDS), "a file manager is not watched") }
        assertEquals(RUNNING_FILE_MANAGERS, fileManagers.size, "file managers started")
        assertEquals(RUNNING_FILE_MANAGERS, watchers.toSet().count { it.isAlive }, "threads watching them")
        assertEquals(List(12 - RUNNING_FILE_MANAGERS) { refused }, warnings.toList())

        fileManagers.first().exit.countDown()
        watchers.first().join(10_000)
        awaitDone(opener.open(folder))
        awaitDone(opener.open(folder))
        assertEquals(RUNNING_FILE_MANAGERS + 1, fileManagers.size, "an exited file manager did not free its place")
        assertEquals(List(12 - RUNNING_FILE_MANAGERS + 1) { refused }, warnings.toList())
        val fifth = assertNotNull(fileManagers.last().waits.poll(10, TimeUnit.SECONDS), "a file manager is not watched")
        assertEquals(RUNNING_FILE_MANAGERS, (watchers + fifth).toSet().count { it.isAlive }, "threads watching them")

        val closing = System.nanoTime()
        jobs.close()
        assertTrue(System.nanoTime() - closing < TimeUnit.SECONDS.toNanos(1), "close waited for the running file managers")
        assertEquals(RUNNING_FILE_MANAGERS, fileManagers.count { it.isAlive })

        fileManagers.forEach { it.exit.countDown() }
        (watchers + fifth).forEach { it.join(10_000) }
        assertEquals(RUNNING_FILE_MANAGERS, slots.availablePermits(), "a place was not freed once its file manager exited")
    }

    /** File managers that cannot be started, or are refused for their SystemRoot, keep no place for later openings. */
    @Test
    fun `a file manager that cannot be started keeps no place`() {
        val folder = folderWithOneCapture()
        val slots = Semaphore(RUNNING_FILE_MANAGERS)
        val failures = CopyOnWriteArrayList<Throwable?>()
        val warn = { _: String, failure: Throwable? -> failures += failure; Unit }
        repeat(12) {
            openInFileManager(folder, warn = warn, slots = slots) { throw IOException("no file manager") }
            openInFileManager(folder, FloydPlatform.OS.WINDOWS, "relative", warn, slots) { error("a file manager was started") }
        }

        assertEquals(24, failures.count { it is IOException })
        assertEquals(RUNNING_FILE_MANAGERS, slots.availablePermits())
    }

    /**
     * The thread watching a running file manager is interrupted: it keeps waiting, holding the file manager's place,
     * and when the file manager fails its status still reaches the log. Nothing is thrown out of the thread.
     */
    @Test
    fun `an interrupted watcher keeps waiting and still reports the exit`() {
        val folder = folderWithOneCapture()
        val slots = Semaphore(1)
        val process = RunningProcess(status = 3).also(fileManagers::add)
        val warnings = LinkedBlockingQueue<String>()
        val uncaught = CopyOnWriteArrayList<Throwable>()
        val handler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, failure -> uncaught += failure }
        try {
            openInFileManager(folder, warn = { message, _ -> warnings += message }, slots = slots) { process }
            val watcher = assertNotNull(process.waits.poll(10, TimeUnit.SECONDS), "the file manager is not watched")
            watcher.interrupt()

            assertSame(watcher, process.waits.poll(10, TimeUnit.SECONDS), "the interrupted watcher stopped waiting")
            assertFalse(slots.tryAcquire(), "the place was freed while the file manager still runs")
            process.exit.countDown()
            watcher.join(10_000)
            assertFalse(watcher.isAlive)
            assertEquals("Gameplay capture's file manager exited with status 3", warnings.poll(10, TimeUnit.SECONDS))
            assertEquals(emptyList(), uncaught.toList())
            assertTrue(slots.tryAcquire(), "the place was not freed once the file manager exited")
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(handler)
        }
    }

    /**
     * A file manager starts, but no thread can be made to watch it, as when memory runs out. Left running unwatched, it
     * would hold no place: it is ended and waited for before its place is given back, so with more openings after it no
     * more than [RUNNING_FILE_MANAGERS] ever run at once. The error is thrown to the opening.
     */
    @Test
    fun `a file manager no thread can watch is ended before its place is given back`() {
        val folder = folderWithOneCapture()
        val slots = Semaphore(RUNNING_FILE_MANAGERS)
        val warnings = CopyOnWriteArrayList<String>()
        val warn = { message: String, _: Throwable? -> warnings += message; Unit }
        // Every thread started while it is set inherits it, and making the thread fails as it does without memory.
        val noThread = object : InheritableThreadLocal<Unit>() {
            override fun childValue(parentValue: Unit): Unit = throw OutOfMemoryError("unable to create native thread")
        }
        val unwatched = RunningProcess().also(fileManagers::add)
        try {
            assertFailsWith<OutOfMemoryError> {
                openInFileManager(folder, warn = warn, slots = slots) { unwatched.also { noThread.set(Unit) } }
            }
        } finally {
            noThread.remove()
        }
        repeat(RUNNING_FILE_MANAGERS + 1) {
            openInFileManager(folder, warn = warn, slots = slots) { RunningProcess().also(fileManagers::add) }
        }

        assertEquals(RUNNING_FILE_MANAGERS, fileManagers.count { it.isAlive }, "file managers running at once")
        assertFalse(unwatched.isAlive, "the file manager no thread watches was left running")
        assertSame(Thread.currentThread(), unwatched.waits.poll(), "the file manager was not waited for")
        val refused = "Gameplay capture did not open its folder: the file managers it started earlier are still running"
        assertEquals(listOf(refused), warnings.toList())
    }

    /**
     * A file manager starts, but its input cannot be closed, and once ended it exits only a while later, as a process
     * that cleans up first does. The opening waits for that exit, through an interrupt, holding the file manager's
     * place until it has exited. Then the opening's warning carries the failure to close the input, and its thread is
     * left interrupted.
     */
    @Test
    fun `a file manager whose input cannot be closed keeps its place until it exits through an interrupted wait`() {
        val folder = folderWithOneCapture()
        val slots = Semaphore(1)
        val unclosable = IOException("the file manager's input cannot be closed")
        val process = RunningProcess(input = object : OutputStream() {
            override fun write(b: Int) = Unit

            override fun close() {
                throw unclosable
            }
        }, slowToEnd = true).also(fileManagers::add)
        val warnings = LinkedBlockingQueue<Pair<String, Throwable?>>()
        val interruptedAtWarning = LinkedBlockingQueue<Boolean>()
        val interruptedAfter = LinkedBlockingQueue<Boolean>()
        val opening = thread(name = "opening") {
            val warn = { message: String, failure: Throwable? ->
                warnings += message to failure
                interruptedAtWarning += Thread.currentThread().isInterrupted
                Unit
            }
            openInFileManager(folder, warn = warn, slots = slots) { process }
            interruptedAfter += Thread.currentThread().isInterrupted
        }

        assertTrue(process.ended.await(10, TimeUnit.SECONDS), "the file manager whose input could not be closed was not ended")
        assertSame(opening, process.waits.poll(10, TimeUnit.SECONDS), "the ended file manager was not waited for")
        assertEquals(0, slots.availablePermits(), "the place was given back while the file manager still runs")
        opening.interrupt()
        assertSame(opening, process.waits.poll(10, TimeUnit.SECONDS), "the interrupted opening stopped waiting")
        assertTrue(process.isAlive)
        assertEquals(0, slots.availablePermits(), "the place was given back on the interrupt while the file manager still runs")
        assertEquals(emptyList(), warnings.toList())

        process.exit.countDown()
        opening.join(10_000)
        assertFalse(opening.isAlive)
        assertEquals(1, slots.availablePermits(), "the place was not given back once the file manager exited")
        val (warning, failure) = warnings.single()
        assertEquals("Gameplay capture could not open its folder", warning)
        assertSame(unclosable, failure)
        assertEquals(listOf(true), interruptedAtWarning.toList(), "the interrupt was not set again before the warning")
        assertEquals(listOf(true), interruptedAfter.toList(), "the opening's thread was not left interrupted")
    }

    /**
     * Reading a file manager's error output fails with an error, as when memory runs out. Its watcher still waits for
     * the exit, holding the file manager's place until then, so with more openings meanwhile no more than
     * [RUNNING_FILE_MANAGERS] run at once. Then it reports the exit status and the failed read, and throws nothing.
     */
    @Test
    fun `a watcher whose read of the error output fails still waits for the exit and reports it`() {
        val folder = folderWithOneCapture()
        val slots = Semaphore(RUNNING_FILE_MANAGERS)
        val reading = LinkedBlockingQueue<Thread>()
        val failing = RunningProcess(status = 3, errors = object : InputStream() {
            override fun read(): Int {
                reading += Thread.currentThread()
                throw OutOfMemoryError("Java heap space")
            }
        }).also(fileManagers::add)
        val warnings = LinkedBlockingQueue<Pair<String, Throwable?>>()
        val warn = { message: String, failure: Throwable? -> warnings += message to failure; Unit }
        val uncaught = CopyOnWriteArrayList<Throwable>()
        val handler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, failure -> uncaught += failure }
        try {
            openInFileManager(folder, warn = warn, slots = slots) { failing }
            val watcher = assertNotNull(reading.poll(10, TimeUnit.SECONDS), "the error output was not read")
            val waited = failing.waits.poll(10, TimeUnit.SECONDS)
            repeat(RUNNING_FILE_MANAGERS) {
                openInFileManager(folder, warn = warn, slots = slots) { RunningProcess().also(fileManagers::add) }
            }

            assertEquals(RUNNING_FILE_MANAGERS, fileManagers.count { it.isAlive }, "file managers running at once")
            assertSame(watcher, waited, "the watcher stopped before the file manager exited")
            failing.exit.countDown()
            watcher.join(10_000)
            assertFalse(watcher.isAlive)
            val expected = listOf(
                "Gameplay capture did not open its folder: the file managers it started earlier are still running",
                "Gameplay capture's file manager exited with status 3",
                "Gameplay capture could not read its file manager's error output",
            )
            assertEquals(expected, warnings.map { it.first })
            assertIs<OutOfMemoryError>(warnings.last().second)
            assertEquals(emptyList(), uncaught.toList())
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(handler)
        }
    }

    /**
     * A game directory reached through a link and `..`: with `alias` linking to `dest/child`, a POSIX file system
     * resolves `alias/../instance` to `dest/instance`, where the captures folder is created and captures are written.
     * The file manager is asked for that folder, not for `instance` beside `alias`, which dropping `alias/..` from the
     * name gives and which does not exist. Windows drops `alias\..` before it follows any link, so there the folder is
     * created as `instance` beside `alias`, and the file manager is asked for that one; there `alias` can be a
     * directory junction, see [linkAlias].
     */
    @Test
    fun `a folder opening asks for the real folder behind a link and dot-dot`() {
        linkAlias()
        val directory = CaptureFiles.directory(game.resolve("alias/../instance"))
        assertTrue(createCapturesFolder(directory) { error("the captures folder was not created: $it") })
        val windows = FloydPlatform.os == FloydPlatform.OS.WINDOWS
        val real = game.toRealPath().resolve(if (windows) "instance/floydaddons/captures" else "dest/instance/floydaddons/captures")
        assertTrue(Files.isDirectory(real), "the captures folder is not where the file system created it")
        if (!windows) assertFalse(Files.exists(directory.normalize()), "the folder named without alias/.. exists")

        val started = CopyOnWriteArrayList<ProcessBuilder>()
        openInFileManager(directory) { builder -> started += builder; StartedProcess() }

        assertShows(real, started.single())
    }

    /**
     * Links `alias` in [game] to its folder `dest/child` with a symbolic link. Windows lets only an administrator, or
     * an account in Developer Mode, create one; for any other account it falls back to a directory junction, which
     * `mklink /J` creates without that privilege. `cmd` expands `%NAME%` in its command line even inside quotes, so it
     * runs in [game] and is given only fixed relative names, never the temporary folder's path, and `/d` keeps its
     * AutoRun commands from running. Started in a UNC folder, `cmd` runs in the Windows folder instead, where `alias`
     * would be made outside [game], so the junction is made only when [game] is on a drive. Windows drops `alias\..`
     * by name before it follows either kind of reparse point, so the test expects the same folder behind both. On
     * every other system a symbolic link is required.
     */
    private fun linkAlias() {
        val target = Files.createDirectories(game.resolve("dest/child"))
        try {
            Files.createSymbolicLink(game.resolve("alias"), target)
        } catch (refused: Exception) {
            val windows = FloydPlatform.os == FloydPlatform.OS.WINDOWS
            if (!windows || (refused !is FileSystemException && refused !is UnsupportedOperationException)) throw refused
            check(Regex("""[A-Za-z]:[\\/]""").matchesAt(game.toString(), 0)) {
                "no symbolic link could be created ($refused), and a junction is made only in a folder on a drive"
            }
            val mklink = ProcessBuilder("cmd.exe", "/d", "/c", "mklink", "/J", "alias", "dest\\child")
                .directory(game.toFile()).redirectErrorStream(true).start()
            val output = mklink.inputStream.readAllBytes().toString(Charsets.UTF_8).trim()
            check(mklink.waitFor() == 0) { "neither a symbolic link ($refused) nor a junction ($output) could be created" }
        }
    }

    /**
     * Windows: a folder such as `C:\instance 雪,100% #&` reaches the file manager unchanged. It is handed over in an
     * environment variable, never on the command line, which is all ASCII, so no ANSI code page can drop a character
     * and no comma can split it. Windows PowerShell is named by its full path under SystemRoot, so no program in a
     * folder searched before System32, such as the working directory, can stand in for it. Its command calls cmdlets
     * only, no .NET type or method, which ConstrainedLanguage mode refuses; right before opening the folder it checks
     * again that it is a directory, and its error output is read for the log.
     */
    @Test
    fun `on Windows the folder reaches PowerShell unchanged outside the command line`() {
        val command = listOf(
            "C:\\Windows\\System32\\WindowsPowerShell\\v1.0\\powershell.exe",
            "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden",
            "-Command", "if (-not (Test-Path -LiteralPath \$env:FLOYD_CAPTURE_FOLDER -PathType Container)) { exit 1 }; " +
                "Invoke-Item -LiteralPath \$env:FLOYD_CAPTURE_FOLDER",
        )
        for (name in listOf("C:\\instance 雪,100% #&", "C:\\it's; [x] `y` \$z\\", "\\\\server\\share\\instance 雪\\")) {
            val builder = windowsFileManager(name, "C:\\Windows")
            assertEquals(command, builder.command())
            assertEquals(name, builder.environment()[FOLDER_VARIABLE])
        }
        assertTrue(command.all { argument -> argument.all { it.code < 0x80 } }, "the command line is not all ASCII")
        assertFalse(command.last().contains('[') || command.last().contains("::"), "the command uses a .NET type or method")

        val opener = fileManager(game, FloydPlatform.OS.WINDOWS, "C:\\Windows")
        assertEquals(command, opener.command())
        assertEquals(game.toString(), opener.environment()[FOLDER_VARIABLE])
        assertEquals(ProcessBuilder.Redirect.DISCARD, opener.redirectOutput())
        assertEquals(ProcessBuilder.Redirect.PIPE, opener.redirectError())
    }

    /**
     * Windows PowerShell is started by its full path under SystemRoot. Below a SystemRoot that is not a fully qualified
     * folder that path would be looked for from the working directory or the current drive, or outside the folder, so
     * such a SystemRoot starts nothing and only the reason is logged. `C:\Windows`, with or without a trailing
     * separator, and a UNC folder name the program below them.
     */
    @Test
    fun `on Windows only a fully qualified SystemRoot starts PowerShell`() {
        val folder = folderWithOneCapture()
        val rejected = listOf(null, "", "   ", ".", "relative\\root", "C:\\Windows\\..\\evil", "C:Windows", "\\\\server", "\\\\?\\C:\\Windows")
        for (root in rejected) {
            assertFailsWith<IOException>("SystemRoot \"$root\"") { windowsFileManager("C:\\instance", root) }
            val started = CopyOnWriteArrayList<ProcessBuilder>()
            val failures = CopyOnWriteArrayList<Throwable?>()
            openInFileManager(folder, FloydPlatform.OS.WINDOWS, root, { _, failure -> failures += failure }) { started += it; StartedProcess() }
            assertEquals(emptyList(), started.toList(), "SystemRoot \"$root\" started a process")
            assertIs<IOException>(failures.single(), "SystemRoot \"$root\"")
        }
        val accepted = mapOf(
            "C:\\Windows" to "C:\\Windows",
            "C:\\Windows\\" to "C:\\Windows",
            "\\\\server\\share\\Windows" to "\\\\server\\share\\Windows",
        )
        for ((root, folderName) in accepted) {
            val started = CopyOnWriteArrayList<ProcessBuilder>()
            val failures = CopyOnWriteArrayList<Throwable?>()
            openInFileManager(folder, FloydPlatform.OS.WINDOWS, root, { _, failure -> failures += failure }) { started += it; StartedProcess() }
            assertEquals("$folderName\\System32\\WindowsPowerShell\\v1.0\\powershell.exe", started.single().command().first())
            assertEquals(emptyList(), failures.toList())
        }
    }

    /**
     * macOS and Linux get the folder's file URL as an argument, `open` by its full path and `xdg-open` from `PATH`.
     * `open` hands the folder to Finder through LaunchServices, so its error output is read for the log; a file
     * manager `xdg-open` starts can inherit its error output and outlive it, so that output is discarded.
     */
    @Test
    fun `on macOS and Linux the file manager gets the folder's file URL`() {
        val uri = game.toUri().toString()
        val open = fileManager(game, FloydPlatform.OS.MACOS, null)
        val xdgOpen = fileManager(game, FloydPlatform.OS.LINUX, null)

        assertEquals(listOf("/usr/bin/open", uri), open.command())
        assertEquals(listOf("xdg-open", uri), xdgOpen.command())
        assertEquals(ProcessBuilder.Redirect.PIPE, open.redirectError())
        assertEquals(ProcessBuilder.Redirect.DISCARD, xdgOpen.redirectError())
        assertEquals(ProcessBuilder.Redirect.DISCARD, open.redirectOutput())
        assertEquals(ProcessBuilder.Redirect.DISCARD, xdgOpen.redirectOutput())
    }

    /**
     * SDL allows `SDL_OpenURL`, like the rest of its API, only on the main thread, and 26.3's `Blaze3D.openPath`
     * reaches it through Minecraft's I/O pool. Capture code runs on workers and its writer thread, so none of it may
     * call either.
     */
    @Test
    fun `no capture class calls SDL or Blaze3D`() {
        fun classes(anchor: Class<*>, folder: String) =
            Files.walk(Path.of(anchor.protectionDomain.codeSource.location.toURI()).resolve(folder)).use { it.toList() }
        val captureCode = (classes(CommandJobs::class.java, "gg/floyd/capture") +
            classes(CaptureScans::class.java, "gg/floyd/features/impl/misc").filter {
                it.fileName.toString().startsWith("Capture") || it.fileName.toString().startsWith("FloydGameplayCapture")
            }).filter { it.toString().endsWith(".class") }
        assertTrue(captureCode.any { it.endsWith("FloydGameplayCaptureKt.class") } && captureCode.any { it.endsWith("CommandJobs.class") })

        val calls = captureCode.flatMap { file ->
            val node = ClassNode().also { ClassReader(Files.readAllBytes(file)).accept(it, ClassReader.SKIP_FRAMES) }
            node.methods.flatMap { method ->
                method.instructions.filterIsInstance<MethodInsnNode>()
                    .filter { it.owner.startsWith("org/lwjgl/sdl/") || it.owner == "com/mojang/blaze3d/Blaze3D" }
                    .map { "${node.name}.${method.name} calls ${it.owner}.${it.name}" }
            }
        }
        assertEquals(emptyList(), calls)
    }

    /** The platform is being asked to open the folder when close begins: close returns only after that request. */
    @Test
    fun `close waits for a folder opening being requested`() {
        val folder = folderWithOneCapture()
        val jobs = CommandJobs()
        val requesting = CountDownLatch(1)
        val finishRequest = CountDownLatch(1)
        val opening = scans(jobs, openFolder = {
            requesting.countDown()
            check(finishRequest.await(10, TimeUnit.SECONDS)) { "the request was never finished" }
            events += "opened"
        }).open(folder)
        assertTrue(requesting.await(10, TimeUnit.SECONDS))

        val closer = closeOnSecondThread(jobs, jobs::close)
        assertTrue(closer.isAlive, "close returned while the platform was being asked to open a folder")
        finishRequest.countDown()
        closer.join(10_000)
        awaitDone(opening)
        awaitDone(scans(jobs).open(folder))

        assertEquals(listOf("opened", "shutdown returned"), events.toList())
        assertEquals(emptyList(), opened.toList())
    }

    /** The same two scans, each cancelled explicitly while the client stays open. */
    @Test
    fun `a cancelled scan never reports back`() {
        val folder = folderWithOneCapture()
        val jobs = CommandJobs()
        val waiting = assertNotNull(scans(jobs).report(folder))
        val handOff = assertNotNull(clientTasks.poll(10, TimeUnit.SECONDS), "the finished scan hands its listing to the client thread")
        val reading = assertNotNull(scans(jobs, pausedList).report(folder))
        assertTrue(scanning.await(10, TimeUnit.SECONDS))

        waiting.cancel()
        reading.cancel()
        release.countDown()
        handOff.run()
        runClientUntilDone(waiting, reading)

        assertEquals(emptyList(), delivered.toList())
    }

    /**
     * Switching the module on, or restoring it switched on at startup, only hands the load of the allow-lists and
     * capture names to an I/O worker: the calling client thread reads no file and lists no folder.
     */
    @Test
    fun `switching the module on loads what recording needs on an IO worker, never on the calling thread`() {
        val chat = CopyOnWriteArrayList<String>()
        val loadedOn = CopyOnWriteArrayList<String>()
        val loading = scans(CommandJobs(), io = heldIo, load = { loadedOn += Thread.currentThread().name }).initialize(game, chat::add)
        assertEquals(emptyList(), loadedOn.toList(), "switching the module on read files on the calling thread")

        freeWorker.countDown()
        awaitDone(loading)
        assertTrue(loadedOn.single().startsWith("held-io"), "loaded on ${loadedOn.single()}")
        assertEquals(emptyList(), chat.toList())
    }

    /** A load that fails leaves recording refused and says so; switching the module on again, or F9, loads again. */
    @Test
    fun `a load that fails is reported and the next one loads again`() {
        val chat = CopyOnWriteArrayList<String>()
        val loads = AtomicInteger()
        val scans = scans(CommandJobs(), load = { if (loads.incrementAndGet() == 1) throw IllegalStateException("allow-list failed to load") })

        awaitDone(scans.initialize(game, chat::add))
        assertEquals(listOf("Gameplay Capture could not start. Details are in the game log; switch it off and on to try again."), chat.toList())
        awaitDone(scans.initialize(game, chat::add))
        assertEquals(2, loads.get())
        assertEquals(1, chat.size)
    }

    /** The folder button and `/floyd capture open` create the folder on an I/O worker too, never on the calling thread. */
    @Test
    fun `a folder opening creates the folder on an IO worker, never on the calling thread`() {
        val folder = CaptureFiles.directory(game)
        val opening = scans(CommandJobs(), io = heldIo).open(folder)
        assertFalse(Files.exists(folder), "the folder was created on the calling thread")

        freeWorker.countDown()
        awaitDone(opening)
        assertTrue(Files.isDirectory(folder))
        assertEquals(listOf(folder), opened.toList())
        assertEquals(emptyList(), folderChat.toList())
    }

    @Test
    fun `a folder that cannot be created is reported and never shown`() {
        Files.writeString(game.resolve("floydaddons"), "a file where the folder belongs")
        awaitDone(scans(CommandJobs()).open(CaptureFiles.directory(game)))

        assertEquals(listOf("Could not create the captures folder. Details are in the game log."), folderChat.toList())
        assertEquals(emptyList(), opened.toList())
    }

    /** Client close stops a scan where it is, inside the archive it inflates, instead of letting it read on. */
    @Test
    fun `client close stops a scan that is still reading`() {
        val folder = folderWithOneCapture()
        val jobs = CommandJobs()
        val stopped = CountDownLatch(1)
        // Stands in for inflating a long archive: CaptureFiles.list asks the same question at every step.
        val reading = assertNotNull(scans(jobs, list = { _, _, cancelled ->
            scanning.countDown()
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (!cancelled.asBoolean && System.nanoTime() < deadline) Thread.sleep(1)
            if (cancelled.asBoolean) stopped.countDown()
            throw CancellationException("the scan was stopped")
        }).report(folder))
        assertTrue(scanning.await(10, TimeUnit.SECONDS))

        jobs.close()
        assertTrue(stopped.await(10, TimeUnit.SECONDS), "the scan read on after client close")
        runClientUntilDone(reading)
        assertEquals(emptyList(), delivered.toList())
    }
}

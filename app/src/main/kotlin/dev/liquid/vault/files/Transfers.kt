package dev.liquid.vault.files

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import dev.liquid.vault.R
import dev.liquid.vault.control.Outcome
import dev.liquid.vault.core.common.DebugLog
import dev.liquid.vault.core.common.FileItem
import dev.liquid.vault.core.common.FileNames
import dev.liquid.vault.core.common.FileSide
import dev.liquid.vault.core.common.TransferRules
import dev.liquid.vault.core.common.TwinRules
import dev.liquid.vault.core.common.Twin
import dev.liquid.vault.core.common.Names
import dev.liquid.vault.core.common.asEvidence
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentLinkedQueue

/** Files and folders to copy or move, from wherever they are, into one folder of one place. */
data class TransferJob(val from: FileSide, val items: List<FileItem>, val toSide: FileSide, val toDir: String, val move: Boolean, val twin: Twin? = null) {
    val verb: String get() = if (move) "Moving" else "Copying"
    val where: String get() = "${toSide.label}${if (toDir.isEmpty()) "" else " › " + toDir.replace("/", " › ")}"
}

/** How a transfer is going, for the Files screen and the notification. */
data class TransferProgress(
    val title: String,
    val filesDone: Int,
    val filesTotal: Int,
    val bytesDone: Long,
    val current: String = "",
    val finished: Boolean = false,
    val ok: Boolean = true,
    val message: String = "",
)

/**
 * Copies and moves between your personal files, the Vault, the Locked folder and raw paths (Phase 3, D68): byte by
 * byte through the places' own streams (the channel for the Vault, the shell for raw paths). Nothing is overwritten
 * (a taken name becomes "name (1)"); a move inside one place is a rename; across places it copies, then deletes each
 * original only once its copy is complete. Cancel stops after the current block and removes the half-written file.
 */
object Transfers {
    private val _progress = MutableStateFlow<TransferProgress?>(null)
    val progress: StateFlow<TransferProgress?> = _progress
    @Volatile private var cancelled = false
    private val mutex = Mutex()

    fun cancel() {
        cancelled = true
    }

    fun clearFinished() {
        if (_progress.value?.finished == true) _progress.value = null
    }

    private class Stopped : Exception("stopped")

    suspend fun run(job: TransferJob): Outcome = mutex.withLock {
        withContext(Dispatchers.IO) {
            cancelled = false
            val title = "${job.verb} to ${job.where}"
            for (it in job.items) {
                TransferRules.problem(job.from, it.path, it.isDir, job.toSide, job.toDir, job.move)?.let { why ->
                    val o = Outcome(false, "${it.name}: $why")
                    _progress.value = TransferProgress(title, 0, 0, 0, finished = true, ok = false, message = o.message)
                    return@withContext o
                }
            }
            val src = FileSources.of(job.from)
            val dst = FileSources.of(job.toSide)
            var files = 0
            var bytes = 0L
            val total = runCatching { job.items.sumOf { count(src, it) } }.getOrDefault(job.items.size)
            _progress.value = TransferProgress(title, 0, total, 0)
            fun tick(name: String) {
                _progress.value = TransferProgress(title, files, total, bytes, name)
            }

            fun copyFile(item: FileItem, dir: String) {
                copyOne(src, dst, item, dir) { n ->
                    bytes += n
                    tick(item.name)
                }
                files++
                tick(item.name)
            }

            fun copyTree(item: FileItem, dir: String) {
                if (cancelled) throw Stopped()
                if (item.isDir) {
                    val made = dst.mkdir(dir, item.name)
                    src.list(item.path).forEach { copyTree(it, made) }
                } else {
                    copyFile(item, dir)
                }
            }

            val result = runCatching {
                for (item in job.items) {
                    if (job.move && job.from == job.toSide) {
                        src.moveWithin(item.path, job.toDir) ?: error("could not move ${item.name}")
                        files += if (item.isDir) runCatching { count(src, item) }.getOrDefault(1) else 1
                        tick(item.name)
                    } else {
                        copyTree(item, job.toDir)
                        if (job.move) src.delete(item.path)
                    }
                }
            }
            val size = FileNames.size(bytes)
            // The log marks the folder's name, so a report can leave it out.
            val where = Names.mark(job.where)
            val outcome = result.fold(
                { Outcome(true, "${if (job.move) "Moved" else "Copied"} $files file${if (files == 1) "" else "s"} ($size) to ${job.where}") },
                {
                    if (it is Stopped) Outcome(false, "Stopped: $files of $total files ${if (job.move) "moved" else "copied"} to ${job.where}")
                    else Outcome(false, "${job.verb} stopped after $files of $total files: ${it.asEvidence()}")
                },
            )
            DebugLog.event("Files", if (result.exceptionOrNull().let { it == null || it is Stopped }) outcome.message.replace(job.where, where) else Names.mark(outcome.message))
            _progress.value = TransferProgress(title, files, total, bytes, finished = true, ok = outcome.ok, message = outcome.message)
            outcome
        }
    }

    /** One file, block by block, into [dir] under a free name; returns its path. A copy that stops half way is removed. */
    private fun copyOne(src: FileSource, dst: FileSource, item: FileItem, dir: String, onBytes: (Int) -> Unit): String {
        val target = dst.createFile(dir, item.name, item.mime)
        try {
            src.openRead(item.path).use { input ->
                dst.openWrite(target).use { out ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        if (cancelled) throw Stopped()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        onBytes(n)
                    }
                }
            }
        } catch (t: Throwable) {
            runCatching { dst.delete(target) }
            throw t
        }
        return target
    }

    /** Brings a twin folder up to date (0.7.0, D92), with the same progress, Cancel and queue as a copy. */
    suspend fun runTwin(context: Context, twin: Twin): Outcome = mutex.withLock {
        withContext(Dispatchers.IO) {
            cancelled = false
            val title = "Bringing ${twin.title} up to date"
            var files = 0
            var bytes = 0L
            val total = runCatching { count(FileSources.of(twin.from), FileItem(twin.title, twin.fromDir, true, 0, 0, "")) }.getOrDefault(0)
            _progress.value = TransferProgress(title, 0, total, 0)
            val result = runCatching {
                if (FileSide.VAULT in listOf(twin.from, twin.to) && dev.liquid.vault.control.VaultPower.paused() == true) error("the Vault is paused: resume it first")
                TwinRun(
                    twin,
                    copy = { src, dst, item, dir ->
                        copyOne(src, dst, item, dir) { n ->
                            bytes += n
                            _progress.value = TransferProgress(title, files, total, bytes, item.name)
                        }.also { files++ }
                    },
                    stopHere = { if (cancelled) throw Stopped() },
                ).run()
            }
            val outcome = result.fold(
                { Outcome(true, it) },
                { Outcome(false, if (it is Stopped) "stopped after $files file${if (files == 1) "" else "s"}: the rest next time" else "stopped after $files file${if (files == 1) "" else "s"}: ${it.message ?: it.asEvidence()}") },
            )
            DebugLog.event("Files", "twin ${Names.mark(TwinRules.place(twin.from, twin.fromDir))} to ${Names.mark(TwinRules.place(twin.to, twin.toDir))}: ${if (outcome.ok) outcome.message else "not finished"}")
            if (!outcome.ok) DebugLog.error("Files", "twin: ${Names.mark(outcome.message)}")
            TwinStore.ended(context, twin.id, outcome)
            _progress.value = TransferProgress(title, files, total, bytes, finished = true, ok = outcome.ok, message = "${twin.title}: ${outcome.message}")
            outcome.copy(message = "${twin.title}: ${outcome.message}")
        }
    }

    /** How many files a transfer will touch (folders counted by their files). */
    private fun count(src: FileSource, item: FileItem): Int = if (!item.isDir) 1 else src.list(item.path).sumOf { count(src, it) }
}

/**
 * Runs transfers while you do something else (D68): a foreground service with a notification that shows the progress
 * and has Cancel. Jobs queue up and run one after the other; the service stops when none are left.
 */
class TransferService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var running = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            Transfers.cancel()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, notification("Starting…", null), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (!running) {
            running = true
            scope.launch {
                val watch = launch {
                    // Android drops a notification updated many times a second: at most every half second.
                    var last = 0L
                    Transfers.progress.collect { p ->
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (p != null && !p.finished && now - last >= 500) {
                            last = now
                            notify(notification(p.title, p))
                        }
                    }
                }
                while (true) {
                    val job = queue.poll() ?: break
                    val outcome = job.twin?.let { Transfers.runTwin(this@TransferService, it) } ?: Transfers.run(job)
                    finishedNotice(outcome)
                }
                watch.cancel()
                running = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        super.onDestroy()
    }

    private fun manager() = getSystemService(NotificationManager::class.java)

    private fun ensureChannel() {
        manager().createNotificationChannel(NotificationChannel(CHANNEL, "Copying and moving files", NotificationManager.IMPORTANCE_LOW))
    }

    private fun notification(title: String, p: TransferProgress?): Notification {
        ensureChannel()
        val cancel = PendingIntent.getService(this, 1, Intent(this, TransferService::class.java).setAction(ACTION_CANCEL), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(p?.let { "${it.filesDone} of ${it.filesTotal} files · ${FileNames.size(it.bytesDone)}${if (it.current.isNotEmpty()) " · ${it.current}" else ""}" } ?: "")
            .setProgress(p?.filesTotal ?: 0, p?.filesDone ?: 0, p == null)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Cancel", cancel).build())
            .build()
    }

    private fun notify(n: Notification) {
        runCatching { manager().notify(NOTIFICATION_ID, n) }
    }

    private fun finishedNotice(outcome: Outcome) {
        ensureChannel()
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(if (outcome.ok) "Done" else "Not all done")
            .setContentText(outcome.message)
            .setStyle(Notification.BigTextStyle().bigText(outcome.message))
            .setAutoCancel(true)
            .build()
        runCatching { manager().notify(NOTIFICATION_ID + 1, n) }
    }

    companion object {
        private const val CHANNEL = "transfers"
        private const val NOTIFICATION_ID = 4101
        const val ACTION_CANCEL = "dev.liquid.vault.action.CANCEL_TRANSFER"
        private val queue = ConcurrentLinkedQueue<TransferJob>()

        /** Queues a twin folder to be brought up to date. */
        fun start(context: Context, twin: Twin) = start(context, TransferJob(twin.from, emptyList(), twin.to, twin.toDir, move = false, twin = twin))

        /** Queues a job and starts the service (it shows the progress and runs even if you leave the app). */
        fun start(context: Context, job: TransferJob) {
            queue.add(job)
            context.startForegroundService(Intent(context, TransferService::class.java))
        }
    }
}

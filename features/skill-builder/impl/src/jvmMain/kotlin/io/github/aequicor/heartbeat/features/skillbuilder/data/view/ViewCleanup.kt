package io.github.aequicor.heartbeat.features.skillbuilder.data.view

import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** A journal can outlive its store. Never remove it while a detached view still uses it. */
internal object ViewCleanup {

    private val pending = ConcurrentHashMap<Path, CompletableFuture<Void>>()

    init {
        // IO dispatcher workers are daemons. Give an in-flight unregister a chance to finish on exit.
        Runtime.getRuntime().addShutdownHook(Thread({
            val jobs = pending.values.toTypedArray()
            try {
                CompletableFuture.allOf(*jobs).handle { _, _ -> Unit }.get(30, TimeUnit.SECONDS)
            } catch (_: TimeoutException) {
                System.err.println("heartbeat.skill: очистка временных папок не завершена перед выходом")
            }
        }, "skill-builder-cleanup"))
    }

    fun removing(directory: Path): Boolean = pending.containsKey(directory)

    fun schedule(directory: Path, executor: Executor, remove: () -> Unit) {
        val task = CompletableFuture<Void>()
        check(pending.putIfAbsent(directory, task) == null)
        val work = Runnable {
            try {
                remove()
                task.complete(null)
                pending.remove(directory, task)
            } catch (failure: Throwable) {
                // Keep a failed task until finish. A later recursive delete must not bypass a failed identity check.
                task.completeExceptionally(failure)
                report(directory, failure)
                if (failure is Error) throw failure
            }
        }
        try {
            executor.execute(work)
        } catch (_: RejectedExecutionException) {
            work.run()
        }
    }

    fun finish(owner: Path, clean: () -> Unit) {
        val jobs = pending.filterKeys { it.parent == owner }
        if (jobs.isEmpty()) {
            clean()
        } else {
            CompletableFuture.allOf(*jobs.values.toTypedArray()).thenRun(clean).whenComplete { _, failure ->
                jobs.forEach { (dir, task) -> pending.remove(dir, task) }
                if (failure != null && jobs.values.none { it.isCompletedExceptionally }) report(owner, failure)
            }
        }
    }

    private fun report(path: Path, failure: Throwable) {
        System.err.println("heartbeat.skill: не удалось очистить ${path.fileName}: ${failure.message}")
    }
}

package seedgen;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

final class RwgWorkerPool<W> {

    private final ArrayDeque<W> idle;
    private final ArrayDeque<Job<W>> pending = new ArrayDeque<>();
    private final Set<Job<W>> dispatched = new HashSet<>();
    private final int pendingLimit;
    private boolean closed;

    RwgWorkerPool(Collection<W> workers, int pendingLimit) {
        idle = new ArrayDeque<>(workers);
        this.pendingLimit = pendingLimit;
    }

    CompletableFuture<Void> submit(Executor executor, Consumer<W> work) {
        Job<W> job = new Job<>(executor, work);
        W worker;
        synchronized (this) {
            if (closed) return job.reject("SeedGen worker pool is closed");
            worker = idle.pollFirst();
            if (worker == null) {
                if (pending.size() >= pendingLimit) return job.reject("SeedGen waiting queue is full");
                pending.addLast(job);
                return job.done;
            }
            dispatched.add(job);
        }
        dispatch(worker, job);
        return job.done;
    }

    void close() {
        ArrayList<Job<W>> cancelled;
        synchronized (this) {
            closed = true;
            cancelled = new ArrayList<>(pending);
            cancelled.addAll(dispatched);
            pending.clear();
            dispatched.clear();
            idle.clear();
        }
        // A dispatched task may be dropped by DH's executor during shutdown.
        for (Job<W> job : cancelled) {
            // FutureTask cancellation drops its callable even if the shared executor still holds the task.
            if (job.task != null) job.task.cancel(false);
            job.reject("SeedGen world closed before generation started");
        }
    }

    private void dispatch(W worker, Job<W> job) {
        FutureTask<Void> task;
        synchronized (this) {
            if (!dispatched.contains(job)) return;
            task = new FutureTask<>(() -> run(worker, job), null);
            job.task = task;
        }
        try {
            job.executor.execute(task);
        } catch (RuntimeException e) {
            synchronized (this) {
                if (!dispatched.remove(job)) return;
            }
            release(worker);
            job.done.completeExceptionally(e);
        }
    }

    private void run(W worker, Job<W> job) {
        synchronized (this) {
            if (!dispatched.remove(job)) return;
        }
        Throwable failure = null;
        try {
            job.work.accept(worker);
        } catch (Throwable e) {
            failure = e;
        } finally {
            release(worker);
        }
        if (failure == null) job.done.complete(null);
        else job.done.completeExceptionally(failure);
    }

    private void release(W worker) {
        Job<W> next;
        synchronized (this) {
            if (closed) return;
            next = pending.pollFirst();
            if (next == null) {
                idle.addLast(worker);
                return;
            }
            dispatched.add(next);
        }
        dispatch(worker, next);
    }

    private static final class Job<W> {

        final Executor executor;
        final Consumer<W> work;
        final CompletableFuture<Void> done = new CompletableFuture<>();
        FutureTask<Void> task;

        Job(Executor executor, Consumer<W> work) {
            this.executor = executor;
            this.work = work;
        }

        CompletableFuture<Void> reject(String message) {
            done.completeExceptionally(new RejectedExecutionException(message));
            return done;
        }
    }
}

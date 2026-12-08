package seedgen;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;

public final class RwgWorkerPoolCheck {
    public static void main(String[] args) {
        ArrayDeque<Runnable> executor = new ArrayDeque<>();
        RwgWorkerPool<Integer> pool = new RwgWorkerPool<>(Arrays.asList(1, 2, 3), 1);
        CompletableFuture<?> first = pool.submit(executor::add, worker -> assertWorker(worker, 1));
        CompletableFuture<?> second = pool.submit(executor::add, worker -> assertWorker(worker, 2));
        CompletableFuture<?> third = pool.submit(executor::add, worker -> assertWorker(worker, 3));
        CompletableFuture<?> waiting = pool.submit(executor::add, worker -> assertWorker(worker, 1));
        CompletableFuture<?> overflow = pool.submit(executor::add, worker -> { throw new AssertionError(); });
        assert executor.size() == 3 && overflow.isCompletedExceptionally() && !waiting.isDone();
        executor.removeFirst().run();
        assert first.isDone() && executor.size() == 3 && !waiting.isDone();
        executor.removeFirst().run();
        executor.removeFirst().run();
        executor.removeFirst().run();
        second.join();
        third.join();
        waiting.join();

        RwgWorkerPool<Integer> closing = new RwgWorkerPool<>(Collections.singleton(1), 1);
        CompletableFuture<?> queued = closing.submit(executor::add, worker -> { throw new AssertionError(); });
        CompletableFuture<?> pending = closing.submit(executor::add, worker -> { throw new AssertionError(); });
        closing.close();
        assert queued.isCompletedExceptionally() && pending.isCompletedExceptionally();
        executor.removeFirst().run();

        CompletableFuture<?> rejected = pool.submit(task -> { throw new RejectedExecutionException(); },
                worker -> { throw new AssertionError(); });
        assert rejected.isCompletedExceptionally();
        CompletableFuture<?> failing = pool.submit(Runnable::run, worker -> { throw new IllegalStateException(); });
        assert failing.isCompletedExceptionally();
        CompletableFuture<?>[] observed = new CompletableFuture<?>[1];
        CompletableFuture<?> running = pool.submit(executor::add, worker -> {
            pool.close();
            assert !observed[0].isDone();
        });
        observed[0] = running;
        executor.removeFirst().run();
        running.join();
        assert pool.submit(Runnable::run, worker -> { throw new AssertionError(); }).isCompletedExceptionally();
        System.out.println("RWG worker admission, handoff, shutdown and rejection checks passed");
    }

    private static void assertWorker(int actual, int expected) {
        assert actual == expected;
    }
}

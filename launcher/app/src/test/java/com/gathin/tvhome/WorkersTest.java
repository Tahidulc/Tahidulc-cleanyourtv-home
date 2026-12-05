package com.gathin.tvhome;

import org.junit.Test;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Home's worker threads: named, at most n of them, never holding the process (Workers). */
public class WorkersTest {
    @Test public void aPoolsThreadsAreNamedAndNoMoreThanAsked() throws InterruptedException {
        ExecutorService pool = Workers.pool("home-pics", 3);
        Set<String> names = ConcurrentHashMap.newKeySet();
        Set<Boolean> daemon = ConcurrentHashMap.newKeySet();
        CountDownLatch done = new CountDownLatch(30);
        for (int i = 0; i < 30; i++) {
            pool.execute(() -> {
                names.add(Thread.currentThread().getName());
                daemon.add(Thread.currentThread().isDaemon());
                done.countDown();
            });
        }
        assertTrue(done.await(5, TimeUnit.SECONDS));
        pool.shutdown();
        assertTrue(names.size() <= 3);
        for (String n : names) assertTrue(n, n.matches("home-pics-[123]"));
        assertEquals(Set.of(true), daemon);
    }

    @Test public void oneIsASingleThread() throws InterruptedException {
        ExecutorService one = Workers.one("recap-io");
        Set<String> names = ConcurrentHashMap.newKeySet();
        CountDownLatch done = new CountDownLatch(10);
        for (int i = 0; i < 10; i++) one.execute(() -> { names.add(Thread.currentThread().getName()); done.countDown(); });
        assertTrue(done.await(5, TimeUnit.SECONDS));
        one.shutdown();
        assertEquals(Set.of("recap-io-1"), names);
    }
}

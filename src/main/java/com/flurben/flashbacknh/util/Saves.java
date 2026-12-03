package com.flurben.flashbacknh.util;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.flurben.flashbacknh.FlashbackNH;

/**
 * Threads writing replays. Minecraft ends with System.exit, which stops every thread where it is, so it has to wait for
 * these first.
 */
public final class Saves {

    private static final long LIMIT_MS = 120_000;
    private static final List<Thread> RUNNING = new CopyOnWriteArrayList<>();

    private Saves() {}

    public static void start(String name, Runnable save) {
        RUNNING.removeIf(t -> !t.isAlive());
        Thread t = new Thread(save, name);
        t.start();
        RUNNING.add(t);
    }

    /** Waits until everything is written, or for two minutes. */
    public static void finish() {
        long end = System.currentTimeMillis() + LIMIT_MS;
        for (Thread t : RUNNING) {
            if (!t.isAlive()) continue;
            FlashbackNH.LOG.info("Waiting for {} before closing the game", t.getName());
            try {
                t.join(Math.max(1, end - System.currentTimeMillis()));
            } catch (InterruptedException e) {
                Thread.currentThread()
                    .interrupt();
                return;
            }
            if (t.isAlive()) FlashbackNH.LOG.warn("{} did not finish in time", t.getName());
        }
    }
}

package edu.javaschool.visualization;

import java.util.concurrent.TimeUnit;

/** Coordinates playback without blocking the Swing event thread. */
final class PlaybackControl {
    private boolean playing;
    private boolean closed;
    private int pendingSteps;
    private int delayMillis;

    PlaybackControl(int delayMillis) {
        this.delayMillis = delayMillis;
    }

    synchronized void play() {
        pendingSteps = 0;
        playing = true;
        notifyAll();
    }

    synchronized void pause() {
        playing = false;
        pendingSteps = 0;
        notifyAll();
    }

    synchronized void next() {
        if (!playing && !closed) {
            pendingSteps++;
            notifyAll();
        }
    }

    synchronized void setDelayMillis(int delayMillis) {
        this.delayMillis = delayMillis;
        notifyAll();
    }

    synchronized void close() {
        closed = true;
        notifyAll();
    }

    synchronized boolean awaitAdvance() throws InterruptedException {
        while (!closed) {
            if (pendingSteps > 0) {
                pendingSteps--;
                return true;
            }
            if (!playing) {
                wait();
                continue;
            }
            long start = System.nanoTime();
            while (playing && !closed) {
                long remaining = TimeUnit.MILLISECONDS.toNanos(delayMillis) - (System.nanoTime() - start);
                if (remaining <= 0) {
                    return true;
                }
                TimeUnit.NANOSECONDS.timedWait(this, remaining);
            }
        }
        return false;
    }
}

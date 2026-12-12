package edu.javaschool.visualization;

import org.junit.jupiter.api.Test;

import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

class PlaybackControlTest {
    @Test
    void nextPlayPauseAndCloseControlAdvancement() throws Exception {
        PlaybackControl playback = new PlaybackControl(0);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<Boolean> first = executor.submit(playback::awaitAdvance);
            assertThrows(TimeoutException.class, () -> first.get(100, TimeUnit.MILLISECONDS));
            playback.next();
            assertTrue(first.get(1, TimeUnit.SECONDS));

            playback.play();
            assertTrue(executor.submit(playback::awaitAdvance).get(1, TimeUnit.SECONDS));
            playback.pause();
            Future<Boolean> paused = executor.submit(playback::awaitAdvance);
            assertThrows(TimeoutException.class, () -> paused.get(100, TimeUnit.MILLISECONDS));
            playback.close();
            assertFalse(paused.get(1, TimeUnit.SECONDS));
        } finally {
            playback.close();
            executor.shutdownNow();
        }
    }

    @Test
    void changingDelayAffectsAutomaticPlayback() throws Exception {
        PlaybackControl playback = new PlaybackControl(10000);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            playback.play();
            Future<Boolean> next = executor.submit(playback::awaitAdvance);
            assertThrows(TimeoutException.class, () -> next.get(100, TimeUnit.MILLISECONDS));
            playback.setDelayMillis(0);
            assertTrue(next.get(1, TimeUnit.SECONDS));
        } finally {
            playback.close();
            executor.shutdownNow();
        }
    }

    @Test
    void pauseDiscardsQueuedLiveSteps() throws Exception {
        PlaybackControl playback = new PlaybackControl(0);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            playback.next();
            playback.pause();
            Future<Boolean> waiting = executor.submit(playback::awaitAdvance);
            assertThrows(TimeoutException.class, () -> waiting.get(100, TimeUnit.MILLISECONDS));
            playback.next();
            assertTrue(waiting.get(1, TimeUnit.SECONDS));
        } finally {
            playback.close();
            executor.shutdownNow();
        }
    }
}

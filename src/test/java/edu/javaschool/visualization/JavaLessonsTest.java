package edu.javaschool.visualization;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JavaLessonsTest {
    private String id(String line) {
        return JavaLessons.match(line).map(JavaLessons.Lesson::id).orElse("none");
    }

    @Test
    void recognizesCommonConstructsInPriorityOrder() {
        assertEquals("print", id("System.out.println(\"hi\" + name);"));
        assertEquals("format", id("System.out.printf(\"%d%n\", n);"));
        assertEquals("new-thread", id("Thread first = new Thread(counter::increment, \"first\");"));
        assertEquals("start-thread", id("first.start();"));
        assertEquals("thread-pool", id("ExecutorService e = Executors.newFixedThreadPool(2);"));
        assertEquals("submit", id("Future<String> f = executor.submit(() -> {"));
        assertEquals("future-get", id("String r = f.get();"));
        assertEquals("async", id("CompletableFuture.supplyAsync(() -> 1, executor)"));
        assertEquals("exceptionally", id("CompletableFuture<String> r = failed.exceptionally(error -> {"));
        assertEquals("throw", id("throw new IllegalStateException(\"boom\");"));
        assertEquals("try-resources", id("try (ExecutorService executor = Executors.newFixedThreadPool(2)) {"));
        assertEquals("loop", id("for (int i = 0; i < 3; i++) {"));
        assertEquals("update", id("count++;"));
        assertEquals("assign", id("int total = a + b;"));
        assertEquals("call", id("compareSubmissionMethods(executor);"));
    }

    @Test
    void doesNotExplainBlankLinesOrComments_butExplainsClosingBraces() {
        assertEquals("block-end", id("}"));
        assertEquals("block-end", id("});"));
        assertTrue(JavaLessons.match("// note").isEmpty());
        assertTrue(JavaLessons.match("").isEmpty());
        assertTrue(JavaLessons.match(null).isEmpty());
    }

    @Test
    void everyLessonHasSubstantiveContent() {
        var lesson = JavaLessons.match("System.out.println(1);").orElseThrow();
        assertFalse(lesson.meaning().isBlank());
        assertTrue(lesson.howJavaHandlesIt().size() >= 3);
        assertFalse(lesson.watchOut().isBlank());
    }
}

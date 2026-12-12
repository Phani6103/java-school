package edu.javaschool.visualization;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SourceProgramTest {
    @TempDir
    Path workspace;

    @Test
    @Timeout(30)
    void compilesAndTracesPackagedSourceInAnyFolder() throws Exception {
        Path folder = Files.createDirectories(workspace.resolve("questions/arrays with spaces"));
        Path source = folder.resolve("Answer.java");
        Files.writeString(source, """
                package practice.arrays;
                public class Answer {
                    public static void main(String[] args) {
                        int answer = 42;
                        System.out.println("answer=" + answer);
                    }
                }
                """);
        String classpath = System.getProperty("java.class.path");
        Path compiled;
        try (SourceProgram program = SourceProgram.compile(source, workspace, classpath)) {
            assertEquals("practice.arrays.Answer", program.mainClass());
            compiled = Path.of(program.classpath(classpath).split(
                    java.util.regex.Pattern.quote(File.pathSeparator), 2)[0]);
            StringBuffer output = new StringBuffer();
            new TraceEngine().run(program.mainClass(), program.classpath(classpath), new TraceEngine.Listener() {
                public void onStep(TraceEngine.Step step) { }
                public void onOutput(String text) { output.append(text); }
                public void onEnd() { }
            });
            assertTrue(output.toString().contains("answer=42"), output.toString());
        }
        assertFalse(Files.exists(compiled));
        assertTrue(Files.exists(source));
    }

    @Test
    void reportsCompileErrorsAndRejectsFilesOutsideWorkspace() throws Exception {
        Path source = workspace.resolve("Broken.java");
        Files.writeString(source, "public class Broken { syntax error }");
        var error = assertThrows(IllegalArgumentException.class,
                () -> SourceProgram.compile(source, workspace, System.getProperty("java.class.path")));
        assertTrue(error.getMessage().contains("line 1"), error.getMessage());

        Path other = Files.createTempFile("outside-workspace-", ".java");
        try {
            assertThrows(IllegalArgumentException.class,
                    () -> SourceProgram.compile(other, workspace, System.getProperty("java.class.path")));
        } finally {
            Files.delete(other);
        }
    }

    @Test
    void explainsMissingSelectedSource() {
        Path source = workspace.resolve("missing/Reference.java");
        var error = assertThrows(IllegalArgumentException.class,
                () -> SourceProgram.compile(source, workspace, System.getProperty("java.class.path")));
        assertTrue(error.getMessage().contains(source.toString()));
        assertTrue(error.getMessage().contains("select its editor tab"));
    }
}

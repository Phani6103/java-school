package edu.javaschool.visualization;

import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.util.JavacTask;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Compiles the selected source without modifying its directory. */
final class SourceProgram implements AutoCloseable {
    private final Path classes;
    private final String mainClass;

    private SourceProgram(Path classes, String mainClass) {
        this.classes = classes;
        this.mainClass = mainClass;
    }

    static SourceProgram compile(Path source, Path workspace, String classpath) throws IOException {
        Path root = workspace.toRealPath();
        Path file;
        try {
            file = source.toRealPath();
        } catch (NoSuchFileException e) {
            throw new IllegalArgumentException("The selected source file could not be found: " + source
                    + "\nOpen a Java file inside this workspace and select its editor tab before starting the visualizer.", e);
        }
        if (!file.startsWith(root) || !Files.isRegularFile(file) || !file.toString().endsWith(".java")) {
            throw new IllegalArgumentException("Select a Java source file inside the workspace: " + source
                    + "\nOpen its editor tab before starting the visualizer.");
        }

        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IllegalStateException("A JDK is required to compile the selected source.");
        }
        String mainClass = findMainClass(compiler, file);
        Path classes = Files.createTempDirectory("java-school-trace-");
        SourceProgram program = new SourceProgram(classes, mainClass);
        try {
            DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
            try (StandardJavaFileManager files = compiler.getStandardFileManager(diagnostics, null, null)) {
                var units = files.getJavaFileObjects(file);
                List<String> options = new ArrayList<>(List.of("-g", "-proc:none", "-d", classes.toString(),
                        "-classpath", classpath, "-sourcepath", sourcePath(file, program.mainClass)));
                if (!compiler.getTask(null, files, diagnostics, options, null, units).call()) {
                    throw new IllegalArgumentException("Compilation failed:\n" + formatDiagnostics(diagnostics));
                }
            }
            if (!Files.isRegularFile(classes.resolve(mainClass.replace('.', '/') + ".class"))) {
                throw new IllegalArgumentException("The selected file must contain a class named "
                        + file.getFileName().toString().replaceFirst("\\.java$", "") + ".");
            }
            return program;
        } catch (IOException | RuntimeException e) {
            try {
                program.close();
            } catch (IOException cleanup) {
                e.addSuppressed(cleanup);
            }
            throw e;
        }
    }

    private static String findMainClass(JavaCompiler compiler, Path file) throws IOException {
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager files = compiler.getStandardFileManager(diagnostics, null, null)) {
            JavacTask parser = (JavacTask) compiler.getTask(new StringWriter(), files, diagnostics,
                    List.of("-proc:none"), null, files.getJavaFileObjects(file));
            CompilationUnitTree unit = parser.parse().iterator().next();
            if (diagnostics.getDiagnostics().stream().anyMatch(d -> d.getKind() == Diagnostic.Kind.ERROR)) {
                throw new IllegalArgumentException("Compilation failed:\n" + formatDiagnostics(diagnostics));
            }
            String name = file.getFileName().toString();
            name = name.substring(0, name.length() - ".java".length());
            return unit.getPackageName() == null ? name : unit.getPackageName() + "." + name;
        }
    }

    private static String sourcePath(Path file, String mainClass) {
        Path sourceRoot = file.getParent();
        String[] parts = mainClass.split("\\.");
        for (int i = parts.length - 2; i >= 0; i--) {
            if (sourceRoot == null || sourceRoot.getFileName() == null
                    || !sourceRoot.getFileName().toString().equals(parts[i])) {
                return file.getParent().toString();
            }
            sourceRoot = sourceRoot.getParent();
        }
        return sourceRoot.toString();
    }

    private static String formatDiagnostics(DiagnosticCollector<JavaFileObject> diagnostics) {
        return diagnostics.getDiagnostics().stream()
                .filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
                .map(d -> "line " + d.getLineNumber() + ": " + d.getMessage(null))
                .collect(Collectors.joining("\n"));
    }

    String mainClass() {
        return mainClass;
    }

    String classpath(String projectClasspath) {
        return classes + java.io.File.pathSeparator + projectClasspath;
    }

    @Override
    public void close() throws IOException {
        try (Stream<Path> paths = Files.walk(classes)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }
}

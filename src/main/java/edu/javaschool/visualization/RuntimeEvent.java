package edu.javaschool.visualization;

/**
 * A fact recorded from the running JVM between two debugger stops.
 * {@code afterStep} is the last stop reported on any thread when it was recorded.
 */
public record RuntimeEvent(long seq, int afterStep, Kind kind, long threadId, String threadName,
                           String className, String method, int line, int depth,
                           String detail, String extra) {
    public enum Kind { CALL, RETURN, EXCEPTION, THREAD_STARTED, THREAD_ENDED, PRINTED }

    /** One stack frame of a thread at a stop. */
    public record Frame(String className, String method, int line) {
        public boolean isUserCode() {
            return !isLibraryClass(className);
        }
    }

    public static boolean isLibraryClass(String className) {
        return className.startsWith("java.") || className.startsWith("javax.") || className.startsWith("jdk.")
                || className.startsWith("sun.") || className.startsWith("com.sun.");
    }

    public static String simpleName(String className) {
        String name = className.substring(className.lastIndexOf('.') + 1);
        int nested = name.lastIndexOf('$');
        return nested >= 0 && nested + 1 < name.length() && !Character.isDigit(name.charAt(nested + 1))
                ? name.substring(nested + 1) : name;
    }

    /** Readable method label, e.g. {@code Demo.run()} or {@code lambda in main}. */
    public static String label(String className, String method) {
        String type = simpleName(className);
        if (method.equals("<init>")) return "new " + type + "()";
        if (method.equals("<clinit>")) return type + " static initializer()";
        if (method.startsWith("lambda$")) {
            int end = method.lastIndexOf('$');
            String owner = end > "lambda$".length() ? method.substring("lambda$".length(), end) : "?";
            return "lambda in " + type + "." + owner + "()";
        }
        return type + "." + method + "()";
    }
}

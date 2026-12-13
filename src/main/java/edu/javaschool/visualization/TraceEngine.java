package edu.javaschool.visualization;

import com.sun.jdi.*;
import com.sun.jdi.connect.*;
import com.sun.jdi.event.*;
import com.sun.jdi.request.*;

import java.io.*;
import java.util.*;

/** Runs a class in a child JVM and reports every executed source line (with local variables) via JDI. */
public class TraceEngine {

    /**
     * One stop before a source line runs. {@code events} are the facts recorded on this thread since its
     * previous stop, so they describe what running the previous line did.
     */
    public record Step(int number, long threadId, String threadName, String className, String method, int line, int depth,
                       Map<String, String> locals, Map<String, Double> numbers,
                       List<ValueSnapshot> values, List<RuntimeEvent.Frame> stack,
                       List<RuntimeEvent> events, int droppedEvents) {
        public Step(int number, long threadId, String threadName, String className, String method, int line, int depth,
                    Map<String, String> locals, Map<String, Double> numbers, List<ValueSnapshot> values) {
            this(number, threadId, threadName, className, method, line, depth, locals, numbers, values,
                    List.of(), List.of(), 0);
        }
    }

    public interface Listener {
        void onStep(Step step);
        void onOutput(String text);
        void onEnd();
        default boolean wantsSnapshots() { return false; }
        /** Events recorded after a thread's last stop, such as the end of a thread. */
        default void onTrailingEvents(List<RuntimeEvent> events) { }
    }

    private static final String[] EXCLUDED = {"java.*", "javax.*", "jdk.*", "sun.*", "com.sun.*"};
    private static final int MAX_ELEMENTS = 20;
    private static final int MAX_PENDING_EVENTS = 60;
    private static final int MAX_STACK_FRAMES = 24;
    private static final int MAX_TEXT = 160;
    private static final Set<String> PRINT_METHODS = Set.of("print", "println", "printf", "format");

    private volatile boolean stopped;
    private volatile VirtualMachine virtualMachine;
    private final Map<Long, List<RuntimeEvent>> pending = new LinkedHashMap<>();
    private final Map<Long, Integer> dropped = new HashMap<>();
    private long sequence;
    private int counter;

    public void stop() {
        stopped = true;
        VirtualMachine vm = virtualMachine;
        if (vm != null) {
            try {
                vm.exit(0);
            } catch (VMDisconnectedException ignored) {
                // The debuggee may already have exited.
            }
        }
    }

    public void run(String mainClass, String classpath, Listener listener) throws Exception {
        LaunchingConnector connector = Bootstrap.virtualMachineManager().defaultConnector();
        Map<String, Connector.Argument> args = connector.defaultArguments();
        args.get("main").setValue(mainClass);
        args.get("options").setValue("-cp \"" + classpath.replace("\"", "\\\"") + "\"");
        VirtualMachine vm = connector.launch(args);
        virtualMachine = vm;

        Thread stdout = pump(vm.process().getInputStream(), listener);
        Thread stderr = pump(vm.process().getErrorStream(), listener);

        ClassPrepareRequest prepare = vm.eventRequestManager().createClassPrepareRequest();
        prepare.addClassFilter(mainClass);
        prepare.enable();
        ThreadStartRequest threadStart = vm.eventRequestManager().createThreadStartRequest();

        counter = 0;
        sequence = 0;
        pending.clear();
        dropped.clear();
        try {
            EventSet set;
            while (!stopped && (set = vm.eventQueue().remove()) != null) {
                for (Event event : set) {
                    if (event instanceof ClassPrepareEvent cpe) {
                        Method main = cpe.referenceType().methodsByName("main", "([Ljava/lang/String;)V").stream()
                                .filter(method -> method.isPublic() && method.isStatic())
                                .findFirst()
                                .orElseThrow(() -> new IllegalArgumentException(
                                        mainClass + " must have public static void main(String[] args)."));
                        BreakpointRequest bp = vm.eventRequestManager()
                                .createBreakpointRequest(main.allLineLocations().get(0));
                        bp.addThreadFilter(cpe.thread());
                        bp.enable();
                        prepare.disable();
                    } else if (event instanceof BreakpointEvent be) {
                        vm.eventRequestManager().deleteEventRequest(be.request());
                        threadStart.enable();
                        enableRuntimeRequests(vm);
                        requestStep(vm, be.thread());
                        listener.onStep(describe(++counter, be.thread(), listener.wantsSnapshots()));
                    } else if (event instanceof StepEvent se) {
                        vm.eventRequestManager().deleteEventRequest(se.request());
                        requestStep(vm, se.thread());
                        if (se.location().lineNumber() > 0) {
                            listener.onStep(describe(++counter, se.thread(), listener.wantsSnapshots()));
                        }
                    } else if (event instanceof ThreadStartEvent start) {
                        record(start.thread(), RuntimeEvent.Kind.THREAD_STARTED, "", "", 0, 0,
                                "Thread started", "");
                        requestStep(vm, start.thread());
                    } else if (event instanceof ThreadDeathEvent death) {
                        record(death.thread(), RuntimeEvent.Kind.THREAD_ENDED, "", "", 0, 0,
                                "Thread finished", "");
                    } else if (event instanceof MethodEntryEvent entry) {
                        captureSafely(() -> handleEntry(entry));
                    } else if (event instanceof MethodExitEvent exit) {
                        captureSafely(() -> handleExit(exit));
                    } else if (event instanceof ExceptionEvent exception) {
                        captureSafely(() -> handleException(exception));
                    } else if (event instanceof VMDeathEvent || event instanceof VMDisconnectEvent) {
                        return;
                    }
                }
                set.resume();
            }
        } catch (VMDisconnectedException ignored) {
        } finally {
            try {
                vm.exit(0);
            } catch (VMDisconnectedException ignored) {
                // Normal completion disconnects the VM first.
            }
            virtualMachine = null;
            stdout.join();
            stderr.join();
            List<RuntimeEvent> trailing = new ArrayList<>();
            pending.values().forEach(trailing::addAll);
            pending.clear();
            trailing.sort(Comparator.comparingLong(RuntimeEvent::seq));
            if (!trailing.isEmpty()) listener.onTrailingEvents(List.copyOf(trailing));
            listener.onEnd();
        }
    }

    private void enableRuntimeRequests(VirtualMachine vm) {
        EventRequestManager manager = vm.eventRequestManager();
        MethodEntryRequest entry = manager.createMethodEntryRequest();
        for (String ex : EXCLUDED) entry.addClassExclusionFilter(ex);
        entry.enable();
        if (vm.canGetMethodReturnValues()) {
            MethodExitRequest exit = manager.createMethodExitRequest();
            for (String ex : EXCLUDED) exit.addClassExclusionFilter(ex);
            exit.enable();
        }
        MethodEntryRequest prints = manager.createMethodEntryRequest();
        prints.addClassFilter("java.io.PrintStream");
        prints.enable();
        manager.createExceptionRequest(null, true, true).enable();
        manager.createThreadDeathRequest().enable();
    }

    private interface Capture {
        void run() throws Exception;
    }

    private void captureSafely(Capture capture) {
        try {
            capture.run();
        } catch (VMDisconnectedException e) {
            throw e;
        } catch (Exception ignored) {
            // Extra context must never stop the trace; the step itself is still reported.
        }
    }

    private void record(ThreadReference thread, RuntimeEvent.Kind kind, String className, String method,
                        int line, int depth, String detail, String extra) {
        List<RuntimeEvent> list = pending.computeIfAbsent(thread.uniqueID(), id -> new ArrayList<>());
        if (list.size() >= MAX_PENDING_EVENTS) {
            dropped.merge(thread.uniqueID(), 1, Integer::sum);
            return;
        }
        list.add(new RuntimeEvent(++sequence, counter, kind, thread.uniqueID(), thread.name(),
                className, method, line, depth, limit(detail), limit(extra)));
    }

    /** Drops package names, e.g. java.util.ArrayList@5 becomes ArrayList@5. */
    private static String shorten(String text) {
        return text.replaceAll("\\b(?:[a-z][a-z0-9_]*\\.)+(?=[A-Z])", "");
    }

    private static String limit(String text) {
        return text.length() <= MAX_TEXT ? text : text.substring(0, MAX_TEXT) + "...";
    }

    private void handleEntry(MethodEntryEvent entry) throws Exception {
        ThreadReference thread = entry.thread();
        Method method = entry.method();
        String declaring = method.declaringType().name();
        int frames = thread.frameCount();
        if (isLambdaAdapter(declaring)) return;
        Location callerLocation = callerOf(thread, frames);
        String caller = callerLocation == null ? ""
                : callerLocation.declaringType().name() + "." + callerLocation.method().name();
        if (declaring.equals("java.io.PrintStream")) {
            boolean nested = callerLocation != null && callerLocation.declaringType().name().equals(declaring);
            if (nested || !PRINT_METHODS.contains(method.name())) return;
            record(thread, RuntimeEvent.Kind.PRINTED, callerLocation == null ? "" : callerLocation.declaringType().name(),
                    callerLocation == null ? "" : callerLocation.method().name(),
                    callerLocation == null ? 0 : callerLocation.lineNumber(), frames,
                    printedText(thread.frame(0)), method.name());
            return;
        }
        record(thread, RuntimeEvent.Kind.CALL, declaring, method.name(), method.location() == null ? 0
                : method.location().lineNumber(), frames, arguments(thread.frame(0), method), caller);
    }

    private static boolean isLambdaAdapter(String className) {
        return className.contains("$$Lambda");
    }

    /** The nearest calling frame, skipping the JVM's synthetic lambda adapter classes. */
    private static Location callerOf(ThreadReference thread, int frames) throws IncompatibleThreadStateException {
        for (int i = 1; i < frames && i <= 4; i++) {
            Location location = thread.frame(i).location();
            if (!isLambdaAdapter(location.declaringType().name())) return location;
        }
        return null;
    }

    private void handleExit(MethodExitEvent exit) throws Exception {
        if (isLambdaAdapter(exit.method().declaringType().name())) return;
        Method method = exit.method();
        ThreadReference thread = exit.thread();
        Value value = exit.returnValue();
        record(thread, RuntimeEvent.Kind.RETURN, method.declaringType().name(), method.name(),
                exit.location().lineNumber(), thread.frameCount(),
                value instanceof VoidValue ? "void" : shorten(format(value)), "");
    }

    private void handleException(ExceptionEvent event) throws Exception {
        Location thrown = event.location();
        Location caught = event.catchLocation();
        boolean userThrow = !RuntimeEvent.isLibraryClass(thrown.declaringType().name());
        boolean userCatch = caught != null && !RuntimeEvent.isLibraryClass(caught.declaringType().name());
        if (!userThrow && !userCatch) return;
        ObjectReference exception = event.exception();
        String message = "";
        Field field = exception.referenceType().fieldByName("detailMessage");
        if (field != null && exception.getValue(field) instanceof StringReference text) message = text.value();
        String type = exception.referenceType().name();
        String where = caught == null ? "not caught by any handler"
                : "caught in " + RuntimeEvent.label(caught.declaringType().name(), caught.method().name())
                + " (line " + caught.lineNumber() + ")";
        record(event.thread(), RuntimeEvent.Kind.EXCEPTION, thrown.declaringType().name(), thrown.method().name(),
                thrown.lineNumber(), event.thread().frameCount(),
                message.isEmpty() ? type : type + ": " + message, where);
    }

    private String printedText(StackFrame frame) throws Exception {
        List<Value> values = frame.getArgumentValues();
        if (values.isEmpty()) return "";
        Value first = values.get(0);
        if (first instanceof StringReference text) return text.value();
        if (first == null) return "null";
        if (first instanceof PrimitiveValue primitive) return primitive.toString();
        return "(" + ((ObjectReference) first).referenceType().name() + " object)";
    }

    private String arguments(StackFrame frame, Method method) throws Exception {
        List<Value> values = frame.getArgumentValues();
        List<String> names = new ArrayList<>();
        try {
            for (LocalVariable argument : method.arguments()) names.add(argument.name());
        } catch (AbsentInformationException ignored) {
            // Falls back to positional names.
        }
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < values.size() && i < 6; i++) {
            parts.add((i < names.size() ? names.get(i) : "arg" + i) + "=" + shorten(format(values.get(i))));
        }
        if (values.size() > 6) parts.add("...");
        return String.join(", ", parts);
    }

    private void requestStep(VirtualMachine vm, ThreadReference thread) {
        StepRequest step = vm.eventRequestManager()
                .createStepRequest(thread, StepRequest.STEP_LINE, StepRequest.STEP_INTO);
        for (String ex : EXCLUDED) step.addClassExclusionFilter(ex);
        step.addCountFilter(1);
        step.enable();
    }

    private Step describe(int number, ThreadReference thread, boolean captureValues) throws IncompatibleThreadStateException {
        StackFrame frame = thread.frame(0);
        Location loc = frame.location();
        Map<String, String> locals = new LinkedHashMap<>();
        Map<String, Double> numbers = new LinkedHashMap<>();
        try {
            for (LocalVariable v : frame.visibleVariables()) {
                Value value = frame.getValue(v);
                locals.put(v.name(), format(value));
                addObjectFields(v.name(), value, locals, numbers);
                if (value instanceof IntegerValue || value instanceof LongValue
                        || value instanceof DoubleValue || value instanceof ShortValue
                        || value instanceof FloatValue || value instanceof ByteValue) {
                    numbers.put(v.name(), ((PrimitiveValue) value).doubleValue());
                }
            }
        } catch (AbsentInformationException ignored) {
            locals.put("(debug information)", "Local variable information unavailable");
        }
        addObjectFields("this", frame.thisObject(), locals, numbers);
        int frameCount = thread.frameCount();
        List<RuntimeEvent.Frame> stack = new ArrayList<>();
        for (StackFrame stackFrame : thread.frames(0, Math.min(frameCount, MAX_STACK_FRAMES))) {
            Location at = stackFrame.location();
            if (isLambdaAdapter(at.declaringType().name())) continue;
            stack.add(new RuntimeEvent.Frame(at.declaringType().name(), at.method().name(), at.lineNumber()));
        }
        List<RuntimeEvent> events = pending.remove(thread.uniqueID());
        int lost = dropped.getOrDefault(thread.uniqueID(), 0);
        dropped.remove(thread.uniqueID());
        return new Step(number, thread.uniqueID(), thread.name(), loc.declaringType().name(), loc.method().name(), loc.lineNumber(),
                frameCount, Collections.unmodifiableMap(new LinkedHashMap<>(locals)),
                Collections.unmodifiableMap(new LinkedHashMap<>(numbers)),
                captureValues ? ValueSnapshot.capture(thread) : List.of(), List.copyOf(stack),
                events == null ? List.of() : List.copyOf(events), lost);
    }

    private void addObjectFields(String name, Value value, Map<String, String> locals,
                                 Map<String, Double> numbers) {
        if (!(value instanceof ObjectReference object) || value instanceof ArrayReference
                || value instanceof StringReference || object.referenceType().name().startsWith("java.")) {
            return;
        }
        for (Field field : object.referenceType().allFields()) {
            if (field.isStatic() || field.isSynthetic()) continue;
            Value fieldValue = object.getValue(field);
            String fieldName = name + "." + field.name();
            locals.put(fieldName, format(fieldValue));
            if (fieldValue instanceof PrimitiveValue primitive && !(fieldValue instanceof BooleanValue)
                    && !(fieldValue instanceof CharValue)) {
                numbers.put(fieldName, primitive.doubleValue());
            }
        }
    }

    private String format(Value value) {
        return format(value, new HashSet<>(), 0);
    }

    private String format(Value value, Set<Long> path, int depth) {
        if (value == null) return "null";
        if (value instanceof StringReference s) return ValueSnapshot.quote(s.value());
        if (value instanceof ArrayReference arr) {
            if (!path.add(arr.uniqueID())) return "[cycle]";
            if (depth >= 8) {
                path.remove(arr.uniqueID());
                return "[depth limit]";
            }
            StringBuilder sb = new StringBuilder("[");
            int n = Math.min(arr.length(), MAX_ELEMENTS);
            for (int i = 0; i < n; i++) sb.append(i > 0 ? ", " : "").append(format(arr.getValue(i), path, depth + 1));
            if (arr.length() > n) sb.append(", ...");
            path.remove(arr.uniqueID());
            return sb.append("]").toString();
        }
        if (value instanceof ObjectReference o) return o.referenceType().name() + "@" + o.uniqueID();
        return value.toString();
    }

    private Thread pump(InputStream in, Listener listener) {
        Thread t = new Thread(() -> {
            try (Reader r = new InputStreamReader(in)) {
                char[] buf = new char[1024];
                int n;
                while ((n = r.read(buf)) > 0) listener.onOutput(new String(buf, 0, n));
            } catch (IOException e) {
                listener.onOutput("[Could not read program output: " + e.getMessage() + "]\n");
            }
        }, "trace-output");
        t.setDaemon(true);
        t.start();
        return t;
    }
}

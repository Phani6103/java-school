package edu.javaschool.visualization;

import com.sun.jdi.*;
import com.sun.jdi.connect.*;
import com.sun.jdi.event.*;
import com.sun.jdi.request.*;

import java.io.*;
import java.util.*;

/** Runs a class in a child JVM and reports every executed source line (with local variables) via JDI. */
public class TraceEngine {

    public record Step(int number, long threadId, String threadName, String className, String method, int line, int depth,
                       Map<String, String> locals, Map<String, Double> numbers,
                       List<ValueSnapshot> values) {}

    public interface Listener {
        void onStep(Step step);
        void onOutput(String text);
        void onEnd();
        default boolean wantsSnapshots() { return false; }
    }

    private static final String[] EXCLUDED = {"java.*", "javax.*", "jdk.*", "sun.*", "com.sun.*"};
    private static final int MAX_ELEMENTS = 20;

    private volatile boolean stopped;
    private volatile VirtualMachine virtualMachine;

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

        int counter = 0;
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
                        requestStep(vm, be.thread());
                        listener.onStep(describe(++counter, be.thread(), listener.wantsSnapshots()));
                    } else if (event instanceof StepEvent se) {
                        vm.eventRequestManager().deleteEventRequest(se.request());
                        requestStep(vm, se.thread());
                        if (se.location().lineNumber() > 0) {
                            listener.onStep(describe(++counter, se.thread(), listener.wantsSnapshots()));
                        }
                    } else if (event instanceof ThreadStartEvent start) {
                        requestStep(vm, start.thread());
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
            listener.onEnd();
        }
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
        return new Step(number, thread.uniqueID(), thread.name(), loc.declaringType().name(), loc.method().name(), loc.lineNumber(),
                thread.frameCount(), Collections.unmodifiableMap(new LinkedHashMap<>(locals)),
                Collections.unmodifiableMap(new LinkedHashMap<>(numbers)),
                captureValues ? ValueSnapshot.capture(thread) : List.of());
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

package edu.javaschool.visualization;

import com.sun.jdi.*;
import com.sun.jdi.connect.*;
import com.sun.jdi.event.*;
import com.sun.jdi.request.*;

import java.io.*;
import java.util.*;

/** Runs a class in a child JVM and reports every executed source line (with local variables) via JDI. */
public class TraceEngine {

    public record Step(int number, String className, String method, int line, int depth,
                       Map<String, String> locals, Map<String, Double> numbers) {}

    public interface Listener {
        void onStep(Step step);
        void onOutput(String text);
        void onEnd();
    }

    private static final String[] EXCLUDED = {"java.*", "javax.*", "jdk.*", "sun.*", "com.sun.*"};
    private static final int MAX_ELEMENTS = 20;

    private volatile boolean stopped;

    public void stop() { stopped = true; }

    public void run(String mainClass, String classpath, Listener listener) throws Exception {
        LaunchingConnector connector = Bootstrap.virtualMachineManager().defaultConnector();
        Map<String, Connector.Argument> args = connector.defaultArguments();
        args.get("main").setValue(mainClass);
        args.get("options").setValue("-cp " + classpath);
        VirtualMachine vm = connector.launch(args);

        pump(vm.process().getInputStream(), listener);
        pump(vm.process().getErrorStream(), listener);

        ClassPrepareRequest prepare = vm.eventRequestManager().createClassPrepareRequest();
        prepare.addClassFilter(mainClass);
        prepare.enable();

        int counter = 0;
        try {
            EventSet set;
            while (!stopped && (set = vm.eventQueue().remove()) != null) {
                for (Event event : set) {
                    if (event instanceof ClassPrepareEvent cpe) {
                        Method main = cpe.referenceType().methodsByName("main").get(0);
                        BreakpointRequest bp = vm.eventRequestManager()
                                .createBreakpointRequest(main.allLineLocations().get(0));
                        bp.addThreadFilter(cpe.thread());
                        bp.enable();
                        prepare.disable();
                    } else if (event instanceof BreakpointEvent be) {
                        vm.eventRequestManager().deleteEventRequest(be.request());
                        requestStep(vm, be.thread());
                        listener.onStep(describe(++counter, be.thread()));
                    } else if (event instanceof StepEvent se) {
                        vm.eventRequestManager().deleteEventRequest(se.request());
                        requestStep(vm, se.thread());
                        listener.onStep(describe(++counter, se.thread()));
                    } else if (event instanceof VMDeathEvent || event instanceof VMDisconnectEvent) {
                        return;
                    }
                }
                set.resume();
            }
        } catch (VMDisconnectedException ignored) {
        } finally {
            if (stopped) {
                try { vm.exit(0); } catch (Exception ignored) { }
            }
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

    private Step describe(int number, ThreadReference thread) throws IncompatibleThreadStateException {
        StackFrame frame = thread.frame(0);
        Location loc = frame.location();
        Map<String, String> locals = new LinkedHashMap<>();
        Map<String, Double> numbers = new LinkedHashMap<>();
        try {
            for (LocalVariable v : frame.visibleVariables()) {
                Value value = frame.getValue(v);
                locals.put(v.name(), format(value));
                if (value instanceof IntegerValue || value instanceof LongValue
                        || value instanceof DoubleValue || value instanceof ShortValue
                        || value instanceof FloatValue || value instanceof ByteValue) {
                    numbers.put(v.name(), ((PrimitiveValue) value).doubleValue());
                }
            }
        } catch (AbsentInformationException ignored) {
        }
        return new Step(number, loc.declaringType().name(), loc.method().name(), loc.lineNumber(),
                thread.frameCount(), locals, numbers);
    }

    private String format(Value value) {
        if (value == null) return "null";
        if (value instanceof StringReference s) return "\"" + s.value() + "\"";
        if (value instanceof ArrayReference arr) {
            StringBuilder sb = new StringBuilder("[");
            int n = Math.min(arr.length(), MAX_ELEMENTS);
            for (int i = 0; i < n; i++) sb.append(i > 0 ? ", " : "").append(format(arr.getValue(i)));
            if (arr.length() > n) sb.append(", ...");
            return sb.append("]").toString();
        }
        if (value instanceof ObjectReference o) return o.referenceType().name() + "@" + o.uniqueID();
        return value.toString();
    }

    private void pump(InputStream in, Listener listener) {
        Thread t = new Thread(() -> {
            try (Reader r = new InputStreamReader(in)) {
                char[] buf = new char[1024];
                int n;
                while ((n = r.read(buf)) > 0) listener.onOutput(new String(buf, 0, n));
            } catch (IOException ignored) { }
        }, "trace-output");
        t.setDaemon(true);
        t.start();
    }
}

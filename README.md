Requires JDK 25.

## Java visual playground

Use the [JavaWiz VS Code extension](https://marketplace.visualstudio.com/items?itemName=SSW-JKU.javawiz)
to write Java in the editor and explore its execution visually, without adding
instrumentation to your code. Install the recommended extension when VS Code
prompts you. JavaWiz requires VS Code 1.87+ and JDK 25 or newer: `java` and
`javac` should use the same JDK, or set `java.jdt.ls.java.home` in VS Code.

1. Open [LinkedListPlayground.java](src/main/java/edu/javaschool/visualization/LinkedListPlayground.java)
   or [BinaryTreePlayground.java](src/main/java/edu/javaschool/visualization/BinaryTreePlayground.java).
2. Click **Debug with JavaWiz** above `main` (or right-click in the editor and
   choose it). Use the visualization selection buttons to open **List** or
   **Tree**, along with **Flowchart**, **Memory**, or **Tabular**.
3. If a data-structure view is empty, open its gear/settings and select the
   appropriate classes:
   - List: list class `LearningList`, node class `ListNode`, next field `next`,
     value field `val`.
   - Tree: tree class `LearningTree`, node class `TreeNode`, child fields `left`
     and `right`, value field `val`.
   Deselect unrelated node classes if they are selected. Step until the nodes
   have been created; there is nothing to draw before then.
4. Click the JavaWiz panel and use **Right** to step over, **Down** to step
   into your own method, **Up** to step out, and **Left** to revisit a previous
   step. The yellow restart button starts again. The **Help** button describes
   the controls. JavaWiz is step-oriented; it does not promise automatic play.

Try stepping into `append` and `sum` and follow `current` through the list.
For the tree, step into `insertAt` to see recursive calls and branches, then
follow `current` during `contains`. Edit the values or add your own methods,
save, and start a new JavaWiz session. The **Array** view works well with
[BubbleSortDemo.java](src/main/java/edu/javaschool/visualization/BubbleSortDemo.java);
**Sequence Diagram** and **Event History** offer other perspectives.

For your own programs, open the file containing `main` and use the same
workflow. Configure node types and field names in each view as needed. JavaWiz
is a beginner-oriented debugger and may not support every Java feature. Running
code executes it locally with your normal user permissions, so run trusted code.
See the [JavaWiz guide](https://javawiz.net/) for all available views.

Code Optimizations:
Streams, ParallelSteams
2. ConcurrentHashMap
3. CompletableFuture
4. Kafka topics
5. gzip compression
6. 


Infrastructure:
Scaling
CDN
Load Balancer
JVisualVM and Yourkit


Legacy System to New 
Analysis
2. Engage with stakeholders
3. Modularization:
    - Identify tightly coupled component
    - 
Database Refactoring:
    - Single Large database to indenpendent databases.
    - Shraded Database using Redis
Backword Compatibility:
    - Update API Gateway to support the existing urls
Performance Testing and Optimizting:
    - JMeter
    - Caching
Stakeholders Concerns:
    - 
Singleton
Factory
JUnit
Mockito
Sonarqube in CICD pipelines

JIT compilor
JWT (JSON Web Token)

## Automatic playback with LiveTracer

LiveTracer is a **separate window** from JavaWiz. It can step automatically and
show the currently executing thread.

### One-click playback from VS Code

1. Open this repository as a folder in VS Code. JDK 25, Maven, and the Java
   debugger extension are required.
2. Open [TwoSum.java](questions/arrays/TwoSum.java), or create and open your own
   `.java` file anywhere inside the repository. The file should contain a class
   with the same name as the file and a `public static void main(String[] args)`
   method.
3. Click **Run and Debug** (the play/bug icon in the left activity bar). In the
   dropdown at the top, choose **Visualize current Java file**. This selection
   is normally remembered, so you only need to choose it once.
4. With the Java file active in the editor, click the green **Start Debugging**
   triangle beside that dropdown, or press **F5**. VS Code saves edited files
   before the build. The visualizer compiles the active file into a temporary
   directory and starts paused at the first line. Click **Next** or **Play**
   when you are ready.
   The visualizer uses the currently selected editor tab, not the most recently
   edited file. If a Java library tab such as `Reference.java` is selected,
   switch back to your own `.java` file before pressing **F5**.
5. In the **Java School Live Tracer** window:
   - Click **Pause**, then **Previous** or **Next** to inspect recorded steps.
     **Latest** returns to the most recent step. **Play** replays recorded
     steps and then continues the live program; the slider controls its speed.
     The delay in milliseconds is shown beside the slider.
   - The default **Animation** tab is one interactive page that works for any
     program. **Live: step by step** has three parts:
     - **Live stage**: a lane per thread (each card is an observed source
       line; the dot moves to the next recorded step), the selected thread's
       **call stack** (frames slide in when a method is called and out when it
       returns; dashed grey frames are JDK code such as `FutureTask.run`), and
       a **console** rebuilt from the `System.out` print calls seen up to the
       selected step.
     - **Story**: every step, thread start/end and the end of the program in
       order. Each step shows its source line and what running it did. **Click
       a step** (or use Up/Down) to jump the replay there. Steps after the
       selected one are dimmed.
     - **Deep dive**: for the selected step, *In short*; **What actually
       happened** (green, observed: calls with arguments and return values,
       prints, exceptions and who caught them, thread events); **What this line
       does** (grey, a general Java explanation of the construct such as
       printing, threads, executors, `CompletableFuture`, try/catch, loops);
       what the call stack tells us (for example, that a thread is a pool worker
       running a `FutureTask`, or that a method is recursing); variables before
       and after; and the full call stack.
     **Summary: the whole run** pictures the run: thread lifelines with call,
     print and exception markers, key moments, a call tree with return values,
     exceptions (thrown where, caught where), an output timeline, and numeric
     variables over time. Click any item to jump back to that step. The button
     shows *(ready)* when the program has finished.
     **Observed** facts are recorded from the running JVM. **Java concept** text
     is a built-in explanation of what a construct normally does; it is not
     measured and it never claims a result. A stop is **before** its line runs,
     so what a line did is shown from the following stop on that thread.
     Try [ExecutorServiceDemo.java](src/main/java/edu/javaschool/visualization/ExecutorServiceDemo.java)
     to see the main and pool threads. A worker lane appears once a source step
     is recorded for it. The end marker means the trace has ended.
     In its CompletableFuture error-handling section, a comparison appears
     above the lanes: all three handlers receive the same failed input.
     `exceptionally` and `handle` return replacement values; `whenComplete`
     observes the error and, in this example, the result stays failed. The
     displayed states come from the selected snapshot and update during replay.
     This comparison is specific to the example, not a general detector for
     arbitrary CompletableFuture chains. A missing or truncated snapshot is
     shown as not visible or unknown, not as success or failure.
   - **Variables** shows locals at the selected step. **Memory** shows object
     and array references; an `@400` or `#400` label is an object identity in
     that debug session, not a variable value or number of threads. The other
     tabs remain available: **Objects**, **List**, **Tree**, **Arrays**,
     **Chart**, and **Output (live)**. List, Tree, and Arrays open as diagrams;
     select **Details** within those tabs for expandable fields.
     The Counter has no list or tree, so those specialized views will be empty. Try
     [LinkedListPlayground.java](src/main/java/edu/javaschool/visualization/LinkedListPlayground.java),
     [BinaryTreePlayground.java](src/main/java/edu/javaschool/visualization/BinaryTreePlayground.java),
     or [TwoSum.java](questions/arrays/TwoSum.java) to see the other views.

The status shows playback state, thread, method, and source line. Generated
frames without a source line are skipped. The table shows locals and, when
available, object fields such as `this.count`; the chart plots numeric values.
The highlighted line is the next line to execute. The output pane shows
`System.out` output once the program prints it. Close the window to stop.

The animation's arrows mean **next observed source step**. They do not prove
which thread created a task, that a task completed, or that one thread waited
for another. Java library and native code are not stepped line by line, and
thread scheduling can differ between runs. The debugger itself also changes
timing. Threads that have no recorded user-code step do not appear in the
lanes. Calls are recorded only for your own classes (plus the print calls);
calls inside `java.*` are not, apart from the JDK frames visible on the call
stack and exceptions thrown in the JDK that your code catches. At most 60
events are kept between two stops of a thread, and the call stack keeps its top
24 frames. Print calls show their text for strings and primitives; `printf` shows
the format string only. Bytecode, JIT and garbage-collector activity are not
observed. The console in the Animation tab is rebuilt from print calls, so it
can differ from the **Output (live)** tab, which shows the real process output.

**Previous is replay, not reverse execution**: it displays recorded values and
does not undo code, output, or external effects. The debuggee remains at its
latest live step. The output tab always shows live output, even during replay.
The most recent 2,000 steps are retained, including after the program finishes;
older steps are discarded. Snapshots show variables from the captured call
stack of the thread at the current step, not the entire heap or all threads at
once. To keep them bounded, they capture up to 120 values, 8 levels deep, and
20 array elements or object fields per value. Strings are truncated after 256
characters. Local variables are captured before deeper object fields, and
omitted fields or elements are marked. The Memory tab can show ordinary
objects, including captured Java library fields, but it cannot explain the
behavior of every API. Static and synthetic fields are not captured, and Java library code is
not stepped line by line. Large object graphs may reach the snapshot limits.

The List view shows standard `ArrayList` elements and nodes with a `next` field;
Tree recognizes `left` and
`right` fields. Values named `val`, `value`, `item`, `data`, or `key` appear
in the node label.
Arrays show indexed elements; standard `ArrayList` and `LinkedList` internals
can also be inspected in Objects. Diagrams show captured nodes, references and
array cells, with arrows for local references and links. Scroll to see larger
structures. They are not JavaWiz's animated views, and other field names and
structure types may not appear in List or Tree. Use JavaWiz for configurable
data-structure diagrams, flowcharts, and memory views.

The green triangle in **Run and Debug** launches this configuration; the
ordinary Java run button above `main` runs normally without LiveTracer. If the
build fails, inspect the VS Code terminal for errors. The pre-launch Maven
build writes visualizer classes separately from VS Code's Java builder and
also checks the project's regular source files; fix compilation errors
there before launching. Temporary compilation disables annotation processors.
Project dependencies and classes on the Maven runtime classpath are available;
for sibling source files in packages, use the usual package directory layout.

### Counter example

Open [Counter.java](src/main/java/edu/javaschool/visualization/Counter.java) and
use the same launch configuration. To make the first run short, change both
`10000` loop limits to `3`; restore `10000` afterward to try the original code.
The original 10,000-iteration loops produce tens of thousands of debugger
steps, so even fast playback may take a long time. `count++` is **not atomic**:
without debugging, the final result may be less than 20,000 due to a race.
The debugger changes thread timing and can affect the result; don't use the
visualized run to measure normal concurrency behavior.

LiveTracer shows the selected file's source; calls into other classes are traced
but their source is not shown. It traces the main thread and threads started
after `main` begins, skips JDK internals, and does not provide an input box for
interactive programs. For list/tree diagrams and stepping backward, use
JavaWiz above.

You can still launch the Counter from a terminal, starting paused:

```bash
mvn compile exec:exec -Dtrace.target=edu.javaschool.visualization.Counter
```

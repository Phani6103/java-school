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

## Live line-by-line visualization

`edu.javaschool.visualization.LiveTracer` runs any `main` class in a child JVM through the JDK's debugger API (JDI) and shows each executed line in real time: source with the current line highlighted, local variables, program output, and a JFreeChart plot of numeric variables per step. Slow it down or speed it up with the delay slider.

```bash
# GUI (default example: BubbleSortDemo)
mvn compile exec:exec
# any program of yours, custom delay
mvn compile exec:exec -Dtrace.target=edu.javaschool.core_concepts.basic.Record -Dtrace.delay=200
# text-only trace (works headless): add --console to the LiveTracer arguments
```

Only classes you write are stepped; JDK internals are skipped. Programs need a `public static void main(String[])`.

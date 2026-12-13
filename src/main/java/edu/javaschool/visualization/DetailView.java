package edu.javaschool.visualization;

import javax.swing.*;
import javax.swing.text.html.HTMLEditorKit;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Deep-dive panel for the selected step: concept, observed facts, state change and call stack. */
final class DetailView extends JPanel {
    private final JEditorPane pane = new JEditorPane();

    DetailView() {
        super(new BorderLayout());
        pane.setEditable(false);
        pane.setEditorKit(new HTMLEditorKit());
        pane.setBackground(Color.WHITE);
        add(new JScrollPane(pane), BorderLayout.CENTER);
        setPreferredSize(new Dimension(420, 300));
    }

    void show(Story story, Story.Item item) {
        pane.setText(html(story, item));
        pane.setCaretPosition(0);
    }

    void showEmpty() {
        pane.setText("<html><body style='font-family:sans-serif'><p>Press <b>Next</b> or <b>Play</b>, then click any "
                + "step in the timeline to see what it did.</p></body></html>");
    }

    /** Page content as single-spaced HTML, which is how the editor kit re-wraps it. */
    String text() {
        return pane.getText().replaceAll("\\s+", " ");
    }

    static String html(Story story, Story.Item item) {
        StringBuilder html = new StringBuilder("<html><body style='font-family:sans-serif;font-size:12px'>");
        TraceEngine.Step step = story.stepNumbered(item.stepNumber());
        Color thread = Palette.thread(story.threadIndex(item.threadId()));
        switch (item.type()) {
            case STEP -> step(html, story, item, step, thread);
            case THREAD_START -> threadStart(html, story, item, step, thread);
            case THREAD_END -> {
                header(html, "Thread " + item.threadName() + " finished", thread);
                html.append(p("Its last line has run and its call stack is empty, so the thread ends."));
                observed(html, item.effects(), true, 0);
            }
            case PROGRAM_END -> {
                header(html, "Program finished", Palette.CONCEPT);
                html.append(p("Every thread has ended. The JVM now exits."));
                html.append(p("Switch to <b>Summary</b> to see the whole run as a picture."));
            }
        }
        return html.append("</body></html>").toString();
    }

    private static void step(StringBuilder html, Story story, Story.Item item, TraceEngine.Step step, Color thread) {
        header(html, "Step " + item.stepNumber() + " | " + item.threadName(), thread);
        html.append(p("<b>" + esc(RuntimeEvent.label(item.className(), item.method())) + "</b> at line " + item.line()));
        html.append("<table width='100%' cellpadding='5'><tr><td bgcolor='#f3f3f3'><code>")
                .append(esc(item.source().isEmpty() ? "(source not displayed)" : item.source()))
                .append("</code></td></tr></table>");
        html.append(p("<i>The debugger is paused <b>just before</b> this line. Nothing on it has run at this moment.</i>"));

        html.append(summaryLine(item));
        if (item.effectsKnown()) {
            happened(html, item);
            concept(html, item);
        } else {
            concept(html, item);
            happened(html, item);
        }

        insights(html, step);
        TraceEngine.Step following = story.following(item.stepNumber());
        section(html, "VARIABLES BEFORE -> AFTER", "OBSERVED - visible local values at the two stops",
                Palette.OBSERVED);
        variables(html, step, following);
        stack(html, step);
    }

    private static void concept(StringBuilder html, Story.Item item) {
        section(html, "WHAT THIS LINE DOES", "JAVA CONCEPT - a general explanation, not measured from your run",
                Palette.CONCEPT);
        if (item.lesson() == null) {
            html.append(p("No built-in explanation for this kind of line. Use the observed facts below."));
        } else {
            JavaLessons.Lesson lesson = item.lesson();
            html.append(p("<b>" + esc(lesson.title()) + "</b> - " + esc(lesson.meaning())));
            html.append("<b>How Java handles it</b><ol>");
            for (String text : lesson.howJavaHandlesIt()) html.append("<li>").append(esc(text)).append("</li>");
            html.append("</ol>");
            html.append(p("<font color='#8a5a00'><b>Watch out:</b> " + esc(lesson.watchOut()) + "</font>"));
        }
    }

    private static void happened(StringBuilder html, Story.Item item) {
        section(html, "WHAT ACTUALLY HAPPENED WHEN IT RAN",
                "OBSERVED - recorded from the running program", Palette.OBSERVED);
        if (!item.effectsKnown()) {
            html.append(p("This line has not run yet. Press <b>Next</b> to run it; the facts will appear here."));
        } else {
            observed(html, item.effects(), true, item.dropped());
        }
    }

    /** One sentence that says what the reader most needs to know about this step. */
    static String summaryLine(Story.Item item) {
        String text;
        if (!item.effectsKnown()) {
            text = item.lesson() == null ? "This line has not run yet."
                    : "Not run yet. When it runs: " + item.lesson().title().toLowerCase() + ".";
        } else if (item.effects().isEmpty()) {
            text = "This line ran. No calls into your code, prints, exceptions or thread events were recorded for it.";
        } else {
            text = "When this line ran: " + StoryTimeline.effectSummary(item.effects());
        }
        return "<table width='100%' cellpadding='6'><tr><td bgcolor='#fff7e6'><b>In short:</b> " + esc(text)
                + "</td></tr></table>";
    }

    private static void threadStart(StringBuilder html, Story story, Story.Item item, TraceEngine.Step step,
                                    Color thread) {
        header(html, item.stepNumber() == 1 ? "Program starts" : "Thread " + item.threadName() + " starts", thread);
        if (item.stepNumber() == 1) {
            html.append(p("Java starts the JVM, creates the <b>main</b> thread and calls <code>main(String[] args)</code>. "
                    + "The first line of main is where the debugger paused."));
        } else {
            html.append(p("A new thread of execution, <b>" + esc(item.threadName()) + "</b>, began to run. "
                    + "It runs at the same time as the others; the scheduler decides the interleaving."));
        }
        section(html, "WHAT WAS RECORDED", "OBSERVED - recorded from the running program", Palette.OBSERVED);
        observed(html, item.effects(), true, item.dropped());
        if (step != null) {
            insights(html, step);
            stack(html, step);
        }
    }

    private static void observed(StringBuilder html, List<RuntimeEvent> events, boolean known, int dropped) {
        if (events.isEmpty()) {
            html.append(p("No method calls in your code, prints, exceptions or thread events were recorded while this "
                    + "line ran. Code inside <code>java.*</code> is not stepped, so work done there is not shown."));
            return;
        }
        html.append("<table width='100%' cellpadding='3'>");
        for (RuntimeEvent event : events) {
            Color color = Palette.event(event.kind());
            html.append("<tr><td valign='top' width='70'><font color='").append(Palette.hex(color)).append("'><b>")
                    .append(Story.icon(event.kind())).append("</b></font></td><td>")
                    .append(esc(Story.describe(event))).append("</td></tr>");
        }
        html.append("</table>");
        if (dropped > 0) html.append(p("<i>" + dropped + " more events were not kept (per-step limit).</i>"));
    }

    private static void variables(StringBuilder html, TraceEngine.Step step, TraceEngine.Step following) {
        if (step == null) return;
        if (following == null) {
            html.append(p("The next stop on this thread is not recorded yet. Variables visible now:"));
            valueTable(html, step.locals());
            return;
        }
        boolean sameFrame = step.className().equals(following.className()) && step.method().equals(following.method())
                && step.depth() == following.depth();
        if (!sameFrame) {
            html.append(p("Execution moved to <b>" + esc(RuntimeEvent.label(following.className(), following.method()))
                    + "</b> (line " + following.line() + "), so the variable list is a different one. "
                    + "Compare the call stack below."));
            return;
        }
        List<String[]> rows = new ArrayList<>();
        following.locals().forEach((name, after) -> {
            String before = step.locals().get(name);
            if (before == null) rows.add(new String[]{name, "(not visible yet)", after});
            else if (!before.equals(after)) rows.add(new String[]{name, before, after});
        });
        if (rows.isEmpty()) {
            html.append(p("No visible variable changed value between these two stops (an object's contents or another "
                    + "thread's variables may still have changed)."));
            return;
        }
        html.append("<table width='100%' cellpadding='3' border='0'><tr><td><b>variable</b></td><td><b>before</b></td>"
                + "<td><b>after</b></td></tr>");
        for (String[] row : rows) {
            html.append("<tr><td><code>").append(esc(row[0])).append("</code></td><td>").append(esc(row[1]))
                    .append("</td><td><font color='#197047'><b>").append(esc(row[2])).append("</b></font></td></tr>");
        }
        html.append("</table>");
    }

    private static void valueTable(StringBuilder html, Map<String, String> values) {
        if (values.isEmpty()) {
            html.append(p("(none)"));
            return;
        }
        html.append("<table width='100%' cellpadding='2'>");
        int shown = 0;
        for (Map.Entry<String, String> entry : values.entrySet()) {
            if (shown++ == 10) {
                html.append("<tr><td colspan='2'><i>more in the Variables tab</i></td></tr>");
                break;
            }
            html.append("<tr><td><code>").append(esc(entry.getKey())).append("</code></td><td>")
                    .append(esc(entry.getValue())).append("</td></tr>");
        }
        html.append("</table>");
    }

    private static void stack(StringBuilder html, TraceEngine.Step step) {
        if (step == null || step.stack().isEmpty()) return;
        section(html, "CALL STACK ON THIS THREAD", "OBSERVED - top is what is running now", Palette.OBSERVED);
        html.append("<table width='100%' cellpadding='2'>");
        int index = 0;
        for (RuntimeEvent.Frame frame : step.stack()) {
            String color = frame.isUserCode() ? "#000000" : "#777777";
            html.append("<tr><td><font color='").append(color).append("'>")
                    .append(index++ == 0 ? "&rarr; " : "&nbsp;&nbsp;&nbsp;")
                    .append(esc(RuntimeEvent.label(frame.className(), frame.method())));
            html.append(frame.isUserCode() ? " line " + frame.line() : " <i>(JDK: " + esc(frame.className()) + ")</i>");
            html.append("</font></td></tr>");
        }
        if (step.depth() > step.stack().size()) {
            html.append("<tr><td><i>... ").append(step.depth() - step.stack().size()).append(" more frames below</i></td></tr>");
        }
        html.append("</table>");
    }

    /** Plain-language facts read from the stack, such as being a pool worker or inside recursion. */
    static List<String> stackInsights(List<RuntimeEvent.Frame> stack) {
        List<String> notes = new ArrayList<>();
        boolean worker = false;
        for (RuntimeEvent.Frame frame : stack) {
            String name = frame.className() + "." + frame.method();
            if (name.equals("java.util.concurrent.ThreadPoolExecutor.runWorker")) {
                notes.add("<b>ThreadPoolExecutor.runWorker</b> is on this stack: this is a thread-pool worker taking "
                        + "tasks from the pool's queue and running them.");
                worker = true;
            } else if (name.equals("java.util.concurrent.FutureTask.run")) {
                notes.add("<b>FutureTask.run</b> is on this stack: submit() wrapped the task in a FutureTask. It "
                        + "stores the result - or the exception - in the Future.");
            } else if (frame.className().startsWith("java.util.concurrent.CompletableFuture$Async")) {
                notes.add("<b>" + esc(RuntimeEvent.simpleName(frame.className())) + "</b> is on this stack: this code "
                        + "is a CompletableFuture stage running on an executor thread.");
            } else if (frame.className().startsWith("java.util.concurrent.ForkJoinPool")) {
                notes.add("<b>ForkJoinPool</b> is on this stack: a worker of the shared common pool is running this.");
            } else if (name.equals("java.lang.Thread.run") && !worker) {
                notes.add("<b>Thread.run</b> is on this stack: the JVM called it when the thread started, and it "
                        + "called your task.");
            }
        }
        Map<String, Long> counts = new java.util.LinkedHashMap<>();
        for (RuntimeEvent.Frame frame : stack) {
            if (frame.isUserCode()) counts.merge(RuntimeEvent.label(frame.className(), frame.method()), 1L, Long::sum);
        }
        counts.forEach((label, count) -> {
            if (count > 1) {
                notes.add("<b>Recursion:</b> " + esc(label) + " appears " + count
                        + " times on the stack - each call has its own variables.");
            }
        });
        return notes;
    }

    private static void insights(StringBuilder html, TraceEngine.Step step) {
        if (step == null) return;
        List<String> notes = stackInsights(step.stack());
        if (notes.isEmpty()) return;
        section(html, "WHAT THE STACK TELLS US", "OBSERVED stack frames, explained", Palette.OBSERVED);
        html.append("<ul>");
        notes.forEach(note -> html.append("<li>").append(note).append("</li>"));
        html.append("</ul>");
    }

    private static void header(StringBuilder html, String title, Color color) {
        html.append("<table width='100%' cellpadding='6'><tr><td bgcolor='").append(Palette.hex(color))
                .append("'><font color='#ffffff' size='4'><b>").append(esc(title)).append("</b></font></td></tr></table>");
    }

    private static void section(StringBuilder html, String title, String tag, Color color) {
        html.append("<p><font color='").append(Palette.hex(color)).append("'><b>").append(title)
                .append("</b></font><br><font color='#777777' size='2'>").append(esc(tag)).append("</font></p>");
    }

    private static String p(String text) {
        return "<p>" + text + "</p>";
    }

    private static String esc(String text) {
        return StoryTimeline.escape(text);
    }
}

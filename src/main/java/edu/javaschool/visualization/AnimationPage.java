package edu.javaschool.visualization;

import javax.swing.*;
import java.awt.*;
import java.util.List;
import java.util.function.IntConsumer;

/** The single Animation tab: live stage, clickable story timeline, deep-dive panel and whole-run summary. */
final class AnimationPage extends JPanel {
    private static final String LIVE = "live";
    private static final String SUMMARY = "summary";

    private final ThreadFlowView lanes = new ThreadFlowView();
    private final StoryTimeline timeline = new StoryTimeline();
    private final CallStackStage callStack = new CallStackStage();
    private final JTextArea console = new JTextArea(5, 24);
    private final DetailView detail = new DetailView();
    private final RunSummaryView summaryView = new RunSummaryView();
    private final CardLayout cards = new CardLayout();
    private final JPanel body = new JPanel(cards);
    private final JToggleButton liveButton = new JToggleButton("Live: step by step", true);
    private final JToggleButton summaryButton = new JToggleButton("Summary: the whole run");
    private final JLabel hint = new JLabel();
    private Story story = Story.build(List.of(), List.of(), false, "", List.of());
    private boolean finishedAtLatest;
    private int selectedStep = -1;
    private boolean summaryStale = true;
    private IntConsumer onSelect = number -> { };

    AnimationPage() {
        super(new BorderLayout());
        console.setEditable(false);
        console.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        console.setLineWrap(true);
        JScrollPane consolePane = new JScrollPane(console);
        consolePane.setBorder(BorderFactory.createTitledBorder("Console (print calls seen so far)"));
        consolePane.setPreferredSize(new Dimension(250, 120));
        JPanel stackColumn = new JPanel(new BorderLayout());
        stackColumn.add(callStack, BorderLayout.CENTER);
        stackColumn.add(consolePane, BorderLayout.SOUTH);
        JPanel stage = new JPanel(new BorderLayout());
        stage.setBorder(BorderFactory.createTitledBorder("Live stage - threads (arrows show observed order, not task handoffs) and call stack"));
        stage.add(lanes, BorderLayout.CENTER);
        stage.add(stackColumn, BorderLayout.EAST);

        JScrollPane timelinePane = new JScrollPane(timeline);
        timelinePane.setBorder(BorderFactory.createTitledBorder("Story - click a step (or use Up/Down)"));
        timelinePane.getVerticalScrollBar().setUnitIncrement(StoryTimeline.ROW / 2);
        JPanel detailPanel = new JPanel(new BorderLayout());
        detailPanel.setBorder(BorderFactory.createTitledBorder("Deep dive - what this step means"));
        detailPanel.add(detail, BorderLayout.CENTER);
        JSplitPane lower = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, timelinePane, detailPanel);
        lower.setResizeWeight(0.42);
        lower.setDividerLocation(330);
        JSplitPane live = new JSplitPane(JSplitPane.VERTICAL_SPLIT, stage, lower);
        live.setResizeWeight(0.45);
        live.setDividerLocation(270);

        body.add(live, LIVE);
        body.add(summaryView, SUMMARY);
        ButtonGroup group = new ButtonGroup();
        group.add(liveButton);
        group.add(summaryButton);
        liveButton.addActionListener(event -> showCard(LIVE));
        summaryButton.addActionListener(event -> showCard(SUMMARY));
        hint.setForeground(Palette.CONCEPT);
        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        toolbar.add(liveButton);
        toolbar.add(summaryButton);
        toolbar.add(hint);
        add(toolbar, BorderLayout.NORTH);
        add(body, BorderLayout.CENTER);

        timeline.setOnSelect(number -> onSelect.accept(number));
        lanes.setOnSelect(number -> onSelect.accept(number));
        summaryView.setOnJump(number -> {
            liveButton.setSelected(true);
            showCard(LIVE);
            onSelect.accept(number);
        });
        detail.showEmpty();
        updateHint();
    }

    void setOnSelect(IntConsumer onSelect) {
        this.onSelect = onSelect;
    }

    private void showCard(String card) {
        cards.show(body, card);
        if (card.equals(SUMMARY)) refreshSummary();
    }

    private boolean summaryVisible() {
        return summaryButton.isSelected();
    }

    private void refreshSummary() {
        if (story.items().isEmpty()) return;
        summaryView.show(RunSummary.from(story, finishedAtLatest), selectedStep);
        summaryStale = false;
    }

    private void updateHint() {
        hint.setText(finishedAtLatest
                ? "Run finished - open Summary for the whole-run picture."
                : "Green = observed from your running program. Grey = general Java explanation.");
        summaryButton.setText(finishedAtLatest ? "Summary: the whole run (ready)" : "Summary: the whole run");
    }

    /**
     * @param all           every retained step
     * @param selectedIndex index of the selected step within {@code all}
     * @param trailing      events recorded after each thread's last stop (only known once the run has ended)
     */
    void show(List<TraceEngine.Step> all, int selectedIndex, List<RuntimeEvent> trailing, boolean finished,
              long mainId, String mainName, String target, List<String> source, int delayMillis) {
        if (all.isEmpty() || selectedIndex < 0) return;
        TraceEngine.Step step = all.get(selectedIndex);
        boolean atLatest = selectedIndex == all.size() - 1;
        boolean previousStep = selectedStep != step.number();
        finishedAtLatest = finished && atLatest;
        selectedStep = step.number();
        story = Story.build(all, trailing, finished, target, source);
        timeline.show(story, selectedStep);
        lanes.showSteps(all.subList(0, selectedIndex + 1), mainId, mainName, target, source, finishedAtLatest,
                delayMillis);
        callStack.show(step.threadName(), step.stack(), previousStep && delayMillis > 0);
        console.setText(Story.console(story.allEvents(), finishedAtLatest ? Integer.MAX_VALUE : selectedStep));
        console.setCaretPosition(console.getDocument().getLength());
        int index = story.indexOfStep(selectedStep);
        if (index >= 0) detail.show(story, story.items().get(index));
        updateHint();
        summaryStale = true;
        if (summaryVisible()) refreshSummary();
    }

    void stop() {
        lanes.stop();
        callStack.stop();
    }

    ThreadFlowView lanes() { return lanes; }
    StoryTimeline timeline() { return timeline; }
    CallStackStage callStack() { return callStack; }
    DetailView detail() { return detail; }
    RunSummaryView summary() { return summaryView; }
    JTextArea console() { return console; }
    Story story() { return story; }
    boolean summaryStale() { return summaryStale; }

    void showSummary() {
        summaryButton.setSelected(true);
        showCard(SUMMARY);
    }
}

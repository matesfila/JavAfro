package picosoft.javafro.ui;

import org.fife.ui.rsyntaxtextarea.SyntaxConstants;
import org.fife.ui.rsyntaxtextarea.SyntaxScheme;
import org.fife.ui.rsyntaxtextarea.Token;
import org.fife.ui.rtextarea.RTextScrollPane;
import picosoft.javafro.AppInfo;
import picosoft.javafro.base.Rhythm;
import picosoft.javafro.config.AppConfig;
import picosoft.javafro.io.RhythmLoader;
import picosoft.javafro.io.EditorDocument;
import picosoft.javafro.io.RhythmExport;
import picosoft.javafro.sequencer.BeepSequencer;
import picosoft.javafro.sequencer.PlaybackSettings;
import javax.swing.*;
import java.awt.*;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.UncheckedIOException;
import java.io.IOException;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.util.concurrent.ExecutionException;

/** YAML editor and live controls. UI operations run on the EDT. */
public final class RhythmPlayerPanel extends JPanel {
    interface PlaybackSession {
        void play(Rhythm rhythm, PlaybackSettings settings) throws Exception;
        boolean queue(Rhythm rhythm, PlaybackSettings settings, Runnable onStarted);
        void cancelQueued();
        void stop();
        boolean isStopped();
    }

    private record PlaybackRequest(Rhythm rhythm, PlaybackSettings settings, String source) {}
    private final java.util.function.IntFunction<PlaybackSession> sessionFactory;
    private final SpacedSyntaxTextArea editor = new SpacedSyntaxTextArea(30, 50);
    private final JButton play = new JButton("Play");
    private final JButton stop = new JButton("Stop");
    private final RTextScrollPane editorScroll = new RTextScrollPane(editor);
    private final DropOverlay dropOverlay = new DropOverlay();
    private final NotePad notePad;
    private final JLabel fileName = new JLabel("rytmus.yaml");
    private final JLabel rhythmName = new JLabel("Rytmus");
    private final HeaderStatus headerStatus = new HeaderStatus();
    private final RhythmErrorHighlighter errorHighlighter;
    private final AppConfig config;
    private final JSlider tempo;
    private final JSlider humanize;
    private final JSlider humanizeProbability;
    /** Shows every error to the user, see {@link #showError(String)}; tests replace the dialog. */
    private java.util.function.Consumer<String> errorReporter = this::showErrorDialog;
    private PlaybackSettings settings;
    private final MixerPanel mixer;
    private final DialectControls dialectControls = new DialectControls(dialect -> {
        if (settings != null) settings.setDialect(dialect);
        updateFileName();
    }, false);
    private String dialectYaml;
    private String selectedRhythmId;
    private boolean loadingYaml;
    private PlaybackSession sequencer;
    private SwingWorker<Void, Void> worker;
    private PlaybackRequest pendingPlayback;
    /** Runs once the stopped playback worker has ended, instead of any queued playback; see {@link #replaceStoppingPlayback}. */
    private Runnable afterPlayback;
    private Rhythm selectedDefinition;
    private String savedSource;
    private Path currentFile;
    private final JPopupMenu fileMenuPopup = new JPopupMenu();
    private final JPopupMenu editMenuPopup = new JPopupMenu();
    private Runnable updateEditMenu = () -> { };

    public RhythmPlayerPanel(String yaml) {
        this(yaml, AppConfig.defaults());
    }

    public RhythmPlayerPanel(String yaml, AppConfig config) {
        this(yaml, config, RhythmPlayerPanel::newSession);
    }

    private static PlaybackSession newSession(int humanizeMaxOffsetMs) {
        BeepSequencer sequencer = new BeepSequencer(humanizeMaxOffsetMs);
        return new PlaybackSession() {
            public void play(Rhythm rhythm, PlaybackSettings settings) throws Exception {
                sequencer.playContinuously(rhythm, settings);
            }
            public boolean queue(Rhythm rhythm, PlaybackSettings settings, Runnable onStarted) {
                return sequencer.queueRhythm(rhythm, settings, onStarted);
            }
            public void cancelQueued() { sequencer.cancelQueuedRhythm(); }
            public void stop() { sequencer.stop(); }
            public boolean isStopped() { return sequencer.isStopped(); }
        };
    }

    RhythmPlayerPanel(String yaml, AppConfig config, java.util.function.IntFunction<PlaybackSession> sessionFactory) {
        super(new BorderLayout(0, 10));
        this.config = config;
        errorHighlighter = new RhythmErrorHighlighter(editor, config::initialTempo);
        mixer = new MixerPanel(config.defaultTrackVolume(), config.defaultMasterVolume());
        this.sessionFactory = sessionFactory;
        tempo = new TempoDial(config.minimumTempo(), config.maximumTempo(), config.initialTempo());
        humanize = new JSlider(0, 100, config.humanize());
        humanizeProbability = new JSlider(0, 100, config.humanizeApplianceProbability());
        notePad = new NotePad(editor);
        setBorder(BorderFactory.createEmptyBorder(8, 18, 8, 18));
        add(buildHeader(), BorderLayout.NORTH);
        JPanel workspace = new JPanel(new BorderLayout(16, 0));
        workspace.setOpaque(false);
        workspace.add(buildEditorCard(), BorderLayout.CENTER);
        workspace.add(buildPlaybackCard(), BorderLayout.EAST);
        add(workspace, BorderLayout.CENTER);
        JLabel copyright = new JLabel("© 2026 " + AppInfo.creator(), SwingConstants.CENTER);
        copyright.setFont(copyright.getFont().deriveFont(Font.PLAIN, 11f));
        copyright.setForeground(SandTheme.MUTED);
        add(copyright, BorderLayout.SOUTH);

        tempo.addChangeListener(event -> { if (settings != null) settings.setBpm(tempo.getValue()); updateFileName(); });
        humanize.addChangeListener(event -> { if (settings != null) settings.setHumanize(humanize.getValue()); });
        humanizeProbability.addChangeListener(event -> {
            if (settings != null) settings.setHumanizeApplianceProbability(humanizeProbability.getValue());
        });
        play.addActionListener(event -> startPlayback());
        stop.addActionListener(event -> stopPlayback());
        editor.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent event) { update(); }
            public void removeUpdate(DocumentEvent event) { update(); }
            public void changedUpdate(DocumentEvent event) { update(); }
            private void update() {
                play.setEnabled(!editor.getText().isBlank());
                if (worker != null && !loadingYaml) setEditorStatus("Upravené · stlač Play", false);
                updateFileName();
            }
        });
        editor.addCaretListener(event -> {
            if (notePad.isVisible()) updateNotePad();
            if (loadingYaml || worker != null || editor.getText().isBlank()) return;
            try {
                syncRhythm(RhythmLoader.atCaret(editor.getText(), editor.getCaretPosition(), config.initialTempo()));
            } catch (IllegalArgumentException exception) {
                // A broken rhythm is only underlined; its error appears when it is played.
            }
        });
        setTransferHandler(fileDropHandler(getTransferHandler()));
        editor.setTransferHandler(fileDropHandler(editor.getTransferHandler()));
        editorScroll.setTransferHandler(fileDropHandler(editorScroll.getTransferHandler()));
        editorScroll.getViewport().setTransferHandler(fileDropHandler(editorScroll.getViewport().getTransferHandler()));
        dropOverlay.setTransferHandler(fileDropHandler(null));
        for (JComponent target : new JComponent[]{this, editor, editorScroll, editorScroll.getViewport(), dropOverlay}) {
            dropOverlay.track(target);
        }
        loadYaml(yaml);
        savedSource = yaml;
        updateFileName();
        shortcut("control S", "saveDocument", () -> saveDocument(false));
        shortcut("control shift S", "saveDocumentAs", () -> saveDocument(true));
        shortcut("control O", "openDocument", this::openYaml);
        shortcut("control N", "newDocument", this::newDocument);
    }

    /** Brand on the left, editor messages in the middle, the Súbor menu on the right (web site-header). */
    private JComponent buildHeader() {
        JPanel header = new JPanel(new BorderLayout(12, 0));
        header.setName("header");
        header.setOpaque(false);
        header.setBorder(BorderFactory.createEmptyBorder(0, 2, 2, 0));
        JLabel brand = new JLabel("JavAfro", UiIcons.logo(30), SwingConstants.LEFT);
        brand.setName("brand");
        brand.setIconTextGap(10);
        brand.setFont(SandTheme.heading(brand.getFont(), 23f));
        header.add(brand, BorderLayout.WEST);
        header.add(headerStatus, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        JButton fileMenu = new JButton("Súbor");
        fileMenu.setName("fileMenuButton");
        JPopupMenu files = fileMenuPopup;
        JMenuItem newDocument = menuItem("Nový rytmus", UiIcons.Shape.NEW, "control N", event -> newDocument());
        JMenuItem openItem = menuItem("Otvoriť YAML…", UiIcons.Shape.FOLDER, "control O", event -> openYaml());
        JMenuItem save = menuItem("Uložiť", UiIcons.Shape.DOWNLOAD, "control S", event -> saveDocument(false));
        JMenuItem saveAs = menuItem("Uložiť ako…", null, "control shift S", event -> saveDocument(true));
        JMenuItem guide = menuItem(HelpDocuments.Document.GUIDE.title, UiIcons.Shape.DOCUMENT, null,
                event -> openHelp(HelpDocuments.Document.GUIDE));
        JMenuItem visualGuide = menuItem(HelpDocuments.Document.VISUAL_GUIDE.title, UiIcons.Shape.DOCUMENT, null,
                event -> openHelp(HelpDocuments.Document.VISUAL_GUIDE));
        JMenuItem about = menuItem("O aplikácii", UiIcons.Shape.INFO, null, event -> AboutDialog.show(this));
        about.setName("aboutButton");
        files.add(menuHeading("Súbory"));
        files.add(newDocument); files.add(openItem); files.add(save); files.add(saveAs);
        files.addSeparator();
        files.add(menuHeading("Pomoc"));
        files.add(guide); files.add(visualGuide); files.add(about);
        fileMenu.addActionListener(event -> {
            files.show(fileMenu, fileMenu.getWidth() - files.getPreferredSize().width, fileMenu.getHeight() + 2);
        });
        actions.add(fileMenu);
        header.add(actions, BorderLayout.EAST);
        return header;
    }

    /** Small muted group title inside a popup menu (web .menu-group-title). */
    private static JLabel menuHeading(String text) {
        JLabel heading = new JLabel(text.toUpperCase(java.util.Locale.ROOT));
        heading.setName("menuHeading");
        heading.setForeground(SandTheme.MUTED);
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, heading.getFont().getSize2D() - 2f));
        heading.setBorder(BorderFactory.createEmptyBorder(6, 10, 3, 10));
        heading.setFocusable(false);
        return heading;
    }

    /** The Súbor popup and the Editor popup in the editor toolbar, for tests. */
    JPopupMenu fileMenu() { return fileMenuPopup; }
    JPopupMenu editMenu() { return editMenuPopup; }
    /** Enables the Editor menu items for the current text, history and editable state; runs when the menu opens. */
    void updateEditMenu() { updateEditMenu.run(); }

    private static JMenuItem menuItem(String text, UiIcons.Shape icon, String accelerator, java.awt.event.ActionListener action) {
        JMenuItem item = new JMenuItem(text);
        if (icon != null) item.setIcon(UiIcons.icon(icon, 16));
        // Only displayed: the panel's own key bindings perform the shortcut while the menu is closed.
        if (accelerator != null) item.setAccelerator(KeyStroke.getKeyStroke(accelerator));
        item.addActionListener(action);
        return item;
    }

    /** Toolbar with the file name and editing modes, the editor and the musical keyboard (web editor-card). */
    private JComponent buildEditorCard() {
        editor.setName("yamlEditor");
        editor.setLineHeight(config.editorStyle().lineHeight());
        editor.setTabSize(2);
        editor.setTabsEmulated(true);
        org.fife.ui.rsyntaxtextarea.folding.FoldParserManager.get()
                .addFoldParserMapping(SyntaxConstants.SYNTAX_STYLE_YAML, new RhythmFoldParser());
        editor.setSyntaxEditingStyle(SyntaxConstants.SYNTAX_STYLE_YAML);
        editor.setCodeFoldingEnabled(true);
        editor.setBackground(SandTheme.PAPER);
        editor.setForeground(SandTheme.INK);
        editor.setCaretColor(SandTheme.CARET);
        editor.setCurrentLineHighlightColor(SandTheme.CURRENT_LINE);
        editor.setSelectionColor(SandTheme.SELECTION);
        editor.setSelectedTextColor(SandTheme.INK);
        setEditorFont(SandTheme.editorFont(config.editorStyle().fontFamily(), config.editorFontSize()));
        editor.setMargin(new Insets(14, 14, 14, 14));
        editor.setLineWrap(false);
        editor.getAccessibleContext().setAccessibleName("YAML definícia rytmu");

        // Insert toggles overwrite like the Prepisovanie key on the musical keyboard.
        editor.getInputMap().put(KeyStroke.getKeyStroke("INSERT"), "toggleEditMode");
        editor.getActionMap().put("toggleEditMode", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) { notePad.toggleOverwrite(); }
        });
        // Enabled shows the musical keyboard (web: keyboard button left of the Editor menu).
        JToggleButton keyboard = new JToggleButton(UiIcons.icon(UiIcons.Shape.KEYBOARD, 16));
        keyboard.setName("keyboardButton");
        keyboard.setToolTipText("Zobraziť alebo skryť klávesnicu nôt");
        keyboard.getAccessibleContext().setAccessibleName("Klávesnica");
        keyboard.setFocusable(false);
        keyboard.setMargin(new Insets(2, 3, 2, 3));
        notePad.setVisible(false);
        keyboard.addActionListener(event -> {
            notePad.setVisible(keyboard.isSelected());
            if (keyboard.isSelected()) updateNotePad();
            revalidate(); repaint();
            editor.requestFocusInWindow();
        });
        // The × key of the musical keyboard turns the toggle off like a click on it.
        notePad.onClose(() -> { if (keyboard.isSelected()) keyboard.doClick(0); });
        // RSyntaxTextArea's own Ctrl+Z / Ctrl+Y bindings undo and redo; the menu shows them.
        JMenuItem undo = menuItem("Undo", UiIcons.Shape.UNDO, "control Z", event -> editor.undoLastAction());
        undo.setName("undoItem");
        undo.setToolTipText("Vrátiť poslednú zmenu");
        JMenuItem redo = menuItem("Redo", UiIcons.Shape.REDO, "control Y", event -> editor.redoLastAction());
        redo.setName("redoItem");
        redo.setToolTipText("Zopakovať vrátenú zmenu");
        editMenuPopup.add(undo); editMenuPopup.add(redo);
        editMenuPopup.addSeparator();
        JMenuItem expandAll = menuItem("Rozbaliť všetko", UiIcons.Shape.EXPAND, null, event -> setAllFolds(false));
        JMenuItem collapseAll = menuItem("Zbaliť všetko", UiIcons.Shape.COLLAPSE, null, event -> setAllFolds(true));
        editMenuPopup.add(expandAll); editMenuPopup.add(collapseAll);
        editMenuPopup.addSeparator();
        var editCommands = new java.util.ArrayList<JMenuItem>();
        JMenu lineMenu = new JMenu("Riadok");
        lineMenu.setName("lineMenu");
        editCommands.add(editCommand(lineMenu, "duplicateLine", "Duplikovať", "D",
                "Skopírovať riadok pod kurzorom (alebo označené riadky) pod neho",
                () -> RhythmEdit.duplicateLines(editor.getText(), editor.getSelectionStart(), editor.getSelectionEnd(), editor.getCaretPosition())));
        editCommands.add(editCommand(lineMenu, "commentLine", "Zakomentovať", "SLASH",
                "Zakomentovať alebo odkomentovať riadok pod kurzorom (alebo označené riadky)",
                () -> RhythmEdit.toggleLineComment(editor.getText(), editor.getSelectionStart(), editor.getSelectionEnd(), editor.getCaretPosition())));
        JMenu rhythmMenu = new JMenu("Rytmus");
        rhythmMenu.setName("rhythmMenu");
        editCommands.add(editCommand(rhythmMenu, "duplicateRhythm", "Duplikovať", "shift D",
                "Vložiť pod rytmus pod kurzorom jeho kópiu s názvom „… - kópia“",
                () -> RhythmEdit.duplicateRhythm(editor.getText(), editor.getCaretPosition())));
        editCommands.add(editCommand(rhythmMenu, "commentRhythm", "Zakomentovať", "shift SLASH",
                "Zakomentovať alebo odkomentovať celý rytmus pod kurzorom",
                () -> RhythmEdit.toggleRhythmComment(editor.getText(), editor.getCaretPosition())));
        editMenuPopup.add(lineMenu); editMenuPopup.add(rhythmMenu);
        JButton editorMenu = new JButton("Editor", UiIcons.icon(UiIcons.Shape.ARROW_DOWN, 12));
        editorMenu.setHorizontalTextPosition(SwingConstants.LEADING);
        editorMenu.setName("editorMenuButton");
        editorMenu.setToolTipText("Rozbalenie, zbalenie a úpravy riadkov a rytmov");
        editorMenu.setFocusable(false);
        editorMenu.setMargin(new Insets(2, 10, 2, 10));
        editorMenu.setFont(editorMenu.getFont().deriveFont(editorMenu.getFont().getSize2D() - 1f));
        updateEditMenu = () -> {
            boolean hasText = !editor.getText().isBlank();
            collapseAll.setEnabled(hasText);
            expandAll.setEnabled(hasText);
            for (JMenuItem item : editCommands) item.setEnabled(hasText && editor.isEditable());
            undo.setEnabled(editor.isEditable() && editor.canUndo());
            redo.setEnabled(editor.isEditable() && editor.canRedo());
        };
        editorMenu.addActionListener(event -> {
            updateEditMenu();
            editMenuPopup.show(editorMenu, editorMenu.getWidth() - editMenuPopup.getPreferredSize().width, editorMenu.getHeight() + 2);
        });

        editorScroll.setFoldIndicatorEnabled(true);
        editorScroll.setLineNumbersEnabled(false);
        Runnable updateFoldIcons = () -> {
            int foldIconSize = Math.max(10, Math.min(20, editor.getLineHeight() - 2));
            editorScroll.getGutter().setFoldIcons(new EditorFoldIcon(true, foldIconSize), new EditorFoldIcon(false, foldIconSize));
        };
        updateFoldIcons.run();
        EditorZoom.install(editorScroll, editor, size -> {
            setEditorFont(editor.getFont().deriveFont((float) size));
            updateFoldIcons.run();
        });
        // The library also uses this color for separators below collapsed folds.
        // Our chevrons paint their own color, so keep only the separators transparent.
        editorScroll.getGutter().setFoldIndicatorForeground(new Color(0, 0, 0, 0));
        editorScroll.getGutter().setBackground(SandTheme.GUTTER);
        editorScroll.getGutter().setBorderColor(SandTheme.BORDER);
        editorScroll.getGutter().setLineNumberColor(SandTheme.MUTED);
        editorScroll.setBorder(BorderFactory.createEmptyBorder());
        editorScroll.getViewport().setBackground(SandTheme.PAPER);

        fileName.setName("fileName");
        fileName.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        fileName.setForeground(new Color(0x715C49));
        JPanel modes = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        modes.setOpaque(false);
        modes.add(keyboard);
        modes.add(editorMenu);
        modes.add(moveButton(UiIcons.Shape.ARROW_UP, "moveRhythmUpButton", "Posunúť rytmus pod kurzorom nad predchádzajúci", -1));
        modes.add(moveButton(UiIcons.Shape.ARROW_DOWN, "moveRhythmDownButton", "Posunúť rytmus pod kurzorom pod nasledujúci", 1));
        JPanel toolbar = new JPanel(new BorderLayout(12, 0));
        toolbar.setOpaque(false);
        toolbar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, SandTheme.BORDER),
                BorderFactory.createEmptyBorder(5, 12, 5, 8)));
        toolbar.add(fileName, BorderLayout.CENTER);
        toolbar.add(modes, BorderLayout.EAST);

        JPanel surface = new JPanel(new BorderLayout());
        surface.setOpaque(false);
        surface.add(editorScroll, BorderLayout.CENTER);
        surface.add(notePad, BorderLayout.SOUTH);

        JPanel content = new JPanel(new BorderLayout());
        content.setOpaque(false);
        content.add(toolbar, BorderLayout.NORTH);
        content.add(surface, BorderLayout.CENTER);
        // The drop overlay lies on top of the whole card; overlapping children need unoptimized drawing.
        JPanel layers = new JPanel() {
            @Override public boolean isOptimizedDrawingEnabled() { return false; }
        };
        layers.setLayout(new OverlayLayout(layers));
        layers.setOpaque(false);
        layers.add(dropOverlay);
        layers.add(content);

        JPanel card = SandTheme.card(new JPanel(new BorderLayout()), 1);
        card.setName("editorCard");
        card.add(layers, BorderLayout.CENTER);
        return card;
    }

    /**
     * Adds an Editor → Riadok/Rytmus item and binds its shortcut (Ctrl + key, also with the numpad /)
     * in the editor, replacing RSyntaxTextArea's own Ctrl+D (delete line) and Ctrl+/ (toggle comment).
     */
    private JMenuItem editCommand(JMenu menu, String name, String text, String key, String tooltip,
                                  java.util.function.Supplier<RhythmEdit.Edit> command) {
        JMenuItem item = menuItem(text, null, "control " + key, event -> applyEdit(command.get()));
        item.setName(name + "Item");
        item.setToolTipText(tooltip);
        menu.add(item);
        String[] keys = key.endsWith("SLASH") ? new String[]{key, key.replace("SLASH", "DIVIDE")} : new String[]{key};
        for (String binding : keys) editor.getInputMap().put(KeyStroke.getKeyStroke("control " + binding), name);
        editor.getActionMap().put(name, new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) { applyEdit(command.get()); }
        });
        return item;
    }

    /** Applies a line or rhythm command (RhythmEdit) as one undoable edit. */
    private void applyEdit(RhythmEdit.Edit edit) {
        if (edit != null && editor.isEditable()) {
            editor.beginAtomicEdit();
            try {
                editor.replaceRange(edit.insert(), edit.from(), edit.to());
                editor.setCaretPosition(edit.caret());
            } finally { editor.endAtomicEdit(); }
        }
        editor.requestFocusInWindow();
    }

    private JButton moveButton(UiIcons.Shape icon, String name, String tooltip, int direction) {
        JButton button = new JButton(UiIcons.icon(icon, 16));
        button.setName(name);
        button.setToolTipText(tooltip);
        button.getAccessibleContext().setAccessibleName(direction < 0 ? "Posunúť rytmus vyššie" : "Posunúť rytmus nižšie");
        button.setFocusable(false);
        button.setMargin(new Insets(2, 3, 2, 3));
        button.addActionListener(event -> moveRhythm(direction));
        return button;
    }

    /** Swaps the rhythm under the caret with its neighbour as one undoable edit, keeping collapsed rhythms collapsed. */
    void moveRhythm(int direction) {
        var move = RhythmMove.move(editor.getText(), editor.getCaretPosition(), direction);
        if (move != null && editor.isEditable()) {
            // The edit ends exactly where the next rhythm starts, so RSyntaxTextArea would expand
            // that neighbour. Remember every collapsed rhythm by its header line and restore them all.
            var folds = editor.getFoldManager();
            int fromLine = lineOf(move.from());
            int toLine = move.to() >= editor.getDocument().getLength() ? Integer.MAX_VALUE : lineOf(move.to());
            var collapsedLines = new java.util.HashSet<Integer>();
            var collapsedMoved = new java.util.ArrayList<Integer>();
            for (int i = 0; i < folds.getFoldCount(); i++) {
                var fold = folds.getFold(i);
                int line = fold.getStartLine();
                if (fold.isCollapsed() && (line < fromLine || line >= toLine)) collapsedLines.add(line);
            }
            for (var block : move.blocks()) {
                var fold = folds.getFoldForLine(lineOf(block.start()));
                if (fold != null && fold.isCollapsed()) collapsedMoved.add(block.moved());
            }
            editor.beginAtomicEdit();
            try {
                editor.replaceRange(move.insert(), move.from(), move.to());
                editor.setCaretPosition(move.caret());
            } finally { editor.endAtomicEdit(); }
            for (int start : collapsedMoved) collapsedLines.add(lineOf(start));
            folds.reparse();
            for (int i = 0; i < folds.getFoldCount(); i++) {
                var fold = folds.getFold(i);
                fold.setCollapsed(collapsedLines.contains(fold.getStartLine()));
            }
        }
        editor.requestFocusInWindow();
    }

    private int lineOf(int offset) {
        try { return editor.getLineOfOffset(offset); }
        catch (javax.swing.text.BadLocationException exception) { return -1; }
    }

    /** Rhythm name, transport, tempo and the Mixer / Dialect / Humanize sections (web playback-card). */
    private JComponent buildPlaybackCard() {
        rhythmName.setName("rhythmName");
        rhythmName.setFont(SandTheme.heading(rhythmName.getFont(), 23f));
        play.setName("playButton");
        stop.setName("stopButton");
        SandTheme.play(play);
        SandTheme.stop(stop);
        play.setIcon(UiIcons.icon(UiIcons.Shape.PLAY, 20));
        stop.setIcon(UiIcons.icon(UiIcons.Shape.STOP, 20));
        for (JButton button : new JButton[]{play, stop}) {
            button.setFont(SandTheme.heading(button.getFont(), 16f));
            button.setIconTextGap(6);
            button.setPreferredSize(new Dimension(120, 74));
        }
        play.setToolTipText("Prehrať rytmus pod kurzorom; počas prehrávania ho zaradí po skončení patternu");
        stop.setEnabled(false);
        JPanel transport = new JPanel(new GridLayout(1, 2, 6, 0));
        transport.setOpaque(false);
        transport.add(play); transport.add(stop);

        tempo.setName("tempoSlider");
        humanize.setName("humanizeSlider");
        humanizeProbability.setName("humanizeProbabilitySlider");
        TouchSliders.install(humanize); TouchSliders.install(humanizeProbability);
        JPanel humanizeControls = new JPanel(new GridLayout(2, 1, 0, 8));
        humanizeControls.setOpaque(false);
        humanizeControls.add(sliderRow("Miera odchýlky", humanize, " %"));
        humanizeControls.add(sliderRow("Pravdepodobnosť", humanizeProbability, " %"));

        JPanel stack = new JPanel();
        stack.setOpaque(false);
        stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));
        stackAdd(stack, line(rhythmName), 0);
        stackAdd(stack, transport, 10);
        JPanel tempoControls = TempoDial.controls(tempo);
        tempoControls.setName("liveControls");
        stackAdd(stack, tempoControls, 8);
        stackAdd(stack, new DisclosurePanel("Mixer", "mixerDisclosure", mixer), 16);
        stackAdd(stack, new DisclosurePanel("Dialect", "dialectDisclosure", dialectControls), 6);
        stackAdd(stack, new DisclosurePanel("Humanize", "humanizeDisclosure", humanizeControls), 6);

        ColumnPanel column = new ColumnPanel();
        column.setBorder(BorderFactory.createEmptyBorder(18, 20, 16, 20));
        column.add(stack, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(column, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        JPanel card = SandTheme.card(new JPanel(new BorderLayout()), 1);
        card.setName("playbackCard");
        card.getAccessibleContext().setAccessibleName("Prehrávanie");
        card.setPreferredSize(new Dimension(320, 10));
        card.add(scroll, BorderLayout.CENTER);
        return card;
    }

    private static void stackAdd(JPanel stack, JComponent component, int gap) {
        if (gap > 0) stack.add(Box.createVerticalStrut(gap));
        component.setAlignmentX(Component.LEFT_ALIGNMENT);
        stack.add(component);
    }

    /** Lets a label shrink to the column width (ellipsis) instead of widening the column. */
    private static JComponent line(JLabel label) {
        JPanel line = new JPanel(new BorderLayout());
        line.setOpaque(false);
        line.add(label, BorderLayout.CENTER);
        line.setMaximumSize(new Dimension(Integer.MAX_VALUE, label.getPreferredSize().height + 24));
        return line;
    }

    /** Playback column that always matches the scroll viewport width, so only vertical scrolling is used. */
    private static final class ColumnPanel extends JPanel implements Scrollable {
        ColumnPanel() { super(new BorderLayout()); setOpaque(false); }
        public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 16; }
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) { return visible.height - 32; }
        public boolean getScrollableTracksViewportWidth() { return true; }
        public boolean getScrollableTracksViewportHeight() { return false; }
    }

    /** Editor font and the matching string style (javafro.yaml editor section); used at start and by Ctrl + wheel. */
    private void setEditorFont(Font font) {
        AppConfig.EditorStyle style = config.editorStyle();
        editor.setFont(font);
        // Set the string style after setFont(): RSTA re-derives styled fonts there and drops the letter spacing.
        // The line height stays correct, because letter spacing does not change a font's height.
        Font stringFont = SandTheme.editorStringFont(font, style);
        Color stringColor = new Color(style.stringColor());
        SyntaxScheme scheme = editor.getSyntaxScheme();
        for (int type : new int[] {Token.LITERAL_STRING_DOUBLE_QUOTE, Token.LITERAL_CHAR, Token.LITERAL_BACKQUOTE}) {
            scheme.getStyle(type).foreground = stringColor;
            scheme.getStyle(type).font = stringFont;
        }
        // Refreshes RSTA's cached font metrics: without it, a zoomed editor measures strings (caret, line end,
        // repaint areas) without the letter spacing they are painted with (issue #38).
        editor.setSyntaxScheme(scheme);
        editor.repaint();
    }

    /** Web control-group: label and value on one line, the slider below. */
    private JPanel sliderRow(String text, JSlider slider, String unit) {
        JLabel label = new JLabel(text);
        label.setLabelFor(slider);
        slider.getAccessibleContext().setAccessibleName(text);
        JLabel value = new JLabel(slider.getValue() + unit, SwingConstants.RIGHT);
        value.setFont(SandTheme.heading(value.getFont(), value.getFont().getSize2D() + 3f));
        value.setForeground(new Color(0x795739));
        slider.addChangeListener(event -> value.setText(slider.getValue() + unit));
        JPanel heading = new JPanel(new BorderLayout(8, 0));
        heading.setOpaque(false);
        heading.add(label, BorderLayout.WEST);
        heading.add(value, BorderLayout.EAST);
        JPanel row = new JPanel(new BorderLayout(0, 0));
        row.setOpaque(false);
        row.add(heading, BorderLayout.NORTH);
        row.add(slider, BorderLayout.CENTER);
        return row;
    }

    private void newDocument() {
        String blank = "\"New rhythm\":\n  bpm: " + config.initialTempo() + "\n  timeSignature: \"4/4\"\n  stepsPerBeat: 4\n  tracks:\n    djembe: \"b.tt..s.\"\n";
        replaceStoppingPlayback(blank, null);
    }

    private void openHelp(HelpDocuments.Document document) {
        try { new HelpDocuments().open(document); }
        catch (IOException | RuntimeException exception) {
            showError(exception);
        }
    }

    private void updateNotePad() {
        notePad.setInstrument(RhythmLoader.instrumentAtCaret(editor.getText(), editor.getCaretPosition()));
    }

    /** "*name" while the text differs from the last opened or saved version (web editor-toolbar). */
    private void updateFileName() {
        String name = currentFile == null ? "rytmus.yaml" : currentFile.getFileName().toString();
        // Same rule as EditorDocument.dirty(), without building one: document events can fire while the caret is stale.
        boolean modified = savedSource != null && (!editor.getText().equals(savedSource) || controlsPending());
        fileName.setText(modified ? "*" + name : name);
        fileName.setFont(fileName.getFont().deriveFont(modified ? Font.BOLD : Font.PLAIN));
        fileName.setToolTipText(currentFile == null ? null : currentFile.toString());
    }

    /** Validation and editing hints in the header slot; an empty text clears them without moving anything. */
    private void setEditorStatus(String text, boolean invalid) {
        headerStatus.setMessage(HeaderStatus.Slot.EDITOR, text, invalid);
    }

    /** The header message slot, for tests. */
    HeaderStatus headerStatus() { return headerStatus; }

    /** The editor's error underlines, for tests. */
    RhythmErrorHighlighter errorHighlighter() { return errorHighlighter; }

    public static Rhythm parseRhythm(String yaml) {
        var rhythms = RhythmLoader.load(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));
        return firstRhythm(rhythms);
    }

    public static Rhythm parseRhythm(String yaml, int defaultBpm) {
        var rhythms = RhythmLoader.load(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)), defaultBpm);
        return firstRhythm(rhythms);
    }

    private static Rhythm firstRhythm(java.util.Map<String, Rhythm> rhythms) {
        return rhythms.values().iterator().next();
    }

    private void syncRhythm(Rhythm rhythm) {
        selectedDefinition = rhythm;
        mixer.setRhythm(rhythm);
        if (!editor.getText().equals(dialectYaml) || !rhythm.name().equals(selectedRhythmId)) {
            tempo.setMaximum(Math.max(config.maximumTempo(), rhythm.bpm()));
            tempo.setMinimum(Math.min(config.minimumTempo(), rhythm.bpm()));
            tempo.setValue(rhythm.bpm());
            dialectControls.setDialect(rhythm.dialect());
            dialectYaml = editor.getText();
            selectedRhythmId = rhythm.name();
        }
        setEditorStatus("", false);
        rhythmName.setText(rhythm.name());
        rhythmName.setToolTipText(rhythm.name());
        updateFileName(); // Tempo and dialect listeners fired while the rhythm was only half switched.
    }

    /** Collapses or expands every rhythm definition (Úpravy → Zbaliť / Rozbaliť všetko, and collapse on load). */
    void setAllFolds(boolean collapsed) {
        var folds = editor.getFoldManager();
        folds.reparse();
        for (int i = 0; i < folds.getFoldCount(); i++) folds.getFold(i).setCollapsed(collapsed);
        editor.revalidate();
        editor.repaint();
    }

    private void loadYaml(String yaml) {
        selectedDefinition = null; selectedRhythmId = null; dialectYaml = null;
        rhythmName.setText("Rytmus"); rhythmName.setToolTipText(null);
        mixer.reset();
        loadingYaml = true;
        try {
            editor.setText(yaml); editor.setCaretPosition(0); editor.discardAllEdits();
            if (yaml.isBlank()) {
                dialectControls.setDialect(picosoft.javafro.base.Dialect.straight(4));
                play.setEnabled(false);
                setEditorStatus("Otvor YAML alebo ho presuň do okna", false);
                return;
            }
            setAllFolds(true);
            play.setEnabled(true);
            // Broken rhythms are only underlined; the first valid one sets up the controls.
            var rhythms = RhythmLoader.valid(yaml, config.initialTempo());
            if (!rhythms.isEmpty()) syncRhythm(rhythms.values().iterator().next());
        } finally { loadingYaml = false; errorHighlighter.refresh(); }
    }

    private void openYaml() {
        JFileChooser chooser = new JFileChooser(config.rhythmsDirectory().toFile());
        chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("YAML rytmy", "yaml", "yml"));
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            try {
                openFile(chooser.getSelectedFile().toPath());
            } catch (Exception exception) { showError(exception); }
        }
    }

    private TransferHandler fileDropHandler(TransferHandler fallback) {
        return new YamlFileTransferHandler(fallback, path -> {
            try { openFile(path); }
            catch (IOException exception) { throw new UncheckedIOException(exception); }
        }, this::showError);
    }

    /** An opened or dropped file; while playing, it stops playback first (see {@link #replaceStoppingPlayback}). */
    private void openFile(Path path) throws IOException {
        String source = Files.readString(path, StandardCharsets.UTF_8);
        replaceStoppingPlayback(source, path.toAbsolutePath().normalize());
    }

    /** Replaces the document; while playing, it stops playback and replaces it once the playback worker has ended. */
    private void replaceStoppingPlayback(String source, Path file) {
        if (worker == null) { replaceDocument(source, file); return; }
        afterPlayback = () -> replaceDocument(source, file);
        stopPlayback();
    }

    private void shortcut(String key, String name, Runnable action) {
        getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(key), name);
        getActionMap().put(name, new AbstractAction() {
            public void actionPerformed(java.awt.event.ActionEvent event) { action.run(); }
        });
    }

    /**
     * The launcher's start: {@code initialFile} is the file whose text the panel was created with; without one,
     * the library's {@code defaultFile} opens if it exists, otherwise the editor stays empty.
     */
    public void startWithFile(Path initialFile, Path defaultFile) {
        if (initialFile != null) currentFile = initialFile.toAbsolutePath().normalize();
        else if (defaultFile != null) openDefaultFile(defaultFile);
        updateFileName();
    }

    /** A missing or unreadable default rhythm is not an error: the editor just stays empty. */
    private void openDefaultFile(Path file) {
        Path path = file.toAbsolutePath().normalize();
        if (!Files.isRegularFile(path)) return;
        String source;
        try { source = Files.readString(path, StandardCharsets.UTF_8); }
        catch (IOException exception) { return; }
        applyDocument(source, path);
    }

    /** Tempo or dialect changed from the selected rhythm's YAML values (not yet written into the text). */
    private boolean controlsPending() {
        return selectedDefinition != null && editor.getText().equals(dialectYaml)
                && (tempo.getValue() != selectedDefinition.bpm() || !dialectControls.value().equals(selectedDefinition.dialect()));
    }

    EditorDocument snapshotDocument() {
        EditorDocument.Controls controls = controlsPending()
                ? new EditorDocument.Controls(selectedDefinition.name(), tempo.getValue(), dialectControls.value().offsets())
                : null;
        return new EditorDocument(editor.getText(), currentFile == null ? "" : currentFile.toString(),
                editor.getCaretPosition(), savedSource == null ? editor.getText() : savedSource, controls);
    }

    /** Shows a freshly opened text; {@code file} is null for a new rhythm that is not saved yet. */
    private void applyDocument(String source, Path file) {
        loadYaml(source);
        loadingYaml = true;
        try {
            currentFile = file; savedSource = source;
            if (!source.isBlank()) {
                try { syncRhythm(RhythmLoader.atCaret(source, 0, config.initialTempo())); }
                catch (IllegalArgumentException exception) { /* loadYaml already selected the first valid rhythm */ }
            }
            editor.setCaretPosition(0);
        } finally { loadingYaml = false; }
        updateFileName();
    }

    private boolean confirmDocumentChange() {
        return DocumentGuard.approve(snapshotDocument().dirty(), () -> {
            Object[] options = {"Áno", "Nie", "Zrušiť"};
            int choice = JOptionPane.showOptionDialog(this, "Máš neuložené zmeny. Chceš ich uložiť?", "Neuložené zmeny",
                    JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE, null, options, options[0]);
            // Closing the dialog with × or Esc returns CLOSED_OPTION and cancels, like Zrušiť.
            return switch (choice) { case 0 -> DocumentGuard.Decision.SAVE; case 1 -> DocumentGuard.Decision.DISCARD; default -> DocumentGuard.Decision.CANCEL; };
        }, () -> saveDocument(false));
    }

    private boolean replaceDocument(String source, Path file) {
        if (!confirmDocumentChange()) return false;
        applyDocument(source, file);
        return true;
    }

    private boolean saveDocument(boolean saveAs) {
        Path target = saveAs ? null : currentFile;
        if (target == null) {
            JFileChooser chooser = new JFileChooser(currentFile == null ? config.rhythmsDirectory().toFile() : currentFile.getParent().toFile());
            chooser.setSelectedFile(currentFile == null ? new java.io.File("rytmus.yaml") : currentFile.toFile());
            if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return false;
            target = chooser.getSelectedFile().toPath().toAbsolutePath().normalize();
            String name = target.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
            if (!name.endsWith(".yaml") && !name.endsWith(".yml")) target = target.resolveSibling(target.getFileName() + ".yaml");
            if (Files.exists(target) && JOptionPane.showConfirmDialog(this, "Nahradiť existujúci súbor?", "Uložiť YAML", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return false;
        }
        try {
            if (!saveAs && currentFile != null && target.equals(currentFile) && Files.exists(target)
                    && !Files.readString(target).equals(savedSource)
                    && JOptionPane.showConfirmDialog(this, "Súbor na disku sa zmenil. Prepísať ho?", "Zmenený súbor", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return false;
            saveTo(target); return true;
        } catch (IOException exception) { showError(exception); return false; }
    }

    void saveTo(Path target) throws IOException {
        EditorDocument current = snapshotDocument();
        String exported = RhythmExport.export(current.source(), current.controls(), config.initialTempo());
        target = target.toAbsolutePath().normalize();
        Path temporary = Files.createTempFile(target.getParent(), "javafro-save-", ".tmp");
        try {
            Files.writeString(temporary, exported);
            try { Files.move(temporary, target, java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
            catch (java.nio.file.AtomicMoveNotSupportedException exception) { Files.move(temporary, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temporary); }
        loadingYaml = true;
        try {
            if (!exported.equals(editor.getText())) {
                editor.beginAtomicEdit();
                try { editor.replaceRange(exported, 0, editor.getDocument().getLength()); editor.setCaretPosition(Math.min(current.caret(), exported.length())); }
                finally { editor.endAtomicEdit(); }
            }
            currentFile = target; savedSource = exported; dialectYaml = exported;
            selectedDefinition = selectedRhythmId == null ? null : RhythmLoader.valid(exported, config.initialTempo()).get(selectedRhythmId);
        } finally { loadingYaml = false; }
        updateFileName();
    }

    public boolean requestClose() {
        if (!confirmDocumentChange()) return false;
        stopPlayback(); return true;
    }

    /** Puts the caret into the editor, e.g. right after the window opens. */
    public void focusEditor() { editor.requestFocusInWindow(); }

    private void startPlayback() {
        pendingPlayback = null;
        if (sequencer != null) sequencer.cancelQueued();
        final Rhythm rhythm;
        try {
            rhythm = RhythmLoader.atCaret(editor.getText(), editor.getCaretPosition(), config.initialTempo());
            requestPlayback(rhythm);
        }
        catch (IllegalArgumentException exception) {
            pendingPlayback = null;
            // A broken rhythm requested while another one plays stops the playback, then explains why.
            stopPlayback();
            showError("Prehrávanie sa nepodarilo: " + errorText(exception));
        }
    }

    private void requestPlayback(Rhythm rhythm) {
        boolean same = editor.getText().equals(dialectYaml) && rhythm.name().equals(selectedRhythmId);
        PlaybackSettings controls = new PlaybackSettings(same ? tempo.getValue() : rhythm.bpm(),
                humanize.getValue(), same ? dialectControls.value() : rhythm.dialect());
        controls.setHumanizeApplianceProbability(humanizeProbability.getValue());
        mixer.configure(controls, rhythm);
        PlaybackRequest request = new PlaybackRequest(rhythm, controls, editor.getText());
        if (worker != null) {
            pendingPlayback = request; // Repeated clicks keep only the latest request.
            PlaybackSession session = sequencer;
            session.queue(rhythm, controls, () -> SwingUtilities.invokeLater(() -> {
                if (sequencer != session || session.isStopped() || pendingPlayback != request) return;
                pendingPlayback = null;
                applyPlaybackRequest(request);
            }));
            stop.setEnabled(true);
            return;
        }
        beginPlayback(request);
    }

    private void beginPlayback(PlaybackRequest request) {
        Rhythm rhythm = request.rhythm();
        PlaybackSession session = sessionFactory.apply(config.humanizeMaxOffsetMs());
        PlaybackSettings controls = request.settings();
        applyPlaybackRequest(request);
        sequencer = session;
        play.setEnabled(!editor.getText().isBlank());
        stop.setEnabled(true);
        worker = new SwingWorker<>() {
            protected Void doInBackground() throws Exception {
                session.play(rhythm, controls);
                return null;
            }
            protected void done() {
                Throwable failure = null;
                try { get(); }
                catch (ExecutionException exception) {
                    if (!session.isStopped()) failure = exception.getCause();
                } catch (InterruptedException exception) { Thread.currentThread().interrupt(); }
                worker = null;
                sequencer = null;
                settings = null;
                PlaybackRequest next = pendingPlayback;
                pendingPlayback = null;
                Runnable after = afterPlayback;
                afterPlayback = null;
                if (after == null && next != null && failure == null && session.isStopped()) {
                    beginPlayback(next);
                    return;
                }
                play.setEnabled(!editor.getText().isBlank());
                stop.setEnabled(false);
                if (failure != null) showError("Prehrávanie sa nepodarilo: " + errorText(failure));
                if (after != null) after.run();
            }
        };
        worker.execute();
    }

    private void applyPlaybackRequest(PlaybackRequest request) {
        settings = null; // Updating widgets must not mutate the previous rhythm's controls.
        syncRhythm(request.rhythm());
        dialectYaml = request.source();
        PlaybackSettings controls = request.settings();
        tempo.setValue(controls.snapshot().bpm());
        dialectControls.setDialect(controls.snapshot().dialect());
        humanize.setValue(controls.snapshot().humanize());
        humanizeProbability.setValue(controls.humanizeApplianceProbability());
        settings = controls;
        mixer.bind(controls);
    }

    /** Whether the playback worker still runs; it ends after Stop once the audio thread has finished. */
    boolean playbackRunning() {
        return worker != null;
    }

    /** Stops audio without waiting for the background worker. Also used on window close. */
    public void stopPlayback() {
        pendingPlayback = null;
        if (sequencer != null) {
            stop.setEnabled(false);
            sequencer.stop();
        }
    }

    private void showError(Throwable exception) {
        showError(errorText(exception));
    }

    private static String errorText(Throwable exception) {
        return exception.getMessage() == null ? exception.toString() : exception.getMessage();
    }

    /** The one way to report an error to the user: the error dialog. Nothing is shown under Play/Stop. */
    private void showError(String text) {
        errorReporter.accept(text);
    }

    /** Lets tests capture errors instead of opening a modal dialog. */
    void setErrorReporter(java.util.function.Consumer<String> reporter) {
        errorReporter = reporter;
    }

    private void showErrorDialog(String text) {
        JTextArea message = new JTextArea(text, 8, 65);
        message.setEditable(false);
        message.setLineWrap(true);
        message.setWrapStyleWord(true);
        JOptionPane.showMessageDialog(this, new JScrollPane(message), "Chyba", JOptionPane.ERROR_MESSAGE);
    }
}

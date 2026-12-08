package picosoft.javafro.ui;

import org.fife.ui.rtextarea.RTextArea;
import org.fife.ui.rtextarea.TextMode;
import picosoft.javafro.io.RhythmLoader;
import javax.swing.*;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultEditorKit;
import javax.swing.text.Element;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.util.List;

/**
 * On-screen musical keyboard for the track under the caret (port of web NotePad.tsx and note-input.ts).
 * Buttons never take focus, so the caret and selection stay in the editor; every key press is one undo step.
 */
final class NotePad extends JPanel {
    private static final String WORD = "[a-zA-Z0-9.]";
    /** Sizes of the web grid (style.css .note-pad): key column width, key row height, short first row, gap. */
    static final int KEY_WIDTH = 44, KEY_HEIGHT = 52, SHORT_HEIGHT = 24, GAP = 5, MIN_NOTE_WIDTH = 40;
    private final RTextArea editor;
    private final JLabel instrumentLabel = new JLabel("Vyber riadok nástroja");
    private final NoteKeys noteKeys = new NoteKeys();
    private final JToggleButton overwrite = new JToggleButton("Prepisovanie");
    private String instrument;
    private Runnable onClose = () -> setVisible(false);

    /**
     * Same grid as the web musical keyboard:
     * <pre>
     * [instrument name    ]          [×]
     * [notes (two rows,   ] [Prepisovanie] [⌫]
     * [ then scrolling)   ] [␣]   [↑]   [↵]
     *             [.] [|]  [←]   [↓]   [→]
     * </pre>
     * Web's Sys. keyb. key (above Prepisovanie) opens a touch device's keyboard, so desktop leaves its cell empty.
     */
    NotePad(RTextArea editor) {
        this.editor = editor;
        GridBagLayout grid = new GridBagLayout();
        grid.columnWidths = new int[]{0, KEY_WIDTH + GAP, KEY_WIDTH + GAP, KEY_WIDTH + GAP, KEY_WIDTH + GAP, KEY_WIDTH + GAP};
        grid.columnWeights = new double[]{1, 0, 0, 0, 0, 0};
        grid.rowHeights = new int[]{SHORT_HEIGHT + GAP, KEY_HEIGHT + GAP, KEY_HEIGHT + GAP, KEY_HEIGHT};
        setLayout(grid);
        setName("notePad");
        setBackground(SandTheme.PAPER);
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, SandTheme.BORDER),
                BorderFactory.createEmptyBorder(6, 6, 6, 6)));
        getAccessibleContext().setAccessibleName("Zadávanie nôt");
        instrumentLabel.setName("noteInstrument");
        instrumentLabel.setForeground(SandTheme.LABEL);
        instrumentLabel.setFont(instrumentLabel.getFont().deriveFont(12f));
        instrumentLabel.setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 0));
        noteKeys.getAccessibleContext().setAccessibleName("Noty nástroja");
        JScrollPane noteScroll = new JScrollPane(noteKeys, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        noteScroll.setBorder(BorderFactory.createEmptyBorder());
        noteScroll.setOpaque(false);
        noteScroll.getViewport().setOpaque(false);
        // The number of note columns follows the width, and with it the rows and the height of the notes area.
        noteScroll.getViewport().addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent event) { revalidate(); }
        });
        JPanel strokes = new JPanel(new BorderLayout()) {
            // Narrow by default: the grid's flexible first column gives the notes the free width.
            @Override public Dimension getPreferredSize() { return new Dimension(KEY_WIDTH, super.getPreferredSize().height); }
        };
        strokes.setName("noteStrokes");
        strokes.setOpaque(false);
        strokes.add(instrumentLabel, BorderLayout.NORTH);
        strokes.add(noteScroll, BorderLayout.CENTER);
        // The notes sit above `. |`, which extend the bottom row of arrows to the left (web .note-strokes).
        add(strokes, new GridBagConstraints(0, 0, 3, 3, 0, 0, GridBagConstraints.SOUTH,
                GridBagConstraints.HORIZONTAL, new Insets(0, 0, GAP, 3), 0, 0));

        JButton close = key("", "Zavrieť klávesnicu", "noteClose", () -> onClose.run());
        close.setIcon(UiIcons.icon(UiIcons.Shape.CLOSE, 18));
        close.setMargin(new Insets(0, 0, 0, 0));
        place(close, 5, 0, 1);
        overwrite.setName("noteOverwrite");
        overwrite.setToolTipText("Zapnuté: prepisovanie. Vypnuté: vkladanie. (Insert)");
        overwrite.getAccessibleContext().setAccessibleName("Prepisovanie");
        overwrite.setFocusable(false);
        overwrite.setFont(overwrite.getFont().deriveFont(12f));
        overwrite.setMargin(new Insets(2, 2, 2, 2));
        overwrite.addActionListener(event -> setOverwrite(overwrite.isSelected()));
        place(overwrite, 3, 1, 2);
        place(key("⌫", "Vymazať pred kurzorom", "noteBackspace", () -> command(DefaultEditorKit.deletePrevCharAction)), 5, 1, 1);
        place(key("␣", "Medzera", "noteSpace", () -> insert(" ")), 3, 2, 1);
        place(key("↑", "Kurzor hore", "noteUp", () -> command(DefaultEditorKit.upAction)), 4, 2, 1);
        place(key("↵", "Nový riadok (Enter)", "noteEnter", () -> command(DefaultEditorKit.insertBreakAction)), 5, 2, 1);
        place(key(".", "Pauza (.)", "noteRest", () -> insert(".")), 1, 3, 1);
        place(key("|", "Oddeľovač taktov (|)", "noteBar", () -> insert("|")), 2, 3, 1);
        place(key("←", "Kurzor doľava", "noteLeft", () -> command(DefaultEditorKit.backwardAction)), 3, 3, 1);
        place(key("↓", "Kurzor dole", "noteDown", () -> command(DefaultEditorKit.downAction)), 4, 3, 1);
        place(key("→", "Kurzor doprava", "noteRight", () -> command(DefaultEditorKit.forwardAction)), 5, 3, 1);
    }

    /** What the × key does; by default it only hides the keyboard. */
    void onClose(Runnable action) { onClose = action; }

    String instrument() { return instrument; }

    /** Switches the editor between insert and overwrite; the Prepisovanie key shows the mode. */
    void setOverwrite(boolean on) {
        overwrite.setSelected(on);
        editor.setTextMode(on ? TextMode.OVERWRITE : TextMode.INSERT);
        editor.requestFocusInWindow();
    }

    /** The Insert key. */
    void toggleOverwrite() { setOverwrite(editor.getTextMode() != TextMode.OVERWRITE); }

    /** Shows the notes of {@code id} (a track name), or a hint when the caret is outside a track. */
    void setInstrument(String id) {
        if (java.util.Objects.equals(id, instrument) && noteKeys.getComponentCount() > 0 == (id != null)) return;
        instrument = id;
        instrumentLabel.setText(id == null ? "Vyber riadok nástroja" : id);
        noteKeys.removeAll();
        List<String> notes = RhythmLoader.notesFor(id);
        for (String note : notes) noteKeys.add(key(note, "Vložiť " + note, "note-" + note, () -> insert(note)));
        noteKeys.revalidate(); revalidate(); repaint();
    }

    /** Insert like typing; balafon's multi-character notes are space-separated tokens. */
    void insert(String text) {
        if (!editor.isEditable()) return;
        editor.beginAtomicEdit();
        try {
            if ("balafon".equals(instrument) && !text.isBlank()) insertToken(text);
            else insertText(text);
        } catch (BadLocationException exception) {
            UIManager.getLookAndFeel().provideErrorFeedback(editor);
        } finally {
            editor.endAtomicEdit();
        }
        editor.requestFocusInWindow();
    }

    private void insertToken(String text) throws BadLocationException {
        String doc = editor.getText();
        int from = editor.getSelectionStart(), to = editor.getSelectionEnd();
        if (from == to && editor.getTextMode() == TextMode.OVERWRITE && !text.equals("|")) {
            while (from > 0 && word(doc.charAt(from - 1))) from--;
            while (to < doc.length() && word(doc.charAt(to))) to++;
            while (to < doc.length() && (doc.charAt(to) == ' ' || doc.charAt(to) == '\t')) to++;
        }
        String insert = (from > 0 && word(doc.charAt(from - 1)) ? " " : "") + text + " ";
        editor.replaceRange(insert, from, to);
        editor.setCaretPosition(from + insert.length());
    }

    private void insertText(String text) throws BadLocationException {
        int start = editor.getSelectionStart(), end = editor.getSelectionEnd();
        if (start == end && editor.getTextMode() == TextMode.OVERWRITE) {
            // Replace characters within the line only; the line break is never overwritten.
            Element line = editor.getDocument().getDefaultRootElement()
                    .getElement(editor.getDocument().getDefaultRootElement().getElementIndex(start));
            int lineEnd = line.getEndOffset() - 1;
            String rest = editor.getText(start, Math.max(0, lineEnd - start));
            int count = text.codePointCount(0, text.length());
            end = start + (rest.isEmpty() ? 0 : rest.offsetByCodePoints(0, Math.min(count, rest.codePointCount(0, rest.length()))));
        }
        editor.replaceRange(text, start, end);
        editor.setCaretPosition(start + text.length());
    }

    private void command(String name) {
        Action action = editor.getActionMap().get(name);
        if (action == null || !editor.isEditable() && name.equals(DefaultEditorKit.deletePrevCharAction)) return;
        editor.beginAtomicEdit();
        try { action.actionPerformed(new ActionEvent(editor, ActionEvent.ACTION_PERFORMED, name)); }
        finally { editor.endAtomicEdit(); }
        editor.requestFocusInWindow();
    }

    private static boolean word(char character) { return String.valueOf(character).matches(WORD); }

    private static JButton key(String label, String title, String name, Runnable action) {
        JButton button = SandTheme.key(new JButton(label));
        button.setName(name);
        button.setToolTipText(title);
        button.getAccessibleContext().setAccessibleName(title);
        button.setFocusable(false);
        button.setMargin(new Insets(2, 2, 2, 2));
        button.setFont(button.getFont().deriveFont(Font.BOLD, button.getFont().getSize2D() + 2f));
        button.addActionListener(event -> action.run());
        return button;
    }

    /**
     * Puts a key into grid cell ({@code column}, {@code row}) spanning {@code columns}. The key is sized from the
     * grid, not from its look and feel (FlatLaf's minimum button width would widen the fixed columns).
     */
    private void place(JComponent key, int column, int row, int columns) {
        Dimension size = new Dimension(columns * KEY_WIDTH + (columns - 1) * GAP, row == 0 ? SHORT_HEIGHT : KEY_HEIGHT);
        key.setPreferredSize(size);
        key.setMinimumSize(size);
        add(key, new GridBagConstraints(column, row, columns, 1, 0, 0, GridBagConstraints.CENTER,
                GridBagConstraints.BOTH, new Insets(0, GAP, row < 3 ? GAP : 0, 0), 0, 0));
    }

    /**
     * The note keys: as many columns of at least {@link #MIN_NOTE_WIDTH} as fit, never more than there are notes, so
     * a few notes stretch over the width (web: {@code repeat(auto-fit, minmax(40px, 1fr))}). Two rows show; more scroll.
     */
    private static final class NoteKeys extends JPanel implements Scrollable, LayoutManager {
        NoteKeys() { setLayout(this); setOpaque(false); }

        private int columns(int width) {
            int fit = Math.max(1, (width + GAP) / (MIN_NOTE_WIDTH + GAP));
            return Math.max(1, Math.min(fit, getComponentCount()));
        }

        /** The viewport's width: the panel itself follows it, so before the first layout it may still be 0. */
        private int availableWidth() {
            return getParent() instanceof JViewport viewport && viewport.getWidth() > 0 ? viewport.getWidth() : getWidth();
        }

        private int height(int rows) { return rows == 0 ? 0 : rows * KEY_HEIGHT + (rows - 1) * GAP; }

        @Override public void layoutContainer(Container parent) {
            int count = getComponentCount(), columns = columns(getWidth());
            int width = (getWidth() - (columns - 1) * GAP) / columns;
            for (int index = 0; index < count; index++) {
                int column = index % columns, row = index / columns;
                getComponent(index).setBounds(column * (width + GAP), row * (KEY_HEIGHT + GAP), width, KEY_HEIGHT);
            }
        }

        @Override public Dimension preferredLayoutSize(Container parent) {
            int count = getComponentCount(), columns = columns(availableWidth());
            return new Dimension(MIN_NOTE_WIDTH, height((count + columns - 1) / columns));
        }

        @Override public Dimension minimumLayoutSize(Container parent) { return new Dimension(MIN_NOTE_WIDTH, 0); }
        @Override public void addLayoutComponent(String name, Component component) { }
        @Override public void removeLayoutComponent(Component component) { }

        @Override public Dimension getPreferredScrollableViewportSize() {
            return new Dimension(MIN_NOTE_WIDTH, Math.min(getPreferredSize().height, height(2)));
        }
        @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return KEY_HEIGHT + GAP; }
        @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) { return height(2) + GAP; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }
}

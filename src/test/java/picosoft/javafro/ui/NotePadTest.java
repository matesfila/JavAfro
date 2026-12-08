package picosoft.javafro.ui;

import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rtextarea.TextMode;
import org.junit.Test;
import javax.swing.*;
import java.awt.*;
import java.util.List;
import static org.junit.Assert.*;

public class NotePadTest {
    private static final String YAML = "Test:\n  tracks:\n    djembe: \"b.tt\"\n    balafon: \"c1 .\"\n";

    @Test public void notesModeShowsTheKeyboardForTheTrackUnderTheCaret() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var panel = new RhythmPlayerPanel(YAML);
            panel.setAllFolds(false); // the incomplete rhythm is folded on load like any other
            var editor = (RSyntaxTextArea) find(panel, "yamlEditor");
            var pad = (NotePad) find(panel, "notePad");
            assertFalse(pad.isVisible());
            ((AbstractButton) find(panel, "keyboardButton")).doClick(0);
            assertTrue(pad.isVisible());
            editor.setCaretPosition(YAML.indexOf("b.tt") + 1);
            assertEquals("djembe", pad.instrument());
            assertNotNull(find(pad, "note-s"));
            assertNull(find(pad, "note-c1"));
            editor.setCaretPosition(YAML.indexOf("c1 ."));
            assertEquals("balafon", pad.instrument());
            assertNotNull(find(pad, "note-c1"));
            editor.setCaretPosition(2);
            assertNull(pad.instrument());
            assertEquals("Vyber riadok nástroja", ((JLabel) find(pad, "noteInstrument")).getText());
        });
    }

    @Test public void insertsNotesAsSeparateUndoStepsAndHonorsOverwrite() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var editor = new RSyntaxTextArea("djembe: \"b.tt\"");
            var pad = new NotePad(editor);
            pad.setInstrument("djembe");
            editor.setCaretPosition(9);
            click(pad, "note-s"); click(pad, "noteRest");
            assertEquals("djembe: \"s.b.tt\"", editor.getText());
            assertEquals(11, editor.getCaretPosition());
            editor.undoLastAction();
            assertEquals("djembe: \"sb.tt\"", editor.getText());
            editor.setTextMode(TextMode.OVERWRITE);
            editor.setCaretPosition(10);
            click(pad, "note-T");
            assertEquals("djembe: \"sT.tt\"", editor.getText());
            click(pad, "noteBackspace");
            assertEquals("djembe: \"s.tt\"", editor.getText());
            editor.setCaretPosition(editor.getText().length());
            click(pad, "noteRest"); // overwrite never replaces past the line end
            assertEquals("djembe: \"s.tt\".", editor.getText());
            click(pad, "noteEnter");
            assertEquals(2, editor.getLineCount());
        });
    }

    @Test public void balafonNotesAreSpaceSeparatedTokens() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var editor = new RSyntaxTextArea("balafon: \"c1\"");
            var pad = new NotePad(editor);
            pad.setInstrument("balafon");
            editor.setCaretPosition(12);
            click(pad, "note-d1");
            assertEquals("balafon: \"c1 d1 \"", editor.getText());
            click(pad, "noteRest");
            assertEquals("balafon: \"c1 d1 . \"", editor.getText());
            editor.setTextMode(TextMode.OVERWRITE);
            editor.setCaretPosition(13); // inside "d1": the whole token and its space are replaced
            click(pad, "note-e1");
            assertEquals("balafon: \"c1 e1 . \"", editor.getText());
        });
    }

    /** The web grid (style.css .note-pad): notes on the left, five fixed key columns on the right. */
    @Test public void layoutMatchesTheWebMusicalKeyboard() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var pad = new NotePad(new RSyntaxTextArea("djembe: \"b.tt\""));
            pad.setInstrument("djembe");
            pad.setSize(600, pad.getPreferredSize().height);
            layoutTree(pad);
            Rectangle close = bounds(pad, "noteClose"), overwrite = bounds(pad, "noteOverwrite"), backspace = bounds(pad, "noteBackspace");
            Rectangle space = bounds(pad, "noteSpace"), up = bounds(pad, "noteUp"), enter = bounds(pad, "noteEnter");
            Rectangle rest = bounds(pad, "noteRest"), bar = bounds(pad, "noteBar");
            Rectangle left = bounds(pad, "noteLeft"), down = bounds(pad, "noteDown"), right = bounds(pad, "noteRight");
            // Rows: × | Prepisovanie ⌫ | ␣ ↑ ↵ | . | ← ↓ →
            assertTrue(close.y < overwrite.y);
            assertEquals(overwrite.y, backspace.y);
            assertTrue(backspace.y < space.y);
            assertEquals(List.of(space.y, space.y), List.of(up.y, enter.y));
            assertTrue(space.y < left.y);
            assertEquals(List.of(left.y, left.y, left.y, left.y), List.of(rest.y, bar.y, down.y, right.y));
            // Columns: . | ␣/← ↑/↓ ⌫/↵/→/×, Prepisovanie over ␣ and ↑, every key equally wide.
            assertEquals(List.of(right.x, right.x, right.x), List.of(close.x, backspace.x, enter.x));
            assertEquals(List.of(left.x, down.x), List.of(space.x, up.x));
            assertEquals(space.x, overwrite.x);
            assertEquals(up.x + up.width, overwrite.x + overwrite.width);
            assertTrue(rest.x < bar.x && bar.x < left.x && left.x < down.x && down.x < right.x);
            for (Rectangle key : List.of(rest, bar, left, down, right, space, up, enter, backspace)) assertEquals(right.width, key.width);
            assertEquals(600 - pad.getInsets().right, right.x + right.width);
            // The notes fill the left part above `. |`, with the instrument name above them.
            Rectangle label = bounds(pad, "noteInstrument"), note = bounds(pad, "note-s");
            assertTrue(label.y + label.height <= note.y);
            assertTrue(note.y + note.height <= rest.y);
            assertTrue(note.x + note.width < space.x);
            assertTrue(note.x < rest.x);
        });
    }

    @Test public void closeKeyHidesTheKeyboardAndReleasesTheToggle() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var panel = new RhythmPlayerPanel(YAML);
            var pad = (NotePad) find(panel, "notePad");
            var keyboard = (AbstractButton) find(panel, "keyboardButton");
            keyboard.doClick(0);
            assertTrue(pad.isVisible());
            click(pad, "noteClose");
            assertFalse(pad.isVisible());
            assertFalse(keyboard.isSelected());
        });
    }

    private static Rectangle bounds(Container root, String name) {
        Component component = find(root, name);
        assertNotNull(name, component);
        return SwingUtilities.convertRectangle(component.getParent(), component.getBounds(), root);
    }

    private static void layoutTree(Container container) {
        container.doLayout();
        for (Component child : container.getComponents()) if (child instanceof Container nested) layoutTree(nested);
    }

    private static void click(Container root, String name) { ((AbstractButton) find(root, name)).doClick(0); }

    /** An item of the Editor popup, which is not part of the panel's component tree. */
    static JMenuItem menuItem(RhythmPlayerPanel panel, String name) { return (JMenuItem) find(panel.editMenu(), name); }

    static Component find(Container parent, String name) {
        for (Component child : parent.getComponents()) {
            if (name.equals(child.getName())) return child;
            if (child instanceof Container nested) { Component found = find(nested, name); if (found != null) return found; }
        }
        return null;
    }
}

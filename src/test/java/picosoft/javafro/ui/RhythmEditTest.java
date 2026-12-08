package picosoft.javafro.ui;

import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.junit.Test;

import javax.swing.*;
import java.awt.event.KeyEvent;
import static org.junit.Assert.*;

/** Mirrors web rhythm-edit.test.ts, plus the Editor → Riadok/Rytmus menu and shortcuts. */
public class RhythmEditTest {
    private static final String SOURCE = "# library\na:\n  bpm: 90\n  tracks: {djembe: B}\n\nb:\n  tracks: {djembe: T}\n# about c\nc:\n  tracks: {djembe: S}\n";

    private static String apply(String source, RhythmEdit.Edit edit) { return edit.apply(source); }

    /** An item of the Riadok or Rytmus submenu, whose items live in the submenu's own popup. */
    private static JMenuItem item(RhythmPlayerPanel panel, String menu, String name) {
        var submenu = (JMenu) NotePadTest.find(panel.editMenu(), menu);
        for (var component : submenu.getMenuComponents()) if (name.equals(component.getName())) return (JMenuItem) component;
        throw new AssertionError("Missing " + name);
    }

    @Test public void duplicatesTheCaretLineOrTheSelectedLines() {
        int caret = SOURCE.indexOf("90");
        var edit = RhythmEdit.duplicateLines(SOURCE, caret, caret, caret);
        String text = apply(SOURCE, edit);
        assertEquals(SOURCE.replace("  bpm: 90\n", "  bpm: 90\n  bpm: 90\n"), text);
        assertTrue(edit.caret() > caret);
        assertEquals("90", text.substring(edit.caret(), edit.caret() + 2));
        int from = SOURCE.indexOf("  bpm"), to = SOURCE.indexOf("\n\nb:") + 1;
        assertEquals(SOURCE.replace("  bpm: 90\n  tracks: {djembe: B}\n", "  bpm: 90\n  tracks: {djembe: B}\n  bpm: 90\n  tracks: {djembe: B}\n"),
                apply(SOURCE, RhythmEdit.duplicateLines(SOURCE, from, to, to)));
        assertEquals("a:\n  bpm: 90\n  bpm: 90", apply("a:\n  bpm: 90", RhythmEdit.duplicateLines("a:\n  bpm: 90", 5, 5, 5)));
    }

    @Test public void togglesLineComments() {
        int caret = SOURCE.indexOf("90");
        var edit = RhythmEdit.toggleLineComment(SOURCE, caret, caret, caret);
        String commented = apply(SOURCE, edit);
        assertEquals(SOURCE.replace("  bpm: 90", "#   bpm: 90"), commented);
        assertEquals("90", commented.substring(edit.caret(), edit.caret() + 2));
        var back = RhythmEdit.toggleLineComment(commented, edit.caret(), edit.caret(), edit.caret());
        assertEquals(SOURCE, apply(commented, back));
        assertEquals(caret, back.caret());
        int to = SOURCE.indexOf("  bpm");
        assertEquals(SOURCE.replace("# library\na:", "# # library\n# a:"), apply(SOURCE, RhythmEdit.toggleLineComment(SOURCE, 0, to, to)));
        String comments = "# one\n\n  # two\n";
        assertEquals("one\n\n  two\n", apply(comments, RhythmEdit.toggleLineComment(comments, 0, comments.length(), 0)));
        int blank = SOURCE.indexOf("\n\nb:") + 1;
        assertNull(RhythmEdit.toggleLineComment(SOURCE, blank, blank, blank));
    }

    @Test public void togglesRhythmComments() {
        var edit = RhythmEdit.toggleRhythmComment(SOURCE, SOURCE.indexOf("B}"));
        String commented = apply(SOURCE, edit);
        assertEquals("# library\n# a:\n#   bpm: 90\n#   tracks: {djembe: B}\n\nb:\n  tracks: {djembe: T}\n# about c\nc:\n  tracks: {djembe: S}\n", commented);
        assertEquals("B}", commented.substring(edit.caret(), edit.caret() + 2));
        assertEquals("# library\na:\n  bpm: 90\n  tracks: {djembe: B}\n\n# b:\n#   tracks: {djembe: T}\n# about c\nc:\n  tracks: {djembe: S}\n",
                apply(SOURCE, RhythmEdit.toggleRhythmComment(SOURCE, SOURCE.indexOf("T}"))));

        String rhythm = "a:\n  bpm: 90\n\n  # tempo\n  tracks: {djembe: B}\nb:\n  bpm: 100\n";
        String rhythmCommented = apply(rhythm, RhythmEdit.toggleRhythmComment(rhythm, 0));
        assertEquals("# a:\n#   bpm: 90\n#\n#   # tempo\n#   tracks: {djembe: B}\nb:\n  bpm: 100\n", rhythmCommented);
        for (String at : new String[]{"# a", "90", "# tempo", "B}"}) {
            assertEquals(rhythm, apply(rhythmCommented, RhythmEdit.toggleRhythmComment(rhythmCommented, rhythmCommented.indexOf(at))));
        }

        String text = "a:\n#   bpm: 90\n  tracks: {djembe: B}\n";
        String nested = "# a:\n# #   bpm: 90\n#   tracks: {djembe: B}\n";
        assertEquals(nested, apply(text, RhythmEdit.toggleRhythmComment(text, text.indexOf("90"))));
        assertEquals(text, apply(nested, RhythmEdit.toggleRhythmComment(nested, nested.indexOf("B}"))));

        String flow = "# a: {tracks: {djembe: B}}\n";
        assertEquals("a: {tracks: {djembe: B}}\n", apply(flow, RhythmEdit.toggleRhythmComment(flow, 3)));
        assertNull(RhythmEdit.toggleRhythmComment("# Note: one\n", 3));
        assertNull(RhythmEdit.toggleRhythmComment(SOURCE, 2));
    }

    @Test public void duplicatesTheRhythmAsKopia() {
        var edit = RhythmEdit.duplicateRhythm(SOURCE, SOURCE.indexOf("T}"));
        String text = apply(SOURCE, edit);
        assertEquals("# library\na:\n  bpm: 90\n  tracks: {djembe: B}\n\nb:\n  tracks: {djembe: T}\n\nb - kópia:\n  tracks: {djembe: T}\n# about c\nc:\n  tracks: {djembe: S}\n", text);
        assertTrue(text.startsWith("b - kópia:", edit.caret()));
        String quoted = "\"x y\": {tracks: {djembe: B}}\n\"x y - kópia\": {}\n";
        assertEquals("\"x y\": {tracks: {djembe: B}}\n\n\"x y - kópia 2\": {tracks: {djembe: B}}\n\"x y - kópia\": {}\n",
                apply(quoted, RhythmEdit.duplicateRhythm(quoted, 0)));
        assertEquals("a:\n  bpm: 90\n\na - kópia:\n  bpm: 90", apply("a:\n  bpm: 90", RhythmEdit.duplicateRhythm("a:\n  bpm: 90", 0)));
        assertEquals("a:\r\n  bpm: 90\r\n\r\na - kópia:\r\n  bpm: 90\r\n", apply("a:\r\n  bpm: 90\r\n", RhythmEdit.duplicateRhythm("a:\r\n  bpm: 90\r\n", 0)));
        assertNull(RhythmEdit.duplicateRhythm("# a:\n#   bpm: 90\n", 0));
        assertNull(RhythmEdit.duplicateRhythm(SOURCE, 2));
    }

    @Test public void editorMenuItemsAndShortcutsEditAsOneUndoableStep() throws Exception {
        String yaml = "One:\n  bpm: 90\n  tracks: {djembe: 'b.tt..s.'}\nTwo:\n  bpm: 95\n  tracks: {djembe: 'b.tt..s.'}\n";
        SwingUtilities.invokeAndWait(() -> {
            var panel = new RhythmPlayerPanel(yaml);
            var editor = (RSyntaxTextArea) NotePadTest.find(panel, "yamlEditor");
            panel.setAllFolds(false);
            editor.setCaretPosition(yaml.indexOf("95"));
            item(panel, "lineMenu", "duplicateLineItem").doClick(0);
            assertEquals(yaml.replace("  bpm: 95\n", "  bpm: 95\n  bpm: 95\n"), editor.getText());
            item(panel, "lineMenu", "commentLineItem").doClick(0);
            assertEquals(yaml.replace("  bpm: 95\n", "  bpm: 95\n#   bpm: 95\n"), editor.getText());
            editor.undoLastAction();
            editor.undoLastAction();
            assertEquals(yaml, editor.getText());

            editor.setCaretPosition(1);
            item(panel, "rhythmMenu", "duplicateRhythmItem").doClick(0);
            assertTrue(editor.getText().startsWith("One:\n  bpm: 90\n  tracks: {djembe: 'b.tt..s.'}\n\nOne - kópia:\n  bpm: 90\n"));
            item(panel, "rhythmMenu", "commentRhythmItem").doClick(0);
            assertTrue(editor.getText().contains("\n# One - kópia:\n#   bpm: 90\n#   tracks:"));

            var action = editor.getActionMap().get(editor.getInputMap().get(KeyStroke.getKeyStroke(KeyEvent.VK_SLASH, KeyEvent.CTRL_DOWN_MASK | KeyEvent.SHIFT_DOWN_MASK)));
            action.actionPerformed(new java.awt.event.ActionEvent(editor, 0, ""));
            assertTrue(editor.getText().contains("\nOne - kópia:\n  bpm: 90\n"));
            assertNotNull(editor.getInputMap().get(KeyStroke.getKeyStroke(KeyEvent.VK_DIVIDE, KeyEvent.CTRL_DOWN_MASK)));
            editor.getActionMap().get(editor.getInputMap().get(KeyStroke.getKeyStroke(KeyEvent.VK_D, KeyEvent.CTRL_DOWN_MASK)))
                    .actionPerformed(new java.awt.event.ActionEvent(editor, 0, ""));
            assertTrue(editor.getText().contains("\nOne - kópia:\nOne - kópia:\n"));
        });
    }

    @Test public void editorMenuUndoesAndRedoesAndDisablesWhenNothingToDo() throws Exception {
        String yaml = "One:\n  bpm: 90\n  tracks: {djembe: 'b.tt..s.'}\n";
        SwingUtilities.invokeAndWait(() -> {
            var panel = new RhythmPlayerPanel(yaml);
            var editor = (RSyntaxTextArea) NotePadTest.find(panel, "yamlEditor");
            var menu = panel.editMenu();
            var undo = (JMenuItem) menu.getComponent(0);
            var redo = (JMenuItem) menu.getComponent(1);
            assertEquals("undoItem", undo.getName());
            assertEquals("Undo", undo.getText());
            assertEquals("redoItem", redo.getName());
            assertEquals("Redo", redo.getText());
            assertTrue(menu.getComponent(2) instanceof JSeparator);
            assertEquals("Rozbaliť všetko", ((JMenuItem) menu.getComponent(3)).getText());

            panel.updateEditMenu();
            assertFalse(undo.isEnabled());
            assertFalse(redo.isEnabled());
            panel.setAllFolds(false);
            editor.setCaretPosition(yaml.indexOf("90"));
            item(panel, "lineMenu", "duplicateLineItem").doClick(0);
            String duplicated = yaml.replace("  bpm: 90\n", "  bpm: 90\n  bpm: 90\n");
            assertEquals(duplicated, editor.getText());
            panel.updateEditMenu();
            assertTrue(undo.isEnabled());
            assertFalse(redo.isEnabled());
            undo.doClick(0);
            assertEquals(yaml, editor.getText());
            panel.updateEditMenu();
            assertFalse(undo.isEnabled());
            assertTrue(redo.isEnabled());
            redo.doClick(0);
            assertEquals(duplicated, editor.getText());

            var event = new java.awt.event.ActionEvent(editor, 0, "");
            editor.getActionMap().get(editor.getInputMap().get(KeyStroke.getKeyStroke(KeyEvent.VK_Z, KeyEvent.CTRL_DOWN_MASK))).actionPerformed(event);
            assertEquals(yaml, editor.getText());
            editor.getActionMap().get(editor.getInputMap().get(KeyStroke.getKeyStroke(KeyEvent.VK_Y, KeyEvent.CTRL_DOWN_MASK))).actionPerformed(event);
            assertEquals(duplicated, editor.getText());
        });
    }
}

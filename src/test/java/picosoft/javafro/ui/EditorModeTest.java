package picosoft.javafro.ui;

import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rtextarea.TextMode;
import org.junit.Test;
import javax.swing.*;
import java.awt.event.ActionEvent;
import static org.junit.Assert.*;

public class EditorModeTest {
    @Test public void keyboardButtonShowsAndHidesTheNoteKeyboard() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var panel = new RhythmPlayerPanel("Test:\n  tracks: {djembe: 'b.tt..s.'}");
            var keyboard = (JToggleButton) NotePadTest.find(panel, "keyboardButton");
            var pad = NotePadTest.find(panel, "notePad");
            assertNotNull(keyboard.getIcon());
            assertEquals("Klávesnica", keyboard.getAccessibleContext().getAccessibleName());
            assertFalse(keyboard.isSelected());
            assertFalse(pad.isVisible());
            keyboard.doClick(0);
            assertTrue(keyboard.isSelected());
            assertTrue(pad.isVisible());
            assertEquals(SandTheme.ON_ACCENT.getRGB(), iconColor(keyboard));
            keyboard.doClick(0);
            assertFalse(keyboard.isSelected());
            assertFalse(pad.isVisible());
            assertNotEquals(SandTheme.ON_ACCENT.getRGB(), iconColor(keyboard));
        });
    }

    /** The color of the most opaque pixel of the button's icon. */
    private static int iconColor(AbstractButton button) {
        var icon = button.getIcon();
        var image = new java.awt.image.BufferedImage(icon.getIconWidth(), icon.getIconHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        try { icon.paintIcon(button, g, 0, 0); } finally { g.dispose(); }
        int best = 0;
        for (int x = 0; x < image.getWidth(); x++)
            for (int y = 0; y < image.getHeight(); y++)
                if (image.getRGB(x, y) >>> 24 > best >>> 24) best = image.getRGB(x, y);
        return best | 0xFF000000;
    }

    @Test public void prepisovanieKeyAndInsertKeyToggleTheSameEditorMode() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var panel = new RhythmPlayerPanel("Test:\n  tracks: {djembe: 'b.tt..s.'}");
            var editor = (RSyntaxTextArea) NotePadTest.find(panel, "yamlEditor");
            var overwrite = (JToggleButton) NotePadTest.find(panel, "noteOverwrite");
            assertEquals("Prepisovanie", overwrite.getText());
            assertEquals(TextMode.INSERT, editor.getTextMode());
            editor.setCaretPosition(1);
            overwrite.doClick(0);
            assertEquals(TextMode.OVERWRITE, editor.getTextMode());
            assertEquals(1, editor.getCaretPosition());
            editor.replaceSelection("x");
            assertTrue(editor.getText().startsWith("Txst:"));
            var key = editor.getInputMap().get(KeyStroke.getKeyStroke("INSERT"));
            editor.getActionMap().get(key).actionPerformed(new ActionEvent(editor, ActionEvent.ACTION_PERFORMED, ""));
            assertEquals(TextMode.INSERT, editor.getTextMode());
            assertFalse(overwrite.isSelected());
            editor.getActionMap().get(key).actionPerformed(new ActionEvent(editor, ActionEvent.ACTION_PERFORMED, ""));
            assertTrue(overwrite.isSelected());
        });
    }
}

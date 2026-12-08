package picosoft.javafro.ui;

import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import picosoft.javafro.io.RhythmLoader;
import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

public class DesktopEditingTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private static final String YAML = "Test:\n  bpm: 120\n  stepsPerBeat: 4\n  tracks: {djembe: 'b.tt..s.'}\n";

    @Test public void dialDoesNotJumpOnContactAndNumericEntryCanSetExactBpm() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var panel = new RhythmPlayerPanel(YAML);
            JSlider dial = (JSlider) find(panel, "tempoSlider"); dial.setSize(80, 80);
            dial.dispatchEvent(new MouseEvent(dial, MouseEvent.MOUSE_PRESSED, 1, MouseEvent.BUTTON1_DOWN_MASK, 40, 40, 1, false, MouseEvent.BUTTON1));
            assertEquals(120, dial.getValue());
            dial.dispatchEvent(new MouseEvent(dial, MouseEvent.MOUSE_DRAGGED, 2, MouseEvent.BUTTON1_DOWN_MASK, 40, 36, 0, false, MouseEvent.NOBUTTON));
            assertEquals(121, dial.getValue());
            dial.dispatchEvent(new MouseEvent(dial, MouseEvent.MOUSE_RELEASED, 3, 0, 40, 36, 1, false, MouseEvent.BUTTON1));
            JSpinner number = (JSpinner) find(panel, "tempoNumber");
            ((JSpinner.DefaultEditor) number.getEditor()).getTextField().setText("143");
            assertEquals(143, dial.getValue());
            ((JSpinner) find(panel, "tempoNumber")).setValue(10);
            assertEquals(10, dial.getValue());
        });
    }

    @Test public void editedInvalidTextIsSavedVerbatim() throws Exception {
        var target = temporary.getRoot().toPath().resolve("invalid.yaml");
        String invalid = "Test: [\né";
        SwingUtilities.invokeAndWait(() -> {
            var panel = new RhythmPlayerPanel(YAML);
            var editor = (RSyntaxTextArea) find(panel, "yamlEditor");
            editor.setText(invalid); editor.setCaretPosition(5);
            assertTrue(panel.snapshotDocument().dirty());
            try { panel.saveTo(target); } catch (Exception exception) { throw new AssertionError(exception); }
            assertFalse(panel.snapshotDocument().dirty());
            assertEquals(target.toAbsolutePath().toString(), panel.snapshotDocument().file());
        });
        assertEquals(invalid, Files.readString(target));
    }

    @Test public void liveTempoIsExportedIntoTheSavedDocument() throws Exception {
        var target = temporary.getRoot().toPath().resolve("saved.yaml");
        SwingUtilities.invokeAndWait(() -> {
            var panel = new RhythmPlayerPanel(YAML);
            ((JSlider) find(panel, "tempoSlider")).setValue(143);
            assertTrue(panel.snapshotDocument().dirty());
            try { panel.saveTo(target); } catch (Exception exception) { throw new AssertionError(exception); }
            assertFalse(panel.snapshotDocument().dirty());
        });
        assertEquals(143, RhythmLoader.load(target).get("Test").bpm());
    }

    @Test public void cancelledReplacementOrFailedSaveNeverApprovesDiscard() {
        var called = new AtomicBoolean();
        assertFalse(DocumentGuard.approve(true, () -> DocumentGuard.Decision.CANCEL, () -> { called.set(true); return true; }));
        assertFalse(called.get());
        assertFalse(DocumentGuard.approve(true, () -> DocumentGuard.Decision.SAVE, () -> false));
        assertTrue(DocumentGuard.approve(true, () -> DocumentGuard.Decision.SAVE, () -> true));
        assertTrue(DocumentGuard.approve(true, () -> DocumentGuard.Decision.DISCARD, () -> false));
    }

    @Test public void startWithAFileKeepsItsTextAndPath() throws Exception {
        var file = temporary.newFile("explicit.yaml").toPath();
        var library = temporary.newFile("basic.yaml").toPath();
        Files.writeString(library, "Other:\n  tracks: {djembe: 'b...'}\n");
        SwingUtilities.invokeAndWait(() -> {
            var panel = new RhythmPlayerPanel(YAML); panel.startWithFile(file, library);
            assertEquals(YAML, ((RSyntaxTextArea) find(panel, "yamlEditor")).getText());
            assertEquals(file.toAbsolutePath().toString(), panel.snapshotDocument().file());
            assertFalse(panel.snapshotDocument().dirty());
        });
    }

    @Test public void startWithoutFileOpensTheDefaultRhythmFromTheLibrary() throws Exception {
        var library = temporary.newFile("basic.yaml").toPath();
        Files.writeString(library, YAML);
        SwingUtilities.invokeAndWait(() -> {
            var panel = new RhythmPlayerPanel(""); panel.startWithFile(null, library);
            assertEquals(YAML, ((RSyntaxTextArea) find(panel, "yamlEditor")).getText());
            assertEquals(library.toAbsolutePath().toString(), panel.snapshotDocument().file());
            assertFalse(panel.snapshotDocument().dirty());
            assertEquals(120, ((JSlider) find(panel, "tempoSlider")).getValue());
        });
    }

    @Test public void aMissingDefaultRhythmLeavesTheEditorEmptyWithoutAnError() throws Exception {
        var empty = temporary.newFolder("no-default").toPath();
        SwingUtilities.invokeAndWait(() -> {
            var panel = new RhythmPlayerPanel(""); panel.startWithFile(null, empty.resolve("missing.yaml"));
            assertEquals("", ((RSyntaxTextArea) find(panel, "yamlEditor")).getText());
            assertEquals("", panel.snapshotDocument().file());
            assertFalse(((HeaderStatus) find(panel, "headerStatus")).isInvalid());
        });
    }

    private static Component find(Container parent, String name) {
        for (Component child : parent.getComponents()) {
            if (name.equals(child.getName())) return child;
            if (child instanceof Container nested) { Component found = find(nested, name); if (found != null) return found; }
        }
        return null;
    }
}

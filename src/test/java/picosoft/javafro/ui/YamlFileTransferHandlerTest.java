package picosoft.javafro.ui;

import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.*;
import java.awt.dnd.*;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

public class YamlFileTransferHandlerTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    private Transferable files(File... files) {
        return new Transferable() {
            public DataFlavor[] getTransferDataFlavors() { return new DataFlavor[]{DataFlavor.javaFileListFlavor}; }
            public boolean isDataFlavorSupported(DataFlavor flavor) { return flavor.equals(DataFlavor.javaFileListFlavor); }
            public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
                if (!isDataFlavorSupported(flavor)) throw new UnsupportedFlavorException(flavor);
                return List.of(files);
            }
        };
    }

    private JTextArea editor(Container container) {
        for (Component child : container.getComponents()) {
            if (child instanceof JTextArea text) return text;
            if (child instanceof Container nested) {
                JTextArea found = editor(nested);
                if (found != null) return found;
            }
        }
        return null;
    }

    @Test
    public void caretSelectsRhythmAndUpdatesControlsWithoutResettingSameRhythm() throws Exception {
        String yaml = "First:\n  bpm: 90\n  stepsPerBeat: 4\n  tracks: {djembe: 'b.tt..s.'}\n"
                + "Second:\n  bpm: 140\n  timeSignature: '12/8'\n  tracks: {djembe: 'b..t..s.....'}\n";
        SwingUtilities.invokeAndWait(() -> {
            var panel = new RhythmPlayerPanel(yaml);
            var text = editor(panel);
            ((org.fife.ui.rsyntaxtextarea.RSyntaxTextArea) text).getFoldManager().getFold(0).setCollapsed(false);
            var tempo = (JSlider) named(panel, "tempoSlider");
            var humanize = (JSlider) named(panel, "humanizeSlider");
            assertEquals(90, tempo.getValue());
            tempo.setValue(107);
            humanize.setValue(37);
            text.setCaretPosition(yaml.indexOf("b.tt"));
            assertEquals(107, tempo.getValue());
            text.setCaretPosition(yaml.indexOf("Second:"));
            assertEquals(140, tempo.getValue());
            assertEquals(37, humanize.getValue());
            assertNull(named(panel, "dialectPulse4"));
            assertNotNull(named(panel, "dialectPulse3"));
            assertNull(named(panel, "playbackStatus"));
            text.setCaretPosition(0);
            assertEquals(90, tempo.getValue());
            assertNotNull(named(panel, "dialectPulse4"));
        });
    }

    /** A drag that offers {@code flavor}; without a native peer the event cannot read real data flavors. */
    private static DropTargetDragEvent drag(java.awt.dnd.DropTarget target, DataFlavor flavor) {
        return new DropTargetDragEvent(target.getDropTargetContext(), new Point(5, 5),
                DnDConstants.ACTION_COPY, DnDConstants.ACTION_COPY_OR_MOVE) {
            @Override public DataFlavor[] getCurrentDataFlavors() { return new DataFlavor[]{flavor}; }
            @Override public List<DataFlavor> getCurrentDataFlavorsAsList() { return List.of(flavor); }
            @Override public boolean isDataFlavorSupported(DataFlavor value) { return flavor.equals(value); }
        };
    }

    private static DropTargetDropEvent textDrop(java.awt.dnd.DropTarget target) {
        return new DropTargetDropEvent(target.getDropTargetContext(), new Point(5, 5),
                DnDConstants.ACTION_COPY, DnDConstants.ACTION_COPY_OR_MOVE) {
            @Override public DataFlavor[] getCurrentDataFlavors() { return new DataFlavor[]{DataFlavor.stringFlavor}; }
            @Override public List<DataFlavor> getCurrentDataFlavorsAsList() { return List.of(DataFlavor.stringFlavor); }
            @Override public boolean isDataFlavorSupported(DataFlavor value) { return DataFlavor.stringFlavor.equals(value); }
            @Override public Transferable getTransferable() { return new StringSelection(""); }
        };
    }

    @Test
    public void draggedFileShowsTheDropOverlayOverTheEditorCardUntilItLeavesOrDrops() throws Exception {
        Assume.assumeFalse("Drop targets need a display", GraphicsEnvironment.isHeadless());
        var panelRef = new java.util.concurrent.atomic.AtomicReference<RhythmPlayerPanel>();
        SwingUtilities.invokeAndWait(() -> {
            var panel = new RhythmPlayerPanel("Test:\n  tracks: {djembe: 'b.tt..s.'}\n");
            panelRef.set(panel);
            var overlay = named(panel, "dropOverlay");
            assertNotNull(overlay);
            assertTrue(SwingUtilities.isDescendingFrom(overlay, named(panel, "editorCard")));
            assertFalse(overlay.isVisible());
            var text = editor(panel);
            text.setSize(400, 300); // The drag sets a drop caret; an unsized editor maps the point to offset -1.
            var editorTarget = text.getDropTarget();
            editorTarget.dragEnter(drag(editorTarget, DataFlavor.stringFlavor));
            assertFalse("Dragging text inside the editor is not a file drop", overlay.isVisible());
            editorTarget.dragExit(new DropTargetEvent(editorTarget.getDropTargetContext()));
            editorTarget.dragEnter(drag(editorTarget, DataFlavor.javaFileListFlavor));
            assertTrue(overlay.isVisible());
            assertNotNull(overlay.getDropTarget()); // The overlay covers the editor, so drops land on it.
            assertEquals("Pusti sem YAML súbor", ((JLabel) named((Container) overlay, "dropOverlayText")).getText());
            // The shown overlay now covers the editor, so the editor reports that the drag left and the
            // overlay gets the drag: hiding at once would uncover the editor again and flicker.
            editorTarget.dragExit(new DropTargetEvent(editorTarget.getDropTargetContext()));
            assertTrue("Leaving the covered editor must not hide the overlay", overlay.isVisible());
            var overlayTarget = overlay.getDropTarget();
            overlayTarget.dragEnter(drag(overlayTarget, DataFlavor.javaFileListFlavor));
            overlayTarget.dragOver(drag(overlayTarget, DataFlavor.javaFileListFlavor));
            assertTrue(overlay.isVisible());
        });
        Thread.sleep(DropOverlay.HIDE_DELAY_MS * 3L);
        SwingUtilities.invokeAndWait(() -> {
            var overlay = named(panelRef.get(), "dropOverlay");
            assertTrue("A drag that left one component and continued on another keeps the overlay", overlay.isVisible());
            var overlayTarget = overlay.getDropTarget();
            overlayTarget.dragExit(new DropTargetEvent(overlayTarget.getDropTargetContext()));
        });
        Thread.sleep(DropOverlay.HIDE_DELAY_MS * 3L);
        SwingUtilities.invokeAndWait(() -> {
            var panel = panelRef.get();
            var overlay = named(panel, "dropOverlay");
            assertFalse("The drag left the window", overlay.isVisible());
            var panelTarget = panel.getDropTarget();
            panelTarget.dragEnter(drag(panelTarget, DataFlavor.javaFileListFlavor));
            assertTrue(overlay.isVisible());
            panelTarget.drop(textDrop(panelTarget));
            assertFalse(overlay.isVisible());
        });
    }

    private Component named(Container parent, String name) {
        for (Component child : parent.getComponents()) {
            if (name.equals(child.getName())) return child;
            if (child instanceof Container nested) {
                Component found = named(nested, name);
                if (found != null) return found;
            }
        }
        return null;
    }

    @Test
    public void emptyEditorAcceptsDroppedYamlWithSpacesAndKeepsTextPaste() throws Exception {
        var yaml = temporary.newFile("Môj rytmus.YML");
        String source = "Test:\n  bpm: 123\n  tracks:\n    dundun_withBell: x.......\n";
        Files.writeString(yaml.toPath(), source);
        SwingUtilities.invokeAndWait(() -> {
            var panel = new RhythmPlayerPanel("");
            var text = editor(panel);
            assertNotNull(text);
            assertEquals("", text.getText());
            assertTrue(panel.getTransferHandler().importData(new TransferHandler.TransferSupport(panel, files(yaml))));
            assertEquals(source, text.getText());
            text.setCaretPosition(text.getDocument().getLength());
            assertTrue(text.getTransferHandler().importData(text, new StringSelection("# pasted text\n")));
            assertEquals(source + "# pasted text\n", text.getText());
            var clipboard = new Clipboard("test");
            text.selectAll();
            text.getTransferHandler().exportToClipboard(text, clipboard, TransferHandler.COPY);
            try {
                assertEquals(text.getText(), clipboard.getData(DataFlavor.stringFlavor));
            } catch (Exception exception) { throw new AssertionError(exception); }
        });
    }

    @Test
    public void rejectsMultipleFilesDirectoriesAndWrongExtensions() throws Exception {
        var yaml = temporary.newFile("one.yaml");
        var other = temporary.newFile("two.yaml");
        var image = temporary.newFile("image.png");
        var opened = new ArrayList<java.nio.file.Path>();
        var errors = new ArrayList<Exception>();
        var handler = new YamlFileTransferHandler(null, opened::add, errors::add);
        var target = new JPanel();
        for (Transferable value : List.of(files(yaml, other), files(temporary.getRoot()), files(image))) {
            assertFalse(handler.importData(new TransferHandler.TransferSupport(target, value)));
        }
        assertTrue(opened.isEmpty());
        assertTrue(errors.isEmpty());
    }

    @Test
    public void openingFailureIsReportedAsFailedDrop() throws Exception {
        var yaml = temporary.newFile("broken.yaml");
        var errors = new ArrayList<Exception>();
        var handler = new YamlFileTransferHandler(null,
                path ->{ throw new IllegalArgumentException("Invalid YAML"); }, errors::add);
        var target = new JPanel();
        assertFalse(handler.importData(new TransferHandler.TransferSupport(target, files(yaml))));
        assertEquals(1, errors.size());
    }
}

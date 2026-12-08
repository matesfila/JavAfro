package picosoft.javafro.ui;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.dnd.DropTarget;
import java.awt.dnd.DropTargetAdapter;
import java.awt.dnd.DropTargetDragEvent;
import java.awt.dnd.DropTargetDropEvent;
import java.awt.dnd.DropTargetEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.TooManyListenersException;

/**
 * The web {@code .drop-overlay}: a dashed sand panel with a folder icon that covers the editor card while a
 * file is dragged over the window. It lies on top of the editor, so it needs its own file drop handler.
 */
final class DropOverlay extends JPanel {
    private static final int INSET = 5;
    private static final Color FILL = new Color(0xF7, 0xED, 0xDF, 0xF5);
    private static final Color DASH = new Color(0xAC8257);
    static final int HIDE_DELAY_MS = 150;
    private final Timer hide = new Timer(HIDE_DELAY_MS, event -> setVisible(false));

    DropOverlay() {
        super(new GridBagLayout());
        setName("dropOverlay");
        setOpaque(false);
        setVisible(false);
        hide.setRepeats(false);
        JLabel text = new JLabel("Pusti sem YAML súbor", UiIcons.icon(UiIcons.Shape.FOLDER, 32), SwingConstants.CENTER);
        text.setName("dropOverlayText");
        text.setHorizontalTextPosition(SwingConstants.CENTER);
        text.setVerticalTextPosition(SwingConstants.BOTTOM);
        text.setIconTextGap(14);
        text.setForeground(SandTheme.INK);
        text.setFont(text.getFont().deriveFont(Font.BOLD));
        add(text);
    }

    /**
     * Shows the overlay while a file (not text) is dragged over {@code component}; hides it on drop, or
     * {@link #HIDE_DELAY_MS} after the drag leaves. Showing the overlay makes the editor below it report that
     * the drag left; hiding at once would uncover the editor again and the overlay would flicker.
     */
    void track(JComponent component) {
        DropTarget target = component.getDropTarget();
        if (target == null) return; // Headless: there is no drag and drop.
        try {
            target.addDropTargetListener(new DropTargetAdapter() {
                @Override public void dragEnter(DropTargetDragEvent event) { fileDrag(event); }
                @Override public void dragOver(DropTargetDragEvent event) { fileDrag(event); }
                @Override public void dragExit(DropTargetEvent event) { hide.restart(); }
                @Override public void drop(DropTargetDropEvent event) {
                    hide.stop();
                    setVisible(false);
                }
            });
        } catch (TooManyListenersException exception) {
            throw new IllegalStateException(exception); // Swing drop targets accept any number of listeners.
        }
    }

    private void fileDrag(DropTargetDragEvent event) {
        if (!event.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) return;
        hide.stop();
        setVisible(true);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            var shape = new RoundRectangle2D.Float(INSET + 1, INSET + 1,
                    getWidth() - 2 * INSET - 2, getHeight() - 2 * INSET - 2, 16, 16);
            g.setColor(FILL);
            g.fill(shape);
            g.setColor(DASH);
            g.setStroke(new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10f, new float[]{6f, 4f}, 0f));
            g.draw(shape);
        } finally { g.dispose(); }
    }
}

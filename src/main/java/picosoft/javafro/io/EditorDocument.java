package picosoft.javafro.io;

import java.util.List;

/**
 * The editor's state at one moment: the text, its file ("" when unsaved), the caret, the last opened or saved
 * text, and the tempo/dialect changed on the controls but not yet written into the text.
 */
public record EditorDocument(String source, String file, int caret, String savedSource, Controls controls) {
    /** Tempo and dialect of one rhythm, as set on the playback controls. */
    public record Controls(String rhythm, int bpm, List<Double> dialect) {
        public Controls {
            if (rhythm == null || rhythm.isBlank() || bpm < 1 || dialect == null || dialect.isEmpty()
                    || dialect.stream().anyMatch(value -> value == null || !Double.isFinite(value) || Math.abs(value) > 1)) {
                throw new IllegalArgumentException("Neplatné nastavenia rytmu.");
            }
            dialect = List.copyOf(dialect);
        }
    }

    public EditorDocument {
        if (source == null || file == null || savedSource == null || caret < 0 || caret > source.length()) {
            throw new IllegalArgumentException("Neplatný stav editora.");
        }
    }

    public boolean dirty() { return !source.equals(savedSource) || controls != null; }
}

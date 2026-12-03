package picosoft.javafro.ui;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Line and rhythm commands of the Editor menu: Riadok/Rytmus → Duplikovať and Zakomentovať
 * (a port of web {@code rhythm-edit.ts}; keep both in sync). Each command returns one text
 * replacement, or null when there is nothing to change. Text-based on purpose, so a commented
 * rhythm (which is no longer YAML) can be found again.
 */
final class RhythmEdit {
    /** Replace {@code from..to} with {@code insert}; {@code caret} is the caret in the new text. */
    record Edit(int from, int to, String insert, int caret) {
        String apply(String source) { return source.substring(0, from) + insert + source.substring(to); }
    }

    /** A line without its line break; {@code eol} is "\n", "\r\n" or "" for the last line. */
    private record Line(int from, int to, String text, String eol) { }

    /** One change inside a line: {@code removed} characters at {@code at} replaced by {@code inserted}. */
    private record LineChange(String text, int at, int removed, int inserted) { }

    private record Rhythm(int start, int end, boolean commented) { }

    /** A rhythm key at the start of a line: {@code name:} or {@code name: {…}}, also quoted. */
    private static final Pattern HEADER = Pattern.compile("^(?:\"[^\"]*\"|'[^']*'|[^\\s#'\"][^:]*?)\\s*:(?:\\s|$)");
    private static final Pattern FLOW_VALUE = Pattern.compile(":\\s*\\{");

    private RhythmEdit() { }

    /** Riadok → Duplikovať: copies the lines of the selection below them; the caret moves into the copy. */
    static Edit duplicateLines(String source, int from, int to, int caret) {
        List<Line> lines = splitLines(source);
        int[] range = selectedLines(lines, from, to);
        int first = range[0], last = range[1];
        String eol = !lines.get(first).eol().isEmpty() ? lines.get(first).eol()
                : last > 0 && !lines.get(last - 1).eol().isEmpty() ? lines.get(last - 1).eol() : "\n";
        String block = source.substring(lines.get(first).from(), lines.get(last).to());
        int at = lines.get(last).to();
        return new Edit(at, at, eol + block, caret + block.length() + eol.length());
    }

    /** Riadok → Zakomentovať: uncomments the selected lines when all are comments, otherwise comments them. */
    static Edit toggleLineComment(String source, int from, int to, int caret) {
        List<Line> lines = splitLines(source);
        int[] range = selectedLines(lines, from, to);
        boolean anyFilled = false, commented = true;
        for (int index = range[0]; index <= range[1]; index++) {
            String text = lines.get(index).text();
            if (isBlank(text)) continue;
            anyFilled = true;
            if (!text.stripLeading().startsWith("#")) commented = false;
        }
        if (!anyFilled) return null;
        boolean uncomment = commented;
        return rewrite(lines, range[0], range[1], caret,
                text -> isBlank(text) ? null : uncomment ? uncomment(text) : comment(text));
    }

    /** Rytmus → Zakomentovať: comments every line of the rhythm under the caret, or uncomments a commented rhythm. */
    static Edit toggleRhythmComment(String source, int caret) {
        List<Line> lines = splitLines(source);
        Rhythm rhythm = rhythmAt(lines, caret);
        if (rhythm == null) return null;
        return rewrite(lines, rhythm.start(), rhythm.end(), caret,
                rhythm.commented() ? RhythmEdit::uncomment : RhythmEdit::comment);
    }

    /** Rytmus → Duplikovať: inserts a copy named "name - kópia" below the rhythm under the caret, after a blank line. */
    static Edit duplicateRhythm(String source, int caret) {
        List<Line> lines = splitLines(source);
        Rhythm rhythm = rhythmAt(lines, caret);
        if (rhythm == null || rhythm.commented()) return null;
        String[] header = splitHeader(lines.get(rhythm.start()).text());
        Set<String> taken = new HashSet<>();
        for (Line line : lines) {
            String[] key = isTopLevel(line.text()) ? splitHeader(line.text()) : null;
            if (key != null) taken.add(key[0]);
        }
        String eol = lines.get(rhythm.start()).eol().isEmpty() ? "\n" : lines.get(rhythm.start()).eol();
        StringBuilder copy = new StringBuilder(header[1] + copyName(header[0], taken) + header[1] + header[2]);
        for (int index = rhythm.start() + 1; index <= rhythm.end(); index++) copy.append(eol).append(lines.get(index).text());
        int at = lines.get(rhythm.end()).to();
        return new Edit(at, at, eol + eol + copy, at + 2 * eol.length());
    }

    private static List<Line> splitLines(String source) {
        List<Line> lines = new ArrayList<>();
        for (int from = 0; ; ) {
            int newline = source.indexOf('\n', from);
            int end = newline < 0 ? source.length() : newline;
            boolean crlf = newline >= 0 && end > from && source.charAt(end - 1) == '\r';
            int to = crlf ? end - 1 : end;
            lines.add(new Line(from, to, source.substring(from, to), newline < 0 ? "" : crlf ? "\r\n" : "\n"));
            if (newline < 0) return lines;
            from = newline + 1;
        }
    }

    private static int lineIndexAt(List<Line> lines, int offset) {
        int index = 0;
        while (index + 1 < lines.size() && lines.get(index + 1).from() <= offset) index++;
        return index;
    }

    /** First and last line touched by the selection; a selection ending at a line start leaves that line out. */
    private static int[] selectedLines(List<Line> lines, int from, int to) {
        int start = Math.min(from, to), end = Math.max(from, to);
        int first = lineIndexAt(lines, start), last = lineIndexAt(lines, end);
        if (last > first && lines.get(last).from() == end) last--;
        return new int[]{first, last};
    }

    private static boolean isBlank(String text) { return text.isBlank(); }

    /** Puts "# " at the start of the line ("#" alone on an empty line, so the round trip keeps it empty). */
    private static LineChange comment(String text) {
        String prefix = text.isEmpty() ? "#" : "# ";
        return new LineChange(prefix + text, 0, 0, prefix.length());
    }

    /** Removes the first '#' and one space after it. */
    private static LineChange uncomment(String text) {
        int at = text.indexOf('#');
        int removed = at + 1 < text.length() && text.charAt(at + 1) == ' ' ? 2 : 1;
        return new LineChange(text.substring(0, at) + text.substring(at + removed), at, removed, 0);
    }

    /** Rewrites lines {@code first..last} as one replacement and keeps the caret at its place in the text. */
    private static Edit rewrite(List<Line> lines, int first, int last, int caret, Function<String, LineChange> change) {
        StringBuilder insert = new StringBuilder();
        int caretAt = caret;
        boolean changed = false;
        int caretLine = lineIndexAt(lines, caret);
        for (int index = first; index <= last; index++) {
            Line line = lines.get(index);
            LineChange result = change.apply(line.text());
            if (result != null) changed = true;
            if (index == caretLine) {
                int column = caret - line.from();
                if (result != null) column = column < result.at() ? column
                        : result.at() + result.inserted() + Math.max(0, column - result.at() - result.removed());
                caretAt = lines.get(first).from() + insert.length() + column;
            }
            insert.append(result != null ? result.text() : line.text()).append(index < last ? line.eol() : "");
        }
        if (!changed) return null;
        if (caretLine > last) caretAt = caret + insert.length() - (lines.get(last).to() - lines.get(first).from());
        return new Edit(lines.get(first).from(), lines.get(last).to(), insert.toString(), caretAt);
    }

    private static boolean isTopLevel(String text) {
        return !text.isEmpty() && !Character.isWhitespace(text.charAt(0)) && text.charAt(0) != '#';
    }

    private static boolean isHeader(String text) { return text != null && HEADER.matcher(text).find(); }

    /** Text of a line commented at its start, without the '#' and one space; null for other lines. */
    private static String commentedContent(String text) {
        if (!text.startsWith("#")) return null;
        return text.substring(text.length() > 1 && text.charAt(1) == ' ' ? 2 : 1);
    }

    private static boolean isCommentedBody(String text) {
        String content = commentedContent(text);
        return content != null && (content.isEmpty() || Character.isWhitespace(content.charAt(0)) || content.charAt(0) == '#');
    }

    /**
     * The rhythm under the caret: its key line and its content up to the last indented line.
     * Comment and blank lines below a rhythm belong to it (as in RhythmMove), but stay outside the range.
     * A commented rhythm is a "# name:" line with commented indented lines below it.
     */
    private static Rhythm rhythmAt(List<Line> lines, int caret) {
        int caretLine = lineIndexAt(lines, caret);
        Rhythm commented = commentedRhythmAt(lines, caretLine);
        if (commented != null) return commented;
        int start = caretLine;
        while (start >= 0 && !isTopLevel(lines.get(start).text())) start--;
        if (start < 0 || !isHeader(lines.get(start).text())) return null;
        int end = start;
        while (end + 1 < lines.size() && !isTopLevel(lines.get(end + 1).text())) end++;
        while (end > start && (isBlank(lines.get(end).text()) || lines.get(end).text().startsWith("#"))) end--;
        return new Rhythm(start, end, false);
    }

    private static Rhythm commentedRhythmAt(List<Line> lines, int caretLine) {
        if (!lines.get(caretLine).text().startsWith("#")) return null;
        int start = caretLine;
        while (start >= 0 && !isHeader(commentedContent(lines.get(start).text())) && isCommentedBody(lines.get(start).text())) start--;
        String header = start >= 0 ? commentedContent(lines.get(start).text()) : null;
        if (!isHeader(header)) return null;
        int end = start;
        while (end + 1 < lines.size() && isCommentedBody(lines.get(end + 1).text())) end++;
        while (end > start) {
            String content = commentedContent(lines.get(end).text());
            if (!content.isEmpty() && content.charAt(0) != '#') break;
            end--;
        }
        // A lone "# name: text" line is a plain comment, unless it holds a whole flow-style rhythm.
        if (end == start && !FLOW_VALUE.matcher(header).find()) return null;
        return caretLine <= end ? new Rhythm(start, end, true) : null;
    }

    /** Name of the copy: "name - kópia", numbered when that name is taken too. */
    private static String copyName(String name, Set<String> taken) {
        String base = name + " - kópia", copy = base;
        for (int number = 2; taken.contains(copy); number++) copy = base + " " + number;
        return copy;
    }

    /** The key of a rhythm line without quotes, its quote character ("" when plain) and the text after the key. */
    private static String[] splitHeader(String text) {
        Matcher match = HEADER.matcher(text);
        if (!match.find()) return null;
        String key = match.group().substring(0, match.group().lastIndexOf(':')).stripTrailing();
        String quote = key.startsWith("\"") || key.startsWith("'") ? key.substring(0, 1) : "";
        String name = quote.isEmpty() ? key : key.substring(1, key.length() - 1);
        return new String[]{name, quote, text.substring(key.length())};
    }
}

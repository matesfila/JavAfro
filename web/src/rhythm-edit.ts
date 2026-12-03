/**
 * Line and rhythm commands of the Editor menu: Riadok/Rytmus → Duplikovať and Zakomentovať.
 * Each command returns one text replacement, or null when there is nothing to change.
 * Text-based on purpose, so a commented rhythm (which is no longer YAML) can be found again.
 * Ported to Java as `RhythmEdit`; keep both in sync.
 */

/** Replace `from..to` with `insert`; `caret` is the caret in the new text. */
export interface TextEdit { from: number; to: number; insert: string; caret: number }

interface Line { from: number; to: number; text: string; eol: string }

/** Lines without their line break; `eol` is '\n', '\r\n' or '' for the last line. */
function splitLines(source: string): Line[] {
  const lines: Line[] = [];
  for (let from = 0; ;) {
    const newline = source.indexOf('\n', from);
    const end = newline < 0 ? source.length : newline;
    const crlf = newline >= 0 && end > from && source[end - 1] === '\r';
    const to = crlf ? end - 1 : end;
    lines.push({ from, to, text: source.slice(from, to), eol: newline < 0 ? '' : crlf ? '\r\n' : '\n' });
    if (newline < 0) return lines;
    from = newline + 1;
  }
}

function lineIndexAt(lines: Line[], offset: number) {
  let index = 0;
  while (index + 1 < lines.length && lines[index + 1].from <= offset) index++;
  return index;
}

/** First and last line touched by the selection; a selection ending at a line start leaves that line out. */
function selectedLines(lines: Line[], from: number, to: number) {
  const first = lineIndexAt(lines, Math.min(from, to));
  let last = lineIndexAt(lines, Math.max(from, to));
  if (last > first && lines[last].from === Math.max(from, to)) last--;
  return { first, last };
}

/** One change inside a line: `removed` characters at `at` replaced by `inserted`. */
interface LineChange { text: string; at: number; removed: number; inserted: number }

const isBlank = (text: string) => text.trim() === '';
const isCommentLine = (text: string) => text.trimStart().startsWith('#');

/** Puts '# ' at the start of the line ('#' alone on an empty line, so the round trip keeps it empty). */
function comment(text: string): LineChange {
  const prefix = text ? '# ' : '#';
  return { text: prefix + text, at: 0, removed: 0, inserted: prefix.length };
}

/** Removes the first '#' and one space after it. */
function uncomment(text: string): LineChange {
  const at = text.indexOf('#');
  const removed = text[at + 1] === ' ' ? 2 : 1;
  return { text: text.slice(0, at) + text.slice(at + removed), at, removed, inserted: 0 };
}

/** Rewrites lines `first..last` as one replacement and keeps the caret at its place in the text. */
function rewrite(lines: Line[], first: number, last: number, caret: number, change: (text: string) => LineChange | null): TextEdit | null {
  let insert = '', caretAt = caret, changed = false;
  const caretLine = lineIndexAt(lines, caret);
  for (let index = first; index <= last; index++) {
    const line = lines[index];
    const result = change(line.text);
    if (result) changed = true;
    if (index === caretLine) {
      let column = caret - line.from;
      if (result) column = column < result.at ? column : result.at + result.inserted + Math.max(0, column - result.at - result.removed);
      caretAt = lines[first].from + insert.length + column;
    }
    insert += (result ? result.text : line.text) + (index < last ? line.eol : '');
  }
  if (!changed) return null;
  if (caretLine > last) caretAt = caret + insert.length - (lines[last].to - lines[first].from);
  return { from: lines[first].from, to: lines[last].to, insert, caret: caretAt };
}

/** Riadok → Duplikovať: copies the lines of the selection below them; the caret moves into the copy. */
export function duplicateLines(source: string, from: number, to: number, caret: number): TextEdit {
  const lines = splitLines(source);
  const { first, last } = selectedLines(lines, from, to);
  const eol = lines[first].eol || lines[last - 1]?.eol || '\n';
  const block = source.slice(lines[first].from, lines[last].to);
  return { from: lines[last].to, to: lines[last].to, insert: eol + block, caret: caret + block.length + eol.length };
}

/** Riadok → Zakomentovať: uncomments the selected lines when all are comments, otherwise comments them. */
export function toggleLineComment(source: string, from: number, to: number, caret: number): TextEdit | null {
  const lines = splitLines(source);
  const { first, last } = selectedLines(lines, from, to);
  const filled = lines.slice(first, last + 1).filter(line => !isBlank(line.text));
  if (!filled.length) return null;
  const commented = filled.every(line => isCommentLine(line.text));
  return rewrite(lines, first, last, caret, text => isBlank(text) ? null : commented ? uncomment(text) : comment(text));
}

/** A rhythm key at the start of a line: `name:` or `name: {…}`, also quoted. */
const headerPattern = /^(?:"[^"]*"|'[^']*'|[^\s#'"][^:]*?)\s*:(?:\s|$)/;
const isTopLevel = (text: string) => !!text && !/^[\s#]/.test(text);
/** Text of a line commented at its start, without the '#' and one space; null for other lines. */
const commentedContent = (text: string) => text.startsWith('#') ? text.slice(text[1] === ' ' ? 2 : 1) : null;
const isCommentedBody = (text: string) => {
  const content = commentedContent(text);
  return content !== null && (content === '' || /^[\s#]/.test(content));
};

/**
 * The rhythm under the caret: its key line and its content up to the last indented line.
 * Comment and blank lines below a rhythm belong to it (as in rhythm-move), but stay outside the range.
 * A commented rhythm is a '# name:' line with commented indented lines below it.
 */
function rhythmAt(lines: Line[], caret: number) {
  const caretLine = lineIndexAt(lines, caret);
  const commented = commentedRhythmAt(lines, caretLine);
  if (commented) return commented;
  let start = caretLine;
  while (start >= 0 && !isTopLevel(lines[start].text)) start--;
  if (start < 0 || !headerPattern.test(lines[start].text)) return null;
  let end = start;
  while (end + 1 < lines.length && !isTopLevel(lines[end + 1].text)) end++;
  while (end > start && (isBlank(lines[end].text) || lines[end].text.startsWith('#'))) end--;
  return { start, end, commented: false };
}

function commentedRhythmAt(lines: Line[], caretLine: number) {
  if (!lines[caretLine].text.startsWith('#')) return null;
  let start = caretLine;
  while (start >= 0 && !headerPattern.test(commentedContent(lines[start].text) ?? '') && isCommentedBody(lines[start].text)) start--;
  const header = start >= 0 ? commentedContent(lines[start].text) : null;
  if (header === null || !headerPattern.test(header)) return null;
  let end = start;
  while (end + 1 < lines.length && isCommentedBody(lines[end + 1].text)) end++;
  while (end > start && /^(#|$)/.test(commentedContent(lines[end].text)!)) end--;
  // A lone '# name: text' line is a plain comment, unless it holds a whole flow-style rhythm.
  if (end === start && !/:\s*\{/.test(header)) return null;
  return caretLine <= end ? { start, end, commented: true } : null;
}

/** Rytmus → Zakomentovať: comments every line of the rhythm under the caret, or uncomments a commented rhythm. */
export function toggleRhythmComment(source: string, caret: number): TextEdit | null {
  const lines = splitLines(source);
  const rhythm = rhythmAt(lines, caret);
  if (!rhythm) return null;
  return rewrite(lines, rhythm.start, rhythm.end, caret, rhythm.commented ? uncomment : comment);
}

/** Name of the copy: 'name - kópia', numbered when that name is taken too. */
function copyName(name: string, taken: Set<string>) {
  const base = name + ' - kópia';
  let copy = base;
  for (let number = 2; taken.has(copy); number++) copy = `${base} ${number}`;
  return copy;
}

/** The key of a rhythm line without quotes, and the line text after the key. */
function splitHeader(text: string) {
  const match = headerPattern.exec(text);
  if (!match) return null;
  const key = match[0].slice(0, match[0].lastIndexOf(':')).trimEnd();
  const quote = key[0] === '"' || key[0] === "'" ? key[0] : '';
  return { name: quote ? key.slice(1, -1) : key, quote, rest: text.slice(key.length) };
}

/** Rytmus → Duplikovať: inserts a copy named 'name - kópia' below the rhythm under the caret, after a blank line. */
export function duplicateRhythm(source: string, caret: number): TextEdit | null {
  const lines = splitLines(source);
  const rhythm = rhythmAt(lines, caret);
  if (!rhythm || rhythm.commented) return null;
  const header = splitHeader(lines[rhythm.start].text)!;
  const taken = new Set(lines.filter(line => isTopLevel(line.text)).flatMap(line => splitHeader(line.text)?.name ?? []));
  const name = copyName(header.name, taken);
  const eol = lines[rhythm.start].eol || '\n';
  const copy = [header.quote + name + header.quote + header.rest,
    ...lines.slice(rhythm.start + 1, rhythm.end + 1).map(line => line.text)].join(eol);
  const at = lines[rhythm.end].to;
  return { from: at, to: at, insert: eol + eol + copy, caret: at + 2 * eol.length };
}

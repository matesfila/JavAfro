import { describe, expect, it } from 'vitest';
import { duplicateLines, duplicateRhythm, toggleLineComment, toggleRhythmComment, type TextEdit } from './rhythm-edit';

const apply = (source: string, edit: TextEdit | null) => edit && {
  text: source.slice(0, edit.from) + edit.insert + source.slice(edit.to), caret: edit.caret,
};

const source = '# library\na:\n  bpm: 90\n  tracks: {djembe: B}\n\nb:\n  tracks: {djembe: T}\n# about c\nc:\n  tracks: {djembe: S}\n';

describe('duplicateLines', () => {
  it('copies the caret line below it and moves the caret into the copy', () => {
    const caret = source.indexOf('90');
    const result = apply(source, duplicateLines(source, caret, caret, caret))!;
    expect(result.text).toBe(source.replace('  bpm: 90\n', '  bpm: 90\n  bpm: 90\n'));
    expect(result.text.slice(result.caret, result.caret + 2)).toBe('90');
    expect(result.caret).toBeGreaterThan(caret);
  });

  it('copies every selected line, but not a line where the selection ends at its start', () => {
    const from = source.indexOf('  bpm'), to = source.indexOf('\n\nb:') + 1;
    expect(apply(source, duplicateLines(source, from, to, to))!.text)
      .toBe(source.replace('  bpm: 90\n  tracks: {djembe: B}\n', '  bpm: 90\n  tracks: {djembe: B}\n  bpm: 90\n  tracks: {djembe: B}\n'));
  });

  it('copies the last line without a final line break', () => {
    expect(apply('a:\n  bpm: 90', duplicateLines('a:\n  bpm: 90', 5, 5, 5))!.text).toBe('a:\n  bpm: 90\n  bpm: 90');
  });
});

describe('toggleLineComment', () => {
  it('comments the caret line and uncomments it again', () => {
    const caret = source.indexOf('90');
    const commented = apply(source, toggleLineComment(source, caret, caret, caret))!;
    expect(commented.text).toBe(source.replace('  bpm: 90', '#   bpm: 90'));
    expect(commented.text.slice(commented.caret, commented.caret + 2)).toBe('90');
    const back = apply(commented.text, toggleLineComment(commented.text, commented.caret, commented.caret, commented.caret))!;
    expect(back).toEqual({ text: source, caret });
  });

  it('comments all selected lines unless all of them are comments already', () => {
    const from = 0, to = source.indexOf('  bpm');
    expect(apply(source, toggleLineComment(source, from, to, to))!.text).toBe(source.replace('# library\na:', '# # library\n# a:'));
    const comments = '# one\n\n  # two\n';
    expect(apply(comments, toggleLineComment(comments, 0, comments.length, 0))!.text).toBe('one\n\n  two\n');
  });

  it('does nothing on a blank line', () => {
    const blank = source.indexOf('\n\nb:') + 1;
    expect(toggleLineComment(source, blank, blank, blank)).toBeNull();
  });
});

describe('toggleRhythmComment', () => {
  it('comments the rhythm under the caret without the comments and blank lines below it', () => {
    const caret = source.indexOf('B}');
    const commented = apply(source, toggleRhythmComment(source, caret))!;
    expect(commented.text).toBe('# library\n# a:\n#   bpm: 90\n#   tracks: {djembe: B}\n\nb:\n  tracks: {djembe: T}\n# about c\nc:\n  tracks: {djembe: S}\n');
    expect(commented.text.slice(commented.caret, commented.caret + 2)).toBe('B}');
    const caretB = source.indexOf('T}');
    expect(apply(source, toggleRhythmComment(source, caretB))!.text)
      .toBe('# library\na:\n  bpm: 90\n  tracks: {djembe: B}\n\n# b:\n#   tracks: {djembe: T}\n# about c\nc:\n  tracks: {djembe: S}\n');
  });

  it('uncomments a commented rhythm from any of its lines, keeping its own comments and empty lines', () => {
    const rhythm = 'a:\n  bpm: 90\n\n  # tempo\n  tracks: {djembe: B}\nb:\n  bpm: 100\n';
    const commented = apply(rhythm, toggleRhythmComment(rhythm, 0))!.text;
    expect(commented).toBe('# a:\n#   bpm: 90\n#\n#   # tempo\n#   tracks: {djembe: B}\nb:\n  bpm: 100\n');
    for (const at of ['# a', '90', '# tempo', 'B}']) {
      expect(apply(commented, toggleRhythmComment(commented, commented.indexOf(at)))!.text).toBe(rhythm);
    }
  });

  it('treats a single commented line as part of the rhythm around it', () => {
    const text = 'a:\n#   bpm: 90\n  tracks: {djembe: B}\n';
    expect(apply(text, toggleRhythmComment(text, text.indexOf('90')))!.text).toBe('# a:\n# #   bpm: 90\n#   tracks: {djembe: B}\n');
    const commented = '# a:\n# #   bpm: 90\n#   tracks: {djembe: B}\n';
    expect(apply(commented, toggleRhythmComment(commented, commented.indexOf('B}')))!.text).toBe(text);
  });

  it('uncomments a one-line flow rhythm, but not a plain comment with a colon', () => {
    const flow = '# a: {tracks: {djembe: B}}\n';
    expect(apply(flow, toggleRhythmComment(flow, 3))!.text).toBe('a: {tracks: {djembe: B}}\n');
    expect(toggleRhythmComment('# Note: one\n', 3)).toBeNull();
  });

  it('does nothing above the first rhythm', () => {
    expect(toggleRhythmComment(source, 2)).toBeNull();
  });
});

describe('duplicateRhythm', () => {
  it('inserts a copy named "- kópia" below the rhythm and moves the caret to it', () => {
    const result = apply(source, duplicateRhythm(source, source.indexOf('T}')))!;
    expect(result.text).toBe('# library\na:\n  bpm: 90\n  tracks: {djembe: B}\n\nb:\n  tracks: {djembe: T}\n\nb - kópia:\n  tracks: {djembe: T}\n# about c\nc:\n  tracks: {djembe: S}\n');
    expect(result.text.slice(result.caret).startsWith('b - kópia:')).toBe(true);
  });

  it('numbers the copy when the name is taken and keeps quotes and flow values', () => {
    const text = '"x y": {tracks: {djembe: B}}\n"x y - kópia": {}\n';
    expect(apply(text, duplicateRhythm(text, 0))!.text)
      .toBe('"x y": {tracks: {djembe: B}}\n\n"x y - kópia 2": {tracks: {djembe: B}}\n"x y - kópia": {}\n');
  });

  it('copies the last rhythm without a final line break and keeps CRLF', () => {
    expect(apply('a:\n  bpm: 90', duplicateRhythm('a:\n  bpm: 90', 0))!.text).toBe('a:\n  bpm: 90\n\na - kópia:\n  bpm: 90');
    expect(apply('a:\r\n  bpm: 90\r\n', duplicateRhythm('a:\r\n  bpm: 90\r\n', 0))!.text).toBe('a:\r\n  bpm: 90\r\n\r\na - kópia:\r\n  bpm: 90\r\n');
  });

  it('does nothing for a commented rhythm or above the first rhythm', () => {
    expect(duplicateRhythm('# a:\n#   bpm: 90\n', 0)).toBeNull();
    expect(duplicateRhythm(source, 2)).toBeNull();
  });
});

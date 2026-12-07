import { describe, expect, it } from 'vitest';
import { EditorState } from '@codemirror/state';
import { codeFolding } from '@codemirror/language';
import { yaml } from '@codemirror/lang-yaml';
import { patternBarSnap, tappedBarStart } from './Editor';
import { rhythmFoldEffects } from './rhythm-folding';

const doc = 'demo:\n  bpm: 100\n  tracks:\n    djembe: "s.ts|..s.|ts.."';
const select = (active: boolean, head: number, userEvent = 'select.pointer') =>
  EditorState.create({ doc, extensions: [patternBarSnap(() => active)] })
    .update({ selection: { anchor: head }, userEvent }).state.selection.main;

describe('pattern tap caret', () => {
  it('keeps the browser tap caret at the start of the bar after a pattern tap', () => {
    const tapped = doc.indexOf('.s.|ts');
    expect(select(true, tapped)).toMatchObject({ anchor: doc.indexOf('..s.'), head: doc.indexOf('..s.') });
  });

  it('leaves other selections alone', () => {
    const tapped = doc.indexOf('.s.|ts');
    expect(select(false, tapped).head).toBe(tapped);
    expect(select(true, tapped, 'select').head).toBe(tapped);
    const metadata = doc.indexOf('100');
    expect(select(true, metadata).head).toBe(metadata);
  });
});

describe('tap on a folded rhythm (issue #25)', () => {
  // No blank line between the rhythms and no newline at the end: each fold ends right after a pattern.
  const source = 'one:\n  tracks:\n    djembe: "b.tt|s..."\ntwo:\n  tracks:\n    djembe: "s.ts|t..."';
  const unfolded = EditorState.create({ doc: source, extensions: [yaml(), codeFolding()] });
  const folded = unfolded.update({ effects: rhythmFoldEffects(unfolded) }).state;
  // Where a tap to the right of each folded rhythm name lands.
  const firstEnd = source.indexOf('\ntwo:');
  const lastEnd = source.length;

  it('ignores the hidden pattern at the end of a folded rhythm', () => {
    expect(tappedBarStart(folded, firstEnd)).toBeNull();
    expect(tappedBarStart(folded, lastEnd)).toBeNull();
  });

  it('still moves to the bar start in an expanded rhythm', () => {
    expect(tappedBarStart(unfolded, firstEnd)).toBe(source.indexOf('s..."'));
    expect(tappedBarStart(unfolded, lastEnd)).toBe(source.indexOf('t..."'));
  });
});

import { useEffect, useImperativeHandle, useRef, useState, type ReactNode, type Ref } from 'react';
import { EditorView } from 'codemirror';
import { Compartment, EditorState, Prec } from '@codemirror/state';
import { keymap } from '@codemirror/view';
import { redo, redoDepth, undo, undoDepth } from '@codemirror/commands';
import { editorSetup } from './editor-setup';
import { yaml } from '@codemirror/lang-yaml';
import { config } from './config';
import { rhythmFoldEffects } from './rhythm-folding';
import { foldedRanges, unfoldAll } from '@codemirror/language';
import { moveRhythm, type MoveDirection } from './rhythm-move';
import { duplicateLines, duplicateRhythm, toggleLineComment, toggleRhythmComment, type TextEdit } from './rhythm-edit';
import { overwriteExtension, overwriteState, setOverwrite } from './overwrite';
import { rhythmDiagnostics } from './rhythm-diagnostics';
import { NotePad } from './NotePad';
import { insertNote, noteCommands, type NoteCommand } from './note-input';
import { instrumentAtCaret, patternBarStart } from './note-context';
import type { Instrument } from './rhythm';

const theme = EditorView.theme({
  '&': { height: '100%', backgroundColor: '#fffcf8', color: '#443429', fontSize: `${config.editorFontSize}px` },
  '.cm-scroller': { overflow: 'auto', touchAction: 'pan-x pan-y', fontFamily: `"${config.editorStyle.fontFamily}", ui-monospace, "SFMono-Regular", Menlo, monospace`, lineHeight: `${config.editorStyle.lineHeight}` },
  '.cm-content': { padding: '20px 0', caretColor: '#745137' },
  '.cm-line': { padding: '0 20px' },
  '.cm-gutters': { background: '#f7f0e5', color: '#a39179', border: 'none', paddingRight: '8px' },
  // Flex centering keeps the arrow on its line: as inline text it would sit on the gutter's own
  // 18px line box, which is taller than a zoomed-out line and pushes the arrow down.
  '.cm-foldGutter .cm-gutterElement': { display: 'flex', alignItems: 'center', padding: '0 4px', cursor: 'pointer' },
  // Pinch zoom sets --editor-zoom, so the fold arrows grow and shrink with the text.
  // The "…" of a folded rhythm cannot be clicked (editor-setup.ts): only the arrow expands it.
  '.cm-foldPlaceholder': { cursor: 'default' },
  '.cm-foldGutter span': { display: 'inline-flex', alignItems: 'center', justifyContent: 'center', width: 'calc(32px * var(--editor-zoom, 1))', fontSize: 'calc(24px * var(--editor-zoom, 1))', lineHeight: '1', color: '#705840' },
  // Selection is drawn behind the text: the active line must stay translucent.
  '.cm-activeLine': { backgroundColor: '#d8bd8b22' },
  '.cm-activeLineGutter': { backgroundColor: '#faf5ed' },
  '&.cm-focused': { outline: 'none' },
  '.cm-selectionBackground': { background: '#e4d5c1' },
  '&.cm-focused > .cm-scroller > .cm-selectionLayer .cm-selectionBackground': { background: '#d5b58c' },
  '&.cm-overwrite .cm-cursor': { borderLeftWidth: '0', borderBottom: '2px solid #745137', width: '0.6em' },
  // iOS does not move its scroll indicators when the pinch changes the content size and CodeMirror
  // then corrects scrollTop (away from the top of the document): the bars float into the text, and
  // hiding them with scrollbar CSS keeps the stale position. A non-scrollable (overflow: hidden)
  // element gets no native scroll view at all, so iOS builds fresh indicators after the pinch.
  // scrollTop is kept, and CodeMirror can still set it.
  '&[data-pinch] .cm-scroller': { overflow: 'hidden' },
});

export type EditorInputMode = 'notes' | 'keyboard' | 'surface';

export interface YamlEditorHandle {
  setInputMode: (mode: EditorInputMode) => void;
  /** Swap the rhythm under the caret with the previous (-1) or next (1) one. */
  moveRhythm: (direction: MoveDirection) => void;
  /** Move the caret without focusing the editor, so no software keyboard opens. */
  setCaret: (offset: number) => void;
  /** Collapse every rhythm definition, as on load; nested fields stay expanded. */
  foldAll: () => void;
  /** Expand every collapsed range. */
  unfoldAll: () => void;
  /** Editor → Riadok / Rytmus commands (rhythm-edit.ts), also on Ctrl+D, Ctrl+/, Ctrl+Shift+D and Ctrl+Shift+/. */
  edit: (command: EditCommand) => void;
  /** Editor → Undo / Redo, also on Ctrl+Z and Ctrl+Y (CodeMirror historyKeymap). */
  undo: () => void;
  redo: () => void;
}

/** Whether the editor history has a change to undo or redo (enables Editor → Undo / Redo). */
export interface EditorHistory { undo: boolean; redo: boolean }

export type EditCommand = 'duplicateLine' | 'commentLine' | 'duplicateRhythm' | 'commentRhythm';

const editCommands: Record<EditCommand, (source: string, from: number, to: number, caret: number) => TextEdit | null> = {
  duplicateLine: duplicateLines,
  commentLine: toggleLineComment,
  duplicateRhythm: (source, _from, _to, caret) => duplicateRhythm(source, caret),
  commentRhythm: (source, _from, _to, caret) => toggleRhythmComment(source, caret),
};

/** Runs a line or rhythm command as one undoable change; true when the text changed. */
export function runEditCommand(editor: EditorView, command: EditCommand) {
  const { state } = editor;
  if (state.readOnly) return false;
  const { from, to, head } = state.selection.main;
  const edit = editCommands[command](state.doc.toString(), from, to, head);
  if (!edit) return false;
  editor.dispatch({ changes: { from: edit.from, to: edit.to, insert: edit.insert }, selection: { anchor: edit.caret },
    scrollIntoView: true, userEvent: 'input.' + command });
  return true;
}

// Highest precedence: Mod-d would otherwise select the next occurrence and Mod-/ use CodeMirror's own comment toggle.
const editKeymap = Prec.highest(keymap.of([
  { key: 'Mod-d', run: editor => { runEditCommand(editor, 'duplicateLine'); return true; } },
  { key: 'Mod-/', run: editor => { runEditCommand(editor, 'commentLine'); return true; } },
  { key: 'Mod-Shift-d', run: editor => { runEditCommand(editor, 'duplicateRhythm'); return true; } },
  { key: 'Mod-Shift-/', run: editor => { runEditCommand(editor, 'commentRhythm'); return true; } },
]));

/** Fold arrows follow the text size, but stay within half to double their normal size so the gutter stays usable. */
export const foldArrowZoom = (fontSize: number, baseFontSize: number) => Math.min(2, Math.max(0.5, fontSize / baseFontSize));

/**
 * CodeMirror re-measures line heights only when the content height changes. A short document
 * fills the editor at any font size, so after a pinch the gutter would keep the old line heights.
 * Swapping between two empty themes is the public way to make CodeMirror re-measure every visible line.
 */
const zoomRemeasure = new Compartment();
const remeasureThemes = [EditorView.theme({}), EditorView.theme({})];

function enablePinchZoom(editor: EditorView) {
  const scroller = editor.scrollDOM;
  let remeasureTheme = 0;
  let pinch: { distance: number; fontSize: number } | null = null;
  let baseFontSize: number | undefined;

  function handleTouch(event: TouchEvent) {
    if (event.touches.length !== 2 || event.type === 'touchcancel') {
      pinch = null;
      // A data attribute, because CodeMirror rewrites the editor's class attribute on reconfigure.
      delete editor.dom.dataset.pinch;
      return;
    }
    const [a, b] = Array.from(event.touches);
    if (!scroller.contains(a.target as Node) || !scroller.contains(b.target as Node)) return;
    event.preventDefault();
    const distance = Math.hypot(a.clientX - b.clientX, a.clientY - b.clientY);
    if (!distance) return;
    if (!pinch || event.type !== 'touchmove') {
      pinch = { distance, fontSize: parseFloat(getComputedStyle(editor.contentDOM).fontSize) };
      // The size before the first pinch is the one the arrows were designed for.
      baseFontSize ??= pinch.fontSize;
      editor.dom.dataset.pinch = '';
      return;
    }
    const size = Math.min(72, Math.max(8, pinch.fontSize * distance / pinch.distance));
    editor.contentDOM.style.fontSize = size + 'px';
    if (baseFontSize) editor.dom.style.setProperty('--editor-zoom', String(foldArrowZoom(size, baseFontSize)));
    remeasureTheme = 1 - remeasureTheme;
    editor.dispatch({ effects: zoomRemeasure.reconfigure(remeasureThemes[remeasureTheme]) });
  }

  const events = ['touchstart', 'touchmove', 'touchend', 'touchcancel'] as const;
  for (const event of events) scroller.addEventListener(event, handleTouch, { passive: false });
  return () => {
    for (const event of events) scroller.removeEventListener(event, handleTouch);
  };
}

/**
 * The browser places the caret for a tap itself, sometimes after pointerup, and CodeMirror reads
 * it as a "select.pointer" selection. While `active()` (shortly after a pattern tap), such
 * selections inside a pattern move to the start of their bar too.
 */
export function patternBarSnap(active: () => boolean) {
  return EditorState.transactionFilter.of(transaction => {
    if (transaction.docChanged || !transaction.selection || !transaction.isUserEvent('select.pointer') || !active()) return transaction;
    const barStart = patternBarStart(transaction.newDoc.toString(), transaction.newSelection.main.head);
    return barStart === null ? transaction : [transaction, { selection: { anchor: barStart }, sequential: true }];
  });
}

/**
 * Start of the tapped bar, or null when the tap is not on a visible track pattern. A tap to the
 * right of a folded rhythm name lands at the fold's end, which can be just after the last hidden
 * pattern: moving the caret there would expand the rhythm (issue #25).
 */
export function tappedBarStart(state: EditorState, offset: number): number | null {
  let hidden = false;
  foldedRanges(state).between(offset, offset, (from, to) => { if (from < offset && offset <= to) hidden = true; });
  return hidden ? null : patternBarStart(state.doc.toString(), offset);
}

/**
 * Report single-finger taps (no drag, no long press) on the editor text. Scrolling and pinching
 * cancel the pointer, a long press keeps the native selection handles.
 */
function onFingerTap(editor: EditorView, tap: (x: number, y: number) => void) {
  const active = new Set<number>();
  let start: { id: number; x: number; y: number; time: number } | null = null;
  function down(event: PointerEvent) {
    if (event.pointerType !== 'touch') return;
    active.add(event.pointerId);
    start = active.size === 1 ? { id: event.pointerId, x: event.clientX, y: event.clientY, time: event.timeStamp } : null;
  }
  function up(event: PointerEvent) {
    if (!active.delete(event.pointerId)) return;
    const begin = start;
    if (begin?.id !== event.pointerId) return;
    start = null;
    if (event.type === 'pointerup' && event.timeStamp - begin.time < 500
      && Math.hypot(event.clientX - begin.x, event.clientY - begin.y) < 10) tap(event.clientX, event.clientY);
  }
  editor.contentDOM.addEventListener('pointerdown', down);
  window.addEventListener('pointerup', up);
  window.addEventListener('pointercancel', up);
  return () => {
    editor.contentDOM.removeEventListener('pointerdown', down);
    window.removeEventListener('pointerup', up);
    window.removeEventListener('pointercancel', up);
  };
}

export function YamlEditor({ ref, value, onChange, onHistoryChange, onCaretChange, caretOffset, foldRhythms = true, overwrite = false, overwriteButton, onOverwriteChange, onCloseNotes, onSystemKeyboard, onPatternTap, inputMode = 'keyboard', readOnly = false }: {
  ref?: Ref<YamlEditorHandle>;
  /**
   * A finger tap on a track pattern moves the caret to the start of the tapped bar, then calls
   * this. Without it, taps place the caret as usual.
   */
  onPatternTap?: () => void;
  /** The close button on the musical keyboard. */
  onCloseNotes?: () => void;
  /** The Sys. keyb. button on the musical keyboard; without it the button is hidden (no touch input). */
  onSystemKeyboard?: () => void;
  value: string; onChange: (value: string) => void;
  /** Called after the editor is created and whenever undo or redo becomes possible or impossible. */
  onHistoryChange?: (history: EditorHistory) => void;
  onCaretChange: (offset: number) => void; caretOffset: number;
  foldRhythms?: boolean;
  overwrite?: boolean; onOverwriteChange: (overwrite: boolean) => void;
  overwriteButton: ReactNode;
  inputMode?: EditorInputMode;
  readOnly?: boolean;
}) {
  const host = useRef<HTMLDivElement>(null);
  const view = useRef<EditorView | null>(null);
  const inputAttributes = useRef(new Compartment());
  const editing = useRef(new Compartment());
  const change = useRef(onChange); change.current = onChange;
  const historyChange = useRef(onHistoryChange); historyChange.current = onHistoryChange;
  const caretChange = useRef(onCaretChange); caretChange.current = onCaretChange;
  const modeChange = useRef(onOverwriteChange); modeChange.current = onOverwriteChange;
  const patternTap = useRef(onPatternTap); patternTap.current = onPatternTap;
  const [activeInstrument, setActiveInstrument] = useState<Instrument | null>(null);
  useImperativeHandle(ref, () => ({
    foldAll() {
      const editor = view.current;
      if (editor) editor.dispatch({ effects: rhythmFoldEffects(editor.state) });
    },
    unfoldAll() {
      if (view.current) unfoldAll(view.current);
    },
    edit(command) {
      const editor = view.current;
      if (!editor) return;
      runEditCommand(editor, command);
      editor.focus();
    },
    undo() {
      const editor = view.current;
      if (!editor) return;
      undo(editor);
      editor.focus();
    },
    redo() {
      const editor = view.current;
      if (!editor) return;
      redo(editor);
      editor.focus();
    },
    moveRhythm(direction) {
      const editor = view.current;
      if (!editor || editor.state.readOnly) return;
      const { state } = editor;
      const move = moveRhythm(state.doc.toString(), state.selection.main.head, direction);
      if (!move) return;
      // Replacing the text drops its folds: collapse the swapped rhythms again if they were.
      const folded = new Set<number>();
      foldedRanges(state).between(move.from, move.to, from => { folded.add(state.doc.lineAt(from).from); });
      editor.dispatch({ changes: { from: move.from, to: move.to, insert: move.insert }, selection: { anchor: move.caret },
        scrollIntoView: true, userEvent: 'move.rhythm' });
      const headers = move.blocks.filter(block => folded.has(block.start)).map(block => editor.state.doc.lineAt(block.moved).to);
      const effects = rhythmFoldEffects(editor.state).filter(effect => headers.includes(effect.value.from));
      if (effects.length) editor.dispatch({ effects });
      editor.focus();
    },
    setCaret(offset) {
      const editor = view.current;
      if (!editor) return;
      const anchor = Math.max(0, Math.min(offset, editor.state.doc.length));
      editor.dispatch({ selection: { anchor }, scrollIntoView: true, userEvent: 'select.rhythm' });
    },
    setInputMode(nextMode) {
      const editor = view.current;
      if (!editor) return;
      editor.dispatch({ effects: inputAttributes.current.reconfigure(EditorView.contentAttributes.of({ inputmode: nextMode === 'keyboard' ? 'text' : 'none' })) });
      if (nextMode === 'keyboard' && editor.state.facet(EditorView.editable)) {
        // Start a native text-input session inside the tap, then hand focus back
        // to CodeMirror. Refocusing the same contenteditable can keep the IME hidden.
        const input = document.createElement('input');
        input.tabIndex = -1;
        input.inputMode = 'text';
        input.setAttribute('aria-label', 'Klávesnica');
        input.style.cssText = 'position:fixed;top:0;left:0;width:1px;height:1px;opacity:0;pointer-events:none;font-size:16px';
        editor.dom.before(input);
        try {
          input.focus({ preventScroll: true });
          editor.focus();
        } finally {
          input.remove();
        }
      } else {
        editor.contentDOM.blur();
        if (nextMode === 'notes') editor.focus();
      }
      if (nextMode !== 'surface') editor.dispatch({ scrollIntoView: true });
    },
  }), []);
  useEffect(() => {
    function updateInstrument(state: EditorState) {
      // The selection uses CodeMirror's single-character line breaks, even for CRLF files.
      setActiveInstrument(instrumentAtCaret(state.doc.toString(), state.selection.main.head));
    }
    let barSnapUntil = 0;
    const barSnap = patternBarSnap(() => performance.now() <= barSnapUntil);
    let history: EditorHistory | undefined;
    function reportHistory(state: EditorState) {
      const next = { undo: undoDepth(state) > 0, redo: redoDepth(state) > 0 };
      if (next.undo === history?.undo && next.redo === history.redo) return;
      history = next;
      historyChange.current?.(next);
    }
    const editor = new EditorView({
      parent: host.current!, doc: value, selection: { anchor: Math.min(caretOffset, value.length) },
      extensions: [editKeymap, barSnap, overwriteExtension, overwriteState.init(() => overwrite), editorSetup, yaml(), rhythmDiagnostics, theme, zoomRemeasure.of(remeasureThemes[0]),
        editing.current.of([EditorState.readOnly.of(readOnly), EditorView.editable.of(!readOnly)]),
        inputAttributes.current.of(EditorView.contentAttributes.of({ inputmode: inputMode === 'keyboard' ? 'text' : 'none' })),
        EditorView.contentAttributes.of({ 'aria-label': 'YAML editor rytmu', spellcheck: 'false', autocapitalize: 'off', autocorrect: 'off' }),
        EditorView.updateListener.of(update => {
          if (update.docChanged) change.current(update.state.doc.toString());
          if (update.docChanged || update.selectionSet) {
            updateInstrument(update.state);
            caretChange.current(update.state.selection.main.head);
          }
          if (update.state.field(overwriteState) !== update.startState.field(overwriteState)) modeChange.current(update.state.field(overwriteState));
          if (update.transactions.length) reportHistory(update.state);
        })],
    });
    view.current = editor;
    const removePinchZoom = enablePinchZoom(editor);
    const removeFingerTap = onFingerTap(editor, (x, y) => {
      const tapped = patternTap.current;
      if (!tapped || editor.state.readOnly) return;
      const offset = editor.posAtCoords({ x, y });
      const barStart = offset === null ? null : tappedBarStart(editor.state, offset);
      if (barStart === null) return;
      barSnapUntil = performance.now() + 600;
      editor.dispatch({ selection: { anchor: barStart }, userEvent: 'select.bar' });
      tapped();
    });
    updateInstrument(editor.state);
    reportHistory(editor.state);
    if (foldRhythms) editor.dispatch({ effects: rhythmFoldEffects(editor.state) });
    return () => { removePinchZoom(); removeFingerTap(); editor.destroy(); view.current = null; };
    // The editor instance is retained while documents change.
  }, []);
  useEffect(() => {
    const editor = view.current;
    if (!editor) return;
    const next = editor.state.toText(value).toString();
    if (editor.state.doc.toString() !== next) {
      const previous = editor.state.doc.toString();
      let from = 0;
      while (from < previous.length && previous[from] === next[from]) from++;
      let to = previous.length, end = next.length;
      while (to > from && end > from && previous[to - 1] === next[end - 1]) { to--; end--; }
      editor.dispatch({ changes: { from, to, insert: next.slice(from, end) } });
    }
  }, [value, caretOffset, foldRhythms]);
  useEffect(() => {
    const editor = view.current;
    if (editor && editor.state.field(overwriteState) !== overwrite) {
      editor.dispatch({ effects: setOverwrite.of(overwrite) });
      editor.focus();
    }
  }, [overwrite]);
  useEffect(() => {
    view.current?.dispatch({ effects: editing.current.reconfigure([EditorState.readOnly.of(readOnly), EditorView.editable.of(!readOnly)]) });
  }, [readOnly]);
  useEffect(() => {
    const editor = view.current;
    const attribute = inputMode === 'keyboard' ? 'text' : 'none';
    if (!editor || editor.contentDOM.getAttribute('inputmode') === attribute) return;
    // Sync declarative updates without a second blur/focus after the tap.
    editor.dispatch({ effects: inputAttributes.current.reconfigure(EditorView.contentAttributes.of({ inputmode: attribute })) });
  }, [inputMode]);
  function runCommand(command: NoteCommand) {
    const editor = view.current;
    if (!editor) return;
    noteCommands[command](editor);
    editor.focus();
  }
  return <div className="editor-surface">
    <div className="editor-host" ref={host} />
    {inputMode === 'notes' && <NotePad instrument={activeInstrument} overwriteButton={overwriteButton} insert={text => {
      if (view.current && !readOnly) { insertNote(view.current, text, activeInstrument === 'balafon'); view.current.focus(); }
    }} command={runCommand} close={() => onCloseNotes?.()} systemKeyboard={onSystemKeyboard} />}
  </div>;
}

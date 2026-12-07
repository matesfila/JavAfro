import { EditorState } from '@codemirror/state';
import {
  highlightSpecialChars, drawSelection, dropCursor, rectangularSelection,
  crosshairCursor, highlightActiveLine, keymap,
} from '@codemirror/view';
import {
  codeFolding, foldGutter, indentOnInput, syntaxHighlighting, defaultHighlightStyle,
  bracketMatching, foldKeymap, HighlightStyle,
} from '@codemirror/language';
import { tags } from '@lezer/highlight';
import { history, defaultKeymap, historyKeymap } from '@codemirror/commands';
import { highlightSelectionMatches, searchKeymap } from '@codemirror/search';
import { closeBrackets, autocompletion, closeBracketsKeymap, completionKeymap } from '@codemirror/autocomplete';
import { lintKeymap } from '@codemirror/lint';
import { config } from './config';

const { stringColor, stringBold, stringLetterSpacing } = config.editorStyle;

// The default palette with quoted strings (rhythm patterns) styled from javafro.yaml editor.strings;
// the later spec overrides the default red.
const editorHighlightStyle = HighlightStyle.define([
  ...defaultHighlightStyle.specs,
  { tag: tags.string, color: stringColor, fontWeight: stringBold ? 'bold' : 'normal', letterSpacing: `${stringLetterSpacing}em` },
]);

// The "…" of a folded rhythm, without CodeMirror's click-to-unfold: only the fold arrow expands a rhythm.
const foldPlaceholder = codeFolding({
  placeholderDOM(view) {
    const element = document.createElement('span');
    element.textContent = '…';
    element.className = 'cm-foldPlaceholder';
    element.setAttribute('aria-label', view.state.phrase('folded code'));
    return element;
  },
});

// Preserve basicSetup's editing features while omitting line numbers.
export const editorSetup = [
  highlightSpecialChars(), history(), foldGutter(), foldPlaceholder, drawSelection(), dropCursor(),
  EditorState.allowMultipleSelections.of(true), indentOnInput(),
  syntaxHighlighting(editorHighlightStyle, { fallback: true }), bracketMatching(),
  closeBrackets(), autocompletion(), rectangularSelection(), crosshairCursor(),
  highlightActiveLine(), highlightSelectionMatches(),
  keymap.of([
    ...closeBracketsKeymap, ...defaultKeymap, ...searchKeymap, ...historyKeymap,
    ...foldKeymap, ...completionKeymap, ...lintKeymap,
  ]),
];

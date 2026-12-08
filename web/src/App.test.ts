// @vitest-environment jsdom
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { act, createElement } from 'react';
import { createRoot, type Root } from 'react-dom/client';
import { EditorView } from 'codemirror';
import { foldedRanges, unfoldAll } from '@codemirror/language';
import { parse } from 'yaml';
import { App } from './App';
import { AudioEngine } from './audio';
import basicRhythms from '../../rhythms/basicRhythms.yaml?raw';
import { config } from './config';

let root: Root;
const yaml = 'One:\n  bpm: 90\n  tracks: {djembe: "b.tt..s."}\nTwo:\n  bpm: 95\n  tracks: {djembe: "b.tt..s."}\n';

beforeEach(() => {
  vi.useFakeTimers();
  vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT', true);
  vi.stubGlobal('matchMedia', () => ({ matches: false, addEventListener() {}, removeEventListener() {} }));
  HTMLDialogElement.prototype.showModal = function () { this.open = true; };
  HTMLDialogElement.prototype.close = function () { this.open = false; };
  // jsdom has no layout; CodeMirror measures ranges when it scrolls the caret into view.
  Range.prototype.getClientRects = () => [] as unknown as DOMRectList;
  Range.prototype.getBoundingClientRect = () => new DOMRect();
  localStorage.clear();
  root = createRoot(document.body.appendChild(document.createElement('div')));
});

afterEach(async () => {
  await act(() => root.unmount());
  document.body.replaceChildren();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
  vi.useRealTimers();
});

const errorDialog = () => document.querySelector<HTMLDialogElement>('dialog.error-dialog')!;

function editor() {
  return EditorView.findFromDOM(document.querySelector('.cm-content')!)!;
}

function click(label: string) {
  const button = Array.from(document.querySelectorAll('button')).find(button =>
    (button.getAttribute('aria-label') ?? button.textContent) === label && !button.closest('[hidden]'));
  if (!button) throw new Error('Missing button ' + label);
  return act(() => button.click());
}

/** Clicks an Editor menu item, opening the menu first when it is closed. */
async function editorMenu(label: string) {
  if (document.querySelector('.editor-menu .menu-dropdown')?.hasAttribute('hidden')) await click('Editor');
  await click(label);
}

/** Whether the keyboard button left of the Editor menu is on (musical keyboard or system keyboard). */
function keyboardOn() {
  return document.querySelector('.editor-actions .keyboard-button')?.getAttribute('aria-pressed') === 'true';
}

it.each([false, true])('shows the musical keyboard and hides any keyboard with the keyboard button (touch: %s)', async touch => {
  vi.stubGlobal('matchMedia', (query: string) => ({
    matches: query === '(pointer: coarse)' && touch, addEventListener() {}, removeEventListener() {},
  }));
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => yaml }));
  await act(() => root.render(createElement(App)));
  const button = document.querySelector('.editor-actions .keyboard-button')!;
  expect(button.nextElementSibling?.classList.contains('editor-menu')).toBe(true);
  expect(button.querySelector('svg')).not.toBeNull();
  expect(keyboardOn()).toBe(false);
  expect(document.querySelector('.note-pad')).toBeNull();
  await click('Klávesnica');
  expect(keyboardOn()).toBe(true);
  expect(document.querySelector('.note-pad')).not.toBeNull();
  expect(editor().contentDOM.getAttribute('inputmode')).toBe('none');
  if (touch) {
    await click('Zobraziť systémovú klávesnicu');
    expect(document.querySelector('.note-pad')).toBeNull();
    expect(editor().contentDOM.getAttribute('inputmode')).toBe('text');
    expect(keyboardOn()).toBe(true);
  }
  await click('Klávesnica');
  expect(keyboardOn()).toBe(false);
  expect(document.querySelector('.note-pad')).toBeNull();
  expect(editor().contentDOM.getAttribute('inputmode')).toBe('none');
  expect(document.activeElement).not.toBe(editor().contentDOM);
});

it('shows the musical keyboard when the system keyboard is hidden', async () => {
  vi.stubGlobal('matchMedia', (query: string) => ({
    matches: query === '(pointer: coarse)', addEventListener() {}, removeEventListener() {},
  }));
  const visual = Object.assign(new EventTarget(), { height: window.innerHeight, scale: 1 });
  vi.stubGlobal('visualViewport', visual);
  const resize = (height: number) => act(() => { visual.height = height; visual.dispatchEvent(new Event('resize')); });
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => yaml }));
  await act(() => root.render(createElement(App)));
  const systemKeyboard = () => editor().contentDOM.getAttribute('inputmode') === 'text';
  await click('Klávesnica');
  await click('Zobraziť systémovú klávesnicu');
  expect(systemKeyboard()).toBe(true);
  // A resize before the keyboard has appeared does not leave the mode.
  await resize(window.innerHeight);
  expect(systemKeyboard()).toBe(true);
  await resize(window.innerHeight - 300);
  expect(document.querySelector('.app')?.classList.contains('keyboard-open')).toBe(true);
  expect(systemKeyboard()).toBe(true);
  await resize(window.innerHeight);
  expect(keyboardOn()).toBe(true);
  expect(systemKeyboard()).toBe(false);
  expect(document.querySelector('.note-pad')).not.toBeNull();
});

it('resets a leftover zoom when the system keyboard is hidden', async () => {
  const meta = Object.assign(document.createElement('meta'), { name: 'viewport', content: 'width=device-width, initial-scale=1.0' });
  document.head.append(meta);
  try {
    const visual = Object.assign(new EventTarget(), { height: window.innerHeight, scale: 1 });
    vi.stubGlobal('visualViewport', visual);
    const resize = (height: number, scale: number) => act(() => {
      Object.assign(visual, { height, scale }); visual.dispatchEvent(new Event('resize'));
    });
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => yaml }));
    await act(() => root.render(createElement(App)));
    // Pinch zoom without the keyboard is left alone.
    await resize(window.innerHeight / 2, 2);
    expect(meta.content).toBe('width=device-width, initial-scale=1.0');
    await resize(window.innerHeight, 1);
    await resize((window.innerHeight - 300) / 1.5, 1.5);
    expect(meta.content).toBe('width=device-width, initial-scale=1.0');
    await resize(window.innerHeight / 1.5, 1.5);
    expect(meta.content).toBe('width=device-width, initial-scale=1.0, minimum-scale=1, maximum-scale=1');
  } finally {
    meta.remove();
  }
});

it('closes the musical keyboard with its close button and turns the keyboard button off', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => yaml }));
  await act(() => root.render(createElement(App)));
  await click('Klávesnica');
  expect(document.querySelector('.note-navigation button')?.className).toBe('note-close');
  await click('Zavrieť klávesnicu');
  expect(document.querySelector('.note-pad')).toBeNull();
  expect(keyboardOn()).toBe(false);
  expect(document.activeElement).not.toBe(editor().contentDOM);
});

it.each([false, true])('offers Sys. keyb. above Prepisovanie on the musical keyboard only with touch input: %s', async touch => {
  vi.stubGlobal('matchMedia', (query: string) => ({
    matches: query === '(pointer: coarse)' && touch, addEventListener() {}, removeEventListener() {},
  }));
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => yaml }));
  await act(() => root.render(createElement(App)));
  await click('Klávesnica');
  expect(document.querySelector('.note-pad')).not.toBeNull();
  const button = document.querySelector<HTMLButtonElement>('.note-navigation .note-system-keyboard');
  if (!touch) {
    expect(button).toBeNull();
    return;
  }
  expect(button?.textContent).toBe('Sys. keyb.');
  expect(button?.getAttribute('aria-label')).toBe('Zobraziť systémovú klávesnicu');
  expect(button?.nextElementSibling?.classList.contains('mode-button')).toBe(true);
  await click('Zobraziť systémovú klávesnicu');
  expect(document.querySelector('.note-pad')).toBeNull();
  expect(keyboardOn()).toBe(true);
  expect(editor().contentDOM.getAttribute('inputmode')).toBe('text');
  expect(document.activeElement).toBe(editor().contentDOM);
});

it('toggles overwrite mode with the Prepisovanie button on the musical keyboard', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => yaml }));
  await act(() => root.render(createElement(App)));
  await click('Klávesnica');
  const view = editor();
  await act(() => { unfoldAll(view); });
  const anchor = view.state.doc.toString().indexOf('b.tt');
  await act(() => view.dispatch({ selection: { anchor } }));
  const pad = document.querySelector<HTMLButtonElement>('.note-navigation .mode-button')!;
  expect(pad.nextElementSibling?.className).toBe('note-backspace');
  await act(() => pad.click());
  expect(pad.getAttribute('aria-pressed')).toBe('true');
  await click('Pauza (.)');
  expect(view.state.doc.sliceString(anchor, anchor + 4)).toBe('..tt');
  await act(() => pad.click());
  expect(pad.getAttribute('aria-pressed')).toBe('false');
  await click('Pauza (.)');
  expect(view.state.doc.sliceString(anchor, anchor + 5)).toBe('...tt');
});

it('inserts a space and a new line from the musical keyboard', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => yaml }));
  await act(() => root.render(createElement(App)));
  await click('Klávesnica');
  const view = editor();
  await act(() => { unfoldAll(view); });
  const anchor = view.state.doc.toString().indexOf('b.tt');
  await act(() => view.dispatch({ selection: { anchor } }));
  const keys = Array.from(document.querySelectorAll('.note-navigation button'), button => button.className);
  expect(keys.slice(2)).toEqual(['note-backspace', 'note-space', 'note-up', 'note-enter',
    'note-rest', 'note-bar', 'note-left', 'note-down', 'note-right']);
  await click('Medzera');
  expect(view.state.doc.sliceString(anchor, anchor + 5)).toBe(' b.tt');
  await click('Nový riadok (Enter)');
  const line = view.state.doc.lineAt(view.state.selection.main.head);
  expect(view.state.doc.line(line.number - 1).text).toMatch(/djembe: " $/);
  expect(line.text.trimStart().startsWith('b.tt')).toBe(true);
});

it('updates rhythm context across invalid patterns and YAML syntax errors', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => yaml }));
  await act(() => root.render(createElement(App)));
  for (const invalidPattern of ['"?"', '@']) {
    const source = 'One:\n  bpm: 90\n  tracks:\n    dundun_withBell: ' + invalidPattern
      + '\nTwo:\n  bpm: 95\n  tracks:\n    sangban_withBell: "S......."\n';
    await act(() => editor().dispatch({
      changes: { from: 0, to: editor().state.doc.length, insert: source },
      selection: { anchor: source.indexOf('Two:') },
    }));
    await act(() => vi.advanceTimersByTimeAsync(200));
    expect(document.querySelector('h1')?.textContent).toBe('Two');
    expect(document.querySelector('[aria-label="Tempo"]')?.getAttribute('aria-valuenow')).toBe('95');
    expect(document.querySelector('label[for="volume-0"]')?.textContent).toBe('sangban_withBell');
    await act(() => editor().dispatch({ selection: { anchor: source.indexOf('dundun_withBell:') } }));
    await act(() => vi.advanceTimersByTimeAsync(200));
    expect(document.querySelector('h1')?.textContent).toBe('One');
    expect(document.querySelector('[aria-label="Tempo"]')?.getAttribute('aria-valuenow')).toBe('90');
    expect(document.querySelector('label[for="volume-0"]')?.textContent).toBe('dundun_withBell');
  }
});

it('only underlines a broken rhythm and shows its error when it is played', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => yaml }));
  await act(() => root.render(createElement(App)));
  const slot = document.querySelector('.site-header > .header-status')!;
  const text = 'One:\n  tracks:\n    djembe: "?"\nTwo:\n  tracks:\n    djembe: "b.tt..s."\n';
  await act(() => editor().dispatch({ changes: { from: 0, to: editor().state.doc.length, insert: text } }));
  await act(() => vi.advanceTimersByTimeAsync(200));
  expect(slot.textContent).toBe('');
  expect(slot.getAttribute('role')).toBe('status');
  expect([...document.querySelectorAll('.cm-rhythm-error')].map(node => node.textContent)).toEqual(['One:', 'djembe: "?"']);
  const play = document.querySelector<HTMLButtonElement>('.button.play')!;
  expect(play.disabled).toBe(false);
  await act(() => { editor().dispatch({ selection: { anchor: 0 } }); play.click(); });
  await act(() => vi.advanceTimersByTimeAsync(0));
  expect(document.querySelector('.playback-message')).toBeNull();
  const dialog = errorDialog();
  expect(dialog.open).toBe(true);
  expect(dialog.textContent).toContain('?');
  // OK (or Escape) closes the dialog and clears the error.
  await act(async () => { dialog.close(); dialog.dispatchEvent(new Event('close')); });
  expect(errorDialog().open).toBe(false);
  expect(errorDialog().querySelector('.error-text')!.textContent).toBe('');
  expect(slot.textContent).toBe('');
});

it('uses the configured tempo limits for dial accessibility and keyboard input', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => yaml }));
  await act(() => root.render(createElement(App)));
  const dial = document.querySelector<HTMLElement>('[role="slider"][aria-label="Tempo"]')!;
  expect(dial.getAttribute('aria-valuemin')).toBe(String(config.minimumTempo));
  expect(dial.getAttribute('aria-valuemax')).toBe(String(config.maximumTempo));
  for (const key of ['Home', 'ArrowDown', 'PageDown']) {
    await act(() => dial.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true })));
    expect(dial.getAttribute('aria-valuenow')).toBe(String(config.minimumTempo));
  }
  for (const key of ['End', 'ArrowUp', 'PageUp']) {
    await act(() => dial.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true })));
    expect(dial.getAttribute('aria-valuenow')).toBe(String(config.maximumTempo));
  }
});

it('keeps the BPM input read-only until a double tap on the tempo dial', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => yaml }));
  await act(() => root.render(createElement(App)));
  const dial = document.querySelector<HTMLElement>('.tempo-knob')!;
  const input = dial.querySelector('input')!;
  dial.setPointerCapture = vi.fn();
  dial.releasePointerCapture = vi.fn();
  async function touch(type: string, y: number) {
    const event = new MouseEvent(type, { bubbles: true, clientX: 50, clientY: y, button: 0 });
    Object.assign(event, { pointerType: 'touch', pointerId: 1, isPrimary: true });
    await act(() => input.dispatchEvent(event));
  }
  async function tap() { await touch('pointerdown', 100); await touch('pointerup', 100); }
  async function swipe() { await touch('pointerdown', 100); await touch('pointermove', 60); await touch('pointerup', 60); }
  expect(input.readOnly).toBe(true);
  await tap(); await swipe(); await tap(); await swipe();
  expect(input.readOnly).toBe(true);
  expect(document.activeElement).not.toBe(input);
  await tap(); await tap();
  expect(input.readOnly).toBe(false);
  expect(document.activeElement).toBe(input);
  await act(() => input.blur());
  expect(input.readOnly).toBe(true);
});

it.each(['"b.tt..s."', '@'])('retains a tempo drag while the editor validates track %s', async pattern => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => yaml }));
  await act(() => root.render(createElement(App)));
  const view = editor();
  await act(() => view.dispatch({ changes: { from: 0, to: view.state.doc.length,
    insert: 'One:\n  bpm: 90\n  tracks:\n    djembe: ' + pattern + '\n' } }));
  const dial = document.querySelector<HTMLElement>('.tempo-knob')!;
  const slider = dial.querySelector('[role="slider"]')!;
  const label = dial.querySelector('input')!;
  dial.setPointerCapture = vi.fn();
  dial.releasePointerCapture = vi.fn();
  async function touch(type: string, y: number) {
    const event = new MouseEvent(type, { bubbles: true, clientY: y, button: 0 });
    Object.assign(event, { pointerType: 'touch', pointerId: 1, isPrimary: true });
    await act(() => label.dispatchEvent(event));
  }
  await touch('pointerdown', 100);
  await touch('pointermove', 60);
  expect(slider.getAttribute('aria-valuenow')).toBe('100');
  expect(label.value).toBe('100');
  await act(() => vi.advanceTimersByTimeAsync(200));
  expect(label.value).toBe('100');
  await touch('pointermove', 40);
  await touch('pointerup', 40);
  expect(slider.getAttribute('aria-valuenow')).toBe('105');
  expect(label.value).toBe('105');
});

it('collapses rhythms when the default document finishes loading', async () => {
  const source = basicRhythms.replace(/\r?\n/g, '\r\n');
  const count = Object.keys(parse(source)).length;
  let resolve!: (response: unknown) => void;
  vi.stubGlobal('fetch', vi.fn(() => new Promise(done => { resolve = done; })));
  await act(() => root.render(createElement(App)));
  await act(async () => {
    resolve({ ok: true, text: async () => source });
  });
  expect(editor().state.doc.toString()).toBe(source.replace(/\r\n/g, '\n'));
  expect(foldedRanges(editor().state).size).toBe(count);
  await act(() => root.render(null));
  await act(() => root.render(createElement(App)));
  await act(async () => {
    resolve({ ok: true, text: async () => source });
  });
  expect(foldedRanges(editor().state).size).toBe(count);
});

it('uses the focused folded rhythm for the heading and playback with Windows line endings', async () => {
  const source = yaml.replace(/\n/g, '\r\n');
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => source }));
  const start = vi.spyOn(AudioEngine.prototype, 'start').mockResolvedValue(false);
  await act(() => root.render(createElement(App)));
  const view = editor();
  for (const name of ['Two', 'One', 'Two']) {
    const anchor = view.state.doc.toString().indexOf(name + ':');
    await act(() => view.dispatch({ selection: { anchor } }));
    await act(async () => document.querySelector<HTMLButtonElement>('button.play')!.click());
    expect(start.mock.lastCall?.[0].id).toBe(name);
    await act(() => vi.advanceTimersByTimeAsync(200));
    expect(document.querySelector('h1')?.textContent).toBe(name);
  }
});

it('follows the editor caret between tracks in a Windows-line-ending file on mobile', async () => {
  vi.stubGlobal('matchMedia', () => ({ matches: true, addEventListener() {}, removeEventListener() {} }));
  const source = '# rhythm\r\n'.repeat(22) + 'One:\r\n  tracks:\r\n    dundun_withBell: "D......."\r\n    djembe: "b.tt..s."\r\n';
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => source }));
  await act(() => root.render(createElement(App)));
  const view = editor();
  await click('Klávesnica');
  await act(() => { unfoldAll(view); });
  const text = view.state.doc.toString();
  for (const instrument of ['djembe', 'dundun_withBell', 'djembe']) {
    const anchor = text.indexOf('"', text.indexOf(instrument)) + 1;
    await act(() => view.dispatch({ selection: { anchor } }));
    expect(document.querySelector('.note-instrument')?.textContent).toBe(instrument);
  }
});

it('starts native text input on the mode tap and returns focus to the existing selection', async () => {
  vi.stubGlobal('matchMedia', () => ({ matches: true, addEventListener() {}, removeEventListener() {} }));
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => yaml }));
  await act(() => root.render(createElement(App)));
  const view = editor();
  await click('Klávesnica');
  await act(() => {
    view.focus();
    view.dispatch({ selection: { anchor: 2, head: 5 } });
  });
  const focused: Element[] = [];
  const recordFocus = (event: FocusEvent) => focused.push(event.target as Element);
  document.addEventListener('focusin', recordFocus);
  try {
    await click('Zobraziť systémovú klávesnicu');
  } finally {
    document.removeEventListener('focusin', recordFocus);
  }
  expect(focused[0]).toBeInstanceOf(HTMLInputElement);
  expect(focused[0].isConnected).toBe(false);
  expect(document.activeElement).toBe(view.contentDOM);
  expect(view.contentDOM.getAttribute('inputmode')).toBe('text');
  expect(view.state.selection.main).toMatchObject({ anchor: 2, head: 5 });
  await click('Klávesnica');
  expect(view.contentDOM.getAttribute('inputmode')).toBe('none');
  expect(document.activeElement).not.toBe(view.contentDOM);
});

it.each([
  { text: 'unfinished: [', filename: 'practice.yml', contents: 'unfinished: [' },
  { text: '', filename: 'basicRhythms.yaml', contents: yaml },
  { text: '  \n\t', filename: 'basicRhythms.yaml', contents: yaml },
])('opens $filename on startup after leaving $text in the editor', async ({ text, filename, contents }) => {
  const fetchDefault = vi.fn().mockResolvedValue({ ok: true, text: async () => yaml });
  vi.stubGlobal('fetch', fetchDefault);
  await act(() => root.render(createElement(App)));
  const input = document.querySelector<HTMLInputElement>('input[type=file]')!;
  Object.defineProperty(input, 'files', { value: [{ name: 'practice.yml', text: async () => yaml }] });
  await act(() => input.dispatchEvent(new Event('change', { bubbles: true })));
  await act(() => editor().dispatch({ changes: { from: 0, to: editor().state.doc.length, insert: text } }));
  await click('Súbor');
  await click('Nový rytmus');
  expect(document.querySelector<HTMLDialogElement>('[aria-labelledby="replace-title"]')?.open).toBe(true);
  await click('Zrušiť');
  await act(() => root.render(null));
  await act(() => root.render(createElement(App)));
  expect(document.querySelector('.file-name')?.textContent).toBe(text.trim() ? '*' + filename : filename);
  expect(editor().state.doc.toString()).toBe(contents);
});

it('saves the controls of both rhythms after switching selection and restoring the draft', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => yaml }));
  await act(() => root.render(createElement(App)));
  await act(() => document.querySelector('[role="slider"][aria-label="Tempo"]')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowUp', bubbles: true })));
  expect(document.querySelector('.file-name strong')?.textContent).toBe('*basicRhythms.yaml');
  await act(() => editor().dispatch({ selection: { anchor: yaml.indexOf('Two:') } }));
  await act(() => { vi.advanceTimersByTime(160); });
  await act(() => document.querySelector('[role="slider"][aria-label="Tempo"]')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowUp', bubbles: true })));
  await act(() => root.render(null));
  await act(() => root.render(createElement(App)));
  expect(document.querySelector<HTMLInputElement>('#bpm-number')?.value).toBe('96');
  const download = vi.fn(() => 'blob:download');
  URL.createObjectURL = download;
  URL.revokeObjectURL = vi.fn();
  vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
  await click('Súbor');
  await click('Uložiť ako…');
  expect(download).toHaveBeenCalledOnce();
  expect(document.querySelector('.file-name')?.textContent).toBe('basicRhythms.yaml');
  expect(document.querySelector('.file-name strong')).toBeNull();
  const saved = parse(editor().state.doc.toString());
  expect([saved.One.bpm, saved.Two.bpm]).toEqual([91, 96]);
});


it('solos a track by unmuting it and muting every other track without changing volumes', async () => {
  const source = 'Solo test:\n  tracks: {dundun: "D.......", sangban: "S.......", kensereni: "K......."}';
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => source }));
  await act(() => root.render(createElement(App)));
  const mutes = () => Array.from(document.querySelectorAll('button[aria-label^="Mute track"]')).map(button => button.getAttribute('aria-pressed'));
  const volumes = () => Array.from(document.querySelectorAll<HTMLInputElement>('.mixer-volume input')).map(input => input.value);
  const before = volumes();
  await click('Mute track 2 sangban');
  await click('Solo track 2 sangban');
  expect(mutes()).toEqual(['true', 'false', 'true']);
  expect(volumes()).toEqual(before);
  await click('Solo track 1 dundun');
  expect(mutes()).toEqual(['false', 'true', 'true']);
  await click('Solo track 1 dundun');
  expect(mutes()).toEqual(['false', 'false', 'false']);
  await click('Mute track 3 kensereni');
  expect(mutes()).toEqual(['false', 'false', 'true']);
});


it('lists only the selected song tracks using exact YAML instrument names', async () => {
  const source = 'First:\n  tracks: {dundun: "D.......", dundun_withBell: "D.......", sangbanBell: "x......."}\nSecond:\n  tracks: {kensereni_withBell: "K......."}\n';
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => source }));
  await act(() => root.render(createElement(App)));
  const labels = () => Array.from(document.querySelectorAll('label[for^="volume-"]')).map(label => label.textContent);
  expect(labels()).toEqual(['dundun', 'dundun_withBell', 'sangbanBell']);
  await click('Solo track 1 dundun');
  expect(Array.from(document.querySelectorAll('button[aria-label^="Mute track"]')).map(button => button.getAttribute('aria-pressed'))).toEqual(['false', 'true', 'true']);
  await act(() => editor().dispatch({ selection: { anchor: source.indexOf('Second:') } }));
  await act(() => vi.advanceTimersByTimeAsync(200));
  expect(labels()).toEqual(['kensereni_withBell']);
});

const three = 'One:\n  tracks: {djembe: "b.tt..s."}\nTwo:\n  tracks: {djembe: "b.tt..s."}\nThree:\n  tracks: {djembe: "b.tt..s."}\n';

async function renderPlaying(source = three, at = 'One') {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => source }));
  const start = vi.spyOn(AudioEngine.prototype, 'start').mockResolvedValue(true);
  vi.spyOn(AudioEngine.prototype, 'stop').mockImplementation(() => {});
  await act(() => root.render(createElement(App)));
  await act(() => editor().dispatch({ selection: { anchor: editor().state.doc.toString().indexOf(at + ':') } }));
  await act(() => vi.advanceTimersByTimeAsync(200));
  await act(async () => mainButton().click());
  await act(() => vi.advanceTimersByTimeAsync(200));
  return start;
}

const mainButton = () => document.querySelector<HTMLButtonElement>('.transport button.play')!;
const startedIds = (start: { mock: { calls: unknown[][] } }) => start.mock.calls.map(call => (call[0] as { id: string }).id);
async function pressMain(wait = 400) {
  await act(async () => mainButton().click());
  await act(() => vi.advanceTimersByTimeAsync(wait));
}

it('keeps Play while playing; Play queues the rhythm under the caret', async () => {
  const start = await renderPlaying();
  expect(startedIds(start)).toEqual(['One']);
  expect(mainButton().textContent).toBe('Play');
  await pressMain();
  expect(startedIds(start)).toEqual(['One', 'One']);
  await act(() => editor().dispatch({ selection: { anchor: three.indexOf('Three:') } }));
  await pressMain();
  expect(startedIds(start)).toEqual(['One', 'One', 'Three']);
  expect(mainButton().textContent).toBe('Play');
});

it('plays next to a broken rhythm; swiping onto it stops playback and shows its error', async () => {
  const start = await renderPlaying(three.replace('Two:\n  tracks: {djembe: "b.tt..s."}', 'Two:\n  tracks: {djembe: "b.tt..x."}'));
  const stop = vi.mocked(AudioEngine.prototype.stop);
  expect(startedIds(start)).toEqual(['One']);
  expect(document.querySelector('.site-header > .header-status')?.textContent).toBe('');
  await swipe(mainButton(), 80);
  expect(startedIds(start)).toEqual(['One']);
  expect(stop).toHaveBeenCalled();
  expect(mainButton().textContent).toBe('Play');
  expect(document.querySelector('.playback-message')).toBeNull();
  expect(errorDialog().open).toBe(true);
  expect(errorDialog().textContent).toContain('Two');
  expect(editor().state.doc.toString().slice(editor().state.selection.main.head).startsWith('Two:')).toBe(true);
});

function swipe(button: HTMLButtonElement, dx: number, dy = 0) {
  return act(async () => {
    button.dispatchEvent(new MouseEvent('pointerdown', { bubbles: true, clientX: 200, clientY: 100 }));
    button.dispatchEvent(new MouseEvent('pointerup', { bubbles: true, clientX: 200 + dx, clientY: 100 + dy }));
    button.click();
  });
}

it('switches rhythms by swiping Play while playing: right = next, left = previous, without delay', async () => {
  const start = await renderPlaying();
  await swipe(mainButton(), 80);
  expect(startedIds(start)).toEqual(['One', 'Two']);
  await swipe(mainButton(), 80);
  expect(startedIds(start)).toEqual(['One', 'Two', 'Three']);
  await swipe(mainButton(), -80);
  await swipe(mainButton(), -80);
  expect(startedIds(start)).toEqual(['One', 'Two', 'Three', 'Two', 'One']);
  // Too short or mostly vertical drags stay taps: Play replays the caret rhythm, which followed the swipes.
  await swipe(mainButton(), 30);
  await swipe(mainButton(), 80, 60);
  expect(startedIds(start)).toEqual(['One', 'Two', 'Three', 'Two', 'One', 'One', 'One']);
});

it('switches rhythms by swiping Stop while playing, without stopping; a tap still stops', async () => {
  const start = await renderPlaying();
  const stop = vi.mocked(AudioEngine.prototype.stop);
  const stopButton = document.querySelector<HTMLButtonElement>('.transport .stop')!;
  await swipe(stopButton, 80);
  expect(startedIds(start)).toEqual(['One', 'Two']);
  await swipe(stopButton, -80);
  await swipe(stopButton, -80);
  expect(startedIds(start)).toEqual(['One', 'Two', 'One', 'Three']);
  expect(stop).not.toHaveBeenCalled();
  await act(() => vi.advanceTimersByTimeAsync(600));
  await act(async () => stopButton.click());
  expect(stop).toHaveBeenCalledOnce();
});

it('Stop stops at once without waiting for the pattern end', async () => {
  await renderPlaying();
  const stop = vi.mocked(AudioEngine.prototype.stop);
  const stopButton = document.querySelector<HTMLButtonElement>('.transport .stop')!;
  await act(async () => stopButton.click());
  expect(stop).toHaveBeenCalledOnce();
  expect(mainButton().textContent).toBe('Play');
  expect(stopButton.disabled).toBe(true);
});

/** Fires a native drag event with dropped files over the editor card (jsdom has no DataTransfer). */
function dragFiles(type: 'dragover' | 'drop', files: File[]) {
  const event = new Event(type, { bubbles: true, cancelable: true });
  Object.defineProperty(event, 'dataTransfer', { value: { types: ['Files'], files, dropEffect: 'none' } });
  return act(async () => { document.querySelector('.editor-card')!.dispatchEvent(event); });
}

it('stops playback and opens a YAML file dropped onto the editor while playing', async () => {
  await renderPlaying();
  const stop = vi.mocked(AudioEngine.prototype.stop);
  const dropped = 'Dropped:\n  tracks: {djembe: "b.tt..s."}\n';
  const file = Object.assign(new File([dropped], 'dropped.yaml'), { text: async () => dropped }); // jsdom File has no text()
  await dragFiles('dragover', [file]);
  expect(document.querySelector('.drop-overlay')?.textContent).toBe('Pusti sem YAML súbor');
  await dragFiles('drop', [file]);
  await act(() => vi.advanceTimersByTimeAsync(200));
  expect(stop).toHaveBeenCalledOnce();
  expect(mainButton().getAttribute('aria-pressed')).toBe('false');
  expect(document.querySelector('.drop-overlay')).toBeNull();
  expect(errorDialog()?.open ? errorDialog().textContent : "").toBe("");
  expect(editor().state.doc.toString()).toBe(dropped);
  expect(document.querySelector('.file-name')?.textContent).toBe('dropped.yaml');
});

it('keeps Otvoriť…, Nový rytmus and Obnoviť posledný súbor enabled while playing; each stops playback', async () => {
  const start = await renderPlaying();
  const stop = vi.mocked(AudioEngine.prototype.stop);
  const fileButton = (label: string) => Array.from(document.querySelectorAll<HTMLButtonElement>('.file-options button'))
    .find(button => button.textContent === label)!;
  expect(fileButton('Otvoriť…').disabled).toBe(false);
  expect(fileButton('Otvoriť…').title).toBe('Otvoriť YAML súbor');
  expect(fileButton('Nový rytmus').disabled).toBe(false);
  const opened = 'Opened:\n  bpm: 123\n  tracks: {djembe: "b.tt..s."}\n';
  const input = document.querySelector<HTMLInputElement>('input[type=file]')!;
  Object.defineProperty(input, 'files', { value: [{ name: 'opened.yaml', size: opened.length, text: async () => opened }] });
  await act(() => input.dispatchEvent(new Event('change', { bubbles: true })));
  await act(() => vi.advanceTimersByTimeAsync(200));
  expect(stop).toHaveBeenCalledOnce();
  expect(mainButton().getAttribute('aria-pressed')).toBe('false');
  expect(errorDialog()?.open ? errorDialog().textContent : '').toBe('');
  expect(editor().state.doc.toString()).toBe(opened);
  expect(document.querySelector('.file-name')?.textContent).toBe('opened.yaml');
  expect(document.querySelector('.rhythm-heading h1')?.textContent).toBe('Opened');
  expect(document.querySelector<HTMLInputElement>('#bpm-number')?.value).toBe('123');

  await pressMain();
  expect(mainButton().getAttribute('aria-pressed')).toBe('true');
  expect(startedIds(start)).toEqual(['One', 'Opened']);
  expect(start.mock.calls.at(-1)![0]).toMatchObject({ bpm: 123 });
  expect(fileButton('Obnoviť posledný súbor').disabled).toBe(false);
  await click('Nový rytmus');
  expect(stop).toHaveBeenCalledTimes(2);
  expect(mainButton().getAttribute('aria-pressed')).toBe('false');
  expect(document.querySelector('.file-name')?.textContent).toBe('rytmus.yaml');

  await pressMain();
  await click('Obnoviť posledný súbor');
  expect(stop).toHaveBeenCalledTimes(3);
  expect(mainButton().getAttribute('aria-pressed')).toBe('false');
});

it('selects rhythms by swiping Play while stopped, then Play starts the selected one', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => three }));
  const start = vi.spyOn(AudioEngine.prototype, 'start').mockResolvedValue(true);
  await act(() => root.render(createElement(App)));
  await act(() => vi.advanceTimersByTimeAsync(200));
  await click('Live!');
  const live = document.querySelector<HTMLDialogElement>('dialog.live-dialog')!;
  const rhythms = () => live.querySelector('.live-rhythms')!.textContent;
  const primary = live.querySelector<HTMLButtonElement>('.live-primary')!;
  await swipe(primary, -80);
  expect(rhythms()).toBe('Two←Three→One');
  await swipe(primary, 80);
  await swipe(primary, 80);
  expect(rhythms()).toBe('One←Two→Three');
  expect(start).not.toHaveBeenCalled();
  await act(async () => primary.click());
  await act(() => vi.advanceTimersByTimeAsync(400));
  expect(startedIds(start)).toEqual(['Two']);
});

it('uses one big Play/Stop button in Živé hranie and switches rhythms by swiping it', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => three }));
  const start = vi.spyOn(AudioEngine.prototype, 'start').mockResolvedValue(true);
  const stop = vi.spyOn(AudioEngine.prototype, 'stop').mockImplementation(() => {});
  await act(() => root.render(createElement(App)));
  await act(() => vi.advanceTimersByTimeAsync(200));
  await click('Live!');
  const live = document.querySelector<HTMLDialogElement>('dialog.live-dialog')!;
  expect(live.open).toBe(true);
  const rhythms = () => live.querySelector('.live-rhythms')!.textContent;
  const button = live.querySelector<HTMLButtonElement>('.live-primary')!;
  const label = () => button.querySelector('.live-label')!.firstChild!.textContent;
  const press = async (wait = 400) => {
    await act(async () => button.click());
    await act(() => vi.advanceTimersByTimeAsync(wait));
  };
  expect(live.querySelectorAll('.live-buttons button')).toHaveLength(1);
  expect(rhythms()).toBe('Three←One→Two');
  expect(label()).toBe('Play');
  await press(0);
  expect(startedIds(start)).toEqual(['One']);
  expect(label()).toBe('Stop');
  // A quick second press (nervous double tap) neither stops nor restarts the rhythm.
  await press();
  expect(stop).not.toHaveBeenCalled();
  expect(label()).toBe('Stop');
  // Swipe right queues the next rhythm right away, swipe left the previous one.
  await swipe(button, 80);
  expect(startedIds(start)).toEqual(['One', 'Two']);
  expect(rhythms()).toBe('One←Two→Three');
  await swipe(button, -80);
  await swipe(button, -80);
  expect(startedIds(start)).toEqual(['One', 'Two', 'One', 'Three']);
  expect(stop).not.toHaveBeenCalled();
  await act(() => vi.advanceTimersByTimeAsync(400));
  await press();
  expect(stop).toHaveBeenCalledOnce();
  expect(label()).toBe('Play');
  expect(rhythms()).toBe('Two←Three→One');
  await press();
  expect(startedIds(start)).toEqual(['One', 'Two', 'One', 'Three', 'Three']);
  await click('Zavrieť živé hranie');
  expect(live.open).toBe(false);
});

it('opens the shared mixer from a small Mixer button at the bottom of Živé hranie', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => three }));
  await act(() => root.render(createElement(App)));
  await act(() => vi.advanceTimersByTimeAsync(200));
  await click('Live!');
  const live = document.querySelector<HTMLDialogElement>('dialog.live-dialog')!;
  const button = live.querySelector<HTMLButtonElement>('.live-footer .settings-button')!;
  expect(button.textContent).toBe('Mixer');
  expect(live.lastElementChild?.classList.contains('live-footer')).toBe(true);
  await act(() => button.click());
  const mixer = live.querySelector<HTMLDialogElement>('dialog.live-mixer')!;
  expect(mixer.open).toBe(true);
  expect(mixer.querySelector('#live-master-volume')).not.toBeNull();
  const mute = mixer.querySelector<HTMLButtonElement>('button[aria-label^="Mute track 1"]')!;
  await act(() => mute.click());
  // The Live copy and the main mixer share one mix.
  const label = mute.getAttribute('aria-label')!;
  expect(Array.from(document.querySelectorAll(`button[aria-label="${label}"]`), item => item.getAttribute('aria-pressed'))).toEqual(['true', 'true']);
  // Closing the Mixer dialog keeps Živé hranie open.
  await act(() => { mixer.close(); mixer.dispatchEvent(new Event('close')); });
  expect(live.open).toBe(true);
  await click('Zavrieť živé hranie');
  expect(live.open).toBe(false);
  expect(document.querySelector('#live-master-volume')).toBeNull();
});

it('changes the tempo by 2 BPM by swiping the big Živé hranie button up or down', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => three }));
  const start = vi.spyOn(AudioEngine.prototype, 'start').mockResolvedValue(true);
  const stop = vi.spyOn(AudioEngine.prototype, 'stop').mockImplementation(() => {});
  await act(() => root.render(createElement(App)));
  await act(() => vi.advanceTimersByTimeAsync(200));
  await click('Live!');
  const live = document.querySelector<HTMLDialogElement>('dialog.live-dialog')!;
  const button = live.querySelector<HTMLButtonElement>('.live-primary')!;
  const dial = document.querySelector<HTMLElement>('[role="slider"][aria-label="Tempo"]')!;
  const tempo = () => Number(dial.getAttribute('aria-valuenow'));
  const shown = () => live.querySelector('.live-bpm')!.textContent;
  const initial = tempo();
  expect(shown()).toBe(initial + 'BPM');
  // While stopped: the swipe changes only the tempo and does not start playback.
  await swipe(button, 0, -80);
  expect(tempo()).toBe(initial + 2);
  expect(shown()).toBe(initial + 2 + 'BPM');
  expect(start).not.toHaveBeenCalled();
  await act(async () => button.click());
  await act(() => vi.advanceTimersByTimeAsync(400));
  expect(startedIds(start)).toEqual(['One']);
  // While playing: up and down adjust the tempo, neither stops nor switches the rhythm.
  await swipe(button, 0, -80);
  await swipe(button, 10, 80);
  await swipe(button, 0, 80);
  expect(tempo()).toBe(initial);
  expect(stop).not.toHaveBeenCalled();
  expect(startedIds(start)).toEqual(['One']);
  // The configured limits hold.
  await act(() => dial.dispatchEvent(new KeyboardEvent('keydown', { key: 'End', bubbles: true })));
  await swipe(button, 0, -80);
  expect(tempo()).toBe(config.maximumTempo);
  await act(() => dial.dispatchEvent(new KeyboardEvent('keydown', { key: 'Home', bubbles: true })));
  await swipe(button, 0, 80);
  expect(tempo()).toBe(config.minimumTempo);
});

it('shows the rhythm queued by swiping Stop in Živé hranie before the current pattern ends', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => three }));
  // Like the real engine: while playing, the next start resolves only at the end of the pattern.
  const queued: ((started: boolean) => void)[] = [];
  const start = vi.spyOn(AudioEngine.prototype, 'start')
    .mockResolvedValueOnce(true)
    .mockImplementation(() => new Promise<boolean>(resolve => { queued.push(resolve); }));
  vi.spyOn(AudioEngine.prototype, 'stop').mockImplementation(() => {});
  await act(() => root.render(createElement(App)));
  await act(() => vi.advanceTimersByTimeAsync(200));
  await click('Live!');
  const live = document.querySelector<HTMLDialogElement>('dialog.live-dialog')!;
  const rhythms = () => live.querySelector('.live-rhythms')!.textContent;
  const button = live.querySelector<HTMLButtonElement>('.live-primary')!;
  await act(async () => button.click());
  expect(button.classList.contains('stop')).toBe(true);
  await act(() => vi.advanceTimersByTimeAsync(400));
  await swipe(button, 80);
  expect(rhythms()).toBe('One←Two→Three');
  // The queued rhythm shows only in the rhythm row; there is no info line.
  expect(live.querySelector('.live-message, [role="status"]')).toBeNull();
  // A further swipe walks on from the queued rhythm, not from the one still playing.
  await swipe(button, 80);
  expect(startedIds(start)).toEqual(['One', 'Two', 'Three']);
  expect(rhythms()).toBe('Two←Three→One');
  expect(button.classList.contains('stop')).toBe(true);
  await act(async () => queued.at(-1)!(true));
  expect(rhythms()).toBe('Two←Three→One');
  expect(live.querySelector('.live-message')).toBeNull();
});

it('groups the Súbor menu into Súbory and Pomoc, with Live! next to it, without status messages', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => yaml }));
  await act(() => root.render(createElement(App)));
  const menu = document.querySelector<HTMLDialogElement>('dialog.file-options')!;
  expect(Array.from(menu.querySelectorAll('.menu-group-title'), title => title.textContent)).toEqual(['Súbory', 'Pomoc']);
  expect(Array.from(menu.querySelectorAll('.dialog-body .button'), button => button.closest('.about-dialog') ? null : button.textContent).filter(Boolean)).toEqual([
    'Nový rytmus', 'Otvoriť…', 'Obnoviť posledný súbor', 'Uložiť ako…',
    'Dokumentácia', 'Obrázkový návod', 'O aplikácii']);
  expect(menu.querySelector('.dialog-body > [role="status"]')).toBeNull();
  const header = Array.from(document.querySelectorAll('.header-controls > button'), button => button.textContent);
  expect(header.slice(header.indexOf('Súbor'))).toEqual(['Súbor', 'Live!']);
  expect(document.querySelector('.header-controls > .live-button svg')).not.toBeNull();
});

it('lists folding and the Riadok and Rytmus submenus in the Editor menu, which replaces Úpravy', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => yaml }));
  await act(() => root.render(createElement(App)));
  const menu = document.querySelector<HTMLElement>('.editor-menu .menu-dropdown')!;
  expect(Array.from(menu.children, item => item.getAttribute('role') === 'separator' ? '---' : item.getAttribute('role') === 'menu' ? null : item.textContent))
    .toEqual(['UndoCtrl+Z', 'RedoCtrl+Y', '---', 'Rozbaliť všetko', 'Zbaliť všetko', '---', 'Riadok', null, 'Rytmus', null]);
  for (const submenu of menu.querySelectorAll('.submenu')) {
    expect(Array.from(submenu.querySelectorAll('.menu-item > span:first-child'), item => item.textContent)).toEqual(['Duplikovať', 'Zakomentovať']);
  }
  expect(Array.from(document.querySelectorAll('.header-controls button'), button => button.textContent)).not.toContain('Úpravy');
  await click('Editor');
  expect(menu.hidden).toBe(false);
  await act(() => document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' })));
  expect(menu.hidden).toBe(true);
  await click('Editor');
  await act(() => document.querySelector('.file-name')!.dispatchEvent(new Event('pointerdown', { bubbles: true })));
  expect(menu.hidden).toBe(true);
});
it('duplicates and comments lines and rhythms from the Editor submenus and shortcuts', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => yaml }));
  await act(() => root.render(createElement(App)));
  const view = editor();
  unfoldAll(view);
  const item = (submenu: string, label: string) => Array.from(document.querySelectorAll<HTMLButtonElement>('.editor-menu .submenu[aria-label="' + submenu + '"] .menu-item'))
    .find(button => button.firstElementChild?.textContent === label)!;
  const use = async (submenu: string, label: string) => {
    await click('Editor');
    const submenuButton = Array.from(document.querySelectorAll<HTMLButtonElement>('.editor-menu .submenu-button')).find(button => button.textContent === submenu)!;
    if (submenuButton.getAttribute('aria-expanded') !== 'true') await act(() => submenuButton.click());
    expect(document.querySelector('.editor-menu .menu-dropdown')!.hasAttribute('hidden')).toBe(false);
    await act(() => item(submenu, label).click());
    expect(document.querySelector('.editor-menu .menu-dropdown')!.hasAttribute('hidden')).toBe(true);
  };
  await act(() => view.dispatch({ selection: { anchor: yaml.indexOf('95') } }));
  await use('Riadok', 'Duplikovať');
  expect(view.state.doc.toString()).toBe(yaml.replace('  bpm: 95\n', '  bpm: 95\n  bpm: 95\n'));
  await use('Riadok', 'Zakomentovať');
  expect(view.state.doc.toString()).toBe(yaml.replace('  bpm: 95\n', '  bpm: 95\n#   bpm: 95\n'));
  await act(() => view.dispatch({ selection: { anchor: 1 } }));
  await use('Rytmus', 'Duplikovať');
  expect(view.state.doc.toString().startsWith('One:\n  bpm: 90\n  tracks: {djembe: "b.tt..s."}\n\nOne - kópia:\n  bpm: 90\n')).toBe(true);
  await use('Rytmus', 'Zakomentovať');
  expect(view.state.doc.toString()).toContain('\n# One - kópia:\n#   bpm: 90\n#   tracks:');
  await act(() => view.contentDOM.dispatchEvent(new KeyboardEvent('keydown', { key: '?', code: 'Slash', keyCode: 191, ctrlKey: true, shiftKey: true, bubbles: true })));
  expect(view.state.doc.toString()).toContain('\nOne - kópia:\n  bpm: 90\n');
  await act(() => view.contentDOM.dispatchEvent(new KeyboardEvent('keydown', { key: 'd', code: 'KeyD', keyCode: 68, ctrlKey: true, bubbles: true })));
  expect(view.state.doc.toString()).toContain('\nOne - kópia:\nOne - kópia:\n');
});

it('undoes and redoes from the Editor menu, disabled when there is nothing to undo or redo', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => yaml }));
  await act(() => root.render(createElement(App)));
  const view = editor();
  const menu = document.querySelector<HTMLElement>('.editor-menu .menu-dropdown')!;
  const item = (label: string) => Array.from(menu.querySelectorAll<HTMLButtonElement>(':scope > .menu-item'))
    .find(button => button.querySelector('span')?.textContent === label)!;
  const use = async (label: string) => {
    await click('Editor');
    await act(() => item(label).click());
    expect(menu.hidden).toBe(true);
  };
  expect(item('Undo').disabled).toBe(true);
  expect(item('Redo').disabled).toBe(true);
  const edited = yaml.replace('bpm: 90', 'bpm: 100');
  await act(() => view.dispatch({ changes: { from: yaml.indexOf('90'), to: yaml.indexOf('90') + 2, insert: '100' }, userEvent: 'input.type' }));
  expect(item('Undo').disabled).toBe(false);
  expect(item('Redo').disabled).toBe(true);
  await use('Undo');
  expect(view.state.doc.toString()).toBe(yaml);
  expect(item('Undo').disabled).toBe(true);
  expect(item('Redo').disabled).toBe(false);
  await use('Redo');
  expect(view.state.doc.toString()).toBe(edited);
  expect(item('Redo').disabled).toBe(true);
  const key = (key: string, keyCode: number) => act(() => view.contentDOM.dispatchEvent(
    new KeyboardEvent('keydown', { key, code: 'Key' + key.toUpperCase(), keyCode, ctrlKey: true, bubbles: true })));
  await key('z', 90);
  expect(view.state.doc.toString()).toBe(yaml);
  await key('y', 89);
  expect(view.state.doc.toString()).toBe(edited);
});
it('scales the fold arrows with pinch zoom, within half to double size', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => yaml }));
  await act(() => root.render(createElement(App)));
  const view = editor();
  view.contentDOM.style.fontSize = '18px';
  const pinch = (type: string, distance: number) => {
    const touches = [0, 1].map(id => ({ target: view.contentDOM, clientX: 100 + (id ? distance : 0), clientY: 100 }));
    const event = new Event(type, { bubbles: true, cancelable: true });
    Object.defineProperty(event, 'touches', { value: touches });
    view.scrollDOM.dispatchEvent(event);
  };
  const zoom = () => view.dom.style.getPropertyValue('--editor-zoom');
  const themeBefore = view.themeClasses;
  pinch('touchstart', 100);
  pinch('touchmove', 150);
  expect(view.contentDOM.style.fontSize).toBe('27px');
  expect(zoom()).toBe('1.5');
  // A short document keeps its content height, so the zoom itself must make CodeMirror re-measure line heights.
  expect(view.themeClasses).not.toBe(themeBefore);
  pinch('touchmove', 400);
  expect(view.contentDOM.style.fontSize).toBe('72px');
  expect(zoom()).toBe('2');
  pinch('touchend', 0);
  pinch('touchstart', 400);
  pinch('touchmove', 50);
  expect(view.contentDOM.style.fontSize).toBe('9px');
  expect(zoom()).toBe('0.5');
});

it('hides the scroll indicators only while pinching', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => yaml }));
  await act(() => root.render(createElement(App)));
  const view = editor();
  const touch = (type: string, count: number) => {
    const touches = Array.from({ length: count }, (_, id) => ({ target: view.contentDOM, clientX: 100 + id * 100, clientY: 100 }));
    const event = new Event(type, { bubbles: true, cancelable: true });
    Object.defineProperty(event, 'touches', { value: touches });
    view.scrollDOM.dispatchEvent(event);
  };
  touch('touchstart', 2);
  touch('touchmove', 2);
  // The re-measure rewrites the editor's classes; the marker must survive it.
  expect(view.dom.hasAttribute('data-pinch')).toBe(true);
  touch('touchend', 1);
  expect(view.dom.hasAttribute('data-pinch')).toBe(false);
});

it('collapses and expands every rhythm from the Editor menu and closes it', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => yaml }));
  await act(() => root.render(createElement(App)));
  const view = editor();
  const menu = document.querySelector<HTMLElement>('.editor-menu .menu-dropdown')!;
  const folds = () => { let count = 0; foldedRanges(view.state).between(0, view.state.doc.length, () => { count++; }); return count; };
  await act(() => { unfoldAll(view); });
  expect(folds()).toBe(0);
  await editorMenu('Zbaliť všetko');
  expect(menu.hidden).toBe(true);
  expect(folds()).toBe(2);
  await editorMenu('Rozbaliť všetko');
  expect(menu.hidden).toBe(true);
  expect(folds()).toBe(0);
});

it('keeps a rhythm folded when its "…" is clicked: only the arrow expands it', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => yaml }));
  await act(() => root.render(createElement(App)));
  const view = editor();
  await editorMenu('Zbaliť všetko');
  const count = foldedRanges(view.state).size;
  expect(count).toBeGreaterThan(0);
  const placeholder = view.dom.querySelector<HTMLElement>('.cm-foldPlaceholder')!;
  expect(placeholder.textContent).toBe('…');
  await act(() => placeholder.click());
  expect(foldedRanges(view.state).size).toBe(count);
});

it('shows a playback error from the Live view in the error dialog, not under the button', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, text: async () => yaml }));
  vi.spyOn(AudioEngine.prototype, 'start').mockRejectedValue(new Error('Zvuk sa nepodarilo spustiť.'));
  await act(() => root.render(createElement(App)));
  await act(() => vi.advanceTimersByTimeAsync(200));
  await click('Live!');
  const live = document.querySelector<HTMLDialogElement>('dialog.live-dialog')!;
  await act(async () => live.querySelector<HTMLButtonElement>('.live-primary')!.click());
  await act(() => vi.advanceTimersByTimeAsync(0));
  expect(live.querySelector('.live-message')).toBeNull();
  expect(errorDialog().open).toBe(true);
  expect(errorDialog().getAttribute('role')).toBe('alertdialog');
  expect(errorDialog().textContent).toContain('Prehrávanie sa nepodarilo: Zvuk sa nepodarilo spustiť.');
  // Rendered after the Live view, so showModal() puts it on top.
  expect(live.compareDocumentPosition(errorDialog()) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
});

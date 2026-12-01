import { useEffect, useRef, type ButtonHTMLAttributes, type ReactNode } from 'react';
import { SettingsPanel } from './SettingsPanel';
import { CloseIcon, PlayIcon } from './icons';
import type { RhythmNeighbors } from './rhythm-navigation';

/**
 * Full-screen "Živé hranie" for playing with a group: one big button that is Play while stopped
 * and Stop while playing. Swiping it switches rhythms: → next, ← previous; ↑ / ↓ changes the tempo.
 * A small Mixer button at the bottom opens the mixer in a dialog.
 */
export function LiveView({ open, onClose, playing, buttonProps, playDisabled, rhythmName, neighbors, message, bpm, mixer }: {
  open: boolean; onClose: () => void;
  /** Click (Play/Stop) and swipe handlers of the big button. */
  playing: boolean; buttonProps: ButtonHTMLAttributes<HTMLButtonElement>; playDisabled: boolean;
  rhythmName?: string; neighbors: RhythmNeighbors | null; message: string; bpm: number;
  /** The mixer controls shown in the Mixer dialog. */
  mixer: ReactNode;
}) {
  const dialog = useRef<HTMLDialogElement>(null);

  useEffect(() => {
    const current = dialog.current;
    if (!current) return;
    if (open && !current.open) current.showModal();
    else if (!open && current.open) current.close();
  }, [open]);

  const current = neighbors?.current.name ?? rhythmName;
  const showNeighbors = neighbors && neighbors.next.id !== neighbors.current.id;

  return <dialog ref={dialog} className="live-dialog" aria-label="Živé hranie" onClose={event => {
    // React passes the close of the nested Mixer dialog up here; only our own close ends Live.
    if (event.target === event.currentTarget) onClose();
  }}>
    <header className="live-header">
      <p className="live-rhythms" aria-label="Poradie rytmov">
        {showNeighbors && <><span className="live-neighbor">{neighbors.previous.name}</span><span aria-hidden="true">←</span></>}
        <strong className="live-current">{current ?? 'Rytmus'}</strong>
        {showNeighbors && <><span aria-hidden="true">→</span><span className="live-neighbor">{neighbors.next.name}</span></>}
      </p>
      <output className="live-bpm" aria-label="Tempo">{bpm}<small>BPM</small></output>
      <button type="button" className="button live-close" aria-label="Zavrieť živé hranie" title="Zavrieť živé hranie" onClick={onClose}><CloseIcon /></button>
    </header>
    {message && <p className="live-message" role="status">{message}</p>}
    <div className="live-buttons">
      <button type="button" className={'button live-primary ' + (playing ? 'stop' : 'play')} {...buttonProps}
        disabled={!playing && playDisabled} aria-pressed={playing}
        title={(playing ? 'Zastaviť' : 'Prehrať rytmus') + ' · potiahni ⇒ ďalší, ⇐ predchádzajúci, ⇑ rýchlejšie, ⇓ pomalšie'}>
        {playing ? <span className="stop-square" /> : <PlayIcon />}
        <span className="live-label">{playing ? 'Stop' : 'Play'}</span>
        <span className="live-hints" aria-hidden="true">
          <span className="live-hint"><b>⇐</b> predchádzajúci</span>
          <span className="live-hint">ďalší <b>⇒</b></span>
          <span className="live-hint"><b>⇑</b> +2 BPM</span>
          <span className="live-hint"><b>⇓</b> −2 BPM</span>
        </span>
      </button>
    </div>
    <footer className="live-footer">
      <SettingsPanel title="Mixer" compact className="mixer live-mixer">{mixer}</SettingsPanel>
    </footer>
  </dialog>;
}

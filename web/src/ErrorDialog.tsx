import { useEffect, useRef } from 'react';

/** The one place where the app shows error messages: a modal dialog that stays until OK or Escape. */
export function ErrorDialog({ message, onClose }: { message: string; onClose: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null);

  useEffect(() => {
    const current = dialog.current;
    if (!current) return;
    // Opened after the Live view, so it shows on top of it.
    if (message && !current.open) current.showModal();
    else if (!message && current.open) current.close();
  }, [message]);

  return <dialog ref={dialog} className="about-dialog error-dialog" role="alertdialog"
    aria-labelledby="error-title" aria-describedby="error-text" onClose={onClose}>
    <div className="about-content">
      <h2 id="error-title">Chyba</h2>
      <p id="error-text" className="error-text">{message}</p>
      <form method="dialog"><button className="button subtle" autoFocus>OK</button></form>
    </div>
  </dialog>;
}

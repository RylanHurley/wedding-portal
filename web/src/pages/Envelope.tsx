import { type AnimationEvent, useLayoutEffect, useRef, useState } from "react";
import type { Invitation } from "../types.ts";

const KEY = "envelope";
// For browsers that won't let a site remember things: at least once per visit.
let openedHere = false;

export function wasOpened(): boolean {
  try {
    return localStorage.getItem(KEY) === "opened";
  } catch {
    return openedHere;
  }
}

function remember() {
  openedHere = true;
  try {
    localStorage.setItem(KEY, "opened");
  } catch {
    // Then it's sealed again next time, which does no harm.
  }
}

/** Lies on top of the wedding page the first time on each device. The page is already there underneath. */
export function Envelope({ invitation: { first, second }, onOpen }: { invitation: Invitation; onOpen: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [opening, setOpening] = useState(false);

  useLayoutEffect(() => {
    // The browser keeps everything under it out of reach until it's gone. One that can't do that just shows the page.
    if (!dialog.current?.showModal) onOpen();
    else if (!dialog.current.open) dialog.current.showModal();
  }, [onOpen]);

  function open() {
    remember();
    if (window.matchMedia("(prefers-reduced-motion: no-preference)").matches) setOpening(true);
    else finish();
  }

  function finish() {
    const page = dialog.current?.closest("main");
    dialog.current?.close();
    onOpen();
    page?.focus({ preventScroll: true });
  }

  function moved({ target }: AnimationEvent) {
    if (opening && target === dialog.current) finish();
  }

  return (
    <dialog
      ref={dialog}
      className={opening ? "sealed opening" : "sealed"}
      aria-label="Your invitation"
      onCancel={(event) => {
        event.preventDefault();
        if (opening) finish();
        else open();
      }}
      onAnimationEnd={moved}
    >
      <p className="to">{first}{second && ` & ${second}`}</p>
      {/* A second tap skips the rest. */}
      <button onClick={opening ? finish : open}>
        <span className="mail" aria-hidden="true">
          <span className="inside" />
          <span className="letter"><i>{first}</i>{second && <><b>&amp;</b><i>{second}</i></>}</span>
          <span className="pocket" />
          <span className="fold" />
          <span className="shade" />
          <span className="flap">
            <span className="outer" />
            <span className="lining" />
            <span className="seal">{[first, second].map((name) => name?.trim().charAt(0)).filter(Boolean).join("&")}</span>
          </span>
        </span>
        <span className="open">Open your invitation</span>
      </button>
    </dialog>
  );
}

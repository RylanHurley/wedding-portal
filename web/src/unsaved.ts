// Longer text someone typed and didn't save. A one-line box is quick to fill in again, so those don't count.

import { useEffect } from "react";
import { useBlocker } from "react-router";

const unsaved = () =>
  [...document.querySelectorAll("textarea")].some(
    (box) => box.dataset.unsaved === "true" || box.value !== box.defaultValue,
  );

export const mayLeave = () => !unsaved() || window.confirm("What you typed isn't saved yet. Leave without saving it?");

/** For the link to a page that isn't there anymore on purpose, like a document that was just deleted. */
export const NOTHING_TO_KEEP = "nothing to keep";

/** Asks before text is lost, on the way to another page and when the tab closes. */
export function useAskBeforeLeaving() {
  const blocker = useBlocker(
    ({ currentLocation, nextLocation }) =>
      currentLocation.pathname !== nextLocation.pathname && nextLocation.state !== NOTHING_TO_KEEP && unsaved(),
  );

  useEffect(() => {
    if (blocker.state !== "blocked") return;
    if (mayLeave()) blocker.proceed();
    else blocker.reset();
  }, [blocker]);

  useEffect(() => {
    const ask = (event: BeforeUnloadEvent) => {
      if (unsaved()) event.preventDefault();
    };
    window.addEventListener("beforeunload", ask);
    return () => window.removeEventListener("beforeunload", ask);
  }, []);
}

import { createContext, type ComponentProps, type SubmitEvent, useContext, useRef, useState } from "react";
import { useRevalidator } from "react-router";
import { leaveTo, Problem } from "./api.ts";

/** What a page says after a change: good news or what to fix. */
export interface Said {
  notice?: string;
  problem?: string;
}

export function Says({ said }: { said: Said | null }) {
  if (said?.problem) return <p className="problem" role="alert">{said.problem}</p>;
  if (said?.notice) return <p className="notice" role="status">{said.notice}</p>;
  return null;
}

/** Shows a message at the bottom of the screen, for trouble no form has its own words for. */
export const Trouble = createContext<(message: string | null) => void>(() => {});

interface Props extends Omit<ComponentProps<"form">, "onSubmit"> {
  /** Makes the change. `button` is the value of the button they pressed. Text it returns is shown as good news. */
  send: (form: FormData, button: string) => Promise<string | void>;
  /** Words for the problems this form can have. */
  problems?: Record<string, string | ((fields: string[]) => string)>;
  say?: (said: Said | null) => void;
  /** Empties the boxes afterwards, for forms that add something. */
  adds?: boolean;
}

/** Sends a change, then loads the page's data again so everyone sees what was really saved. */
export function SaveForm({ send, problems = {}, say, adds = false, ...rest }: Props) {
  const { revalidate } = useRevalidator();
  const trouble = useContext(Trouble);
  const sending = useRef(false);
  const [busy, setBusy] = useState(false);

  async function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    if (sending.current) return; // A second tap while the first is on its way.
    const form = event.currentTarget;
    const button = event.nativeEvent.submitter;
    sending.current = true;
    setBusy(true);
    say?.(null);
    trouble(null);
    try {
      const notice = await send(new FormData(form), button instanceof HTMLButtonElement ? button.value : "");
      if (notice) say?.({ notice });
      if (adds) form.reset();
      form.closest("details")?.removeAttribute("open");
      await revalidate();
    } catch (e) {
      const words = e instanceof Problem ? problems[e.kind] : undefined;
      if (e instanceof Problem && e.status === 401) await leaveTo("/login");
      else if (words) say?.({ problem: typeof words === "string" ? words : words((e as Problem).fields) });
      else trouble(explain(e));
      // Something may have changed since the page was opened, so show what is there now.
      if (e instanceof Problem) await revalidate();
    } finally {
      sending.current = false;
      setBusy(false);
    }
  }

  return <form {...rest} aria-busy={busy} onSubmit={submit} />;
}

function explain(e: unknown): string {
  if (!(e instanceof Problem)) return "That didn't save. Check your connection and try again.";
  if (e.status === 400) return "That didn't save. Check what you typed and try again.";
  if (e.status === 404) return "That isn't there anymore.";
  return "That didn't save. Try again in a minute.";
}

/** What someone typed or picked in one box. */
export const typed = (form: FormData, box: string) => String(form.get(box) ?? "");
export const picked = (form: FormData, box: string) => form.get(box) as File;

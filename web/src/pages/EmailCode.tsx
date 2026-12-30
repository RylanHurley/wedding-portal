import { type ReactNode, useState } from "react";
import { useNavigate } from "react-router";
import { leaveTo, post } from "../api.ts";
import { useMe } from "../Page.tsx";
import { type Said, SaveForm, Says, typed } from "../SaveForm.tsx";
import type { Next } from "../types.ts";

const TOO_MANY = "That's a lot of codes. Wait an hour, or use Google.";

/** Asks for a code by email. Without a wedding code they typed a moment ago, `useAskForCode` sends them back to that. */
export function useAskForCode() {
  const navigate = useNavigate();
  return async (email: string, name: string | null, joining: boolean) => {
    try {
      const { next } = await post<Next>("/api/login/email", { email, name: name || null, joining });
      // The planner's own address goes to Google.
      if (next.startsWith("/oauth2/")) await leaveTo(next);
      else await navigate(next);
    } catch (e) {
      const problem = joinProblem(e);
      if (!problem) throw e;
      await navigate(`/join?problem=${problem}`);
    }
  };
}

function joinProblem(e: unknown): string | null {
  const kind = e instanceof Error ? e.message : "";
  return ["START_OVER", "WRONG_CODE", "CODE_USED_UP"].includes(kind) ? kind : null;
}

/** Google first, then email if the site can send any. `children` are the boxes above the button. */
export function WaysIn({ joining, or, children }: { joining: boolean; or: string; children: ReactNode }) {
  const [said, say] = useState<Said | null>(null);
  const ask = useAskForCode();
  return (
    <>
      <Says said={said} />
      <div className="stack">
        <a className="button" href="/oauth2/authorization/google">Continue with Google</a>
      </div>
      {useMe().emailReady && (
        <>
          <p className="or">{or}</p>
          <SaveForm
            className="stack"
            say={say}
            problems={{ TOO_MANY }}
            send={(form) => ask(typed(form, "email"), typed(form, "name"), joining)}
          >
            {children}
            <label htmlFor="email">Email</label>
            <input id="email" name="email" type="email" maxLength={254} autoComplete="email" required />
            <button className="second">Email me a code</button>
          </SaveForm>
        </>
      )}
      <p className="note"><a href="/privacy">What this site keeps about you</a></p>
    </>
  );
}

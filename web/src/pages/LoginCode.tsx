import { useState } from "react";
import { Link, useLoaderData } from "react-router";
import { leaveTo, post } from "../api.ts";
import { Page } from "../Page.tsx";
import { type Said, SaveForm, Says, typed } from "../SaveForm.tsx";
import type { EmailStep, Next } from "../types.ts";
import { useAskForCode } from "./EmailCode.tsx";

const PROBLEMS = {
  WRONG: "That code didn't match. Try again.",
  OVER: "That code doesn't work anymore. Send a new one below.",
};

export function LoginCode() {
  const step = useLoaderData<EmailStep>();
  const [said, say] = useState<Said | null>(null);
  const ask = useAskForCode();
  return (
    <Page title="Check your email" paper kind="center">
      <h1>Check your email</h1>
      {step.joining ? (
        <p>We sent a 6-digit code to <strong>{step.email}</strong>.</p>
      ) : (
        <p>If <strong>{step.email}</strong> has an account, a 6-digit code is on its way.</p>
      )}
      <SaveForm
        className="stack"
        say={say}
        problems={PROBLEMS}
        send={async (form) => leaveTo((await post<Next>("/api/login/code", { code: typed(form, "code") })).next)}
      >
        <label htmlFor="code">6-digit code</label>
        <input
          id="code"
          name="code"
          className="code"
          inputMode="numeric"
          autoComplete="one-time-code"
          maxLength={20}
          required
          autoFocus
        />
        <Says said={said} />
        <button>Continue</button>
      </SaveForm>
      <p className="note">Nothing after a minute? Check your spam folder.</p>
      <SaveForm
        say={say}
        problems={{ TOO_MANY: "That's a lot of codes. Wait an hour, or use Google." }}
        send={async () => {
          await ask(step.email, step.name, step.joining);
          return "We sent a new code.";
        }}
      >
        <button className="quiet">Send a new code</button>
      </SaveForm>
      {!step.joining && (
        <p className="note">First time here? <Link to="/join">Type your wedding code</Link> first.</p>
      )}
      <p><Link to={step.joining ? "/join/account" : "/login"}>Use a different email</Link></p>
    </Page>
  );
}

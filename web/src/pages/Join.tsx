import { useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router";
import { leaveTo, post } from "../api.ts";
import { Page, useMe } from "../Page.tsx";
import { type Said, SaveForm, Says, typed } from "../SaveForm.tsx";
import type { Next } from "../types.ts";

const PROBLEMS: Record<string, string> = {
  START_OVER: "That took a while, so type your code one more time.",
  WRONG_CODE: "That code didn't match. Check it against your planner's message.",
  CODE_USED_UP: "That code has already been used by two people. Ask your planner to let you in, then type it again.",
  LOCKED: "Too many tries. Wait an hour, or ask your planner for help.",
};

export function Join() {
  const me = useMe();
  const navigate = useNavigate();
  // Someone sent back here from a later step sees why.
  const [address] = useSearchParams();
  const [said, say] = useState<Said | null>({ problem: PROBLEMS[address.get("problem") ?? ""] });
  const signedIn = me.role !== null;
  return (
    <Page title="Enter your code" paper bar={signedIn} kind="sign">
      {!signedIn && <p className="business"><a href="/">{me.businessName}</a></p>}
      <h1>Enter your code</h1>
      <p>It's in the message from your planner.</p>
      <SaveForm
        className="stack"
        say={say}
        problems={PROBLEMS}
        send={async (form) => {
          const { next } = await post<Next>("/api/join", { code: typed(form, "code") });
          await (next === "/home" ? leaveTo(next) : navigate(next));
        }}
      >
        <label htmlFor="code">Code</label>
        <input
          id="code"
          name="code"
          className="code"
          placeholder="XXXX-XXXX"
          maxLength={20}
          required
          autoFocus
          autoComplete="off"
          autoCapitalize="characters"
          spellCheck={false}
        />
        <Says said={said} />
        <button>Continue</button>
      </SaveForm>
      {!signedIn && <p className="foot">Already have an account? <Link to="/login">Log in</Link></p>}
    </Page>
  );
}

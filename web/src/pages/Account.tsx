import { useLoaderData } from "react-router";
import { Page } from "../Page.tsx";
import type { Invited } from "../types.ts";
import { WaysIn } from "./EmailCode.tsx";

/** For someone who just typed a working wedding code. */
export function Account() {
  const { wedding } = useLoaderData<Invited>();
  return (
    <Page title="Make your account" paper kind="sign">
      <p className="business">You're invited to</p>
      <h1 className="names">{wedding}</h1>
      <p>Make your account and you're in.</p>
      <WaysIn joining or="or use your email">
        <label htmlFor="name">Your name</label>
        <input id="name" name="name" maxLength={120} autoComplete="name" required />
      </WaysIn>
    </Page>
  );
}

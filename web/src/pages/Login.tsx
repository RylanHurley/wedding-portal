import { Link, useSearchParams } from "react-router";
import { Page } from "../Page.tsx";
import { WaysIn } from "./EmailCode.tsx";

export function Login() {
  const [address] = useSearchParams();
  return (
    <Page title="Login" paper kind="center">
      <h1>Welcome back</h1>
      {address.has("error") && <p className="problem" role="alert">That sign-in didn't work. Please try again.</p>}
      <WaysIn joining={false} or="or">{null}</WaysIn>
      <section className="first">
        <h2>First time here?</h2>
        <p>Your planner sent you a code.</p>
        <p><Link to="/join">Enter your code</Link></p>
      </section>
    </Page>
  );
}

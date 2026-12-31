import { Link, useSearchParams } from "react-router";
import { Page, useMe } from "../Page.tsx";
import { WaysIn } from "./EmailCode.tsx";

export function Login() {
  const me = useMe();
  const [address] = useSearchParams();
  return (
    <Page title="Login" paper kind="sign">
      <p className="business"><a href="/">{me.businessName}</a></p>
      <h1>Log in</h1>
      {address.has("error") && <p className="problem" role="alert">That sign-in didn't work. Please try again.</p>}
      <WaysIn joining={false} or="or">{null}</WaysIn>
      <p className="foot">Have a wedding code? <Link to="/join">Enter your code</Link></p>
    </Page>
  );
}

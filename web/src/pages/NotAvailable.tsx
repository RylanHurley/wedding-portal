import { Page } from "../Page.tsx";

/** The same page for "doesn't exist" and "not yours", so nobody can learn which weddings are real. */
export function NotAvailable() {
  return (
    <Page title="Page not available" paper kind="center">
      <h1>This page isn't available</h1>
      <p>The link may be wrong, or it may not be shared with you.</p>
      <a className="button" href="/home">Go to my page</a>
    </Page>
  );
}

export function DidNotLoad() {
  return (
    <Page title="Page didn't load" paper kind="center">
      <h1>This page didn't load</h1>
      <p>Check your connection and try again.</p>
      <button onClick={() => window.location.reload()}>Try again</button>
    </Page>
  );
}

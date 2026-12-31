import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { createBrowserRouter } from "react-router";
import { RouterProvider } from "react-router/dom";
import { routes } from "./routes.tsx";

// The back button can bring back a page as it was, even after signing out. Ask the server again instead.
window.addEventListener("pageshow", (event) => {
  if (event.persisted) window.location.reload();
});

const router = createBrowserRouter(routes);

function show() {
  createRoot(document.getElementById("root")!).render(<StrictMode><RouterProvider router={router} /></StrictMode>);
}

// The server put the business name in the root. It stays until the first page has its data, so nothing goes blank.
if (router.state.initialized) show();
else {
  const stop = router.subscribe(({ initialized }) => {
    if (!initialized) return;
    stop();
    show();
  });
}

import { type ComponentProps, useState } from "react";
import { Link, useLoaderData } from "react-router";
import { put, remove, upload } from "../api.ts";
import { Page } from "../Page.tsx";
import { picked, type Said, SaveForm, Says, typed } from "../SaveForm.tsx";
import type { Site } from "../types.ts";

const BOXES = ["name", "tagline", "about", "email", "phone", "instagram", "facebook", "tiktok"] as const;

const PHOTO_PROBLEMS = {
  EMPTY: "That file couldn't be opened as a photo. Try a JPEG or PNG.",
  NOT_A_PHOTO: "That file couldn't be opened as a photo. Try a JPEG or PNG.",
  TOO_BIG: "That photo is over 25 MB. Try a smaller version.",
};

export function Website() {
  const page = useLoaderData<Site>();
  const [said, say] = useState<Said | null>(null);
  const [photoSaid, sayPhoto] = useState<Said | null>(null);
  const box = (name: (typeof BOXES)[number]) => ({ id: name, name, defaultValue: page[name] });
  const social: ComponentProps<"input"> = { maxLength: 300, autoCapitalize: "none", spellCheck: false };
  return (
    <Page title="Your website" bar kind="work">
      <p><Link to="/planner">All weddings</Link></p>
      <h1>Your website</h1>
      <p>Anyone can see this. Boxes you leave empty don't show. <a href="/" target="_blank">Look at it</a></p>
      <Says said={said} />

      <SaveForm
        className="panel note-form pairs"
        key={JSON.stringify(BOXES.map((name) => page[name]))}
        say={(what) => {
          say(what);
          // The message is above a long form, so bring it into view.
          if (what) window.scrollTo(0, 0);
        }}
        problems={{
          LINKS: (wrong) =>
            `Not saved yet. Check ${wrong.join(" and ")}: use your name there, or paste the link to your page.`,
        }}
        send={async (form) => {
          await put("/api/planner/website", Object.fromEntries(BOXES.map((name) => [name, typed(form, name)])));
          return "Saved. Your website shows it now.";
        }}
      >
        <div className="wide"><label htmlFor="name">Business name</label><input {...box("name")} maxLength={80} required /></div>
        <div className="wide">
          <label htmlFor="tagline">One line under your name</label>
          <input {...box("tagline")} maxLength={120} placeholder="Weddings and private events" />
        </div>
        <div className="wide"><label htmlFor="about">About you</label><textarea {...box("about")} rows={8} maxLength={5000} /></div>
        <div><label htmlFor="email">Email</label><input {...box("email")} type="email" maxLength={254} /></div>
        <div><label htmlFor="phone">Phone</label><input {...box("phone")} type="tel" maxLength={40} /></div>
        <div><label htmlFor="instagram">Instagram name or link</label><input {...box("instagram")} {...social} /></div>
        <div><label htmlFor="facebook">Facebook name or link</label><input {...box("facebook")} {...social} /></div>
        <div><label htmlFor="tiktok">TikTok name or link</label><input {...box("tiktok")} {...social} /></div>
        <div className="actions wide"><button>Save</button></div>
      </SaveForm>

      <section className="panel">
        <h2>Photo</h2>
        <p>One photo, in the middle of the page. Tall ones fit best.</p>
        <Says said={photoSaid} />
        {page.photoVersion && (
          <img className="small-photo" src={`/photo?v=${page.photoVersion}`} alt="The photo on your website now" />
        )}
        <SaveForm
          className="line two"
          adds
          say={sayPhoto}
          problems={PHOTO_PROBLEMS}
          send={async (form) => {
            await upload("PUT", "/api/planner/website/photo", picked(form, "file"));
            return "Your new photo is on the website.";
          }}
        >
          <div>
            <label htmlFor="photo">{page.photoVersion ? "New photo" : "Add a photo"}</label>
            <input id="photo" name="file" type="file" accept="image/jpeg,image/png" required />
          </div>
          <button>Upload</button>
        </SaveForm>
        {page.photoVersion && (
          <SaveForm say={sayPhoto} send={() => remove("/api/planner/website/photo")}><button className="quiet">Remove photo</button></SaveForm>
        )}
      </section>
    </Page>
  );
}

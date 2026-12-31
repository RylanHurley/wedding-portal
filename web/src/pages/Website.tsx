import { type ComponentProps, useState } from "react";
import { Link, useLoaderData } from "react-router";
import { put, remove, upload } from "../api.ts";
import { picked, type Said, SaveForm, Says, typed } from "../SaveForm.tsx";
import type { Site, Spot } from "../types.ts";
import { PlannerPage } from "./PlannerPage.tsx";

const BOXES = ["name", "tagline", "about", "email", "phone", "instagram", "facebook", "tiktok"] as const;

const PHOTO_PROBLEMS = {
  EMPTY: "That file couldn't be opened as a photo. Try a JPEG or PNG.",
  NOT_A_PHOTO: "That file couldn't be opened as a photo. Try a JPEG or PNG.",
  TOO_BIG: "That photo is over 25 MB. Try a smaller version.",
};

const SPOTS: { spot: Spot; title: string; hint: string }[] = [
  { spot: "ABOUT", title: "Next to About", hint: "You, close up. Shown a little taller than wide." },
  { spot: "WIDE", title: "Wide photo", hint: "A room, a table or a view." },
  { spot: "TALL", title: "Tall photo", hint: "Flowers, a dress or a doorway." },
];

interface PhotoProps {
  title: string;
  hint: string;
  /** Not there for the main photo. */
  spot?: Spot | null;
  version: string;
  /** What is in it, for people who can't see it. */
  words: string;
}

/** One spot for a photo on the website. */
function Photo({ title, hint, spot = null, version, words }: PhotoProps) {
  const [said, say] = useState<Said | null>(null);
  // Where everyone sees it. The planner's own address is built the same way.
  const address = spot ? `/photo/${spot}` : "/photo";
  const id = address.slice(1).replace("/", "-");
  const mine = `/api/planner/website${address}`;
  return (
    <section aria-labelledby={`${id}-title`}>
      <h3 id={`${id}-title`}>{title}</h3>
      <p>{hint}</p>
      <Says said={said} />
      {version && <img className="small-photo" src={`${address}?v=${version}`} alt={`${title} on your website now`} />}
      <SaveForm
        className="line two"
        adds
        say={say}
        problems={PHOTO_PROBLEMS}
        send={async (form) => {
          await upload("PUT", mine, picked(form, "file"));
          return "Your new photo is on the website.";
        }}
      >
        <div>
          <label htmlFor={id}>{version ? "New photo" : "Add a photo"}</label>
          <input id={id} name="file" type="file" accept="image/jpeg,image/png" required />
        </div>
        <button>Upload</button>
      </SaveForm>
      {version && (
        <SaveForm
          className="line two"
          key={version + words}
          say={say}
          send={async (form) => {
            await put("/api/planner/website/photo-words", { spot, words: typed(form, "words") });
            return "Saved.";
          }}
        >
          <div>
            <label htmlFor={`${id}-words`}>What's in it, for people who can't see it</label>
            <input id={`${id}-words`} name="words" maxLength={200} defaultValue={words} placeholder="A table set in blush and gold" />
          </div>
          <button className="second">Save description</button>
        </SaveForm>
      )}
      {version && <SaveForm say={say} send={() => remove(mine)}><button className="quiet">Remove photo</button></SaveForm>}
    </section>
  );
}

export function Website() {
  const page = useLoaderData<Site>();
  const [said, say] = useState<Said | null>(null);
  const box = (name: (typeof BOXES)[number]) => ({ id: name, name, defaultValue: page[name] });
  const social: ComponentProps<"input"> = { maxLength: 300, autoCapitalize: "none", spellCheck: false };
  return (
    <PlannerPage title="Your website">
      <p className="narrow"><Link to="/planner">All weddings</Link></p>
      <h1>Your website</h1>
      <p>Anyone can see this. Boxes you leave empty don't show. Only your phone number stays private. <a href="/" target="_blank">Look at it</a></p>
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
        <div><label htmlFor="phone">Phone (only couples who joined see it)</label><input {...box("phone")} type="tel" maxLength={40} /></div>
        <div><label htmlFor="instagram">Instagram name or link</label><input {...box("instagram")} {...social} /></div>
        <div><label htmlFor="facebook">Facebook name or link</label><input {...box("facebook")} {...social} /></div>
        <div><label htmlFor="tiktok">TikTok name or link</label><input {...box("tiktok")} {...social} /></div>
        <div className="actions wide"><button>Save</button></div>
      </SaveForm>

      <section className="panel">
        <h2>Photos</h2>
        <p>Spots you leave empty don't show. JPEG or PNG.</p>
        <Photo title="Main photo" hint="The big one near the top. It also shows when someone shares your link." version={page.photoVersion} words={page.photoWords} />
        {SPOTS.map(({ spot, title, hint }) => (
          <Photo key={spot} title={title} hint={hint} spot={spot} version={page.extraPhotos[spot] ?? ""} words={page.extraPhotoWords[spot] ?? ""} />
        ))}
      </section>
    </PlannerPage>
  );
}

// Written by server/localdev/types.py. Change the answers there, not this file.

export interface Agreement {
  personId: string;
  number: number;
  typedName: string;
  email: string;
  agreedOn: string;
}

export type Audience = "COUPLE" | "PLANNER";

export interface CalendarDay {
  date: string;
  inMonth: boolean;
  today: boolean;
  weddings: string[];
  tasks: DayTask[];
}

export interface ChecklistItem {
  id: string;
  title: string;
  amount: number | null;
  unit: Unit | null;
  forCouple: boolean;
}

export interface CoupleCalendar {
  previewOf: string | null;
  month: MonthPage;
}

export interface CoupleDocument {
  id: string;
  title: string;
  updatedOn: string;
  needsYourOk: boolean;
}

export interface CoupleDocumentPage {
  id: string;
  title: string;
  weddingName: string;
  previewOf: string | null;
  updatedOn: string;
  version: number;
  body: string;
  canAgree: boolean;
  agreedAs: string | null;
  agreedOn: string | null;
}

export interface CoupleFile {
  id: string;
  name: string;
  size: string;
}

export interface CoupleLink {
  id: string;
  title: string;
  url: string;
}

export interface CoupleTask {
  id: string;
  title: string;
  dueDate: string | null;
  done: boolean;
  late: boolean;
}

export interface CoupleWedding {
  id: string;
  name: string;
  previewOf: string | null;
  invitation: Invitation;
  tasks: CoupleTask[];
  later: CoupleTask[];
  finished: CoupleTask[];
  questions: Question[];
  documents: CoupleDocument[];
  files: CoupleFile[];
  pictures: CoupleFile[];
  links: CoupleLink[];
  payments: Payment[];
  plannerPhone: string;
}

export interface DayTask {
  title: string;
  done: boolean;
  late: boolean;
  weddingId: string | null;
  weddingName: string | null;
  forCouple: boolean;
}

export interface DocumentLine {
  id: string;
  title: string;
  published: boolean;
  unpublishedChanges: boolean;
  audience: Audience;
}

export interface EmailStep {
  email: string;
  name: string | null;
  joining: boolean;
}

export interface Invitation {
  first: string;
  second: string | null;
  day: string | null;
  year: string | null;
  place: string | null;
  daysToGo: number | null;
}

export interface Invited {
  wedding: string;
}

export interface Made {
  id: string;
}

export interface Me {
  role: "PLANNER" | "COUPLE" | null;
  businessName: string;
  emailReady: boolean;
  formToken: string;
}

export interface Member {
  id: string;
  personId: string;
  name: string;
  email: string;
}

export interface MonthPage {
  title: string;
  previous: string;
  next: string;
  days: CalendarDay[];
}

export interface MyWedding {
  id: string;
  name: string;
  weddingDate: string | null;
}

export interface Next {
  next: string;
}

export interface Payment {
  id: string;
  title: string;
  amount: string;
  dueDate: string | null;
  receivedOn: string | null;
  late: boolean;
}

export interface PlannerDocument {
  id: string;
  title: string;
  weddingId: string;
  weddingName: string;
  editorText: string;
  hasDraft: boolean;
  version: number | null;
  publishedOn: string | null;
  audience: Audience;
  needsAgreement: boolean;
  agreements: Agreement[];
}

export interface PlannerFile {
  id: string;
  name: string;
  size: string;
  audience: Audience;
  uploadedOn: string;
}

export interface PlannerHome {
  tasks: PlannerTask[];
  weddings: WeddingSummary[];
}

export interface PlannerTask {
  id: string;
  title: string;
  dueDate: string | null;
  done: boolean;
  late: boolean;
  weddingId: string;
  weddingName: string;
  forCouple: boolean;
}

export interface PlannerWedding {
  id: string;
  name: string;
  weddingDate: string | null;
  place: string | null;
  openSpots: number;
  turnedAway: boolean;
  joinCode: string;
  joinMessage: string;
  people: Member[];
  tasks: PlannerTask[];
  later: PlannerTask[];
  finished: PlannerTask[];
  questions: Question[];
  documents: DocumentLine[];
  files: PlannerFile[];
  links: SharedLink[];
  payments: Payment[];
  notes: PrivateNote[];
}

export interface PrivateNote {
  id: string;
  body: string;
}

export interface Question {
  id: string;
  words: string;
  answer: string | null;
  answeredBy: string | null;
  answeredOn: string | null;
}

export interface SearchResult {
  kind: string;
  id: string;
  title: string;
  weddingId: string;
  weddingName: string;
}

export interface SharedLink {
  id: string;
  title: string;
  url: string;
  audience: Audience;
}

export interface Site {
  name: string;
  tagline: string;
  about: string;
  email: string;
  phone: string;
  instagram: string;
  facebook: string;
  tiktok: string;
  photoVersion: string;
  photoWords: string;
  extraPhotos: Partial<Record<Spot, string>>;
  extraPhotoWords: Partial<Record<Spot, string>>;
}

export type Spot = "ABOUT" | "WIDE" | "TALL";

export type Unit = "DAYS" | "WEEKS" | "MONTHS";

export interface WeddingSummary {
  id: string;
  name: string;
  weddingDate: string | null;
  people: number;
  questionsWaiting: number;
  turnedAway: boolean;
}

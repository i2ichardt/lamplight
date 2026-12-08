import { create } from "zustand";
import { deleteBook, getChapters, listBooks, putBook } from "@/lib/reader/db";
import { demoBooks } from "@/lib/reader/demo";
import type { BookMeta, Chapter } from "@/lib/reader/model";
import { fileToBook, imageFileToCover } from "@/lib/reader/parse";
import { deviceVoices, speaker } from "@/lib/reader/speech";

const SPEED_KEY = "lamplight-speed";
const VOICE_KEY = "lamplight-voice";
const SEEDED_KEY = "lamplight-seeded";

type Sheet = "chapters" | "bookmarks" | "voices" | null;

type LibraryState = {
  ready: boolean;
  books: BookMeta[];
  openId: string | null;
  chapters: Chapter[] | null;
  playing: boolean;
  speed: number;
  voiceURI: string;
  voices: SpeechSynthesisVoice[];
  error: string | null;
  busy: string | null;
  sheet: Sheet;
  pendingDelete: string | null;
  init: () => Promise<void>;
  addFile: (file: File) => Promise<void>;
  open: (id: string) => Promise<void>;
  close: () => void;
  setCover: (id: string, file: File | null) => Promise<void>;
  askDelete: (id: string | null) => void;
  confirmDelete: () => Promise<void>;
  play: () => void;
  pause: () => void;
  jump: (chapterIndex: number, sentenceIndex: number, origin?: "user" | "speech") => void;
  stepSentence: (delta: number) => void;
  stepChapter: (delta: number) => void;
  toggleBookmark: () => void;
  removeBookmark: (id: string) => void;
  setSpeed: (speed: number) => void;
  setVoiceURI: (uri: string) => void;
  refreshVoices: () => void;
  setSheet: (sheet: Sheet) => void;
  clearError: () => void;
};

function readNumber(key: string, fallback: number) {
  if (typeof localStorage === "undefined") return fallback;
  const raw = localStorage.getItem(key);
  if (raw == null || raw === "") return fallback;
  const value = Number(raw);
  return Number.isFinite(value) && value >= 0.7 && value <= 1.6 ? value : fallback;
}

function currentBook(state: Pick<LibraryState, "books" | "openId">) {
  return state.books.find((book) => book.id === state.openId) ?? null;
}

async function saveMeta(meta: BookMeta) {
  await putBook(meta);
}

export const useLibrary = create<LibraryState>((set, get) => ({
  ready: false,
  books: [],
  openId: null,
  chapters: null,
  playing: false,
  speed: readNumber(SPEED_KEY, 1),
  voiceURI: typeof localStorage === "undefined" ? "" : localStorage.getItem(VOICE_KEY) || "",
  voices: [],
  error: null,
  busy: null,
  sheet: null,
  pendingDelete: null,

  refreshVoices() {
    set({ voices: deviceVoices() });
  },

  async init() {
    if (typeof indexedDB === "undefined") {
      set({ ready: true });
      return;
    }
    let books = await listBooks();
    if (!books.length && !localStorage.getItem(SEEDED_KEY)) {
      for (const demo of demoBooks()) {
        await putBook(demo.meta, demo.chapters);
      }
      localStorage.setItem(SEEDED_KEY, "1");
      books = await listBooks();
    }
    speaker.bind({
      getRate: () => get().speed,
      getVoice: () => get().voices.find((voice) => voice.voiceURI === get().voiceURI) ?? null,
      onPos: (chapterIndex, sentenceIndex) => {
        get().jump(chapterIndex, sentenceIndex, "speech");
      },
      onStop: () => set({ playing: false }),
    });
    set({ books, ready: true, voices: deviceVoices() });
  },

  async addFile(file) {
    set({ busy: "Reading the file…", error: null });
    try {
      const parsed = await fileToBook(file);
      const meta: BookMeta = {
        id: crypto.randomUUID(),
        title: parsed.title,
        author: parsed.author,
        kind: parsed.kind,
        addedAt: Date.now(),
        cover: parsed.cover,
        chapterIndex: 0,
        sentenceIndex: 0,
        bookmarks: [],
        chapterTitles: parsed.chapters.map((chapter) => chapter.title),
      };
      await putBook(meta, parsed.chapters);
      set({ books: [meta, ...get().books], busy: null });
    } catch (error) {
      set({
        busy: null,
        error: error instanceof Error ? error.message : "Could not open that file.",
      });
    }
  },

  async open(id) {
    set({ busy: "Opening…", error: null });
    const chapters = await getChapters(id);
    if (!chapters) {
      set({ busy: null, error: "That book is missing its text." });
      return;
    }
    const book = get().books.find((item) => item.id === id);
    speaker.load(chapters, book?.chapterIndex ?? 0, book?.sentenceIndex ?? 0);
    set({ openId: id, chapters, busy: null, sheet: null, playing: false });
  },

  close() {
    speaker.pause();
    set({ openId: null, chapters: null, playing: false, sheet: null });
  },

  async setCover(id, file) {
    const book = get().books.find((item) => item.id === id);
    if (!book) return;
    const cover = file ? await imageFileToCover(file) : null;
    const next = { ...book, cover };
    await saveMeta(next);
    set({ books: get().books.map((item) => (item.id === id ? next : item)) });
  },

  askDelete(id) {
    set({ pendingDelete: id });
  },

  async confirmDelete() {
    const id = get().pendingDelete;
    if (!id) return;
    if (get().openId === id) get().close();
    await deleteBook(id);
    set({ books: get().books.filter((book) => book.id !== id), pendingDelete: null });
  },

  play() {
    const { chapters, openId } = get();
    const book = currentBook(get());
    if (!chapters || !book || !openId) return;
    speaker.load(chapters, book.chapterIndex, book.sentenceIndex);
    const ok = speaker.play();
    set({ playing: ok, error: ok ? null : "Speech is not available in this browser." });
  },

  pause() {
    speaker.pause();
    set({ playing: false });
  },

  jump(chapterIndex, sentenceIndex, origin: "user" | "speech" = "user") {
    const book = currentBook(get());
    const chapters = get().chapters;
    if (!book || !chapters) return;
    const ci = Math.max(0, Math.min(chapterIndex, chapters.length - 1));
    const si = Math.max(0, Math.min(sentenceIndex, (chapters[ci]?.sentences.length ?? 1) - 1));
    if (book.chapterIndex !== ci || book.sentenceIndex !== si) {
      const next = { ...book, chapterIndex: ci, sentenceIndex: si };
      set({ books: get().books.map((item) => (item.id === book.id ? next : item)) });
      void saveMeta(next);
    }
    if (origin === "speech") return;
    if (get().playing) speaker.seek(ci, si);
    else speaker.load(chapters, ci, si);
  },

  stepSentence(delta) {
    const book = currentBook(get());
    const chapters = get().chapters;
    if (!book || !chapters?.length) return;
    let ci = book.chapterIndex;
    let si = book.sentenceIndex + delta;
    while (si < 0 && ci > 0) {
      ci -= 1;
      si = chapters[ci].sentences.length - 1;
    }
    while (chapters[ci] && si >= chapters[ci].sentences.length && ci < chapters.length - 1) {
      ci += 1;
      si = 0;
    }
    si = Math.max(0, Math.min(si, chapters[ci].sentences.length - 1));
    get().jump(ci, si);
  },

  stepChapter(delta) {
    const book = currentBook(get());
    const chapters = get().chapters;
    if (!book || !chapters?.length) return;
    const ci = Math.max(0, Math.min(book.chapterIndex + delta, chapters.length - 1));
    get().jump(ci, 0);
  },

  toggleBookmark() {
    const book = currentBook(get());
    const chapters = get().chapters;
    if (!book || !chapters) return;
    const { chapterIndex, sentenceIndex } = book;
    const existing = book.bookmarks.find(
      (mark) => mark.chapterIndex === chapterIndex && mark.sentenceIndex === sentenceIndex,
    );
    const bookmarks = existing
      ? book.bookmarks.filter((mark) => mark.id !== existing.id)
      : [
          {
            id: crypto.randomUUID(),
            chapterIndex,
            sentenceIndex,
            excerpt: chapters[chapterIndex]?.sentences[sentenceIndex]?.text.slice(0, 90) || "Bookmark",
            createdAt: Date.now(),
          },
          ...book.bookmarks,
        ];
    const next = { ...book, bookmarks };
    set({ books: get().books.map((item) => (item.id === book.id ? next : item)) });
    void saveMeta(next);
  },

  removeBookmark(id) {
    const book = currentBook(get());
    if (!book) return;
    const next = { ...book, bookmarks: book.bookmarks.filter((mark) => mark.id !== id) };
    set({ books: get().books.map((item) => (item.id === book.id ? next : item)) });
    void saveMeta(next);
  },

  setSpeed(speed) {
    localStorage.setItem(SPEED_KEY, String(speed));
    set({ speed });
  },

  setVoiceURI(uri) {
    localStorage.setItem(VOICE_KEY, uri);
    set({ voiceURI: uri });
  },

  setSheet(sheet) {
    set({ sheet });
  },

  clearError() {
    set({ error: null });
  },
}));

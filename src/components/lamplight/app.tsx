import { useEffect, useRef, useState, type ReactNode } from "react";
import {
  Bookmark,
  ChevronLeft,
  ChevronsLeft,
  ChevronsRight,
  Headphones,
  ImagePlus,
  List,
  Pause,
  Play,
  Plus,
  SkipBack,
  SkipForward,
  Square,
  Trash2,
  X,
} from "lucide-react";
import type { BookMeta } from "@/lib/reader/model";
import { playSample, stopSample, VOICE_SAMPLES } from "@/lib/reader/samples";
import { useLibrary } from "@/lib/reader/store";

const KIND_LABEL = { pdf: "PDF", epub: "EPUB", md: "MD" } as const;

export function LamplightApp() {
  const ready = useLibrary((s) => s.ready);
  const init = useLibrary((s) => s.init);
  const refreshVoices = useLibrary((s) => s.refreshVoices);
  const openId = useLibrary((s) => s.openId);

  useEffect(() => {
    void init();
    const synth = window.speechSynthesis;
    const onVoices = () => refreshVoices();
    synth?.addEventListener("voiceschanged", onVoices);
    return () => synth?.removeEventListener("voiceschanged", onVoices);
  }, [init, refreshVoices]);

  if (!ready) {
    return (
      <main className="mx-auto flex min-h-screen max-w-5xl items-center justify-center px-6">
        <p className="text-muted">Opening the shelf…</p>
      </main>
    );
  }

  return (
    <main className="mx-auto min-h-screen max-w-5xl">
      {openId ? <Reader /> : <Library />}
      <Sheets />
      <DeleteDialog />
      <ErrorBanner />
    </main>
  );
}

function Library() {
  const books = useLibrary((s) => s.books);
  const addFile = useLibrary((s) => s.addFile);
  const open = useLibrary((s) => s.open);
  const setCover = useLibrary((s) => s.setCover);
  const askDelete = useLibrary((s) => s.askDelete);
  const setSheet = useLibrary((s) => s.setSheet);
  const busy = useLibrary((s) => s.busy);
  const inputRef = useRef<HTMLInputElement>(null);

  return (
    <div className="px-4 pt-8 pb-16 sm:px-8">
      <header className="flex items-end justify-between gap-4">
        <div>
          <p className="text-sm font-medium tracking-wide text-lamp">Reader</p>
          <h1 className="font-serif text-4xl font-semibold tracking-tight">Lamplight</h1>
          <p className="mt-2 max-w-md text-muted">
            PDF, EPUB, and Markdown. Pick up where the sentence left off.
          </p>
        </div>
        <button
          type="button"
          className="flex h-11 items-center gap-2 rounded-full bg-spine px-4 text-sm font-medium text-lamp-ink"
          onClick={() => setSheet("voices")}
        >
          <Headphones className="size-4" aria-hidden />
          Voices
        </button>
      </header>

      <div className="mt-8">
        <button
          type="button"
          className="flex h-12 items-center gap-2 rounded-full bg-lamp px-5 font-medium text-lamp-ink"
          onClick={() => inputRef.current?.click()}
          disabled={Boolean(busy)}
        >
          <Plus className="size-4" aria-hidden />
          {busy ?? "Add a file"}
        </button>
        <input
          ref={inputRef}
          type="file"
          accept=".pdf,.epub,.md,.markdown,.txt,application/pdf,application/epub+zip,text/markdown,text/plain"
          className="sr-only"
          onChange={(event) => {
            const file = event.target.files?.[0];
            event.target.value = "";
            if (file) void addFile(file);
          }}
        />
      </div>

      {books.length === 0 ? (
        <p className="mt-16 max-w-sm text-muted">
          The shelf is empty. Add a PDF, an EPUB, or a Markdown note.
        </p>
      ) : (
        <ul className="mt-8 grid grid-cols-2 gap-4 sm:grid-cols-3">
          {books.map((book) => (
            <li key={book.id}>
              <BookCard
                book={book}
                onOpen={() => void open(book.id)}
                onCover={(file) => void setCover(book.id, file)}
                onDelete={() => askDelete(book.id)}
              />
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

function BookCard({
  book,
  onOpen,
  onCover,
  onDelete,
}: {
  book: BookMeta;
  onOpen: () => void;
  onCover: (file: File | null) => void;
  onDelete: () => void;
}) {
  const coverRef = useRef<HTMLInputElement>(null);
  const place = book.chapterTitles[book.chapterIndex] ?? "Start";

  return (
    <article className="flex flex-col gap-3">
      <button type="button" onClick={onOpen} className="text-left">
        <Cover book={book} />
        <h2 className="mt-3 line-clamp-2 font-serif text-lg leading-snug font-semibold">{book.title}</h2>
        <p className="mt-1 text-sm text-muted">
          {KIND_LABEL[book.kind]}
          {book.author ? ` · ${book.author}` : ""}
        </p>
        <p className="mt-1 text-sm text-muted">{place}</p>
      </button>
      <div className="flex gap-2">
        <button
          type="button"
          className="flex h-11 flex-1 items-center justify-center gap-2 rounded-full border border-line bg-sheet text-sm"
          onClick={() => coverRef.current?.click()}
        >
          <ImagePlus className="size-4" aria-hidden />
          Cover
        </button>
        {book.cover ? (
          <button
            type="button"
            className="flex h-11 w-11 items-center justify-center rounded-full border border-line bg-sheet"
            aria-label="Remove cover"
            onClick={() => onCover(null)}
          >
            <X className="size-4" aria-hidden />
          </button>
        ) : null}
        <button
          type="button"
          className="flex h-11 w-11 items-center justify-center rounded-full border border-line bg-sheet"
          aria-label={`Remove ${book.title}`}
          onClick={onDelete}
        >
          <Trash2 className="size-4" aria-hidden />
        </button>
        <input
          ref={coverRef}
          type="file"
          accept="image/*"
          className="sr-only"
          onChange={(event) => {
            const file = event.target.files?.[0];
            event.target.value = "";
            if (file) onCover(file);
          }}
        />
      </div>
    </article>
  );
}

function Cover({ book }: { book: BookMeta }) {
  if (book.cover) {
    return (
      <div className="relative aspect-cover overflow-hidden rounded-card border border-line bg-spine">
        <img src={book.cover} alt="" className="h-full w-full object-cover" />
        <span className="absolute top-3 left-3 rounded-full bg-spine px-2 py-1 text-xs font-medium text-lamp-ink">
          {KIND_LABEL[book.kind]}
        </span>
      </div>
    );
  }
  return (
    <div className="flex aspect-cover overflow-hidden rounded-card bg-spine text-lamp-ink">
      <div className="w-3 shrink-0 bg-lamp" />
      <div className="flex flex-col justify-end p-4">
        <span className="text-xs tracking-wide text-lamp-ink/70">{KIND_LABEL[book.kind]}</span>
        <p className="mt-2 font-serif text-2xl leading-tight font-semibold">{book.title}</p>
      </div>
    </div>
  );
}

function Reader() {
  const books = useLibrary((s) => s.books);
  const openId = useLibrary((s) => s.openId);
  const chapters = useLibrary((s) => s.chapters);
  const close = useLibrary((s) => s.close);
  const playing = useLibrary((s) => s.playing);
  const play = useLibrary((s) => s.play);
  const pause = useLibrary((s) => s.pause);
  const jump = useLibrary((s) => s.jump);
  const stepSentence = useLibrary((s) => s.stepSentence);
  const stepChapter = useLibrary((s) => s.stepChapter);
  const toggleBookmark = useLibrary((s) => s.toggleBookmark);
  const setSheet = useLibrary((s) => s.setSheet);
  const speed = useLibrary((s) => s.speed);
  const setSpeed = useLibrary((s) => s.setSpeed);
  const book = books.find((item) => item.id === openId);
  const chapter = chapters?.[book?.chapterIndex ?? 0];
  const activeRef = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    activeRef.current?.scrollIntoView({ block: "center", behavior: "smooth" });
  }, [book?.chapterIndex, book?.sentenceIndex]);

  if (!book || !chapter || !chapters) return null;
  const marked = book.bookmarks.some(
    (mark) => mark.chapterIndex === book.chapterIndex && mark.sentenceIndex === book.sentenceIndex,
  );

  return (
    <div className="lg:grid lg:grid-cols-4">
      <aside className="hidden border-r border-line lg:col-span-1 lg:block">
        <ChapterLinks />
      </aside>
      <div className="pb-64 lg:col-span-3">
        <header className="sticky top-0 z-10 flex items-center gap-2 border-b border-line bg-paper/95 px-3 py-3 backdrop-blur">
          <IconButton label="Back to shelf" onClick={close}>
            <ChevronLeft className="size-5" />
          </IconButton>
          <div className="min-w-0 flex-1">
            <h1 className="truncate font-serif text-lg font-semibold">{book.title}</h1>
            <p className="truncate text-sm text-muted">{chapter.title}</p>
          </div>
          <IconButton label="Chapters" onClick={() => setSheet("chapters")} className="lg:hidden">
            <List className="size-5" />
          </IconButton>
          <IconButton label="Bookmarks" onClick={() => setSheet("bookmarks")}>
            <Bookmark className={`size-5 ${book.bookmarks.length ? "fill-lamp text-lamp" : ""}`} />
          </IconButton>
        </header>

        <article className="mx-auto max-w-2xl px-5 pt-6">
          <h2 className="font-serif text-3xl font-semibold">{chapter.title}</h2>
          <div className="mt-6 space-y-3">
            {chapter.sentences.map((sentence, index) => {
              const active = index === book.sentenceIndex;
              return (
                <button
                  key={`${book.chapterIndex}-${index}`}
                  ref={active ? activeRef : undefined}
                  type="button"
                  onClick={() => jump(book.chapterIndex, index)}
                  className={`block w-full rounded-2xl px-4 py-3 text-left font-serif text-lg leading-relaxed ${
                    active ? "bg-wash" : ""
                  }`}
                >
                  {sentence.text}
                </button>
              );
            })}
          </div>
        </article>

        <div className="fixed inset-x-0 bottom-0 z-20 border-t border-spine bg-spine text-lamp-ink">
          <div className="mx-auto max-w-2xl px-4 pt-3 pb-4">
            <div className="mb-3 flex items-center justify-between gap-3 text-sm text-lamp-ink/70">
              <span className="truncate">{chapter.title}</span>
              <span>
                {book.sentenceIndex + 1} / {chapter.sentences.length}
              </span>
            </div>
            <div className="flex items-center justify-center gap-2">
              <DockButton label="Previous chapter" onClick={() => stepChapter(-1)}>
                <ChevronsLeft className="size-5" />
              </DockButton>
              <DockButton label="Previous sentence" onClick={() => stepSentence(-1)}>
                <SkipBack className="size-5" />
              </DockButton>
              <button
                type="button"
                className="flex h-14 w-14 items-center justify-center rounded-full bg-lamp text-lamp-ink"
                aria-label={playing ? "Pause" : "Play"}
                onClick={() => (playing ? pause() : play())}
              >
                {playing ? <Pause className="size-6" /> : <Play className="size-6" />}
              </button>
              <DockButton label="Next sentence" onClick={() => stepSentence(1)}>
                <SkipForward className="size-5" />
              </DockButton>
              <DockButton label="Next chapter" onClick={() => stepChapter(1)}>
                <ChevronsRight className="size-5" />
              </DockButton>
            </div>
            <div className="mt-3 flex items-center gap-3">
              <label className="flex min-w-0 flex-1 items-center gap-3 text-sm">
                <span className="w-12 shrink-0 text-lamp-ink/70">{speed.toFixed(1)}×</span>
                <input
                  type="range"
                  min={0.7}
                  max={1.6}
                  step={0.1}
                  value={speed}
                  aria-label="Speed"
                  className="w-full accent-lamp"
                  onChange={(event) => setSpeed(Number(event.target.value))}
                />
              </label>
              <button
                type="button"
                className={`flex h-11 items-center gap-2 rounded-full px-3 text-sm ${
                  marked ? "bg-lamp text-lamp-ink" : "bg-lamp-ink/10"
                }`}
                onClick={toggleBookmark}
              >
                <Bookmark className={`size-4 ${marked ? "fill-lamp-ink" : ""}`} />
                Mark
              </button>
              <button
                type="button"
                className="flex h-11 items-center gap-2 rounded-full bg-lamp-ink/10 px-3 text-sm"
                onClick={() => setSheet("voices")}
              >
                <Headphones className="size-4" />
                Voices
              </button>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}

function IconButton({
  label,
  onClick,
  children,
  className = "",
}: {
  label: string;
  onClick: () => void;
  children: ReactNode;
  className?: string;
}) {
  return (
    <button
      type="button"
      aria-label={label}
      onClick={onClick}
      className={`flex h-11 w-11 items-center justify-center rounded-full ${className}`}
    >
      {children}
    </button>
  );
}

function DockButton({ label, onClick, children }: { label: string; onClick: () => void; children: ReactNode }) {
  return (
    <button
      type="button"
      aria-label={label}
      onClick={onClick}
      className="flex h-11 w-11 items-center justify-center rounded-full bg-lamp-ink/10"
    >
      {children}
    </button>
  );
}

function ChapterLinks() {
  const books = useLibrary((s) => s.books);
  const openId = useLibrary((s) => s.openId);
  const chapters = useLibrary((s) => s.chapters);
  const jump = useLibrary((s) => s.jump);
  const setSheet = useLibrary((s) => s.setSheet);
  const book = books.find((item) => item.id === openId);
  if (!book || !chapters) return null;
  return (
    <nav className="px-1 py-2" aria-label="Chapters">
      <ul>
        {chapters.map((chapter, index) => (
          <li key={`${chapter.title}-${index}`}>
            <button
              type="button"
              className={`flex min-h-11 w-full items-center rounded-xl px-3 text-left text-sm ${
                index === book.chapterIndex ? "bg-wash font-medium" : ""
              }`}
              onClick={() => {
                jump(index, 0);
                setSheet(null);
              }}
            >
              {chapter.title}
            </button>
          </li>
        ))}
      </ul>
    </nav>
  );
}

function Sheets() {
  const sheet = useLibrary((s) => s.sheet);
  const setSheet = useLibrary((s) => s.setSheet);
  if (!sheet) return null;
  const title = sheet === "chapters" ? "Chapters" : sheet === "bookmarks" ? "Bookmarks" : "Voices";
  return (
    <div className="fixed inset-0 z-30 flex items-end bg-ink/40" onClick={() => setSheet(null)}>
      <div
        role="dialog"
        aria-label={title}
        className="max-h-screen w-full overflow-y-auto rounded-t-3xl bg-sheet px-4 pt-4 pb-8"
        onClick={(event) => event.stopPropagation()}
      >
        <div className="mb-3 flex items-center justify-between">
          <h2 className="font-serif text-2xl font-semibold">{title}</h2>
          <IconButton label="Close" onClick={() => setSheet(null)}>
            <X className="size-5" />
          </IconButton>
        </div>
        {sheet === "chapters" ? <ChapterLinks /> : null}
        {sheet === "bookmarks" ? <BookmarkList /> : null}
        {sheet === "voices" ? <VoiceShelf /> : null}
      </div>
    </div>
  );
}

function BookmarkList() {
  const books = useLibrary((s) => s.books);
  const openId = useLibrary((s) => s.openId);
  const jump = useLibrary((s) => s.jump);
  const removeBookmark = useLibrary((s) => s.removeBookmark);
  const setSheet = useLibrary((s) => s.setSheet);
  const book = books.find((item) => item.id === openId);
  if (!book) return <p className="text-muted">Open a book to keep a place.</p>;
  if (!book.bookmarks.length) {
    return <p className="text-muted">No bookmarks yet. Mark keeps the sentence you are on.</p>;
  }
  return (
    <ul className="space-y-2">
      {book.bookmarks.map((mark) => (
        <li key={mark.id} className="flex items-stretch gap-2">
          <button
            type="button"
            className="min-h-11 flex-1 rounded-2xl bg-paper px-4 py-3 text-left"
            onClick={() => {
              jump(mark.chapterIndex, mark.sentenceIndex);
              setSheet(null);
            }}
          >
            <span className="block text-xs text-muted">{book.chapterTitles[mark.chapterIndex]}</span>
            <span className="mt-1 block font-serif">{mark.excerpt}</span>
          </button>
          <button
            type="button"
            className="flex w-11 items-center justify-center rounded-2xl bg-paper"
            aria-label="Remove bookmark"
            onClick={() => removeBookmark(mark.id)}
          >
            <Trash2 className="size-4" />
          </button>
        </li>
      ))}
    </ul>
  );
}

function VoiceShelf() {
  const voices = useLibrary((s) => s.voices);
  const voiceURI = useLibrary((s) => s.voiceURI);
  const setVoiceURI = useLibrary((s) => s.setVoiceURI);
  const pause = useLibrary((s) => s.pause);
  const [preview, setPreview] = useState<string | null>(null);

  return (
    <div className="space-y-6">
      <section>
        <h3 className="text-sm font-medium text-muted">Hear before you download</h3>
        <p className="mt-1 text-sm text-muted">
          These are the published neural clips. Reading uses a voice already on this phone.
        </p>
        <ul className="mt-3 space-y-2">
          {VOICE_SAMPLES.map((sample) => {
            const active = preview === sample.id;
            return (
              <li key={sample.id} className="flex items-center gap-3 rounded-2xl bg-paper px-3 py-2">
                <button
                  type="button"
                  className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full bg-lamp text-lamp-ink"
                  aria-label={active ? `Stop ${sample.name}` : `Play ${sample.name}`}
                  onClick={() => {
                    if (active) {
                      stopSample();
                      setPreview(null);
                      return;
                    }
                    pause();
                    setPreview(sample.id);
                    playSample(sample.url, () => setPreview(null));
                  }}
                >
                  {active ? <Square className="size-4" /> : <Play className="size-4" />}
                </button>
                <div className="min-w-0">
                  <p className="font-medium">
                    {sample.name}{" "}
                    <span className="font-normal text-muted">
                      {sample.engine} · {sample.locale}
                    </span>
                  </p>
                  <p className="text-sm text-muted">{sample.note}</p>
                </div>
              </li>
            );
          })}
        </ul>
      </section>
      <section>
        <h3 className="text-sm font-medium text-muted">Read with</h3>
        {voices.length === 0 ? (
          <p className="mt-2 text-sm text-muted">This browser has not listed a device voice yet.</p>
        ) : (
          <ul className="mt-2 max-h-56 space-y-1 overflow-y-auto">
            {voices.map((voice) => (
              <li key={voice.voiceURI || voice.name}>
                <button
                  type="button"
                  className={`flex min-h-11 w-full items-center rounded-xl px-3 text-left text-sm ${
                    voice.voiceURI === voiceURI ? "bg-wash font-medium" : ""
                  }`}
                  onClick={() => setVoiceURI(voice.voiceURI)}
                >
                  {voice.name}
                  <span className="ml-2 text-muted">{voice.lang}</span>
                </button>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}

function DeleteDialog() {
  const pending = useLibrary((s) => s.pendingDelete);
  const books = useLibrary((s) => s.books);
  const askDelete = useLibrary((s) => s.askDelete);
  const confirmDelete = useLibrary((s) => s.confirmDelete);
  const book = books.find((item) => item.id === pending);
  if (!book) return null;
  return (
    <div className="fixed inset-0 z-40 flex items-end justify-center bg-ink/40 p-4 sm:items-center">
      <div role="dialog" aria-label="Remove book" className="w-full max-w-sm rounded-3xl bg-sheet p-5">
        <h2 className="font-serif text-2xl font-semibold">Remove this book?</h2>
        <p className="mt-2 text-muted">{book.title} leaves the shelf on this device.</p>
        <div className="mt-5 flex gap-3">
          <button
            type="button"
            className="h-12 flex-1 rounded-full border border-line"
            onClick={() => askDelete(null)}
          >
            Keep
          </button>
          <button
            type="button"
            className="h-12 flex-1 rounded-full bg-lamp font-medium text-lamp-ink"
            onClick={() => void confirmDelete()}
          >
            Remove
          </button>
        </div>
      </div>
    </div>
  );
}

function ErrorBanner() {
  const error = useLibrary((s) => s.error);
  const clearError = useLibrary((s) => s.clearError);
  if (!error) return null;
  return (
    <div className="fixed inset-x-4 top-4 z-40 mx-auto flex max-w-lg items-start gap-3 rounded-2xl bg-spine px-4 py-3 text-lamp-ink">
      <p className="flex-1 text-sm">{error}</p>
      <button type="button" className="h-11 shrink-0 px-2 text-sm" onClick={clearError}>
        Close
      </button>
    </div>
  );
}

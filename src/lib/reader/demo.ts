import type { BookMeta, Chapter } from "@/lib/reader/model";
import { splitSentences } from "@/lib/reader/parse";

function chaptersFrom(sections: { title: string; body: string }[]): Chapter[] {
  return sections.map((section) => ({
    title: section.title,
    sentences: splitSentences(section.body).map((text) => ({ text })),
  }));
}

function paintCover(title: string, kicker: string): string | null {
  if (typeof document === "undefined") return null;
  const canvas = document.createElement("canvas");
  canvas.width = 480;
  canvas.height = 680;
  const ctx = canvas.getContext("2d");
  if (!ctx) return null;
  ctx.fillStyle = "#241e18";
  ctx.fillRect(0, 0, 480, 680);
  ctx.fillStyle = "#c4622d";
  ctx.fillRect(0, 0, 28, 680);
  ctx.fillStyle = "#fff6ee";
  ctx.font = "600 22px Outfit, sans-serif";
  ctx.fillText(kicker.toUpperCase(), 56, 120);
  ctx.font = "600 54px Georgia, serif";
  const words = title.split(" ");
  let line = "";
  let y = 220;
  for (const word of words) {
    const next = line ? `${line} ${word}` : word;
    if (ctx.measureText(next).width > 360) {
      ctx.fillText(line, 56, y);
      line = word;
      y += 64;
    } else {
      line = next;
    }
  }
  if (line) ctx.fillText(line, 56, y);
  ctx.fillStyle = "#c4622d";
  ctx.fillRect(56, y + 36, 72, 6);
  return canvas.toDataURL("image/jpeg", 0.86);
}

const ferry = chaptersFrom([
  {
    title: "The landing",
    body: "The last ferry of the evening bumped the pilings and settled. Mara kept her coat closed against the river wind and watched the lamp on the cabin roof swing. A boy in a red cap took tickets without looking up. She had the return half of hers folded in a book she did not mean to finish tonight.",
  },
  {
    title: "A lamp on the water",
    body: "Halfway across, the city thinned to a string of windows. Someone two benches over was reading aloud, quietly, as if the page might spook. The voice was steady. It made the dark water sound nearer than it was. Mara closed her eyes and counted the pauses between sentences.",
  },
  {
    title: "The return ticket",
    body: "On the far dock she did not get off at once. The lamp kept its small circle, and the river kept moving through it. She unfolded the ticket, smoothed the crease, and put it back. There would be another boat. She wanted to hear the end of the chapter first.",
  },
]);

const notes = chaptersFrom([
  {
    title: "Why the margin",
    body: "Write the thought where the sentence stopped you. A margin is a hallway, not a verdict. If the note outgrows the page, it wanted to be its own paragraph anyway.",
  },
  {
    title: "What to skip",
    body: "Skip the code fence. Skip the web address hiding behind a link. Keep the words a person would actually say out loud. Headings are doors. Stop at the door, then walk through.",
  },
  {
    title: "Leaving a mark",
    body: "A bookmark is a promise to the future reader, who is also you. Name the place by the sentence, not by a feeling you will not remember. Then go on, or stop. Both are reading.",
  },
]);

export function demoBooks(): { meta: BookMeta; chapters: Chapter[] }[] {
  const now = Date.now();
  const ferryMeta: BookMeta = {
    id: "demo-ferry",
    title: "The Night Ferry",
    author: "Shelf copy",
    kind: "md",
    addedAt: now,
    cover: paintCover("The Night Ferry", "Shelf copy"),
    chapterIndex: 0,
    sentenceIndex: 0,
    bookmarks: [],
    chapterTitles: ferry.map((chapter) => chapter.title),
  };
  const notesMeta: BookMeta = {
    id: "demo-notes",
    title: "Margin Notes",
    author: "Shelf copy",
    kind: "md",
    addedAt: now - 1000,
    cover: null,
    chapterIndex: 0,
    sentenceIndex: 0,
    bookmarks: [],
    chapterTitles: notes.map((chapter) => chapter.title),
  };
  return [
    { meta: ferryMeta, chapters: ferry },
    { meta: notesMeta, chapters: notes },
  ];
}

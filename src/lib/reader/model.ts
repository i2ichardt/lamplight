export type Kind = "pdf" | "epub" | "md";

export type Sentence = { text: string };

export type Chapter = {
  title: string;
  sentences: Sentence[];
};

export type Bookmark = {
  id: string;
  chapterIndex: number;
  sentenceIndex: number;
  excerpt: string;
  createdAt: number;
};

export type BookMeta = {
  id: string;
  title: string;
  author: string;
  kind: Kind;
  addedAt: number;
  cover: string | null;
  chapterIndex: number;
  sentenceIndex: number;
  bookmarks: Bookmark[];
  chapterTitles: string[];
};

export type ParsedBook = {
  title: string;
  author: string;
  cover: string | null;
  chapters: Chapter[];
};

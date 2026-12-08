import JSZip from "jszip";
import type { Chapter, ParsedBook } from "@/lib/reader/model";

export function splitSentences(text: string): string[] {
  const clean = text.replace(/\s+/g, " ").trim();
  if (!clean) return [];
  const parts = clean.split(/(?<=[.!?]["”’]?)\s+(?=[A-Z0-9“"‘'])/);
  const out: string[] = [];
  for (const part of parts) {
    const bit = part.trim();
    if (!bit) continue;
    if (bit.length <= 320) {
      out.push(bit);
      continue;
    }
    for (let i = 0; i < bit.length; i += 240) {
      const slice = bit.slice(i, i + 240).trim();
      if (slice) out.push(slice);
    }
  }
  return out;
}

function toChapters(blocks: { title: string; paragraphs: string[] }[]): Chapter[] {
  return blocks
    .map((block) => ({
      title: block.title.trim() || "Section",
      sentences: block.paragraphs.flatMap(splitSentences).map((text) => ({ text })),
    }))
    .filter((chapter) => chapter.sentences.length > 0);
}

export function parseMarkdown(filename: string, raw: string): ParsedBook {
  const fm = raw.match(/^---\r?\n([\s\S]*?)\r?\n---\r?\n?/);
  const body = fm ? raw.slice(fm[0].length) : raw;
  const fallback = filename.replace(/\.(md|markdown|txt)$/i, "").replace(/[-_]/g, " ");
  let title = fallback || "Untitled";
  let author = "";
  if (fm) {
    const titled = fm[1].match(/^title:\s*["']?(.+?)["']?\s*$/m);
    const authored = fm[1].match(/^author:\s*["']?(.+?)["']?\s*$/m);
    if (titled) title = titled[1];
    if (authored) author = authored[1];
  }
  const image = body.match(/!\[[^\]]*\]\((https?:\/\/[^)\s]+)\)/);
  const blocks: { title: string; paragraphs: string[] }[] = [];
  let current = { title, paragraphs: [] as string[] };
  let inCode = false;
  for (const line of body.split(/\r?\n/)) {
    if (/^```/.test(line.trim())) {
      inCode = !inCode;
      continue;
    }
    if (inCode) continue;
    const heading = /^(#{1,3})\s+(.+)$/.exec(line.trim());
    if (heading) {
      if (current.paragraphs.length > 0 || blocks.length > 0) blocks.push(current);
      current = { title: heading[2].replace(/[*_`]/g, "").trim(), paragraphs: [] };
      continue;
    }
    if (/^\s*\|/.test(line) || /^\s*!\[/.test(line)) continue;
    const cleaned = line
      .replace(/!\[[^\]]*\]\([^)]+\)/g, "")
      .replace(/\[([^\]]+)\]\([^)]+\)/g, "$1")
      .replace(/[*_]{1,3}([^*_]+)[*_]{1,3}/g, "$1")
      .replace(/`([^`]+)`/g, "$1")
      .replace(/^>\s?/, "")
      .replace(/^[-*+]\s+/, "")
      .replace(/^\d+\.\s+/, "")
      .trim();
    if (cleaned) current.paragraphs.push(cleaned);
  }
  blocks.push(current);
  const chapters = toChapters(blocks.length ? blocks : [{ title, paragraphs: [] }]);
  if (!chapters.length) {
    throw new Error("That file has no readable text.");
  }
  return { title: chapters[0]?.title && title === fallback ? title : title, author, cover: image?.[1] ?? null, chapters };
}

function joinZip(base: string, href: string): string {
  const parts = `${base}${href}`.split("/");
  const out: string[] = [];
  for (const part of parts) {
    if (!part || part === ".") continue;
    if (part === "..") out.pop();
    else out.push(decodeURIComponent(part));
  }
  return out.join("/");
}

function htmlChapter(html: string, fallback: string): Chapter | null {
  const doc = new DOMParser().parseFromString(html, "text/html");
  doc.querySelectorAll("script,style,nav,svg").forEach((node) => node.remove());
  const heading = doc.querySelector("h1,h2")?.textContent?.replace(/\s+/g, " ").trim();
  const paragraphs: string[] = [];
  const nodes = doc.querySelectorAll("h1,h2,h3,p,li,blockquote");
  if (nodes.length) {
    nodes.forEach((node) => {
      const text = (node.textContent || "").replace(/\s+/g, " ").trim();
      if (text) paragraphs.push(text);
    });
  } else {
    const text = (doc.body?.textContent || "").replace(/\s+/g, " ").trim();
    if (text) paragraphs.push(text);
  }
  const sentences = paragraphs.flatMap(splitSentences);
  if (!sentences.length) return null;
  const stem = fallback
    .split("/")
    .pop()
    ?.replace(/\.x?html?$/i, "")
    .replace(/[-_]/g, " ");
  return {
    title: heading || stem || "Chapter",
    sentences: sentences.map((text) => ({ text })),
  };
}

async function shrinkDataUrl(dataUrl: string): Promise<string> {
  if (typeof document === "undefined") return dataUrl;
  const image = new Image();
  const loaded = new Promise<void>((resolve, reject) => {
    image.onload = () => resolve();
    image.onerror = () => reject(new Error("cover"));
  });
  image.src = dataUrl;
  try {
    await loaded;
  } catch {
    return dataUrl;
  }
  const scale = Math.min(1, 480 / Math.max(image.width, 1));
  const canvas = document.createElement("canvas");
  canvas.width = Math.max(1, Math.round(image.width * scale));
  canvas.height = Math.max(1, Math.round(image.height * scale));
  const ctx = canvas.getContext("2d");
  if (!ctx) return dataUrl;
  ctx.drawImage(image, 0, 0, canvas.width, canvas.height);
  return canvas.toDataURL("image/jpeg", 0.8);
}

export async function parseEpub(data: ArrayBuffer): Promise<ParsedBook> {
  const zip = await JSZip.loadAsync(data);
  const container = await zip.file("META-INF/container.xml")?.async("string");
  if (!container) throw new Error("That file is not an EPUB.");
  const opfPath = container.match(/full-path="([^"]+)"/)?.[1];
  if (!opfPath) throw new Error("This EPUB has no package.");
  const opf = await zip.file(opfPath)?.async("string");
  if (!opf) throw new Error("This EPUB has no package.");
  const xml = new DOMParser().parseFromString(opf, "application/xml");
  const title = xml.querySelector("title")?.textContent?.trim() || "Untitled";
  const author = xml.querySelector("creator")?.textContent?.trim() || "";
  const manifest = new Map<string, { href: string; type: string; props: string }>();
  xml.querySelectorAll("manifest > item").forEach((item) => {
    const id = item.getAttribute("id");
    if (!id) return;
    manifest.set(id, {
      href: item.getAttribute("href") || "",
      type: item.getAttribute("media-type") || "",
      props: item.getAttribute("properties") || "",
    });
  });
  const base = opfPath.includes("/") ? opfPath.slice(0, opfPath.lastIndexOf("/") + 1) : "";
  let cover: string | null = null;
  const coverId = xml.querySelector("meta[name='cover']")?.getAttribute("content");
  const coverItem =
    (coverId && manifest.get(coverId)) ||
    [...manifest.values()].find((item) => item.props.includes("cover-image"));
  if (coverItem?.type.startsWith("image/")) {
    const file = zip.file(joinZip(base, coverItem.href));
    if (file) {
      const b64 = await file.async("base64");
      cover = await shrinkDataUrl(`data:${coverItem.type};base64,${b64}`);
    }
  }
  const chapters: Chapter[] = [];
  for (const ref of xml.querySelectorAll("spine > itemref")) {
    const item = manifest.get(ref.getAttribute("idref") || "");
    if (!item || !item.type.includes("html")) continue;
    const file = zip.file(joinZip(base, item.href));
    if (!file) continue;
    const chapter = htmlChapter(await file.async("string"), item.href);
    if (chapter) chapters.push(chapter);
  }
  if (!chapters.length) throw new Error("This EPUB has no readable text.");
  return { title, author, cover, chapters };
}

export async function parsePdf(data: ArrayBuffer): Promise<ParsedBook> {
  const pdfjs = await import("pdfjs-dist");
  const worker = await import("pdfjs-dist/build/pdf.worker.min.mjs?url");
  pdfjs.GlobalWorkerOptions.workerSrc = worker.default;
  const doc = await pdfjs.getDocument({ data: new Uint8Array(data) }).promise;
  const chapters: Chapter[] = [];
  for (let pageNumber = 1; pageNumber <= doc.numPages; pageNumber += 1) {
    const page = await doc.getPage(pageNumber);
    const content = await page.getTextContent();
    const lines = new Map<number, string[]>();
    for (const item of content.items) {
      if (!("str" in item) || !item.str) continue;
      const y = Math.round((item.transform?.[5] ?? 0) / 2) * 2;
      const row = lines.get(y) ?? [];
      row.push(item.str);
      lines.set(y, row);
    }
    const text = [...lines.keys()]
      .sort((a, b) => b - a)
      .map((y) => (lines.get(y) ?? []).join(" "))
      .join(" ")
      .replace(/(\w)-\s+(\w)/g, "$1$2");
    const sentences = splitSentences(text);
    if (sentences.length) {
      chapters.push({
        title: `Page ${pageNumber}`,
        sentences: sentences.map((sentence) => ({ text: sentence })),
      });
    }
  }
  if (!chapters.length) {
    throw new Error("This PDF has no text layer. Scanned pages need OCR, which is not in this prototype.");
  }
  let cover: string | null = null;
  try {
    const page = await doc.getPage(1);
    const viewport = page.getViewport({ scale: 0.55 });
    const canvas = document.createElement("canvas");
    canvas.width = Math.ceil(viewport.width);
    canvas.height = Math.ceil(viewport.height);
    await page.render({ canvas, viewport }).promise;
    cover = canvas.toDataURL("image/jpeg", 0.72);
  } catch {
    cover = null;
  }
  const meta = await doc.getMetadata().catch(() => null);
  const info = (meta?.info ?? {}) as { Title?: string; Author?: string };
  return {
    title: info.Title?.trim() || "PDF",
    author: info.Author?.trim() || "",
    cover,
    chapters,
  };
}

export async function fileToBook(file: File): Promise<ParsedBook & { kind: "pdf" | "epub" | "md" }> {
  const name = file.name.toLowerCase();
  const buffer = await file.arrayBuffer();
  if (name.endsWith(".pdf") || file.type === "application/pdf") {
    return { kind: "pdf", ...(await parsePdf(buffer)) };
  }
  if (name.endsWith(".epub") || file.type.includes("epub")) {
    return { kind: "epub", ...(await parseEpub(buffer)) };
  }
  if (
    name.endsWith(".md") ||
    name.endsWith(".markdown") ||
    name.endsWith(".txt") ||
    file.type.startsWith("text/")
  ) {
    return { kind: "md", ...parseMarkdown(file.name, new TextDecoder().decode(buffer)) };
  }
  throw new Error("Use a PDF, EPUB, or Markdown file.");
}

export async function imageFileToCover(file: File): Promise<string> {
  const dataUrl = await new Promise<string>((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result));
    reader.onerror = () => reject(reader.error);
    reader.readAsDataURL(file);
  });
  return shrinkDataUrl(dataUrl);
}

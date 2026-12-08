import type { Chapter } from "@/lib/reader/model";

type Hooks = {
  getRate: () => number;
  getVoice: () => SpeechSynthesisVoice | null;
  onPos: (chapter: number, sentence: number) => void;
  onStop: () => void;
};

class Speaker {
  chapters: Chapter[] = [];
  ci = 0;
  si = 0;
  playing = false;
  token = 0;
  hooks: Hooks | null = null;

  bind(hooks: Hooks) {
    this.hooks = hooks;
  }

  load(chapters: Chapter[], ci: number, si: number) {
    this.chapters = chapters;
    this.ci = ci;
    this.si = si;
  }

  play() {
    if (typeof window === "undefined" || !window.speechSynthesis) return false;
    this.playing = true;
    this.utter();
    return true;
  }

  pause() {
    this.playing = false;
    this.token += 1;
    window.speechSynthesis?.cancel();
  }

  seek(ci: number, si: number) {
    this.ci = ci;
    this.si = si;
    if (!this.playing) return;
    this.token += 1;
    window.speechSynthesis?.cancel();
    this.utter();
  }

  private utter() {
    const text = this.chapters[this.ci]?.sentences[this.si]?.text ?? "";
    if (!text) {
      this.playing = false;
      this.hooks?.onStop();
      return;
    }
    const my = ++this.token;
    const utterance = new SpeechSynthesisUtterance(text);
    utterance.rate = this.hooks?.getRate() ?? 1;
    const voice = this.hooks?.getVoice();
    if (voice) utterance.voice = voice;
    utterance.onend = () => {
      if (my !== this.token || !this.playing) return;
      this.advance();
    };
    window.setTimeout(() => {
      if (my !== this.token || !this.playing) return;
      window.speechSynthesis.cancel();
      window.speechSynthesis.speak(utterance);
    }, 40);
  }

  private advance() {
    const chapter = this.chapters[this.ci];
    if (!chapter) {
      this.playing = false;
      this.hooks?.onStop();
      return;
    }
    if (this.si + 1 < chapter.sentences.length) {
      this.si += 1;
    } else if (this.ci + 1 < this.chapters.length) {
      this.ci += 1;
      this.si = 0;
    } else {
      this.playing = false;
      this.hooks?.onPos(this.ci, this.si);
      this.hooks?.onStop();
      return;
    }
    this.hooks?.onPos(this.ci, this.si);
    this.utter();
  }
}

export const speaker = new Speaker();

export function deviceVoices(): SpeechSynthesisVoice[] {
  if (typeof window === "undefined" || !window.speechSynthesis) return [];
  return window.speechSynthesis
    .getVoices()
    .slice()
    .sort((a, b) => a.lang.localeCompare(b.lang) || a.name.localeCompare(b.name));
}

export type VoiceSample = {
  id: string;
  name: string;
  locale: string;
  engine: string;
  note: string;
  url: string;
};

export const VOICE_SAMPLES: VoiceSample[] = [
  {
    id: "amy",
    name: "Amy",
    locale: "English, US",
    engine: "Piper",
    note: "63 MB voice",
    url: "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/amy/medium/samples/speaker_0.mp3",
  },
  {
    id: "ryan",
    name: "Ryan",
    locale: "English, US",
    engine: "Piper",
    note: "63 MB voice",
    url: "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/ryan/medium/samples/speaker_0.mp3",
  },
  {
    id: "lessac",
    name: "Lessac",
    locale: "English, US",
    engine: "Piper",
    note: "63 MB voice",
    url: "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/lessac/medium/samples/speaker_0.mp3",
  },
  {
    id: "alba",
    name: "Alba",
    locale: "English, UK",
    engine: "Piper",
    note: "63 MB voice",
    url: "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_GB/alba/medium/samples/speaker_0.mp3",
  },
  {
    id: "heart",
    name: "Heart",
    locale: "English, US",
    engine: "Kokoro",
    note: "Part of the 140 MB pack",
    url: "https://huggingface.co/hexgrad/Kokoro-82M/resolve/main/samples/af_heart_0.wav",
  },
];

let clip: HTMLAudioElement | null = null;

export function stopSample() {
  clip?.pause();
  clip = null;
}

export function playSample(url: string, onDone: () => void) {
  stopSample();
  const audio = new Audio(url);
  clip = audio;
  audio.onended = () => {
    if (clip === audio) clip = null;
    onDone();
  };
  audio.onerror = () => {
    if (clip === audio) clip = null;
    onDone();
  };
  void audio.play().catch(() => onDone());
}

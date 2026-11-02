import { Injectable } from '@angular/core';

export type AnswerStatus = 'VERIFIED' | 'UNVERIFIED' | 'NOT_FOUND' | 'MODEL_UNAVAILABLE';

export interface Source {
  id: string;
  text: string;
  collection: string | null;
  source: string | null;
  title: string | null;
  section: string | null;
  itemId: string | null;
  url: string | null;
  page: number | null;
  pageEnd: number | null;
  score: number;
  cited: boolean;
  foundBy: string[];
}

export interface Answer {
  status: AnswerStatus;
  answer: string | null;
  sources: Source[];
  problems: string[];
}

export interface StreamHandlers {
  sources(sources: Source[]): void;
  delta(text: string): void;
  done(answer: Answer): void;
}

export interface SseEvent {
  event: string;
  data: string;
}

/** Splits a text/event-stream buffer into complete events and the part still arriving. */
export function parseSse(buffer: string): { events: SseEvent[]; rest: string } {
  const blocks = buffer.split('\n\n');
  const rest = blocks.pop() ?? '';
  const events: SseEvent[] = [];
  for (const block of blocks) {
    let event = 'message';
    const data: string[] = [];
    for (const line of block.split('\n')) {
      if (line.startsWith('event:')) {
        event = line.slice(6).trim();
      } else if (line.startsWith('data:')) {
        data.push(line.slice(5).replace(/^ /, ''));
      }
    }
    if (data.length > 0) {
      events.push({ event, data: data.join('\n') });
    }
  }
  return { events, rest };
}

@Injectable({ providedIn: 'root' })
export class Api {
  /** Streams an answer: sources first, then pieces of text, then the checked result. */
  async ask(
    question: string,
    collections: string[],
    handlers: StreamHandlers,
    signal: AbortSignal,
  ): Promise<void> {
    const response = await fetch('/api/ask/stream', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ question, collections }),
      signal,
    });
    if (!response.ok || !response.body) {
      throw new Error(`The server answered ${response.status}`);
    }
    const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
    let buffer = '';
    while (true) {
      const { value, done } = await reader.read();
      if (done) {
        return;
      }
      const parsed = parseSse(buffer + value);
      buffer = parsed.rest;
      for (const { event, data } of parsed.events) {
        const payload = JSON.parse(data);
        if (event === 'sources') {
          handlers.sources(payload);
        } else if (event === 'delta') {
          handlers.delta(payload.text);
        } else if (event === 'done') {
          handlers.done(payload);
        }
      }
    }
  }

  async post<T>(path: string, body: unknown): Promise<T> {
    const response = await fetch(path, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    });
    if (!response.ok && response.status !== 503) {
      throw new Error(`The server answered ${response.status}`);
    }
    return response.json();
  }
}

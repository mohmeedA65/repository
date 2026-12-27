import type { Unsubscribe } from 'firebase/firestore';

/** Something the person should be told in plain words; [code] picks the words. */
export class StudioError extends Error {
  constructor(
    readonly code: 'offline' | 'order-gone' | 'paid-changed',
    message: string,
    /** With 'paid-changed': what the order says was paid now. */
    readonly amount = 0
  ) {
    super(message);
  }
}

const isOffline = () => typeof navigator !== 'undefined' && navigator.onLine === false;

/** For actions that must see the server's own numbers first, such as a payment. */
export function requireInternet(): void {
  if (isOffline()) throw new StudioError('offline', 'No internet');
}

/**
 * Firestore keeps a write made without internet and sends it later, but its promise only settles when the
 * server answers, so a button would wait for ever. This lets go once the write is safely on the phone.
 * If the server refuses it later, the error still reaches the app's error message.
 */
export async function saved(write: Promise<void>, waitMs = 6000): Promise<void> {
  let timer: ReturnType<typeof setTimeout> | undefined;
  const queued = new Promise<'queued'>((resolve) => {
    timer = setTimeout(() => resolve('queued'), isOffline() ? 0 : waitMs);
  });
  const result = await Promise.race([write, queued]);
  clearTimeout(timer);
  if (result === 'queued') {
    void write.catch((err) => {
      throw err;
    });
  }
}

/**
 * A Firestore listener ends for good after an error. This one tells about the first error and starts
 * again, a little later each time, so a screen comes back without closing the app.
 */
export function keepListening(
  start: (failed: (err: Error) => void) => Unsubscribe,
  onError?: (err: Error) => void,
  firstWaitMs = 5000
): Unsubscribe {
  let failures = 0;
  let startedAt = 0;
  let closed = false;
  let timer: ReturnType<typeof setTimeout> | undefined;
  let stop: Unsubscribe = () => undefined;
  const run = () => {
    startedAt = Date.now();
    stop = start((err) => {
      if (closed) return;
      // Data alone proves nothing: the phone's own copy arrives even when the server is about to refuse.
      if (Date.now() - startedAt > 120_000) failures = 0;
      if (failures === 0) onError?.(err);
      timer = setTimeout(run, Math.min(300_000, firstWaitMs * 3 ** failures));
      failures += 1;
    });
  };
  run();
  return () => {
    closed = true;
    clearTimeout(timer);
    stop();
  };
}

/** The same key and number the Android app uses, so either phone can clear what the other left. */
export function normalizeReceiptKey(receipt: string, toLatin: (s: string) => string): string {
  return toLatin(receipt).trim().toLowerCase();
}

export function sheetDeletionId(receiptKey: string): string {
  const safe = receiptKey.replace(/[^a-zA-Z0-9_-]/g, '_').slice(0, 80);
  if (safe === receiptKey) return `del_${safe}`;
  let hash = 0;
  for (let i = 0; i < receiptKey.length; i += 1) hash = (Math.imul(31, hash) + receiptKey.charCodeAt(i)) | 0;
  return `del_${safe}_${(hash & 0x7fffffff).toString(36)}`;
}

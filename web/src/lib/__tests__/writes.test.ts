import { afterEach, describe, expect, it, vi } from 'vitest';
import { keepListening, normalizeReceiptKey, requireInternet, saved, sheetDeletionId, StudioError } from '../writes';
import { normalizeToLatin } from '../studioLogic';

afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

describe('saved', () => {
  it('waits for the server while it answers, and passes its refusal on', async () => {
    await expect(saved(Promise.resolve())).resolves.toBeUndefined();
    await expect(saved(Promise.reject(new Error('refused')))).rejects.toThrow('refused');
  });

  it('lets go when the phone is offline, instead of a button that never comes back', async () => {
    vi.stubGlobal('navigator', { onLine: false });
    await expect(saved(new Promise(() => undefined))).resolves.toBeUndefined();
  });

  it('lets go after a slow answer', async () => {
    vi.useFakeTimers();
    let done = false;
    void saved(new Promise(() => undefined), 6000).then(() => {
      done = true;
    });
    await vi.advanceTimersByTimeAsync(5900);
    expect(done).toBe(false);
    await vi.advanceTimersByTimeAsync(200);
    expect(done).toBe(true);
  });
});

describe('requireInternet', () => {
  it('refuses a payment without internet', () => {
    vi.stubGlobal('navigator', { onLine: false });
    expect(() => requireInternet()).toThrow(StudioError);
    vi.stubGlobal('navigator', { onLine: true });
    expect(() => requireInternet()).not.toThrow();
  });
});

describe('keepListening', () => {
  it('starts again after an error, later each time, and tells once', async () => {
    vi.useFakeTimers();
    const errors: string[] = [];
    const starts: Array<(e: Error) => void> = [];
    const stop = keepListening(
      (failed) => {
        starts.push(failed);
        return () => undefined;
      },
      (e) => errors.push(e.message)
    );
    starts[0](new Error('a'));
    await vi.advanceTimersByTimeAsync(5000);
    expect(starts).toHaveLength(2);
    starts[1](new Error('b'));
    await vi.advanceTimersByTimeAsync(14_000);
    expect(starts).toHaveLength(2);
    await vi.advanceTimersByTimeAsync(1000);
    expect(starts).toHaveLength(3);
    expect(errors).toEqual(['a']);
    // Listening well for a while makes the next error a new one.
    await vi.advanceTimersByTimeAsync(121_000);
    starts[2](new Error('c'));
    expect(errors).toEqual(['a', 'c']);
    stop();
    await vi.advanceTimersByTimeAsync(600_000);
    expect(starts).toHaveLength(3);
  });
});

describe('sheet deletion id', () => {
  it('matches the Android app for plain and Arabic receipts', () => {
    expect(sheetDeletionId(normalizeReceiptKey(' FS-١٠٠١ ', normalizeToLatin))).toBe('del_fs-1001');
    const a = sheetDeletionId('إيصال 5');
    const b = sheetDeletionId('إيصار 5');
    expect(a).not.toBe(b);
    expect(a).toMatch(/^[a-zA-Z0-9_-]+$/);
    // The same value is checked in the Android tests.
    expect(sheetDeletionId('ا-1')).toBe('del__-1_wgzv');
  });
});

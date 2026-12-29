import { describe, expect, it } from 'vitest';
import { mergeSources, readOrderSource, stillWaiting, type OrderSource } from '../orderSources';

const source = (bookingId: string, kind: OrderSource['kind'], updatedAtMillis: number, campaign = ''): OrderSource => ({ bookingId, kind, campaign, updatedAtMillis });

describe('where a client came from', () => {
  it('reads what the database holds and nothing else', () => {
    expect(readOrderSource('b1', { kind: 'AD', campaign: ' أفراح الشتا ', updatedAtMillis: 5 })).toEqual(source('b1', 'AD', 5, 'أفراح الشتا'));
    expect(readOrderSource('b1', { kind: 'REFERRAL', campaign: 'left over' })).toEqual(source('b1', 'REFERRAL', 0));
    expect(readOrderSource('b1', { kind: 'SOMETHING' })).toBeNull();
    expect(readOrderSource('b1', {})).toBeNull();
  });
  it('shows what this phone still has to send over what the server has', () => {
    const server = [source('b1', 'AD', 10, 'A'), source('b2', 'PAGE', 10), source('b3', 'OTHER', 10)];
    const waiting = [{ ...source('b1', 'REFERRAL', 20) }, { ...source('b2', 'PAGE', 20), kind: '' as const }, source('b4', 'RETURNING', 20)];
    expect(mergeSources(server, waiting)).toEqual([source('b1', 'REFERRAL', 20), source('b3', 'OTHER', 10), source('b4', 'RETURNING', 20)]);
  });
  it('drops an answer another phone has replaced since', () => {
    const waiting = [source('b1', 'AD', 20), source('b2', 'AD', 20), source('b3', 'AD', 20)];
    expect(stillWaiting([source('b1', 'PAGE', 30), source('b2', 'PAGE', 10)], waiting).map((w) => w.bookingId)).toEqual(['b2', 'b3']);
  });
});

// Where the client of an order came from. Without it nobody can say what an ad really brought.
// Same record as OrderSource on Android (users/{owner}/order_sources/{bookingId}).
import type { AppLanguage } from '../types/studio';

export type SourceKind = 'AD' | 'REFERRAL' | 'RETURNING' | 'PAGE' | 'OTHER';

export interface OrderSource {
  bookingId: string;
  kind: SourceKind;
  /** The campaign's name as the ads report writes it; empty when only "from an ad" is known. */
  campaign: string;
  updatedAtMillis: number;
}

export const SOURCE_KINDS: readonly SourceKind[] = ['AD', 'REFERRAL', 'RETURNING', 'PAGE', 'OTHER'];

export function sourceLabel(kind: SourceKind, lang: AppLanguage): string {
  const en = lang === 'en';
  switch (kind) {
    case 'AD':
      return en ? 'An ad' : 'إعلان';
    case 'REFERRAL':
      return en ? 'A friend told them' : 'ترشيح من حد';
    case 'RETURNING':
      return en ? 'Came before' : 'عميل قديم';
    case 'PAGE':
      return en ? 'Our page' : 'الصفحة من غير إعلان';
    default:
      return en ? 'Another way' : 'طريقة تانية';
  }
}

export function readOrderSource(bookingId: string, data: Record<string, unknown>): OrderSource | null {
  const kind = SOURCE_KINDS.find((k) => k === data.kind);
  if (!kind) return null;
  const updated = Number(data.updatedAtMillis);
  return {
    bookingId,
    kind,
    campaign: kind === 'AD' ? String(data.campaign ?? '').trim().slice(0, 160) : '',
    updatedAtMillis: Number.isFinite(updated) ? updated : 0,
  };
}

/** What the server has, with what this phone still has to send laid over it. */
export function mergeSources(server: OrderSource[], waiting: OrderSource[]): OrderSource[] {
  const all = new Map(server.map((s) => [s.bookingId, s]));
  for (const s of waiting) all.set(s.bookingId, s);
  return [...all.values()];
}

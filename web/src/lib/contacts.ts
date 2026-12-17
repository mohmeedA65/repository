// «حفظ في جهات الاتصال» for the iPhone app. A web app cannot write to the phone's contacts by
// itself, so it hands the phone a contact card (vCard): iOS then shows its own "Create New Contact"
// / "Add to Existing Contact" sheet, which is also how a duplicate is avoided. Same naming rule as
// Android: client name + shoot date only, never the amount.

const ARABIC_DIGITS = '٠١٢٣٤٥٦٧٨٩';
const PERSIAN_DIGITS = '۰۱۲۳۴۵۶۷۸۹';

function latinDigits(text: string): string {
  return Array.from(text, (c) => {
    const a = ARABIC_DIGITS.indexOf(c);
    if (a >= 0) return String(a);
    const p = PERSIAN_DIGITS.indexOf(c);
    return p >= 0 ? String(p) : c;
  }).join('');
}

/** "Client name - dd/MM/yyyy" in the phone's time zone; just the name when there is no date. */
export function contactDisplayName(clientName: string, sessionDateMillis: number): string {
  const name = clientName.trim().replace(/\s+/g, ' ');
  if (!sessionDateMillis || sessionDateMillis <= 0) return name;
  const d = new Date(sessionDateMillis);
  const date = `${String(d.getDate()).padStart(2, '0')}/${String(d.getMonth() + 1).padStart(2, '0')}/${d.getFullYear()}`;
  return name ? `${name} - ${date}` : date;
}

/** Latin digits, no blanks or repeats, at most two. */
export function cleanContactPhones(...raw: string[]): string[] {
  const seen = new Set<string>();
  const out: string[] = [];
  for (const r of raw) {
    const p = latinDigits(r ?? '').replace(/[^\d+]/g, '');
    if ((p.match(/\d/g) ?? []).length < 6) continue;
    const key = p.slice(-10);
    if (seen.has(key)) continue;
    seen.add(key);
    out.push(p);
    if (out.length >= 2) break;
  }
  return out;
}

function escapeVcard(text: string): string {
  return text.replace(/\\/g, '\\\\').replace(/\n/g, '\\n').replace(/([,;])/g, '\\$1');
}

export function buildClientVcard(params: {
  clientName: string;
  sessionDateMillis: number;
  phone1: string;
  phone2?: string;
  occasion?: string;
  packageName?: string;
  location?: string;
}): { displayName: string; vcard: string; phones: string[] } {
  const displayName = contactDisplayName(params.clientName, params.sessionDateMillis);
  const phones = cleanContactPhones(params.phone1, params.phone2 ?? '');
  const note = [params.occasion, params.packageName, params.location]
    .map((s) => (s ?? '').trim())
    .filter(Boolean)
    .join(' • ')
    .slice(0, 500);
  const lines = [
    'BEGIN:VCARD',
    'VERSION:3.0',
    `FN:${escapeVcard(displayName)}`,
    `N:;${escapeVcard(displayName)};;;`,
    ...phones.map((p, i) => `TEL;TYPE=${i === 0 ? 'CELL' : 'VOICE'}:${p}`),
    ...(note ? [`NOTE:${escapeVcard(note)}`] : []),
    'END:VCARD',
  ];
  return { displayName, vcard: lines.join('\r\n') + '\r\n', phones };
}

/**
 * Opens the phone's own "add contact" sheet with the card. Returns 'shared' when the share sheet
 * took it, 'opened' when the card was opened directly, or 'cancelled'.
 */
export async function saveClientToPhoneContacts(card: { displayName: string; vcard: string }): Promise<'shared' | 'opened' | 'cancelled'> {
  const fileName = `${card.displayName.replace(/[\\/:*?"<>|]/g, '-') || 'client'}.vcf`;
  const blob = new Blob([card.vcard], { type: 'text/vcard;charset=utf-8' });
  const file = new File([blob], fileName, { type: 'text/vcard' });
  const nav = navigator as Navigator & { canShare?: (data: ShareData) => boolean };
  if (nav.share && nav.canShare?.({ files: [file] })) {
    try {
      await nav.share({ files: [file], title: card.displayName });
      return 'shared';
    } catch (err) {
      if ((err as { name?: string })?.name === 'AbortError') return 'cancelled';
      // fall through to opening the card directly
    }
  }
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = fileName;
  link.rel = 'noopener';
  document.body.appendChild(link);
  link.click();
  link.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 60_000);
  return 'opened';
}

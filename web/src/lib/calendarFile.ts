// "Add to calendar": a calendar file the phone opens in its own Calendar app.

export interface CalendarEvent {
  id: string;
  title: string;
  startMillis: number;
  /** False when only the day is known: the event then takes the whole day. */
  hasTime: boolean;
  location?: string;
  notes?: string;
}

const pad = (n: number) => String(n).padStart(2, '0');

function utcStamp(millis: number): string {
  return new Date(millis).toISOString().replace(/[-:]/g, '').replace(/\.\d{3}/, '');
}

function localDay(millis: number, addDays = 0): string {
  const d = new Date(millis);
  d.setDate(d.getDate() + addDays);
  return `${d.getFullYear()}${pad(d.getMonth() + 1)}${pad(d.getDate())}`;
}

function escapeText(text: string): string {
  return text.replace(/\\/g, '\\\\').replace(/\r?\n/g, '\\n').replace(/([,;])/g, '\\$1');
}

/** Calendar files allow 75 bytes a line; longer ones continue on the next line after a space. */
function fold(line: string): string {
  const encoder = new TextEncoder();
  let out = '';
  let size = 0;
  for (const char of line) {
    const bytes = encoder.encode(char).length;
    if (size + bytes > 73) {
      out += '\r\n ';
      size = 1;
    }
    out += char;
    size += bytes;
  }
  return out;
}

export function buildCalendarFile(event: CalendarEvent, nowMillis = Date.now()): string {
  const when = event.hasTime
    ? [`DTSTART:${utcStamp(event.startMillis)}`, `DTEND:${utcStamp(event.startMillis + 2 * 60 * 60 * 1000)}`]
    : [`DTSTART;VALUE=DATE:${localDay(event.startMillis)}`, `DTEND;VALUE=DATE:${localDay(event.startMillis, 1)}`];
  return (
    [
      'BEGIN:VCALENDAR',
      'VERSION:2.0',
      'PRODID:-//Farouk Studio//Bookings//AR',
      'BEGIN:VEVENT',
      `UID:${event.id}@farouk-studio`,
      `DTSTAMP:${utcStamp(nowMillis)}`,
      ...when,
      `SUMMARY:${escapeText(event.title)}`,
      ...(event.location ? [`LOCATION:${escapeText(event.location)}`] : []),
      ...(event.notes ? [`DESCRIPTION:${escapeText(event.notes)}`] : []),
      'BEGIN:VALARM',
      'TRIGGER:-PT3H',
      'ACTION:DISPLAY',
      `DESCRIPTION:${escapeText(event.title)}`,
      'END:VALARM',
      'END:VEVENT',
      'END:VCALENDAR',
    ]
      .map(fold)
      .join('\r\n') + '\r\n'
  );
}

export async function addToPhoneCalendar(event: CalendarEvent): Promise<void> {
  const blob = new Blob([buildCalendarFile(event)], { type: 'text/calendar;charset=utf-8' });
  const file = new File([blob], 'farouk-studio.ics', { type: 'text/calendar' });
  if (navigator.share && navigator.canShare?.({ files: [file] })) {
    try {
      await navigator.share({ files: [file] });
      return;
    } catch (err) {
      if ((err as { name?: string })?.name === 'AbortError') return;
    }
  }
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = file.name;
  document.body.appendChild(link);
  link.click();
  link.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 60_000);
}

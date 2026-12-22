import { MessageCircle } from 'lucide-react';
import { useState } from 'react';
import { buildClientMessages, recommendedMessageId, whatsAppUrl } from '../lib/clientMessages';
import type { AppLanguage, Booking, StudioProfile } from '../types/studio';
import { Sheet } from './ui';

/** Ready-made WhatsApp messages to the client. The one that fits the order now is open and can be edited. */
export function ClientMessageSheet({
  booking,
  profile,
  phone,
  nowMillis,
  lang,
  onClose,
}: {
  booking: Booking;
  profile: StudioProfile;
  phone: string;
  nowMillis: number;
  lang: AppLanguage;
  onClose: () => void;
}) {
  const [messages] = useState(() => buildClientMessages(booking, profile, lang, nowMillis));
  const [suggested] = useState(() => recommendedMessageId(booking, nowMillis));
  const [selected, setSelected] = useState(suggested);
  const [text, setText] = useState(() => messages.find((m) => m.id === suggested)?.message ?? messages[0].message);

  return (
    <Sheet
      title={lang === 'en' ? 'WhatsApp message' : 'رسالة واتساب'}
      subtitle={lang === 'en' ? `To ${booking.clientName}` : `إلى ${booking.clientName}`}
      lang={lang}
      onTop
      onClose={onClose}
    >
      <div className="chips-scroll">
        {[...messages].sort((a, b) => Number(b.id === suggested) - Number(a.id === suggested)).map((m) => (
          <button
            key={m.id}
            type="button"
            className={`chip ${selected === m.id ? 'active' : ''}`}
            data-testid={`message-${m.id}`}
            onClick={() => {
              setSelected(m.id);
              setText(m.message);
            }}
          >
            {m.title}
          </button>
        ))}
      </div>
      <textarea
        className="field-textarea"
        dir="rtl"
        rows={9}
        data-testid="message-text"
        aria-label={lang === 'en' ? 'Message' : 'نص الرسالة'}
        value={text}
        onChange={(e) => setText(e.target.value)}
        style={{ background: 'var(--surface)', lineHeight: 1.7 }}
      />
      <a
        className="btn btn-primary"
        href={whatsAppUrl(phone, text)}
        target="_blank"
        rel="noreferrer"
        data-testid="message-send"
        onClick={onClose}
      >
        <MessageCircle size={18} />
        {lang === 'en' ? 'Open in WhatsApp' : 'افتح في واتساب'}
      </a>
    </Sheet>
  );
}

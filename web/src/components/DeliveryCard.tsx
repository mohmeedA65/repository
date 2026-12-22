import { useEffect, useState } from 'react';
import { DELIVERY_STAGES, getDeliveryStageLabel, normalizeDeliveryStage, type DeliveryStage } from '../lib/studioLogic';
import type { AppLanguage, Booking } from '../types/studio';

/** Where the client's photos are now, and the link to them. */
export function DeliveryCard({
  booking,
  lang,
  onSave,
}: {
  booking: Booking;
  lang: AppLanguage;
  onSave: (stage: DeliveryStage, galleryLink: string) => Promise<void>;
}) {
  const stage = normalizeDeliveryStage(booking.deliveryStage);
  const [link, setLink] = useState(booking.galleryLink);
  const [saving, setSaving] = useState(false);
  useEffect(() => setLink(booking.galleryLink), [booking.galleryLink]);
  const step = DELIVERY_STAGES.indexOf(stage);
  const linkChanged = link.trim() !== booking.galleryLink.trim();
  const linkValid = link.trim() === '' || /^https?:\/\/\S+$/i.test(link.trim());

  const save = async (nextStage: DeliveryStage, nextLink: string) => {
    setSaving(true);
    try {
      await onSave(nextStage, nextLink);
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="card stack" data-testid="delivery-card">
      <div className="row-between">
        <strong style={{ fontSize: 16 }}>{lang === 'en' ? 'Photo delivery' : 'تسليم الصور'}</strong>
        <span className={`pill ${stage === 'DELIVERED' ? 'pill-emerald' : stage === 'NOT_STARTED' ? 'pill-muted' : 'pill-accent'}`}>
          {getDeliveryStageLabel(stage, lang)}
        </span>
      </div>
      <div className="stage-track" aria-hidden="true">
        {DELIVERY_STAGES.slice(1).map((s, i) => (
          <span key={s} data-on={i < step} />
        ))}
      </div>
      <div className="row-wrap" role="radiogroup" aria-label={lang === 'en' ? 'Delivery stage' : 'مرحلة التسليم'}>
        {DELIVERY_STAGES.map((s) => (
          <button
            key={s}
            type="button"
            role="radio"
            aria-checked={s === stage}
            className={`chip ${s === stage ? 'active' : ''}`}
            disabled={saving}
            data-testid={`delivery-${s}`}
            onClick={() => s !== stage && void save(s, booking.galleryLink)}
          >
            {getDeliveryStageLabel(s, lang)}
          </button>
        ))}
      </div>
      <div className="field-group">
        <label className="field-label" htmlFor="gallery-link">
          {lang === 'en' ? 'Link to the photos' : 'لينك الصور'}
        </label>
        <div style={{ display: 'flex', gap: 8 }}>
          <input
            id="gallery-link"
            className="field-input"
            dir="ltr"
            inputMode="url"
            placeholder="https://"
            value={link}
            onChange={(e) => setLink(e.target.value.slice(0, 500))}
          />
          {linkChanged && (
            <button
              type="button"
              className="btn btn-primary"
              disabled={saving || !linkValid}
              data-testid="gallery-link-save"
              onClick={() => void save(stage, link)}
            >
              {lang === 'en' ? 'Save' : 'حفظ'}
            </button>
          )}
        </div>
        {!linkValid && (
          <span style={{ color: 'var(--crimson)', fontSize: 13 }}>
            {lang === 'en' ? 'The link must start with https://' : 'اللينك لازم يبدأ بـ https://'}
          </span>
        )}
      </div>
    </div>
  );
}

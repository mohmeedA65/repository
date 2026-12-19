import { useState } from 'react';
import type { CrewAssignment, CrewAssignmentStatus } from '../types/studio';
import { crewStatusLabel, memberEarnings } from '../lib/crew';
import { formatMoney } from '../lib/studioLogic';

type Lang = 'ar' | 'en';

function pillClass(status: CrewAssignmentStatus): string {
  if (status === 'DONE') return 'pill pill-emerald';
  if (status === 'ACCEPTED') return 'pill pill-accent';
  return 'pill pill-amber';
}

function timeText(millis: number, lang: Lang): string {
  if (!millis) return '';
  return new Intl.DateTimeFormat(lang === 'en' ? 'en-GB' : 'ar-EG', {
    day: 'numeric',
    month: 'short',
    hour: '2-digit',
    minute: '2-digit',
  }).format(new Date(millis));
}

/** The member's own order: their fee, what to do, and the "received" / "done" buttons. */
export function MyAssignmentCard({
  assignment,
  currency,
  lang,
  busy,
  onMark,
}: {
  assignment: CrewAssignment;
  currency: string;
  lang: Lang;
  busy: boolean;
  onMark: (status: CrewAssignmentStatus) => void;
}) {
  const cancelled = assignment.bookingStatus === 'CANCELLED';
  return (
    <div className="card" data-testid="my-assignment-card" style={{ display: 'flex', flexDirection: 'column', gap: 9, borderColor: 'var(--accent)' }}>
      <div className="row-between">
        <strong>{lang === 'en' ? 'Your order' : 'الأوردر بتاعك'}</strong>
        <span className={pillClass(assignment.status)}>{crewStatusLabel(assignment.status, lang)}</span>
      </div>
      <div className="row-between">
        <span className="muted-text">{lang === 'en' ? 'Your fee' : 'المبلغ المستحق لك'}</span>
        <strong className="mono" data-testid="my-assignment-fee">
          {formatMoney(assignment.fee, currency, lang)}{' '}
          <span className="muted-text" style={{ fontWeight: 400, fontSize: 12 }}>
            {assignment.feePaid ? (lang === 'en' ? '(paid ✓)' : '(اتدفع ✓)') : lang === 'en' ? '(not paid yet)' : '(لسه ما اتدفعش)'}
          </span>
        </strong>
      </div>
      {assignment.crewNote && (
        <div>
          <div className="muted-text" style={{ fontSize: 12 }}>{lang === 'en' ? 'What to do' : 'المطلوب منك'}</div>
          <div style={{ whiteSpace: 'pre-wrap' }}>{assignment.crewNote}</div>
        </div>
      )}
      {assignment.acceptedAtMillis > 0 && (
        <div className="muted-text" style={{ fontSize: 12 }}>
          {lang === 'en' ? 'Received: ' : 'استلمته: '}
          {timeText(assignment.acceptedAtMillis, lang)}
        </div>
      )}
      {assignment.doneAtMillis > 0 && (
        <div className="muted-text" style={{ fontSize: 12 }}>
          {lang === 'en' ? 'Done: ' : 'خلصته: '}
          {timeText(assignment.doneAtMillis, lang)}
        </div>
      )}
      {cancelled ? (
        <strong style={{ color: 'var(--crimson)' }}>{lang === 'en' ? 'This order was cancelled' : 'الأوردر ده اتلغى'}</strong>
      ) : assignment.status === 'ASSIGNED' ? (
        <button type="button" className="btn btn-primary" disabled={busy} onClick={() => onMark('ACCEPTED')} data-testid="mark-accepted">
          {lang === 'en' ? 'I received this order' : 'استلمت الأوردر'}
        </button>
      ) : assignment.status === 'ACCEPTED' ? (
        <button type="button" className="btn btn-primary" disabled={busy} onClick={() => onMark('DONE')} data-testid="mark-done">
          {lang === 'en' ? 'I finished the shoot' : 'خلصت التصوير'}
        </button>
      ) : (
        <button type="button" className="btn btn-outline" disabled={busy} onClick={() => onMark('ACCEPTED')}>
          {lang === 'en' ? 'Not finished yet (undo)' : 'لسه ما خلصتش (رجوع)'}
        </button>
      )}
    </div>
  );
}

/** Admin: who is on this order, each one's fee, and who received it and who finished. */
export function CrewStatusCard({
  assignments,
  currency,
  lang,
  onSetFeePaid,
  onReceiveCash,
  onSetFee,
  busy = false,
}: {
  busy?: boolean;
  /** Admin: set this member's fee for this order. */
  onSetFee?: (assignment: CrewAssignment, fee: number) => Promise<void>;
  assignments: CrewAssignment[];
  currency: string;
  lang: Lang;
  onSetFeePaid: (assignmentId: string, paid: boolean) => void;
  onReceiveCash?: (assignment: CrewAssignment) => void;
}) {
  return (
    <div className="card" data-testid="crew-status-card" style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
      <strong>{lang === 'en' ? 'Order team' : 'فريق الأوردر'}</strong>
      {[...assignments]
        .sort((a, b) => a.memberName.localeCompare(b.memberName))
        .map((a) => (
          <div key={a.id} style={{ display: 'flex', flexDirection: 'column', gap: 4, borderTop: '1px solid var(--border)', paddingTop: 8 }}>
            <div className="row-between">
              <strong style={{ fontSize: 15.5 }}>{a.memberName || a.memberEmail}</strong>
              {a.status === 'DONE' && <span className={pillClass(a.status)}>{crewStatusLabel(a.status, lang)}</span>}
            </div>
            {a.acceptedAtMillis > 0 && (
              <span className="muted-text" style={{ fontSize: 12 }}>
                {lang === 'en' ? 'Sent: ' : 'اتبعتله: '}
                {timeText(a.acceptedAtMillis, lang)}
              </span>
            )}
            {a.doneAtMillis > 0 && (
              <span className="muted-text" style={{ fontSize: 12 }}>
                {lang === 'en' ? 'Done: ' : 'خلّص: '}
                {timeText(a.doneAtMillis, lang)}
              </span>
            )}
            {a.collectedAmount > 0 && a.cashHandedOver && (
              <span style={{ fontSize: 13 }}>
                {lang === 'en'
                  ? `Collected ${formatMoney(a.collectedAmount, currency, lang)} and handed it over ✓`
                  : `حصّل من العميل ${formatMoney(a.collectedAmount, currency, lang)} وسلّمهالك ✓`}
              </span>
            )}
            {a.collectedAmount > 0 && !a.cashHandedOver && (
              <div className="row-between" style={{ gap: 8 }}>
                <strong style={{ color: 'var(--accent)', fontSize: 13.5 }}>
                  {lang === 'en'
                    ? `Holding ${formatMoney(a.collectedAmount, currency, lang)} from the client`
                    : `معاه ليك ${formatMoney(a.collectedAmount, currency, lang)} من العميل`}
                </strong>
                {onReceiveCash && (
                  <button
                    type="button"
                    className="btn btn-primary btn-sm"
                    disabled={busy}
                    data-testid={`crew-receive-cash-${a.memberEmail}`}
                    onClick={() => onReceiveCash(a)}
                  >
                    {lang === 'en' ? 'Received' : 'استلمتها منه'}
                  </button>
                )}
              </div>
            )}
            {a.collectedAmount <= 0 && a.clientDue > 0 && (
              <span className="muted-text" style={{ fontSize: 12 }}>
                {lang === 'en'
                  ? `Will collect ${formatMoney(a.clientDue, currency, lang)} from the client`
                  : `هيحصّل من العميل ${formatMoney(a.clientDue, currency, lang)}`}
              </span>
            )}
            <FeeRow a={a} currency={currency} lang={lang} busy={busy} onSetFee={onSetFee} onSetFeePaid={onSetFeePaid} />
          </div>
        ))}
    </div>
  );
}

/** Member home: what they're owed and how many new orders are waiting. */
export function MyEarningsCard({ assignments, currency, lang }: { assignments: CrewAssignment[]; currency: string; lang: Lang }) {
  const { unpaid, paid, newCount } = memberEarnings(assignments);
  return (
    <div className="card" data-testid="my-earnings-card" style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
      <strong>{lang === 'en' ? 'My earnings' : 'مستحقاتي'}</strong>
      <div className="row-between">
        <div>
          <div className="muted-text" style={{ fontSize: 12 }}>{lang === 'en' ? 'Still owed' : 'لسه ليك'}</div>
          <strong className="mono" style={{ fontSize: 20 }} data-testid="my-earnings-unpaid">
            {formatMoney(unpaid, currency, lang)}
          </strong>
        </div>
        <div>
          <div className="muted-text" style={{ fontSize: 12 }}>{lang === 'en' ? 'Paid to you' : 'اتدفع لك'}</div>
          <strong className="mono" style={{ fontSize: 20 }}>{formatMoney(paid, currency, lang)}</strong>
        </div>
      </div>
      <span style={{ color: newCount > 0 ? 'var(--accent)' : undefined, fontWeight: newCount > 0 ? 700 : 400 }}>
        {newCount > 0
          ? lang === 'en'
            ? `${newCount} new order(s) to receive`
            : `عندك ${newCount} أوردر جديد محتاج تستلمه`
          : lang === 'en'
            ? 'No new orders waiting'
            : 'مفيش أوردرات جديدة مستنياك'}
      </span>
    </div>
  );
}

/** The member's fee for this order, which the admin sets right here, and whether it was paid. */
function FeeRow({
  a,
  currency,
  lang,
  busy,
  onSetFee,
  onSetFeePaid,
}: {
  a: CrewAssignment;
  currency: string;
  lang: Lang;
  busy: boolean;
  onSetFee?: (assignment: CrewAssignment, fee: number) => Promise<void>;
  onSetFeePaid: (assignmentId: string, paid: boolean) => void;
}) {
  const [editing, setEditing] = useState(false);
  const [text, setText] = useState('');
  const [saving, setSaving] = useState(false);
  const toLatin = (v: string) => v.replace(/[٠-٩]/g, (d) => String('٠١٢٣٤٥٦٧٨٩'.indexOf(d))).replace(/[^\d.]/g, '');
  const value = Number(toLatin(text));
  const valid = text.trim() !== '' && Number.isFinite(value) && value >= 0 && value <= 100_000_000;

  if (editing && onSetFee) {
    return (
      <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
        <input
          className="field-input mono"
          inputMode="decimal"
          autoFocus
          value={text}
          onChange={(e) => setText(e.target.value)}
          placeholder={lang === 'en' ? 'Fee' : 'الأجر'}
          data-testid={`crew-fee-input-${a.memberEmail}`}
          style={{ flex: 1, minWidth: 0 }}
        />
        <button
          type="button"
          className="btn btn-primary btn-sm"
          disabled={!valid || saving || busy}
          data-testid={`crew-fee-save-${a.memberEmail}`}
          onClick={async () => {
            setSaving(true);
            try {
              await onSetFee(a, value);
              setEditing(false);
            } catch {
              // The caller already told the admin it failed; keep the box open to retry.
            } finally {
              setSaving(false);
            }
          }}
        >
          {lang === 'en' ? 'Save' : 'حفظ'}
        </button>
        <button type="button" className="btn btn-outline btn-sm" onClick={() => setEditing(false)}>
          {lang === 'en' ? 'Cancel' : 'إلغاء'}
        </button>
      </div>
    );
  }
  return (
    <div className="row-between" style={{ gap: 8 }}>
      <span style={{ display: 'flex', alignItems: 'baseline', gap: 6 }}>
        <span className="muted-text" style={{ fontSize: 13 }}>{lang === 'en' ? 'Fee' : 'أجره'}</span>
        <strong className="mono" style={{ fontSize: 16 }}>{formatMoney(a.fee, currency, lang)}</strong>
        {onSetFee && (
          <button
            type="button"
            className="btn btn-outline btn-sm"
            style={{ padding: '2px 10px', minHeight: 0 }}
            data-testid={`crew-fee-edit-${a.memberEmail}`}
            onClick={() => {
              setText(a.fee > 0 ? String(a.fee) : '');
              setEditing(true);
            }}
          >
            {a.fee > 0 ? (lang === 'en' ? 'Change' : 'تعديل') : lang === 'en' ? 'Set fee' : 'حدد الأجر'}
          </button>
        )}
      </span>
      <label className="row-wrap" style={{ gap: 6, fontSize: 13 }}>
        <input type="checkbox" checked={a.feePaid} onChange={(e) => onSetFeePaid(a.id, e.target.checked)} />
        {lang === 'en' ? 'Paid' : 'اتدفع'}
      </label>
    </div>
  );
}

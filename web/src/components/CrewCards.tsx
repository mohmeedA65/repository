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
  busy = false,
}: {
  busy?: boolean;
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
              <strong>{a.memberName || a.memberEmail}</strong>
              <span className={pillClass(a.status)}>{crewStatusLabel(a.status, lang)}</span>
            </div>
            {a.acceptedAtMillis > 0 && (
              <span className="muted-text" style={{ fontSize: 12 }}>
                {lang === 'en' ? 'Received: ' : 'استلم: '}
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
            <div className="row-between">
              <span className="mono">
                {lang === 'en' ? 'Fee: ' : 'أجره: '}
                {formatMoney(a.fee, currency, lang)}
              </span>
              <label className="row-wrap" style={{ gap: 6, fontSize: 13 }}>
                <input type="checkbox" checked={a.feePaid} onChange={(e) => onSetFeePaid(a.id, e.target.checked)} />
                {lang === 'en' ? 'Paid' : 'اتدفع'}
              </label>
            </div>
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

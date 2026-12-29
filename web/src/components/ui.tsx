import { X } from 'lucide-react';
import { createContext, useCallback, useContext, useEffect, useRef, useState, type ReactNode } from 'react';
import type { AppLanguage } from '../types/studio';

/** A panel that slides up from the bottom. Tapping outside or Escape closes it. */
export function Sheet({
  title,
  subtitle,
  actions,
  onClose,
  lang,
  onTop = false,
  tall = false,
  children,
}: {
  title: ReactNode;
  subtitle?: ReactNode;
  actions?: ReactNode;
  onClose: () => void;
  lang: AppLanguage;
  /** Opened from inside another sheet. */
  onTop?: boolean;
  /** Always the full height, for a sheet whose tabs differ in length. */
  tall?: boolean;
  children: ReactNode;
}) {
  return (
    <div className={`sheet-backdrop${onTop ? ' sheet-backdrop-top' : ''}`} onClick={onClose}>
      <div className="sheet-panel" style={tall ? { height: '93dvh' } : undefined} role="dialog" aria-modal="true" onClick={(e) => e.stopPropagation()}>
        <div className="sheet-header">
          <div style={{ minWidth: 0 }}>
            <div className="sheet-title">{title}</div>
            {subtitle && <div className="muted-text">{subtitle}</div>}
          </div>
          <div style={{ display: 'flex', gap: 8, flex: 'none' }}>
            {actions}
            <button type="button" className="btn btn-sm btn-icon btn-soft" onClick={onClose} aria-label={lang === 'en' ? 'Close' : 'قفل'}>
              <X size={18} />
            </button>
          </div>
        </div>
        <div className="sheet-body">{children}</div>
      </div>
    </div>
  );
}

export function Segments<T extends string>({
  value,
  options,
  onChange,
}: {
  value: T;
  options: Array<{ id: T; label: string; testId?: string }>;
  onChange: (id: T) => void;
}) {
  return (
    <div className="segments">
      {options.map((o) => (
        <button
          key={o.id}
          type="button"
          className="segment"
          aria-pressed={value === o.id}
          data-testid={o.testId}
          onClick={() => onChange(o.id)}
        >
          {o.label}
        </button>
      ))}
    </div>
  );
}

/** The first few items, and a button for the rest. */
export function Expandable<T>({ items, first, lang, children }: { items: T[]; first: number; lang: AppLanguage; children: (item: T) => ReactNode }) {
  const [all, setAll] = useState(false);
  const en = lang === 'en';
  return (
    <>
      {(all ? items : items.slice(0, first)).map(children)}
      {items.length > first && (
        <button type="button" className="btn btn-sm btn-soft" onClick={() => setAll(!all)}>
          {all ? (en ? 'Show less' : 'اعرض أقل') : en ? `Show all (${items.length})` : `اعرض الكل (${items.length})`}
        </button>
      )}
    </>
  );
}

export function EmptyState({ icon, title, hint, children }: { icon?: ReactNode; title: string; hint?: string; children?: ReactNode }) {
  return (
    <div className="card empty-state">
      {icon}
      <strong style={{ fontSize: 17 }}>{title}</strong>
      {hint && <div className="muted-text">{hint}</div>}
      {children}
    </div>
  );
}

interface ConfirmRequest {
  title: string;
  message?: string;
  /** The button says what it does: "Delete the expense", never "OK". */
  action: string;
  /** Saying yes adds something and deletes nothing, so the button is not red. */
  safe?: boolean;
}

const ConfirmContext = createContext<(request: ConfirmRequest) => Promise<boolean>>(async () => false);

/** Ask before something that cannot be undone: `if (await confirm({...}))`. */
export function useConfirm() {
  return useContext(ConfirmContext);
}

export function ConfirmProvider({ lang, children }: { lang: AppLanguage; children: ReactNode }) {
  const [request, setRequest] = useState<ConfirmRequest | null>(null);
  const answer = useRef<((yes: boolean) => void) | null>(null);

  const confirm = useCallback((next: ConfirmRequest) => {
    answer.current?.(false);
    setRequest(next);
    return new Promise<boolean>((resolve) => {
      answer.current = resolve;
    });
  }, []);

  const close = useCallback((yes: boolean) => {
    answer.current?.(yes);
    answer.current = null;
    setRequest(null);
  }, []);

  useEffect(() => () => answer.current?.(false), []);

  return (
    <ConfirmContext.Provider value={confirm}>
      {children}
      {request && (
        <Sheet title={request.title} subtitle={request.message} lang={lang} onTop onClose={() => close(false)}>
          <button type="button" className={`btn ${request.safe ? 'btn-primary' : 'btn-danger'}`} data-testid="confirm-yes" onClick={() => close(true)}>
            {request.action}
          </button>
          <button type="button" className="btn btn-soft" onClick={() => close(false)}>
            {lang === 'en' ? 'Go back' : 'رجوع'}
          </button>
        </Sheet>
      )}
    </ConfirmContext.Provider>
  );
}

/** Day and month in a square, the way every order card starts. */
export function DateBadge({ millis, lang, past = false }: { millis: number; lang: AppLanguage; past?: boolean }) {
  const locale = lang === 'en' ? 'en-GB' : 'ar-EG-u-nu-latn';
  if (!millis) {
    return (
      <div className="order-date-badge" data-past="true">
        <span className="order-date-month">{lang === 'en' ? 'No date' : 'بدون ميعاد'}</span>
      </div>
    );
  }
  const d = new Date(millis);
  return (
    <div className="order-date-badge" data-past={past}>
      <span className="order-date-day">{new Intl.DateTimeFormat(locale, { day: 'numeric' }).format(d)}</span>
      <span className="order-date-month">{new Intl.DateTimeFormat(locale, { month: 'short' }).format(d)}</span>
    </div>
  );
}

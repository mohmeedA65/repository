import type { LucideIcon } from 'lucide-react';
import { useId, type ComponentProps, type ReactNode } from 'react';

/** One subject of a form: its name on top, then rows separated by thin lines instead of a box around each. */
export function FormSection({ title, subtitle, icon: Icon, children }: { title: string; subtitle?: string; icon: LucideIcon; children: ReactNode }) {
  return (
    <section className="form-section">
      <div className="form-head">
        <span className="form-badge"><Icon size={17} aria-hidden /></span>
        <div style={{ minWidth: 0 }}>
          <h3>{title}</h3>
          {subtitle && <p>{subtitle}</p>}
        </div>
      </div>
      {children}
    </section>
  );
}

/** A field that is a row of its section. A tap anywhere on the row reaches the field. */
export function FormRow({ label, hint, children }: { label: string; hint?: string; children: ReactNode }) {
  return (
    <label className="form-row">
      <span className="form-row-label">{label}</span>
      {children}
      {hint && <span className="form-row-hint">{hint}</span>}
    </label>
  );
}

/** An amount, large enough to check at a glance. */
export function FormAmount({ label, ...input }: { label: string } & ComponentProps<'input'>) {
  const id = useId();
  return (
    <div className="form-amount">
      <label htmlFor={id}>{label}</label>
      <input id={id} type="text" inputMode="decimal" placeholder="0" className="mono" {...input} />
    </div>
  );
}

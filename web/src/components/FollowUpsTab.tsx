import { CheckCircle2, Circle, MessageCircle, Phone, Plus, Trash2 } from 'lucide-react';
import { useMemo, useState } from 'react';
import { dayKey } from '../lib/calendar';
import { daysUntil } from '../lib/photographerOrders';
import { EmptyState, Segments, Sheet, useConfirm } from './ui';
import {
  extractPhones,
  getFollowUpPriorityLabel,
  getFollowUpStageLabel,
  toWhatsAppDigits,
} from '../lib/studioLogic';
import type { AppLanguage, FollowUpPriority, FollowUpStage, FollowUpTask } from '../types/studio';

type FollowUpFilterChip = 'OPEN' | 'OVERDUE' | 'ALL' | 'DONE';

interface FollowUpsTabProps {
  tasks: FollowUpTask[];
  nowMillis: number;
  lang: AppLanguage;
  onToggleDone: (taskId: string, done: boolean) => Promise<void>;
  onSaveTask: (task: Partial<FollowUpTask>) => Promise<void>;
  onDeleteTask: (taskId: string) => Promise<void>;
  onToast: (msg: string, tone?: 'info' | 'error') => void;
}

export function FollowUpsTab({
  tasks,
  nowMillis,
  lang,
  onToggleDone,
  onSaveTask,
  onDeleteTask,
  onToast,
}: FollowUpsTabProps) {
  const confirm = useConfirm();
  // Late from the day after it was due, not during the day itself.
  const isLate = (t: FollowUpTask) => !t.done && t.dueDateMillis > 0 && daysUntil(t.dueDateMillis, nowMillis) < 0;
  const [filter, setFilter] = useState<FollowUpFilterChip>('OPEN');
  const [showAdd, setShowAdd] = useState(false);
  const [clientName, setClientName] = useState('');
  const [clientPhone, setClientPhone] = useState('');
  const [dueDateStr, setDueDateStr] = useState(() => dayKey(Date.now()));
  const [stage, setStage] = useState<FollowUpStage>('BEFORE_EVENT');
  const [priority, setPriority] = useState<FollowUpPriority>('MEDIUM');
  const [note, setNote] = useState('');
  const [saving, setSaving] = useState(false);

  const filtered = useMemo(() => {
    return tasks.filter((t) => {
      if (filter === 'OPEN') return !t.done;
      if (filter === 'DONE') return t.done;
      if (filter === 'OVERDUE') return isLate(t);
      return true;
    });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [tasks, filter, dayKey(nowMillis)]);

  const chips: Array<{ id: FollowUpFilterChip; ar: string; en: string }> = [
    { id: 'OPEN', ar: 'مفتوحة', en: 'Open' },
    { id: 'OVERDUE', ar: 'متأخرة', en: 'Overdue' },
    { id: 'ALL', ar: 'الكل', en: 'All' },
    { id: 'DONE', ar: 'مكتملة', en: 'Done' },
  ];

  const handleAddSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!clientName.trim()) {
      onToast(lang === 'en' ? 'Enter client name' : 'أدخل اسم العميل للمتابعة', 'error');
      return;
    }
    setSaving(true);
    try {
      const dueMillis = new Date(`${dueDateStr}T12:00:00`).getTime() || Date.now();
      await onSaveTask({
        clientName: clientName.trim(),
        clientPhone: clientPhone.trim(),
        dueDateMillis: dueMillis,
        stage,
        priority,
        done: false,
        note: note.trim(),
      });
      setClientName('');
      setClientPhone('');
      setNote('');
      setShowAdd(false);
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="screen-body">
      <Segments
        value={filter}
        onChange={setFilter}
        options={chips.map((c) => ({ id: c.id, label: lang === 'en' ? c.en : c.ar }))}
      />
      <button type="button" className="btn btn-primary" onClick={() => setShowAdd(true)}>
        <Plus size={18} />
        <span>{lang === 'en' ? 'New task' : 'مهمة جديدة'}</span>
      </button>

      {filtered.length === 0 ? (
        <EmptyState
          title={lang === 'en' ? 'No tasks here' : 'مفيش مهام هنا'}
          hint={lang === 'en' ? 'Add a client you need to call or remind.' : 'ضيف عميل محتاج تكلمه أو تفكّره بحاجة.'}
        />
      ) : (
        filtered.map((task) => {
          const isOverdue = isLate(task);
          const phone = extractPhones(task.clientPhone)[0] ?? '';
          const wa = toWhatsAppDigits(phone);
          const dateText =
            task.dueDateMillis > 0
              ? new Intl.DateTimeFormat(lang === 'en' ? 'en-GB' : 'ar-EG-u-nu-latn', {
                  day: 'numeric',
                  month: 'short',
                }).format(new Date(task.dueDateMillis))
              : '—';

          return (
            <div key={task.id} className="card" style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
              <div className="row-between">
                <button
                  type="button"
                  onClick={() => void onToggleDone(task.id, !task.done)}
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: 8,
                    border: 'none',
                    background: 'transparent',
                    cursor: 'pointer',
                    padding: 0,
                    textAlign: 'start',
                  }}
                >
                  {task.done ? (
                    <CheckCircle2 size={21} style={{ color: 'var(--emerald)', flexShrink: 0 }} />
                  ) : (
                    <Circle size={21} style={{ color: isOverdue ? 'var(--crimson)' : 'var(--accent)', flexShrink: 0 }} />
                  )}
                  <span
                    style={{
                      fontWeight: 800,
                      fontSize: 15.5,
                      textDecoration: task.done ? 'line-through' : 'none',
                      opacity: task.done ? 0.65 : 1,
                    }}
                  >
                    {task.clientName}
                  </span>
                </button>
                <div className="row-wrap">
                  <span
                    className={`pill ${
                      task.priority === 'HIGH' ? 'pill-crimson' : task.priority === 'MEDIUM' ? 'pill-amber' : 'pill-muted'
                    }`}
                  >
                    {getFollowUpPriorityLabel(task.priority, lang)}
                  </span>
                </div>
              </div>

              <div className="row-between">
                <span className="pill pill-accent" style={{ fontSize: 11.5 }}>
                  {getFollowUpStageLabel(task.stage, lang)}
                </span>
                <span className="mono muted-text" style={{ fontSize: 12, color: isOverdue ? 'var(--crimson)' : undefined }}>
                  {isOverdue ? `${lang === 'en' ? 'Overdue' : 'متأخرة'} • ` : ''}
                  {dateText}
                </span>
              </div>

              {task.note && <div className="muted-text">{task.note}</div>}

              <div className="row-between" style={{ paddingTop: 4 }}>
                <div className="row-wrap">
                  {phone && (
                    <a href={`tel:${phone}`} className="btn btn-sm btn-soft">
                      <Phone size={14} />
                      <span>{lang === 'en' ? 'Call' : 'اتصال'}</span>
                    </a>
                  )}
                  {wa && (
                    <a href={`https://wa.me/${wa}`} target="_blank" rel="noreferrer" className="btn btn-sm btn-emerald">
                      <MessageCircle size={14} />
                    </a>
                  )}
                </div>
                <button
                  type="button"
                  className="btn btn-sm btn-danger"
                  onClick={async () => {
                    const yes = await confirm({
                      title: lang === 'en' ? `Delete the task for ${task.clientName}?` : `تمسح مهمة ${task.clientName}؟`,
                      action: lang === 'en' ? 'Delete the task' : 'امسح المهمة',
                    });
                    if (yes) await onDeleteTask(task.id);
                  }}
                  aria-label="Delete task"
                >
                  <Trash2 size={14} />
                </button>
              </div>
            </div>
          );
        })
      )}

      {showAdd && (
        <Sheet title={lang === 'en' ? 'New follow-up task' : 'مهمة متابعة جديدة'} lang={lang} onClose={() => setShowAdd(false)}>
            <form className="stack" onSubmit={handleAddSubmit}>
              <div className="field-group">
                <label className="field-label">{lang === 'en' ? 'Client Name *' : 'اسم العميل *'}</label>
                <input className="field-input" required value={clientName} onChange={(e) => setClientName(e.target.value)} />
              </div>
              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
                <div className="field-group">
                  <label className="field-label">{lang === 'en' ? 'Phone' : 'رقم الهاتف'}</label>
                  <input className="field-input" type="tel" value={clientPhone} onChange={(e) => setClientPhone(e.target.value)} />
                </div>
                <div className="field-group">
                  <label className="field-label">{lang === 'en' ? 'Due Date' : 'تاريخ المتابعة'}</label>
                  <input className="field-input" type="date" value={dueDateStr} onChange={(e) => setDueDateStr(e.target.value)} />
                </div>
              </div>
              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
                <div className="field-group">
                  <label className="field-label">{lang === 'en' ? 'Stage' : 'المرحلة'}</label>
                  <select className="field-select" value={stage} onChange={(e) => setStage(e.target.value as FollowUpStage)}>
                    <option value="PRE_BOOKING">{getFollowUpStageLabel('PRE_BOOKING', lang)}</option>
                    <option value="DEPOSIT_REMINDER">{getFollowUpStageLabel('DEPOSIT_REMINDER', lang)}</option>
                    <option value="BEFORE_EVENT">{getFollowUpStageLabel('BEFORE_EVENT', lang)}</option>
                    <option value="POST_DELIVERY">{getFollowUpStageLabel('POST_DELIVERY', lang)}</option>
                  </select>
                </div>
                <div className="field-group">
                  <label className="field-label">{lang === 'en' ? 'Priority' : 'الأولوية'}</label>
                  <select className="field-select" value={priority} onChange={(e) => setPriority(e.target.value as FollowUpPriority)}>
                    <option value="HIGH">{getFollowUpPriorityLabel('HIGH', lang)}</option>
                    <option value="MEDIUM">{getFollowUpPriorityLabel('MEDIUM', lang)}</option>
                    <option value="LOW">{getFollowUpPriorityLabel('LOW', lang)}</option>
                  </select>
                </div>
              </div>
              <div className="field-group">
                <label className="field-label">{lang === 'en' ? 'Note' : 'ملاحظات'}</label>
                <textarea className="field-textarea" value={note} onChange={(e) => setNote(e.target.value)} />
              </div>
              <button type="submit" className="btn btn-primary" disabled={saving}>
                {saving ? (lang === 'en' ? 'Saving...' : 'جاري الحفظ...') : lang === 'en' ? 'Save Task' : 'حفظ المهمة'}
              </button>
            </form>
        </Sheet>
      )}
    </div>
  );
}

import { AlertTriangle, Plus, Trash2 } from 'lucide-react';
import { useMemo, useState } from 'react';
import {
  findBookingConflicts,
  findPhotographerConflicts,
  generateReceiptNumber,
  normalizeToLatin,
  parseExtras,
  parseNumberOrZero,
  serializeExtras,
  splitBookingPhones,
  sumExtras,
} from '../lib/studioLogic';
import type {
  AppLanguage,
  Booking,
  BookingStatus,
  PaymentMethod,
  ReceiptExtra,
  StudioMember,
  StudioPackage,
  StudioProfile,
} from '../types/studio';
import { usePermissions } from '../lib/roles';
import { formatMoney } from '../lib/studioLogic';
import type { OrderSource, SourceKind } from '../lib/orderSources';
import { StudioError } from '../lib/writes';
import { ClientSourceField } from './ClientSourceField';
import type { OrderTextResult } from '../lib/orderText';
import { OrderTextCard } from './OrderTextCard';
import { SaveContactButton } from './SaveContactButton';
import { Sheet, useConfirm } from './ui';

interface BookingEditorModalProps {
  initialBooking: Booking | null;
  existingBookings: Booking[];
  packages: StudioPackage[];
  profile: StudioProfile;
  /** Active team, to pick who is on this shoot. */
  teamMembers?: StudioMember[];
  /** Where this client came from, when somebody wrote it down. */
  source?: OrderSource;
  /** Campaigns to choose from, for whoever may see the ads reports. */
  campaigns: string[];
  lang: AppLanguage;
  onClose: () => void;
  onSave: (draft: Partial<Booking>, existingBooking: Booking | null, source: { kind: SourceKind | ''; campaign: string }) => Promise<void>;
  onToast: (msg: string, tone?: 'info' | 'error') => void;
}

function toLocalDateInput(millis: number): string {
  const d = new Date(millis > 0 ? millis : Date.now());
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

function toLocalTimeInput(millis: number): string {
  const d = new Date(millis > 0 ? millis : Date.now());
  const h = String(d.getHours()).padStart(2, '0');
  const min = String(d.getMinutes()).padStart(2, '0');
  return `${h}:${min}`;
}

export function BookingEditorModal({
  initialBooking,
  existingBookings,
  packages,
  profile,
  teamMembers = [],
  source,
  campaigns,
  lang,
  onClose,
  onSave,
  onToast,
}: BookingEditorModalProps) {
  const perms = usePermissions();
  const isEditing = Boolean(initialBooking);
  const defaultReceipt = useMemo(
    () =>
      initialBooking?.receiptNumber ||
      generateReceiptNumber(existingBookings.map((b) => b.receiptNumber)),
    [initialBooking, existingBookings]
  );

  const initialExtras = useMemo(
    () => parseExtras(initialBooking?.extrasSummary ?? ''),
    [initialBooking]
  );
  const initialBaseAmount = useMemo(() => {
    if (!initialBooking) return '';
    const extraAmt = initialBooking.extrasTotal || sumExtras(initialExtras);
    const base = Math.max(0, initialBooking.totalAmount - extraAmt);
    return base > 0 ? String(base) : '';
  }, [initialBooking, initialExtras]);

  const [receiptNumber, setReceiptNumber] = useState(defaultReceipt);
  const [clientName, setClientName] = useState(initialBooking?.clientName ?? '');
  const [clientPhone, setClientPhone] = useState(
    [initialBooking?.clientPhone, initialBooking?.clientPhone2].filter(Boolean).join(' / ')
  );
  const [occasionType, setOccasionType] = useState(initialBooking?.occasionType ?? '');
  const [presetOccasion, setPresetOccasion] = useState('');
  const [packageName, setPackageName] = useState(initialBooking?.packageName ?? '');
  // An order whose date is not set yet opens with an empty date, not with a made-up one.
  const [dateStr, setDateStr] = useState(() =>
    initialBooking && !initialBooking.sessionDateMillis
      ? ''
      : toLocalDateInput(initialBooking?.sessionDateMillis || Date.now() + 24 * 60 * 60 * 1000)
  );
  const [hasExplicitTime, setHasExplicitTime] = useState(initialBooking?.hasExplicitTime ?? true);
  const [timeStr, setTimeStr] = useState(() =>
    initialBooking?.sessionDateMillis ? toLocalTimeInput(initialBooking.sessionDateMillis) : '16:00'
  );
  const [location, setLocation] = useState(initialBooking?.location ?? '');
  const [photographerName, setPhotographerName] = useState(initialBooking?.photographerName ?? '');
  // Who is on this shoot; a photographer only sees bookings they are on.
  const [assignedEmails, setAssignedEmails] = useState<string[]>(initialBooking?.assignedEmails ?? []);
  // Each member's fee for this order, and what the team needs to do
  const [crewFeeTexts, setCrewFeeTexts] = useState<Record<string, string>>(() =>
    Object.fromEntries(Object.entries(initialBooking?.crewFees ?? {}).map(([k, v]) => [k, String(v)]))
  );
  const [crewNote, setCrewNote] = useState(initialBooking?.crewNote ?? '');
  const teamChoices = useMemo(() => {
    const active = teamMembers.filter((m) => m.active && m.memberEmail);
    const known = new Set(active.map((m) => m.memberEmail.toLowerCase()));
    return [
      ...active.map((m) => ({ email: m.memberEmail.toLowerCase(), name: m.label || m.memberEmail.split('@')[0] })),
      ...(initialBooking?.assignedEmails ?? [])
        .filter((e) => !known.has(e))
        .map((e) => ({ email: e, name: e.split('@')[0] })),
    ];
  }, [teamMembers, initialBooking]);
  const [baseAmountText, setBaseAmountText] = useState(initialBaseAmount);
  const [extraRows, setExtraRows] = useState(() =>
    initialExtras.map((e) => ({ label: e.label, priceText: e.price > 0 ? String(e.price) : '' }))
  );
  const extras: ReceiptExtra[] = extraRows.map((r) => ({ label: r.label, price: parseNumberOrZero(normalizeToLatin(r.priceText)) }));
  const [depositText, setDepositText] = useState(
    initialBooking && initialBooking.depositAmount > 0 ? String(initialBooking.depositAmount) : ''
  );
  const [printCostText, setPrintCostText] = useState(
    initialBooking && initialBooking.printCost > 0 ? String(initialBooking.printCost) : ''
  );
  const [photographerFeeText, setPhotographerFeeText] = useState(
    initialBooking && initialBooking.photographerFee > 0 ? String(initialBooking.photographerFee) : ''
  );
  const [paymentMethod, setPaymentMethod] = useState<PaymentMethod>(initialBooking?.paymentMethod ?? 'CASH');
  const [status, setStatus] = useState<BookingStatus>(initialBooking?.status ?? 'CONFIRMED');
  const [cameFrom, setCameFrom] = useState<{ kind: SourceKind | ''; campaign: string }>({ kind: source?.kind ?? '', campaign: source?.campaign ?? '' });
  const [notes, setNotes] = useState(initialBooking?.notes ?? '');
  const [sortedNotes, setSortedNotes] = useState('');
  const [saving, setSaving] = useState(false);
  const [touched, setTouched] = useState(false);
  const confirm = useConfirm();
  const close = async () => {
    if (saving) return;
    if (
      touched &&
      !(await confirm({
        title: lang === 'en' ? 'Leave without saving?' : 'تقفل من غير حفظ؟',
        message: lang === 'en' ? 'What you typed will be lost.' : 'اللي كتبته مش هيتحفظ.',
        action: lang === 'en' ? 'Leave without saving' : 'اقفل من غير حفظ',
      }))
    )
      return;
    onClose();
  };

  const sessionDateMillis = useMemo(() => {
    if (!dateStr) return 0;
    const t = hasExplicitTime && timeStr ? timeStr : '12:00';
    const parsed = new Date(`${dateStr}T${t}:00`).getTime();
    return Number.isFinite(parsed) ? parsed : 0;
  }, [dateStr, timeStr, hasExplicitTime]);

  const baseAmt = parseNumberOrZero(normalizeToLatin(baseAmountText));
  const extrasTotal = sumExtras(extras);
  const totalAmount = baseAmt + extrasTotal;
  const depositAmount = parseNumberOrZero(normalizeToLatin(depositText));

  const slotConflicts = useMemo(
    () =>
      findBookingConflicts(
        sessionDateMillis,
        existingBookings,
        initialBooking?.id ?? '',
        hasExplicitTime
      ),
    [sessionDateMillis, existingBookings, initialBooking?.id, hasExplicitTime]
  );
  const photoConflicts = useMemo(
    () =>
      findPhotographerConflicts(
        sessionDateMillis,
        photographerName,
        existingBookings,
        initialBooking?.id ?? '',
        hasExplicitTime
      ),
    [sessionDateMillis, photographerName, existingBookings, initialBooking?.id, hasExplicitTime]
  );

  const applyPackageTemplate = (pkgId: string) => {
    const found = packages.find((p) => p.id === pkgId);
    if (!found) return;
    setPackageName(found.name);
    // Only a value the last package put there is replaced; what the person wrote stays.
    if (found.category && (!occasionType.trim() || occasionType === presetOccasion)) {
      setOccasionType(found.category);
      setPresetOccasion(found.category);
    }
    setBaseAmountText(String(found.price));
    if (found.defaultPrintCost > 0) {
      setPrintCostText(String(found.defaultPrintCost));
    }
  };

  /** Puts what the client's message says into the fields. What it does not say stays as it was. */
  const fillFrom = (read: OrderTextResult) => {
    setTouched(true);
    if (read.clientName) setClientName(read.clientName);
    if (read.phones.length > 0) setClientPhone(read.phones.join(' / '));
    if (read.date) {
      const { year, month, day } = read.date;
      setDateStr(`${year}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`);
      // No made-up hour for a day that came without one.
      setHasExplicitTime(read.time !== null);
    }
    if (read.time) {
      setTimeStr(`${String(read.time.hour).padStart(2, '0')}:${String(read.time.minute).padStart(2, '0')}`);
      setHasExplicitTime(true);
    }
    const saved = read.packageIsSaved ? packages.find((p) => p.name === read.packageName) : undefined;
    if (saved) applyPackageTemplate(saved.id);
    else if (read.packageName) setPackageName(read.packageName);
    if (read.occasion) setOccasionType(read.occasion);
    if (read.location) setLocation(read.location);
    if (read.total !== null) setBaseAmountText(String(read.total));
    if (read.deposit !== null) setDepositText(String(read.deposit));
    // Sorting the same text again replaces its notes instead of adding them twice.
    const mine = read.notes.join('\n');
    const others = (sortedNotes ? notes.replace(sortedNotes, '') : notes).trim();
    setNotes([others, mine].filter(Boolean).join('\n').slice(0, 1000));
    setSortedNotes(mine);
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!clientName.trim()) {
      onToast(lang === 'en' ? 'Enter client name' : 'يرجى إدخال اسم العميل', 'error');
      return;
    }
    if (!packageName.trim()) {
      onToast(lang === 'en' ? 'Enter package / session name' : 'يرجى إدخال الباقة أو نوع السيشن', 'error');
      return;
    }
    const [phone1, phone2] = splitBookingPhones(clientPhone, '');
    setSaving(true);
    const draft: Partial<Booking> = {
      id: initialBooking?.id,
      receiptNumber: receiptNumber.trim() || defaultReceipt,
      clientName: clientName.trim(),
      clientPhone: phone1,
      clientPhone2: phone2,
      occasionType: occasionType.trim(),
      packageName: packageName.trim(),
      sessionDateMillis,
      hasExplicitTime,
      location: location.trim(),
      photographerName: photographerName.trim(),
      assignedEmails,
      crewFees: Object.fromEntries(
        assignedEmails
          .map((email) => [email, parseNumberOrZero(normalizeToLatin(crewFeeTexts[email] ?? ''))] as const)
          .filter(([, fee]) => fee > 0)
      ),
      crewNote: crewNote.trim().slice(0, 1000),
      totalAmount,
      depositAmount,
      extrasSummary: serializeExtras(extras),
      extrasTotal,
      printCost: parseNumberOrZero(normalizeToLatin(printCostText)),
      photographerFee: parseNumberOrZero(normalizeToLatin(photographerFeeText)),
      paymentMethod,
      status:
        !isEditing && depositAmount <= 0 && status === 'CONFIRMED'
          ? 'PENDING'
          : initialBooking?.status === 'PENDING' && status === 'PENDING' && depositAmount > 0 && initialBooking.depositAmount <= 0
            ? 'CONFIRMED'
            : status,
      notes: notes.trim(),
      // Keep the booking's own reminder when editing; new bookings take the studio default (0 = no reminder is valid).
      reminderMinutesBefore: initialBooking
        ? initialBooking.reminderMinutesBefore
        : profile.defaultReminderMinutes ?? 1440,
    };
    try {
      await onSave(draft, initialBooking, cameFrom);
    } catch (err) {
      if (!(err instanceof StudioError) || err.code !== 'paid-changed' || !initialBooking) throw err;
      // Another phone changed the paid amount while this form was open. Nothing was saved; the person decides.
      const money = (value: number) => formatMoney(value, profile.currency || 'ج.م', lang);
      const keepMine = await confirm({
        title: lang === 'en' ? 'Check the paid amount' : 'المدفوع محتاج مراجعة',
        message:
          lang === 'en'
            ? `It was ${money(initialBooking.depositAmount)}. You typed ${money(depositAmount)}, and meanwhile another phone made it ${money(err.amount)}. To keep that one, close this and type ${err.amount} in the deposit.`
            : `كان ${money(initialBooking.depositAmount)}. انت كتبت ${money(depositAmount)}، وفي نفس الوقت بقى ${money(err.amount)} من موبايل تاني. لو الصح هو ده، اقفل الرسالة واكتب ${err.amount} في العربون.`,
        action: lang === 'en' ? `Make it ${money(depositAmount)}` : `خليه ${money(depositAmount)}`,
      });
      if (keepMine) await onSave(draft, { ...initialBooking, depositAmount: err.amount }, cameFrom);
    } finally {
      setSaving(false);
    }
  };

  return (
    <Sheet
      title={isEditing ? (lang === 'en' ? 'Edit booking' : 'تعديل الحجز') : lang === 'en' ? 'New booking' : 'حجز جديد'}
      lang={lang}
      onClose={() => void close()}
    >
        <form
          className="stack"
          style={{ gap: 14 }}
          onSubmit={handleSubmit}
          onChange={() => setTouched(true)}
        >
          {(slotConflicts.length > 0 || photoConflicts.length > 0) && (
            <div className="card" style={{ borderColor: 'var(--amber)', background: 'var(--amber-soft)', color: 'var(--amber)' }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 6, fontWeight: 800, fontSize: 13 }}>
                <AlertTriangle size={16} />
                <span>
                  {photoConflicts.length > 0
                    ? lang === 'en'
                      ? `Photographer ${photographerName} has another session (${photoConflicts[0].clientName})`
                      : `تنبيه: المصور ${photographerName} لديه حجز متعارض (${photoConflicts[0].clientName})`
                    : lang === 'en'
                      ? `Time slot overlaps with ${slotConflicts[0].clientName}`
                      : `تنبيه تعارض وقت مع حجز: ${slotConflicts[0].clientName}`}
                </span>
              </div>
            </div>
          )}

          {/* New orders only: an order that already has payments is edited field by field. */}
          {!isEditing && <OrderTextCard packages={packages} lang={lang} onSorted={fillFrom} />}

          {packages.length > 0 && (
            <div className="field-group">
              <label className="field-label">{lang === 'en' ? 'Quick Package Fill' : 'اختر باقة جاهزة'}</label>
              <select className="field-select" defaultValue="" onChange={(e) => applyPackageTemplate(e.target.value)}>
                <option value="">{lang === 'en' ? '— Choose saved package —' : '— اختر من باقات الاستوديو —'}</option>
                {packages.map((p) => (
                  <option key={p.id} value={p.id}>
                    {p.name} ({p.price} {profile.currency})
                  </option>
                ))}
              </select>
            </div>
          )}

          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 10 }}>
            <div className="field-group">
              <label className="field-label">{lang === 'en' ? 'Receipt #' : 'رقم الإيصال'}</label>
              <input className="field-input mono" value={receiptNumber} onChange={(e) => setReceiptNumber(e.target.value)} />
            </div>
            <div className="field-group">
              <label className="field-label">{lang === 'en' ? 'Status' : 'الحالة'}</label>
              <select className="field-select" value={status} onChange={(e) => setStatus(e.target.value as BookingStatus)}>
                <option value="CONFIRMED">{lang === 'en' ? 'Confirmed' : 'مؤكد'}</option>
                <option value="PENDING">{lang === 'en' ? 'Pending Deposit' : 'بانتظار العربون'}</option>
                <option value="IN_PROGRESS">{lang === 'en' ? 'In Progress' : 'جاري التنفيذ'}</option>
              </select>
            </div>
          </div>

          <div className="field-group">
            <label className="field-label">{lang === 'en' ? 'Client Name *' : 'اسم العميل *'}</label>
            <input className="field-input" required value={clientName} onChange={(e) => setClientName(e.target.value)} />
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 10 }}>
            <div className="field-group">
              <label className="field-label">{lang === 'en' ? 'Phone(s)' : 'رقم الهاتف (أو رقمين)'}</label>
              <input
                className="field-input"
                type="tel"
                value={clientPhone}
                onChange={(e) => setClientPhone(e.target.value)}
                placeholder="01xxxxxxxxx"
              />
            </div>
            <div className="field-group">
              <label className="field-label">{lang === 'en' ? 'Occasion' : 'المناسبة'}</label>
              <input
                className="field-input"
                data-testid="occasion-input"
                maxLength={80}
                value={occasionType}
                onChange={(e) => setOccasionType(e.target.value)}
                placeholder={lang === 'en' ? 'Write any occasion' : 'اكتب المناسبة زي ما تحب'}
              />
            </div>
          </div>

          <div className="row-wrap">
            <SaveContactButton
              clientName={clientName}
              sessionDateMillis={sessionDateMillis}
              phone1={splitBookingPhones(clientPhone, '')[0]}
              phone2={splitBookingPhones(clientPhone, '')[1]}
              occasion={occasionType}
              packageName={packageName}
              location={location}
              lang={lang}
              onToast={onToast}
            />
          </div>

          <div className="field-group">
            <label className="field-label">{lang === 'en' ? 'Package / Session Type *' : 'الباقة / نوع السيشن *'}</label>
            <input className="field-input" required value={packageName} onChange={(e) => setPackageName(e.target.value)} />
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 10 }}>
            <div className="field-group">
              <label className="field-label">{lang === 'en' ? 'Session Date' : 'تاريخ الجلسة'}</label>
              <input type="date" className="field-input" value={dateStr} onChange={(e) => setDateStr(e.target.value)} />
            </div>
            <div className="field-group">
              <label className="field-label">
                <input
                  type="checkbox"
                  checked={hasExplicitTime}
                  onChange={(e) => setHasExplicitTime(e.target.checked)}
                  style={{ marginInlineEnd: 6 }}
                />
                {lang === 'en' ? 'Specific Time' : 'وقت محدد'}
              </label>
              <input
                type="time"
                className="field-input"
                disabled={!hasExplicitTime}
                value={timeStr}
                onChange={(e) => setTimeStr(e.target.value)}
              />
            </div>
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 10 }}>
            <div className="field-group">
              <label className="field-label">{lang === 'en' ? 'Venue / Location' : 'المكان / القاعة'}</label>
              <input className="field-input" value={location} onChange={(e) => setLocation(e.target.value)} />
            </div>
            <div className="field-group">
              <label className="field-label">{lang === 'en' ? 'Photographer' : 'المصور المكلف'}</label>
              <input className="field-input" value={photographerName} onChange={(e) => setPhotographerName(e.target.value)} />
            </div>
          </div>

          {teamChoices.length > 0 && (
            <div className="field-group">
              <label className="field-label">{lang === 'en' ? 'Shoot team' : 'فريق التصوير'}</label>
              <div className="row-wrap">
                {teamChoices.map(({ email, name }) => {
                  const selected = assignedEmails.includes(email);
                  return (
                    <button
                      key={email}
                      type="button"
                      className={`chip ${selected ? 'active' : ''}`}
                      aria-pressed={selected}
                      onClick={() => {
                        setTouched(true);
                        setAssignedEmails((cur) =>
                          selected ? cur.filter((e) => e !== email) : [...cur, email].slice(0, 10)
                        );
                        if (!selected && !photographerName.trim()) setPhotographerName(name);
                      }}
                    >
                      {name}
                    </button>
                  );
                })}
              </div>
              <div className="muted-text" style={{ fontSize: 12 }}>
                {lang === 'en'
                  ? "Everyone you pick gets this order: the client's details, the price, what is left, and their own fee."
                  : 'كل واحد تختاره بيوصله الأوردر: بيانات العميل وحسابه والباقي، وأجره هو بس.'}
              </div>
              {assignedEmails.map((email) => {
                const name = teamChoices.find((c) => c.email === email)?.name ?? email.split('@')[0];
                return (
                  <div className="field-group" key={`fee-${email}`}>
                    <label className="field-label">{lang === 'en' ? `${name}'s fee` : `أجر ${name}`}</label>
                    <input
                      className="field-input mono"
                      inputMode="decimal"
                      value={crewFeeTexts[email] ?? ''}
                      onChange={(e) => setCrewFeeTexts((cur) => ({ ...cur, [email]: e.target.value }))}
                      data-testid={`crew-fee-${email}`}
                    />
                  </div>
                );
              })}
              {assignedEmails.length > 0 && (
                <div className="field-group">
                  <label className="field-label">{lang === 'en' ? 'What the team needs to do' : 'التفاصيل المطلوبة من الفريق'}</label>
                  <textarea
                    className="field-input"
                    rows={2}
                    value={crewNote}
                    onChange={(e) => setCrewNote(e.target.value.slice(0, 1000))}
                    placeholder={lang === 'en' ? 'Shown to the member on their order' : 'بتظهر للعضو في الأوردر بتاعه'}
                  />
                </div>
              )}
            </div>
          )}

          {/* Pricing & Extras */}
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 10 }}>
            <div className="field-group">
              <label className="field-label">{lang === 'en' ? 'Package Price' : 'سعر الباقة الأساسي'}</label>
              <input
                type="text"
                inputMode="decimal"
                className="field-input mono"
                value={baseAmountText}
                onChange={(e) => setBaseAmountText(e.target.value)}
                placeholder="0"
              />
            </div>
            <div className="field-group">
              <label className="field-label">{lang === 'en' ? 'Deposit Paid' : 'العربون المدفوع'}</label>
              <input
                type="text"
                inputMode="decimal"
                className="field-input mono"
                value={depositText}
                onChange={(e) => setDepositText(e.target.value)}
                placeholder="0"
              />
            </div>
          </div>

          <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
            <div className="row-between">
              <span className="field-label">{lang === 'en' ? 'Extras' : 'الإضافات'}</span>
              <button
                type="button"
                className="btn btn-sm btn-soft"
                onClick={() => setExtraRows((prev) => [...prev, { label: '', priceText: '' }])}
              >
                <Plus size={14} />
                <span>{lang === 'en' ? 'Add Extra' : 'إضافة بند'}</span>
              </button>
            </div>
            {extraRows.map((ex, idx) => (
              <div key={idx} style={{ display: 'grid', gridTemplateColumns: 'minmax(0, 1.6fr) minmax(0, 1fr) auto', gap: 6, alignItems: 'center' }}>
                <input
                  className="field-input"
                  value={ex.label}
                  onChange={(e) =>
                    setExtraRows((prev) => prev.map((it, i) => (i === idx ? { ...it, label: e.target.value } : it)))
                  }
                  placeholder={lang === 'en' ? 'Item name' : 'اسم الإضافة'}
                />
                <input
                  className="field-input mono"
                  inputMode="decimal"
                  value={ex.priceText}
                  onChange={(e) =>
                    setExtraRows((prev) => prev.map((it, i) => (i === idx ? { ...it, priceText: e.target.value } : it)))
                  }
                  placeholder="0"
                />
                <button
                  type="button"
                  className="btn btn-sm btn-danger"
                  onClick={() => setExtraRows((prev) => prev.filter((_, i) => i !== idx))}
                >
                  <Trash2 size={14} />
                </button>
              </div>
            ))}
            <div className="row-between" style={{ paddingTop: 4 }}>
              <span className="muted-text">{lang === 'en' ? 'Final Total:' : 'الإجمالي النهائي:'}</span>
              <strong className="mono" style={{ color: 'var(--accent-ink)', fontSize: 15 }}>
                {formatMoney(totalAmount, profile.currency || 'ج.م', lang)}
              </strong>
            </div>
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(140px, 1fr))', gap: 10 }}>
            <div className="field-group">
              <label className="field-label">{lang === 'en' ? 'Method' : 'طريقة الدفع'}</label>
              <select
                className="field-select"
                value={paymentMethod}
                onChange={(e) => setPaymentMethod(e.target.value as PaymentMethod)}
              >
                <option value="CASH">{lang === 'en' ? 'Cash' : 'نقدي'}</option>
                <option value="INSTAPAY">InstaPay</option>
                <option value="VODAFONE_CASH">{lang === 'en' ? 'Vodafone' : 'فودافون'}</option>
                <option value="BANK_TRANSFER">{lang === 'en' ? 'Bank' : 'تحويل'}</option>
                <option value="CARD">{lang === 'en' ? 'Card' : 'كارت'}</option>
              </select>
            </div>
            {perms.canSeeProfitAndExpenses && (<>
            <div className="field-group">
              <label className="field-label">{lang === 'en' ? 'Print Cost' : 'الطباعة'}</label>
              <input
                type="text"
                inputMode="decimal"
                className="field-input mono"
                value={printCostText}
                onChange={(e) => setPrintCostText(e.target.value)}
                placeholder="0"
              />
            </div>
            <div className="field-group">
              <label className="field-label">{lang === 'en' ? 'Photographer fee (when no team is picked)' : 'أجر المصور (لو مفيش فريق)'}</label>
              <input
                type="text"
                inputMode="decimal"
                className="field-input mono"
                value={photographerFeeText}
                onChange={(e) => setPhotographerFeeText(e.target.value)}
                placeholder="0"
              />
            </div>
            </>)}
          </div>

          <div className="field-group" data-testid="client-source">
            <span className="field-label">{lang === 'en' ? 'How did they find you? (optional)' : 'العميل جه منين؟ (اختياري)'}</span>
            <ClientSourceField
              {...cameFrom}
              campaigns={campaigns}
              lang={lang}
              onChange={(kind, campaign) => {
                setCameFrom({ kind, campaign });
                setTouched(true);
              }}
            />
          </div>

          <div className="field-group">
            <label className="field-label">{lang === 'en' ? 'Notes' : 'ملاحظات'}</label>
            <textarea className="field-textarea" value={notes} onChange={(e) => setNotes(e.target.value)} />
          </div>

          <button type="submit" className="btn btn-primary" disabled={saving}>
            {saving
              ? lang === 'en'
                ? 'Saving...'
                : 'جاري الحفظ...'
              : isEditing
                ? lang === 'en'
                  ? 'Save Changes'
                  : 'حفظ التعديلات'
                : lang === 'en'
                  ? 'Create Booking & Issue Receipt'
                  : 'حفظ الحجز وإصدار الإيصال'}
          </button>
        </form>
    </Sheet>
  );
}

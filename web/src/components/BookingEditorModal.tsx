import { CalendarDays, Camera, ChevronDown, Lock, Megaphone, Plus, SlidersHorizontal, Trash2, User, Users, Wallet } from 'lucide-react';
import { useMemo, useState } from 'react';
import {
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
import { FormAmount, FormRow, FormSection } from './FormParts';
import { OrderTextCard, PAYMENT_METHODS } from './OrderTextCard';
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
  /** The price written in the sorted text: the agreed one, which choosing a package does not change. */
  const [sortedAmount, setSortedAmount] = useState('');
  const [saving, setSaving] = useState(false);
  const [touched, setTouched] = useState(false);
  // The less used fields open by themselves when the order already has something in them.
  const [moreOpen, setMoreOpen] = useState(
    Boolean(initialBooking && (initialExtras.length > 0 || initialBooking.notes || initialBooking.printCost > 0 || initialBooking.photographerFee > 0))
  );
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
  const settled = totalAmount > 0 && depositAmount >= totalAmount;
  const currency = profile.currency || 'ج.م';
  const en = lang === 'en';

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

  const applyPackageTemplate = (pkgId: string, keepAmount = sortedAmount !== '' && baseAmountText === sortedAmount) => {
    const found = packages.find((p) => p.id === pkgId);
    if (!found) return;
    setPackageName(found.name);
    // Only a value the last package put there is replaced; what the person wrote stays.
    if (found.category && (!occasionType.trim() || occasionType === presetOccasion)) {
      setOccasionType(found.category);
      setPresetOccasion(found.category);
    }
    if (!keepAmount) setBaseAmountText(String(found.price));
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
    if (saved) applyPackageTemplate(saved.id, false);
    else if (read.packageName) setPackageName(read.packageName);
    if (read.occasion) setOccasionType(read.occasion);
    if (read.location) setLocation(read.location);
    if (read.total !== null) setBaseAmountText(String(read.total));
    setSortedAmount(read.total !== null ? String(read.total) : '');
    if (read.deposit !== null) setDepositText(String(read.deposit));
    if (read.payment) setPaymentMethod(read.payment);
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
          {/* New orders only: an order that already has payments is edited field by field. */}
          {!isEditing && (
            <OrderTextCard
              memory={() => ({
                packages: packages.map((p) => ({ name: p.name, price: p.price })),
                places: [...new Set(existingBookings.map((b) => b.location))],
                clientNames: existingBookings.map((b) => b.clientName),
                prices: existingBookings.map((b) => b.totalAmount),
              })}
              currency={currency}
              lang={lang}
              onSorted={fillFrom}
            />
          )}

          <FormSection title={en ? 'Client' : 'العميل'} icon={User}>
            <FormRow label={en ? 'Client name *' : 'اسم العميل *'}>
              <input required value={clientName} onChange={(e) => setClientName(e.target.value)} />
            </FormRow>
            <FormRow label={en ? 'Mobile / WhatsApp (one or two)' : 'رقم الموبايل / واتساب (أو رقمين)'}>
              <input type="tel" value={clientPhone} onChange={(e) => setClientPhone(e.target.value)} placeholder="01xxxxxxxxx" />
            </FormRow>
            <div className="form-pad">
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
          </FormSection>

          <FormSection title={en ? 'Date & place' : 'الموعد والمكان'} icon={CalendarDays}>
            <div className="form-split">
              <FormRow label={en ? 'Date' : 'التاريخ'}>
                <input type="date" value={dateStr} onChange={(e) => setDateStr(e.target.value)} />
              </FormRow>
              <FormRow label={en ? 'Time' : 'الساعة'}>
                <input type="time" disabled={!hasExplicitTime} value={hasExplicitTime ? timeStr : ''} onChange={(e) => setTimeStr(e.target.value)} />
              </FormRow>
            </div>
            <label className="form-row" style={{ display: 'flex', alignItems: 'center', gap: 9, fontSize: 14 }}>
              <input
                type="checkbox"
                checked={!hasExplicitTime}
                onChange={(e) => setHasExplicitTime(!e.target.checked)}
                style={{ width: 19, height: 19, margin: 0, accentColor: 'var(--accent)' }}
              />
              {en ? 'The time is not set yet' : 'الساعة لسه مش محددة'}
            </label>
            <FormRow label={en ? 'Location / venue' : 'مكان التصوير / القاعة'}>
              <input value={location} onChange={(e) => setLocation(e.target.value)} />
            </FormRow>
          </FormSection>

          <FormSection title={en ? 'Package & occasion' : 'الباقة والمناسبة'} icon={Camera}>
            {packages.length > 0 && (
              <FormRow label={en ? 'Saved packages' : 'اختار من باقاتك'}>
                <select value={packages.find((p) => p.name === packageName)?.id ?? ''} onChange={(e) => applyPackageTemplate(e.target.value)}>
                  <option value="">{en ? 'Choose a package' : 'اختار باقة'}</option>
                  {packages.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.name} ({formatMoney(p.price, currency, lang)})
                    </option>
                  ))}
                </select>
              </FormRow>
            )}
            <FormRow label={en ? 'Package or offer details *' : 'الباقة أو تفاصيل العرض *'}>
              <input required value={packageName} onChange={(e) => setPackageName(e.target.value)} />
            </FormRow>
            <FormRow label={en ? 'Occasion' : 'المناسبة'}>
              <input
                data-testid="occasion-input"
                maxLength={80}
                value={occasionType}
                onChange={(e) => setOccasionType(e.target.value)}
                placeholder={en ? 'Write any occasion' : 'اكتب المناسبة زي ما تحب'}
              />
            </FormRow>
          </FormSection>

          <FormSection title={en ? 'Payment' : 'الحساب'} icon={Wallet}>
            <div className="form-pad">
              <div className="two-cols">
                <FormAmount
                  label={en ? `Price (${currency})` : `السعر (${currency})`}
                  value={baseAmountText}
                  onChange={(e) => setBaseAmountText(e.target.value)}
                />
                <FormAmount
                  label={en ? `Deposit (${currency})` : `العربون (${currency})`}
                  value={depositText}
                  onChange={(e) => setDepositText(e.target.value)}
                />
              </div>
              {totalAmount > 0 && depositAmount > totalAmount && (
                <div style={{ color: 'var(--amber)', fontWeight: 700, fontSize: 13 }}>
                  {en ? 'The deposit is more than the price. Check the amounts.' : 'العربون أكبر من السعر، راجع المبالغ.'}
                </div>
              )}
              <span className="field-label">{en ? 'Payment method' : 'طريقة الدفع'}</span>
              <div className="row-wrap">
                {(Object.keys(PAYMENT_METHODS) as PaymentMethod[]).map((method) => (
                  <button
                    key={method}
                    type="button"
                    className={`chip ${paymentMethod === method ? 'active' : ''}`}
                    aria-pressed={paymentMethod === method}
                    onClick={() => {
                      setTouched(true);
                      setPaymentMethod(method);
                    }}
                  >
                    {PAYMENT_METHODS[method][en ? 1 : 0]}
                  </button>
                ))}
              </div>
            </div>
          </FormSection>

          {teamChoices.length > 0 && (
            <FormSection
              title={en ? 'Shoot team' : 'فريق التصوير'}
              subtitle={en ? 'A member only sees orders sent to them' : 'العضو بيشوف الأوردرات اللي اتبعتت له بس'}
              icon={Users}
            >
              <div className="form-pad">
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
              </div>
              {assignedEmails.map((email) => {
                const name = teamChoices.find((c) => c.email === email)?.name ?? email.split('@')[0];
                return (
                  <FormRow key={`fee-${email}`} label={en ? `${name}'s fee (${currency})` : `أجر ${name} (${currency})`}>
                    <input
                      className="mono"
                      inputMode="decimal"
                      placeholder="0"
                      value={crewFeeTexts[email] ?? ''}
                      onChange={(e) => setCrewFeeTexts((cur) => ({ ...cur, [email]: e.target.value }))}
                      data-testid={`crew-fee-${email}`}
                    />
                  </FormRow>
                );
              })}
              {assignedEmails.length > 0 && (
                <FormRow label={en ? 'What the team needs to do' : 'التفاصيل المطلوبة من الفريق'}>
                  <textarea
                    rows={2}
                    value={crewNote}
                    onChange={(e) => setCrewNote(e.target.value.slice(0, 1000))}
                    placeholder={en ? 'Shown to the member on their order' : 'بتظهر للعضو في الأوردر بتاعه'}
                  />
                </FormRow>
              )}
            </FormSection>
          )}

          <FormSection title={en ? 'How did they find you? (optional)' : 'العميل جه منين؟ (اختياري)'} icon={Megaphone}>
            <div className="form-pad" data-testid="client-source">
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
          </FormSection>

          <section className="form-section">
            <button type="button" className="form-more" aria-expanded={moreOpen} onClick={() => setMoreOpen(!moreOpen)} data-testid="more-details">
              <span className="form-head">
                <span className="form-badge"><SlidersHorizontal size={17} aria-hidden /></span>
                <span>
                  <strong style={{ fontSize: 16, display: 'block' }}>{en ? 'More details (optional)' : 'تفاصيل إضافية (اختياري)'}</strong>
                  <span className="muted-text" style={{ fontSize: 12.5 }}>
                    {en ? 'Notes, add-ons, photographer, status' : 'ملاحظات، إضافات، المصور، الحالة'}
                  </span>
                </span>
              </span>
              <ChevronDown size={20} style={{ flex: 'none', transform: moreOpen ? 'rotate(180deg)' : undefined }} />
            </button>
            {moreOpen && (
              <>
                <FormRow label={en ? 'Notes' : 'ملاحظات'}>
                  <textarea rows={3} value={notes} onChange={(e) => setNotes(e.target.value)} />
                </FormRow>
                <div className="form-split">
                  <FormRow label={en ? 'Status' : 'الحالة'}>
                    <select value={status} onChange={(e) => setStatus(e.target.value as BookingStatus)}>
                      <option value="CONFIRMED">{en ? 'Confirmed' : 'مؤكد'}</option>
                      <option value="PENDING">{en ? 'Pending deposit' : 'بانتظار العربون'}</option>
                      <option value="IN_PROGRESS">{en ? 'In progress' : 'جاري التنفيذ'}</option>
                    </select>
                  </FormRow>
                  <FormRow label={en ? 'Receipt #' : 'رقم الإيصال'}>
                    <input className="mono" value={receiptNumber} onChange={(e) => setReceiptNumber(e.target.value)} />
                  </FormRow>
                </div>
                <div className="form-row">
                  <div className="row-between" style={{ marginBottom: extraRows.length > 0 ? 8 : 0 }}>
                    <span className="form-row-label">{en ? 'Add-ons (album, reels...)' : 'إضافات على الباقة (ألبوم، ريلز...)'}</span>
                    <button
                      type="button"
                      className="btn btn-sm btn-soft"
                      onClick={() => {
                        setTouched(true);
                        setExtraRows((prev) => [...prev, { label: '', priceText: '' }]);
                      }}
                    >
                      <Plus size={14} />
                      <span>{en ? 'Add' : 'إضافة بند'}</span>
                    </button>
                  </div>
                  <div className="stack" style={{ gap: 6 }}>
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
                  </div>
                </div>
                <div className="form-private">
                  <div className="row-wrap muted-text" style={{ gap: 6, padding: '2px 16px', fontSize: 12.5 }}>
                    <Lock size={14} aria-hidden />
                    <span>{en ? "For the studio only, not on the client's receipt" : 'للإدارة بس، مش بيظهر في إيصال العميل'}</span>
                  </div>
                  <FormRow
                    label={en ? 'Photographer in charge' : 'اسم المصور المسؤول'}
                    // One quiet line, only when the same photographer is on two shoots at once.
                    hint={photoConflicts.length > 0 ? (en ? 'This photographer has another shoot at this time' : 'المصور ده عنده تصوير تاني في نفس الوقت') : undefined}
                  >
                    <input value={photographerName} onChange={(e) => setPhotographerName(e.target.value)} />
                  </FormRow>
                  {perms.canSeeProfitAndExpenses && (
                    <div className="form-split">
                      <FormRow label={en ? 'Printing' : 'الطباعة'}>
                        <input className="mono" inputMode="decimal" placeholder="0" value={printCostText} onChange={(e) => setPrintCostText(e.target.value)} />
                      </FormRow>
                      <FormRow label={en ? "Photographer's fee" : 'أجر المصور (لو مفيش فريق)'}>
                        <input
                          className="mono"
                          inputMode="decimal"
                          placeholder="0"
                          value={photographerFeeText}
                          onChange={(e) => setPhotographerFeeText(e.target.value)}
                        />
                      </FormRow>
                    </div>
                  )}
                </div>
              </>
            )}
          </section>

          {/* Always in view: what the order comes to, and the save button. */}
          <div className="form-bar">
            <div className="bar-amounts">
              <div>
                <span>{extrasTotal > 0 ? (en ? 'Total with add-ons' : 'الإجمالي بالإضافات') : en ? 'Price' : 'السعر'}</span>
                <strong className="mono">{formatMoney(totalAmount, currency, lang)}</strong>
              </div>
              <div>
                <span>{en ? 'Deposit' : 'العربون'}</span>
                <strong className="mono">{formatMoney(depositAmount, currency, lang)}</strong>
              </div>
              <div data-testid="remaining-amount">
                <span>{en ? 'Remaining' : 'المتبقي'}</span>
                <strong className="mono" style={{ color: settled ? 'var(--emerald)' : 'var(--amber)' }}>
                  {settled ? (en ? 'Settled ✓' : 'خالص ✓') : formatMoney(Math.max(0, totalAmount - depositAmount), currency, lang)}
                </strong>
              </div>
            </div>
            <button type="submit" className="btn btn-primary" disabled={saving}>
              {saving
                ? en ? 'Saving...' : 'جاري الحفظ...'
                : isEditing
                  ? en ? 'Save changes' : 'حفظ التعديلات'
                  : en ? 'Save booking & issue receipt' : 'حفظ الحجز وإصدار الإيصال'}
            </button>
          </div>
        </form>
    </Sheet>
  );
}

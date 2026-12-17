import {
  ChevronLeft,
  ChevronRight,
  Globe,
  LogOut,
  Mail,
  Package,
  Palette,
  Plus,
  RefreshCw,
  Share,
  Shield,
  Smartphone,
  Trash2,
  UserPlus,
  Wallet,
  X,
} from 'lucide-react';
import { useMemo, useState } from 'react';
import {
  calculateFinancials,
  computeLiveElapsedMillis,
  formatElapsedDuration,
  formatMoney,
  formatRelativeSeenLabel,
  getExpenseCategoryLabel,
  normalizeToLatin,
  parseNumberOrZero,
  resolveTeamPresenceStatuses,
} from '../lib/studioLogic';
import { STUDIO_THEME_PALETTES } from '../lib/theme';
import { ASSIGNABLE_ROLES, roleDescription, roleLabel, usePermissions } from '../lib/roles';
import type {
  MemberRole,
  AppLanguage,
  AppThemeMode,
  AppThemeStyle,
  Booking,
  ConnectedDevice,
  ExpenseCategory,
  StudioExpense,
  StudioMember,
  StudioPackage,
  StudioProfile,
} from '../types/studio';

type MgmtSheet = null | 'FINANCE' | 'PACKAGES' | 'TEAM' | 'APPEARANCE';

interface ManagementTabProps {
  userEmail: string;
  isSharedWorkspace: boolean;
  sharedOwnerEmail: string;
  effectiveStudioName: string;
  bookings: Booking[];
  packages: StudioPackage[];
  expenses: StudioExpense[];
  profile: StudioProfile;
  studioMembers: StudioMember[];
  connectedDevices: ConnectedDevice[];
  localDeviceId: string;
  localDeviceName: string;
  memberName: string;
  nowMillis: number;
  themeStyle: AppThemeStyle;
  themeMode: AppThemeMode;
  lang: AppLanguage;
  onChangeMemberName: (name: string) => void;
  onPingDevices: () => Promise<void>;
  onRemoveDevice: (deviceId: string) => Promise<void>;
  onSaveExpense: (exp: Partial<StudioExpense>) => Promise<void>;
  onDeleteExpense: (id: string) => Promise<void>;
  onSavePackage: (pkg: Partial<StudioPackage>) => Promise<void>;
  onDeletePackage: (id: string) => Promise<void>;
  onGrantMember: (email: string, label: string) => Promise<void>;
  onRevokeMember: (email: string) => Promise<void>;
  onChangeMemberRole?: (email: string, role: MemberRole) => Promise<void>;
  onSetMemberActive?: (email: string, active: boolean) => Promise<void>;
  onLeaveSharedWorkspace: () => Promise<void>;
  onSaveProfile: (profile: StudioProfile) => Promise<void>;
  onChangeThemeStyle: (style: AppThemeStyle) => void;
  onChangeThemeMode: (mode: AppThemeMode) => void;
  onToggleLanguage: () => void;
  onSignOut: () => Promise<void>;
  onToast: (msg: string, tone?: 'info' | 'error') => void;
}

export function ManagementTab({
  userEmail,
  isSharedWorkspace,
  sharedOwnerEmail,
  effectiveStudioName,
  bookings,
  packages,
  expenses,
  profile,
  studioMembers,
  connectedDevices,
  localDeviceId,
  localDeviceName,
  memberName,
  nowMillis,
  themeStyle,
  themeMode,
  lang,
  onChangeMemberName,
  onPingDevices,
  onRemoveDevice,
  onSaveExpense,
  onDeleteExpense,
  onSavePackage,
  onDeletePackage,
  onGrantMember,
  onRevokeMember,
  onChangeMemberRole,
  onSetMemberActive,
  onLeaveSharedWorkspace,
  onSaveProfile,
  onChangeThemeStyle,
  onChangeThemeMode,
  onToggleLanguage,
  onSignOut,
  onToast,
}: ManagementTabProps) {
  const perms = usePermissions();
  const [openSheet, setOpenSheet] = useState<MgmtSheet>(null);
  const [pinging, setPinging] = useState(false);
  const currency = profile.currency || 'ج.م';

  // Live team presence sorted accurately (On-site -> Online -> Offline)
  const deviceStatuses = useMemo(
    () =>
      resolveTeamPresenceStatuses({
        connectedDevices,
        bookings,
        localDeviceId,
        localMemberName: memberName,
        localUserEmail: userEmail,
        localDeviceModelName: localDeviceName,
        nowMillis,
        includeLocalFallback: true,
      }).slice(0, 12),
    [connectedDevices, bookings, localDeviceId, memberName, userEmail, localDeviceName, nowMillis]
  );

  const onlineCount = useMemo(() => deviceStatuses.filter((d) => d.isOnlineNow).length, [deviceStatuses]);

  // Finance totals
  const financeSummary = useMemo(() => {
    let grossRevenue = 0;
    let totalCollected = 0;
    let printCosts = 0;
    let photoFees = 0;
    for (const b of bookings) {
      if (b.status === 'CANCELLED') continue;
      const fin = calculateFinancials(b);
      grossRevenue += fin.finalTotal;
      totalCollected += fin.depositAmount;
      printCosts += fin.printCost;
      photoFees += fin.photographerFee;
    }
    const studioExpenses = expenses.reduce((sum, e) => sum + e.amount, 0);
    const netProfit = grossRevenue - printCosts - photoFees - studioExpenses;
    return { grossRevenue, totalCollected, printCosts, photoFees, studioExpenses, netProfit };
  }, [bookings, expenses]);

  // Sub-sheet local states
  const [expTitle, setExpTitle] = useState('');
  const [expAmount, setExpAmount] = useState('');
  const [expCat, setExpCat] = useState<ExpenseCategory>('EQUIPMENT');
  const [pkgName, setPkgName] = useState('');
  const [pkgPrice, setPkgPrice] = useState('');
  const [pkgDeliverables, setPkgDeliverables] = useState('');
  const [memberEmailInput, setMemberEmailInput] = useState('');
  const [memberLabelInput, setMemberLabelInput] = useState('');
  const [localNameDraft, setLocalNameDraft] = useState(memberName);
  const [studioDraft, setStudioDraft] = useState<StudioProfile>(profile);
  const [busy, setBusy] = useState(false);

  const ChevronIcon = lang === 'en' ? ChevronRight : ChevronLeft;

  const openStudioSheet = () => {
    setStudioDraft(profile);
    setOpenSheet('APPEARANCE');
  };

  return (
    <div className="screen-body">
      {/* Live Connected Team & Devices Server Card (inside Management!) */}
      <div className="card" style={{ borderColor: 'color-mix(in srgb, var(--emerald) 45%, var(--border))', display: 'flex', flexDirection: 'column', gap: 11 }}>
        <div className="row-between">
          <div>
            <div className="section-title">
              <span className="live-dot online" />
              <span>{lang === 'en' ? 'Live Connected Devices' : 'الأجهزة والمصورين المتصلين الآن'}</span>
            </div>
            <div className="muted-text" style={{ fontSize: 12, marginTop: 2 }}>
              {lang === 'en'
                ? `Live • ${onlineCount} online now • ${effectiveStudioName}`
                : `مباشر • ${onlineCount} أونلاين الآن • ${effectiveStudioName}`}
            </div>
          </div>
          <button
            type="button"
            className="btn btn-sm btn-soft"
            disabled={pinging}
            onClick={async () => {
              setPinging(true);
              try {
                await onPingDevices();
                onToast(lang === 'en' ? 'Live status updated ✓' : 'تم تحديث الاتصال اللحظي ✓');
              } finally {
                setPinging(false);
              }
            }}
          >
            <RefreshCw size={14} className={pinging ? 'spin' : ''} />
            <span>{lang === 'en' ? 'Ping' : 'تحديث لحظي'}</span>
          </button>
        </div>

        <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
          {deviceStatuses.map((dev) => (
            <div
              key={dev.deviceId}
              style={{
                padding: '10px 12px',
                borderRadius: 13,
                background: 'var(--bg)',
                border: `1px solid ${dev.isThisDevice ? 'var(--accent)' : 'var(--border)'}`,
                display: 'flex',
                flexDirection: 'column',
                gap: 5,
              }}
            >
              <div className="row-between">
                <div style={{ display: 'flex', alignItems: 'center', gap: 7, minWidth: 0 }}>
                  <span className={`live-dot ${dev.isOnlineNow ? 'online' : 'offline'}`} />
                  <strong style={{ fontSize: 14.5 }}>{dev.photographerName}</strong>
                  {dev.isThisDevice && (
                    <span className="pill pill-accent" style={{ fontSize: 10.5, padding: '2px 7px' }}>
                      {lang === 'en' ? 'This iPhone' : 'هذا الجهاز'}
                    </span>
                  )}
                </div>
                <div className="row-wrap">
                  <span className={`pill ${dev.isOnlineNow ? 'pill-emerald' : 'pill-muted'}`} style={{ fontSize: 11 }}>
                    {formatRelativeSeenLabel(dev.lastSeenMillis, nowMillis, lang)}
                  </span>
                  {!dev.isThisDevice && (
                    <button
                      type="button"
                      className="btn btn-sm btn-soft"
                      style={{ minHeight: 28, padding: '0 7px' }}
                      aria-label="Remove device"
                      onClick={() => void onRemoveDevice(dev.deviceId)}
                    >
                      <Trash2 size={13} />
                    </button>
                  )}
                </div>
              </div>

              <div className="row-wrap" style={{ fontSize: 12, color: 'var(--muted)' }}>
                {dev.deviceModelName && (
                  <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                    <Smartphone size={12} />
                    <span>{dev.deviceModelName}</span>
                  </span>
                )}
                {dev.userEmail && (
                  <span className="mono" style={{ display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                    <Mail size={12} />
                    <span>{dev.userEmail}</span>
                  </span>
                )}
              </div>

              {dev.activeSession && (
                <div style={{ fontSize: 12.5 }}>
                  <span className={`pill ${dev.presenceState === 'ON_SITE_NOW' ? 'pill-emerald' : 'pill-amber'}`}>
                    {dev.presenceState === 'ON_SITE_NOW'
                      ? `${lang === 'en' ? 'At venue' : 'في اللوكيشن'}: ${dev.activeClientName} • ${formatElapsedDuration(
                          computeLiveElapsedMillis(dev.activeSession, nowMillis),
                          lang
                        )}`
                      : `${lang === 'en' ? 'Completed today' : 'أنهى اليوم'}: ${dev.activeClientName}`}
                  </span>
                </div>
              )}
            </div>
          ))}
        </div>
      </div>

      {/* Grouped iOS Management Menu */}
      <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
        {perms.canSeeProfitAndExpenses && (
        <button
          type="button"
          className="card card-press row-between"
          style={{ width: '100%', cursor: 'pointer', textAlign: 'start' }}
          onClick={() => setOpenSheet('FINANCE')}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: 11 }}>
            <span className="pill pill-emerald" style={{ padding: 9 }}>
              <Wallet size={18} />
            </span>
            <div>
              <div style={{ fontWeight: 800, fontSize: 15 }}>{lang === 'en' ? 'Finance & Expenses' : 'المالية والمصاريف'}</div>
              <div className="muted-text mono" style={{ fontSize: 12 }}>
                {lang === 'en' ? 'Net profit: ' : 'صافي الربح: '}
                {formatMoney(financeSummary.netProfit, currency, lang)}
              </div>
            </div>
          </div>
          <ChevronIcon size={18} style={{ color: 'var(--muted)' }} />
        </button>
        )}

        {perms.canEditStudioSettings && (
        <button
          type="button"
          className="card card-press row-between"
          style={{ width: '100%', cursor: 'pointer', textAlign: 'start' }}
          onClick={() => setOpenSheet('PACKAGES')}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: 11 }}>
            <span className="pill pill-accent" style={{ padding: 9 }}>
              <Package size={18} />
            </span>
            <div>
              <div style={{ fontWeight: 800, fontSize: 15 }}>{lang === 'en' ? 'Packages & Pricing' : 'الباقات والأسعار'}</div>
              <div className="muted-text" style={{ fontSize: 12 }}>
                {packages.length} {lang === 'en' ? 'saved packages' : 'باقة محفوظة'}
              </div>
            </div>
          </div>
          <ChevronIcon size={18} style={{ color: 'var(--muted)' }} />
        </button>
        )}

        <button
          type="button"
          className="card card-press row-between"
          style={{ width: '100%', cursor: 'pointer', textAlign: 'start' }}
          onClick={() => {
            setLocalNameDraft(memberName);
            setOpenSheet('TEAM');
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: 11 }}>
            <span className="pill pill-indigo" style={{ padding: 9 }}>
              <Shield size={18} />
            </span>
            <div>
              <div style={{ fontWeight: 800, fontSize: 15 }}>{lang === 'en' ? 'Team Access (Gmail)' : 'صلاحيات الفريق والربط (Gmail)'}</div>
              <div className="muted-text" style={{ fontSize: 12 }}>
                {isSharedWorkspace
                  ? `${lang === 'en' ? 'Joined: ' : 'متصل بـ '}${sharedOwnerEmail}`
                  : `${studioMembers.length} ${lang === 'en' ? 'team member(s)' : 'عضو مفعّل'}`}
              </div>
            </div>
          </div>
          <ChevronIcon size={18} style={{ color: 'var(--muted)' }} />
        </button>

        <button
          type="button"
          className="card card-press row-between"
          style={{ width: '100%', cursor: 'pointer', textAlign: 'start' }}
          onClick={openStudioSheet}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: 11 }}>
            <span className="pill pill-amber" style={{ padding: 9 }}>
              <Palette size={18} />
            </span>
            <div>
              <div style={{ fontWeight: 800, fontSize: 15 }}>{lang === 'en' ? 'Studio Settings & Theme' : 'إعدادات الاستوديو والمظهر'}</div>
              <div className="muted-text" style={{ fontSize: 12 }}>
                {effectiveStudioName} • {lang === 'en' ? '5 Themes • Arabic/EN' : '5 ثيمات • عربي / English'}
              </div>
            </div>
          </div>
          <ChevronIcon size={18} style={{ color: 'var(--muted)' }} />
        </button>
      </div>

      {/* Sign out & Account */}
      <div className="card row-between">
        <div style={{ minWidth: 0 }}>
          <div style={{ fontWeight: 700, fontSize: 14 }}>{memberName}</div>
          <div className="muted-text mono" style={{ fontSize: 12, overflow: 'hidden', textOverflow: 'ellipsis' }}>
            {userEmail}
          </div>
        </div>
        <button type="button" className="btn btn-sm btn-danger" onClick={() => void onSignOut()}>
          <LogOut size={15} />
          <span>{lang === 'en' ? 'Sign Out' : 'خروج'}</span>
        </button>
      </div>

      {/* Finance Sheet */}
      {openSheet === 'FINANCE' && perms.canSeeProfitAndExpenses && (
        <div className="sheet-backdrop" onClick={() => setOpenSheet(null)}>
          <div className="sheet-panel" onClick={(e) => e.stopPropagation()}>
            <div className="sheet-header">
              <strong>{lang === 'en' ? 'Finance & Studio Expenses' : 'المالية والمصاريف'}</strong>
              <button type="button" className="btn btn-sm btn-soft" onClick={() => setOpenSheet(null)}>
                <X size={17} />
              </button>
            </div>
            <div className="sheet-body">
              <div className="kpi-grid">
                <div className="card">
                  <div className="muted-text">{lang === 'en' ? 'Total Revenue' : 'إجمالي الإيرادات'}</div>
                  <div className="mono" style={{ fontWeight: 800 }}>{formatMoney(financeSummary.grossRevenue, currency, lang)}</div>
                </div>
                <div className="card">
                  <div className="muted-text">{lang === 'en' ? 'Collected' : 'المحصّل'}</div>
                  <div className="mono" style={{ fontWeight: 800, color: 'var(--emerald)' }}>
                    {formatMoney(financeSummary.totalCollected, currency, lang)}
                  </div>
                </div>
                <div className="card">
                  <div className="muted-text">{lang === 'en' ? 'Print + Photo Costs' : 'الطباعة والمصورين'}</div>
                  <div className="mono" style={{ fontWeight: 800, color: 'var(--amber)' }}>
                    {formatMoney(financeSummary.printCosts + financeSummary.photoFees, currency, lang)}
                  </div>
                </div>
                <div className="card">
                  <div className="muted-text">{lang === 'en' ? 'Net Profit' : 'صافي الربح'}</div>
                  <div className="mono" style={{ fontWeight: 800, color: 'var(--accent)' }}>
                    {formatMoney(financeSummary.netProfit, currency, lang)}
                  </div>
                </div>
              </div>

              <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                <strong style={{ fontSize: 14 }}>{lang === 'en' ? 'Add Studio Expense' : 'إضافة مصروف جديد'}</strong>
                <input
                  className="field-input"
                  value={expTitle}
                  onChange={(e) => setExpTitle(e.target.value)}
                  placeholder={lang === 'en' ? 'Expense description' : 'وصف المصروف (مثلاً إيجار / معدات)'}
                />
                <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8 }}>
                  <input
                    className="field-input mono"
                    inputMode="decimal"
                    value={expAmount}
                    onChange={(e) => setExpAmount(e.target.value)}
                    placeholder={lang === 'en' ? 'Amount' : 'المبلغ'}
                  />
                  <select className="field-select" value={expCat} onChange={(e) => setExpCat(e.target.value as ExpenseCategory)}>
                    {(['RENT', 'EQUIPMENT', 'ADS', 'PRINTING', 'TRANSPORT', 'OTHER'] as ExpenseCategory[]).map((c) => (
                      <option key={c} value={c}>
                        {getExpenseCategoryLabel(c, lang)}
                      </option>
                    ))}
                  </select>
                </div>
                <button
                  type="button"
                  className="btn btn-primary"
                  disabled={busy}
                  onClick={async () => {
                    const amt = parseNumberOrZero(normalizeToLatin(expAmount));
                    if (!expTitle.trim() || amt <= 0) {
                      onToast(lang === 'en' ? 'Enter title and amount > 0' : 'أدخل الوصف والمبلغ', 'error');
                      return;
                    }
                    setBusy(true);
                    try {
                      await onSaveExpense({ title: expTitle.trim(), amount: amt, category: expCat, dateMillis: Date.now() });
                      setExpTitle('');
                      setExpAmount('');
                    } finally {
                      setBusy(false);
                    }
                  }}
                >
                  <Plus size={16} />
                  <span>{lang === 'en' ? 'Save Expense' : 'تسجيل المصروف'}</span>
                </button>
              </div>

              {expenses.map((exp) => (
                <div key={exp.id} className="card row-between">
                  <div>
                    <div style={{ fontWeight: 700 }}>{exp.title}</div>
                    <div className="muted-text" style={{ fontSize: 12 }}>
                      {getExpenseCategoryLabel(exp.category, lang)} •{' '}
                      {new Intl.DateTimeFormat(lang === 'en' ? 'en-GB' : 'ar-EG', {
                        day: 'numeric',
                        month: 'short',
                      }).format(new Date(exp.dateMillis || Date.now()))}
                    </div>
                  </div>
                  <div className="row-wrap">
                    <strong className="mono" style={{ color: 'var(--crimson)' }}>
                      -{formatMoney(exp.amount, currency, lang)}
                    </strong>
                    <button type="button" className="btn btn-sm btn-soft" onClick={() => void onDeleteExpense(exp.id)}>
                      <Trash2 size={14} />
                    </button>
                  </div>
                </div>
              ))}
            </div>
          </div>
        </div>
      )}

      {/* Packages Sheet */}
      {openSheet === 'PACKAGES' && perms.canEditStudioSettings && (
        <div className="sheet-backdrop" onClick={() => setOpenSheet(null)}>
          <div className="sheet-panel" onClick={(e) => e.stopPropagation()}>
            <div className="sheet-header">
              <strong>{lang === 'en' ? 'Studio Packages' : 'الباقات والأسعار'}</strong>
              <button type="button" className="btn btn-sm btn-soft" onClick={() => setOpenSheet(null)}>
                <X size={17} />
              </button>
            </div>
            <div className="sheet-body">
              <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                <strong style={{ fontSize: 14 }}>{lang === 'en' ? 'Add New Package' : 'إضافة باقة جديدة'}</strong>
                <div style={{ display: 'grid', gridTemplateColumns: '1.5fr 1fr', gap: 8 }}>
                  <input
                    className="field-input"
                    value={pkgName}
                    onChange={(e) => setPkgName(e.target.value)}
                    placeholder={lang === 'en' ? 'Package name' : 'اسم الباقة'}
                  />
                  <input
                    className="field-input mono"
                    inputMode="decimal"
                    value={pkgPrice}
                    onChange={(e) => setPkgPrice(e.target.value)}
                    placeholder={lang === 'en' ? 'Price' : 'السعر'}
                  />
                </div>
                <input
                  className="field-input"
                  value={pkgDeliverables}
                  onChange={(e) => setPkgDeliverables(e.target.value)}
                  placeholder={lang === 'en' ? 'Deliverables / details' : 'محتويات الباقة (اختياري)'}
                />
                <button
                  type="button"
                  className="btn btn-primary"
                  disabled={busy}
                  onClick={async () => {
                    const price = parseNumberOrZero(normalizeToLatin(pkgPrice));
                    if (!pkgName.trim()) {
                      onToast(lang === 'en' ? 'Enter package name' : 'أدخل اسم الباقة', 'error');
                      return;
                    }
                    setBusy(true);
                    try {
                      await onSavePackage({ name: pkgName.trim(), price, deliverables: pkgDeliverables.trim() });
                      setPkgName('');
                      setPkgPrice('');
                      setPkgDeliverables('');
                    } finally {
                      setBusy(false);
                    }
                  }}
                >
                  <Plus size={16} />
                  <span>{lang === 'en' ? 'Save Package' : 'حفظ الباقة'}</span>
                </button>
              </div>

              {packages.map((p) => (
                <div key={p.id} className="card row-between">
                  <div>
                    <div style={{ fontWeight: 800 }}>{p.name}</div>
                    {p.deliverables && <div className="muted-text" style={{ fontSize: 12 }}>{p.deliverables}</div>}
                  </div>
                  <div className="row-wrap">
                    <strong className="mono" style={{ color: 'var(--accent)' }}>
                      {formatMoney(p.price, currency, lang)}
                    </strong>
                    <button type="button" className="btn btn-sm btn-danger" onClick={() => void onDeletePackage(p.id)}>
                      <Trash2 size={14} />
                    </button>
                  </div>
                </div>
              ))}
            </div>
          </div>
        </div>
      )}

      {/* Team Access Sheet */}
      {openSheet === 'TEAM' && (
        <div className="sheet-backdrop" onClick={() => setOpenSheet(null)}>
          <div className="sheet-panel" onClick={(e) => e.stopPropagation()}>
            <div className="sheet-header">
              <strong>{lang === 'en' ? 'Team Access & Device Name' : 'صلاحيات الفريق واسم المصور'}</strong>
              <button type="button" className="btn btn-sm btn-soft" onClick={() => setOpenSheet(null)}>
                <X size={17} />
              </button>
            </div>
            <div className="sheet-body">
              <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                <label className="field-label">{lang === 'en' ? 'Your Photographer Name on This iPhone' : 'اسم المصور الظاهر على هذا الآيفون'}</label>
                <div style={{ display: 'flex', gap: 8 }}>
                  <input className="field-input" value={localNameDraft} onChange={(e) => setLocalNameDraft(e.target.value)} />
                  <button
                    type="button"
                    className="btn btn-primary"
                    onClick={() => {
                      onChangeMemberName(localNameDraft);
                      void onPingDevices();
                      onToast(lang === 'en' ? 'Updated display name ✓' : 'تم حفظ اسم المصور ✓');
                    }}
                  >
                    {lang === 'en' ? 'Save' : 'حفظ'}
                  </button>
                </div>
              </div>

              {isSharedWorkspace ? (
                <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
                  <div style={{ fontWeight: 800 }}>
                    {lang === 'en' ? 'Connected to Shared Studio' : 'متصل باستوديو مشترك'}
                  </div>
                  <div className="muted-text">
                    {effectiveStudioName} ({sharedOwnerEmail})
                  </div>
                  <button
                    type="button"
                    className="btn btn-danger"
                    onClick={async () => {
                      await onLeaveSharedWorkspace();
                      setOpenSheet(null);
                    }}
                  >
                    {lang === 'en' ? 'Leave Shared Studio' : 'مغادرة الاستوديو المشترك'}
                  </button>
                </div>
              ) : (
                <>
                  <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                    <strong style={{ fontSize: 14 }}>
                      <UserPlus size={15} style={{ marginInlineEnd: 6, verticalAlign: 'middle' }} />
                      {lang === 'en' ? 'Invite Team Member by Gmail' : 'منح صلاحية لمصور أو شريك بالـ Gmail'}
                    </strong>
                    <input
                      className="field-input"
                      type="email"
                      value={memberEmailInput}
                      onChange={(e) => setMemberEmailInput(e.target.value)}
                      placeholder="example@gmail.com"
                    />
                    <input
                      className="field-input"
                      value={memberLabelInput}
                      onChange={(e) => setMemberLabelInput(e.target.value)}
                      placeholder={lang === 'en' ? 'Name / Role (e.g. Brother / Photographer)' : 'الاسم أو الصفة (مثلاً أخي / مصور)'}
                    />
                    <button
                      type="button"
                      className="btn btn-primary"
                      disabled={busy}
                      onClick={async () => {
                        setBusy(true);
                        try {
                          await onGrantMember(memberEmailInput, memberLabelInput);
                          setMemberEmailInput('');
                          setMemberLabelInput('');
                        } finally {
                          setBusy(false);
                        }
                      }}
                    >
                      {lang === 'en' ? 'Add to team (as photographer)' : 'إضافة للفريق (كمصور)'}
                    </button>
                  </div>

                  {studioMembers.map((m) => (
                    <div key={m.memberEmail} className="card" style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                      <div className="row-between">
                        <div>
                          <div style={{ fontWeight: 700 }}>{m.label || m.memberEmail}</div>
                          <div className="muted-text mono" style={{ fontSize: 12 }}>{m.memberEmail}</div>
                        </div>
                        <button type="button" className="btn btn-sm btn-danger" onClick={() => void onRevokeMember(m.memberEmail)}>
                          <Trash2 size={14} />
                        </button>
                      </div>
                      {onChangeMemberRole && (
                        <>
                          <div className="row-wrap" role="radiogroup" aria-label={lang === 'en' ? 'Role' : 'الدور'}>
                            {ASSIGNABLE_ROLES.map((r) => (
                              <button
                                key={r}
                                type="button"
                                role="radio"
                                aria-checked={m.role === r}
                                className={`chip ${m.role === r ? 'active' : ''}`}
                                disabled={busy}
                                onClick={async () => {
                                  if (m.role === r) return;
                                  setBusy(true);
                                  try {
                                    await onChangeMemberRole(m.memberEmail, r);
                                  } finally {
                                    setBusy(false);
                                  }
                                }}
                              >
                                {roleLabel(r, lang)}
                              </button>
                            ))}
                          </div>
                          <div className="muted-text" style={{ fontSize: 12 }}>{roleDescription(m.role, lang)}</div>
                        </>
                      )}
                      {onSetMemberActive && (
                        <label className="row-between" style={{ fontSize: 13 }}>
                          <span style={{ color: m.active ? undefined : 'var(--crimson)', fontWeight: m.active ? 400 : 700 }}>
                            {m.active
                              ? lang === 'en'
                                ? 'Account active'
                                : 'الحساب شغال'
                              : lang === 'en'
                                ? 'Account suspended'
                                : 'الحساب موقوف'}
                          </span>
                          <input
                            type="checkbox"
                            checked={m.active}
                            disabled={busy}
                            data-testid={`member-active-${m.memberEmail}`}
                            onChange={async (e) => {
                              setBusy(true);
                              try {
                                await onSetMemberActive(m.memberEmail, e.target.checked);
                              } finally {
                                setBusy(false);
                              }
                            }}
                          />
                        </label>
                      )}
                    </div>
                  ))}
                </>
              )}
            </div>
          </div>
        </div>
      )}

      {/* Studio Profile & Appearance Sheet */}
      {openSheet === 'APPEARANCE' && (
        <div className="sheet-backdrop" onClick={() => setOpenSheet(null)}>
          <div className="sheet-panel" onClick={(e) => e.stopPropagation()}>
            <div className="sheet-header">
              <strong>{lang === 'en' ? 'Studio Settings & Theme' : 'إعدادات الاستوديو والمظهر'}</strong>
              <button type="button" className="btn btn-sm btn-soft" onClick={() => setOpenSheet(null)}>
                <X size={17} />
              </button>
            </div>
            <div className="sheet-body">
              <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
                <strong style={{ fontSize: 14 }}>{lang === 'en' ? 'Color Palette' : 'ألوان التطبيق'}</strong>
                <div className="row-wrap">
                  {STUDIO_THEME_PALETTES.map((pal) => (
                    <button
                      key={pal.id}
                      type="button"
                      className={`chip ${themeStyle === pal.id ? 'active' : ''}`}
                      onClick={() => onChangeThemeStyle(pal.id)}
                      style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}
                    >
                      <span
                        style={{
                          width: 11,
                          height: 11,
                          borderRadius: 99,
                          background: pal.swatch,
                          border: '1px solid rgba(0,0,0,0.2)',
                        }}
                      />
                      <span>{lang === 'en' ? pal.en : pal.ar}</span>
                    </button>
                  ))}
                </div>
                <div className="row-between">
                  <div className="row-wrap">
                    {(['SYSTEM', 'DARK', 'LIGHT'] as AppThemeMode[]).map((m) => (
                      <button
                        key={m}
                        type="button"
                        className={`chip ${themeMode === m ? 'active' : ''}`}
                        onClick={() => onChangeThemeMode(m)}
                      >
                        {m === 'SYSTEM'
                          ? lang === 'en'
                            ? 'System'
                            : 'تلقائي'
                          : m === 'DARK'
                            ? lang === 'en'
                              ? 'Dark'
                              : 'داكن'
                            : lang === 'en'
                              ? 'Light'
                              : 'فاتح'}
                      </button>
                    ))}
                  </div>
                  <button type="button" className="btn btn-sm btn-outline" onClick={onToggleLanguage}>
                    <Globe size={15} />
                    <span>{lang === 'en' ? 'العربية' : 'English'}</span>
                  </button>
                </div>
              </div>

              {perms.canEditStudioSettings && (
              <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                <strong style={{ fontSize: 14 }}>{lang === 'en' ? 'Studio Info & Receipt Terms' : 'بيانات الاستوديو والإيصال'}</strong>
                <input
                  className="field-input"
                  value={studioDraft.studioName}
                  onChange={(e) => setStudioDraft((s) => ({ ...s, studioName: e.target.value }))}
                  placeholder={lang === 'en' ? 'Studio Name' : 'اسم الاستوديو'}
                />
                <input
                  className="field-input"
                  value={studioDraft.studioEnglishName}
                  onChange={(e) => setStudioDraft((s) => ({ ...s, studioEnglishName: e.target.value }))}
                  placeholder="English Brand Subtitle"
                />
                <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8 }}>
                  <input
                    className="field-input mono"
                    value={studioDraft.studioPhone}
                    onChange={(e) => setStudioDraft((s) => ({ ...s, studioPhone: e.target.value }))}
                    placeholder={lang === 'en' ? 'Phone 1' : 'هاتف 1'}
                  />
                  <input
                    className="field-input"
                    value={studioDraft.currency}
                    onChange={(e) => setStudioDraft((s) => ({ ...s, currency: e.target.value }))}
                    placeholder="ج.م"
                  />
                </div>
                <textarea
                  className="field-textarea"
                  value={studioDraft.receiptTerms}
                  onChange={(e) => setStudioDraft((s) => ({ ...s, receiptTerms: e.target.value }))}
                  placeholder={lang === 'en' ? 'Receipt terms...' : 'شروط الإيصال'}
                />
                <button
                  type="button"
                  className="btn btn-primary"
                  disabled={busy}
                  onClick={async () => {
                    setBusy(true);
                    try {
                      await onSaveProfile(studioDraft);
                      setOpenSheet(null);
                    } finally {
                      setBusy(false);
                    }
                  }}
                >
                  {lang === 'en' ? 'Save Studio Settings' : 'حفظ إعدادات الاستوديو'}
                </button>
              </div>
              )}

              <div className="card" style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                <Share size={18} style={{ color: 'var(--accent)', flexShrink: 0 }} />
                <div className="muted-text" style={{ fontSize: 12.5 }}>
                  {lang === 'en'
                    ? 'On iPhone Safari, tap Share -> Add to Home Screen for full-screen native app launch.'
                    : 'لتثبيت النسخة على الآيفون كأيقونة تطبيق: افتح الرابط في Safari ← اضغط زر المشاركة ⬆️ ← إضافة إلى الشاشة الرئيسية.'}
                </div>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

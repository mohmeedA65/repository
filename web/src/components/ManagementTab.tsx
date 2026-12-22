import {
  ChevronLeft,
  ChevronRight,
  Globe,
  LogOut,
  Package,
  Palette,
  Plus,
  RefreshCw,
  Send,
  Share2,
  Trash2,
  UserPlus,
  Users,
  Wallet,
} from 'lucide-react';
import { useMemo, useState } from 'react';
import {
  computeLiveElapsedMillis,
  formatElapsedDuration,
  formatMoney,
  formatRelativeSeenLabel,
  normalizeToLatin,
  parseNumberOrZero,
  resolveTeamPresenceStatuses,
} from '../lib/studioLogic';
import { financeReport, periodOf } from '../lib/finance';
import { appInviteText, shareText } from '../lib/share';
import { FinanceSheet } from './FinanceSheet';
import { Sheet, useConfirm } from './ui';
import { STUDIO_THEME_PALETTES } from '../lib/theme';
import { ASSIGNABLE_ROLES, roleDescription, roleLabel, usePermissions } from '../lib/roles';
import type {
  MemberRole,
  AppLanguage,
  AppThemeMode,
  AppThemeStyle,
  Booking,
  ConnectedDevice,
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

  const monthProfit = useMemo(
    () => financeReport(bookings, expenses, periodOf(nowMillis)).netProfit,
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [bookings, expenses, periodOf(nowMillis).month]
  );
  const confirm = useConfirm();

  // Sub-sheet local states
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

  const en = lang === 'en';
  const menu = [
    {
      id: 'FINANCE',
      show: perms.canSeeProfitAndExpenses,
      icon: <Wallet size={20} />,
      title: en ? 'Money' : 'الفلوس والمصاريف',
      hint: en ? `Profit this month: ${formatMoney(monthProfit, currency, lang)}` : `ربح الشهر ده: ${formatMoney(monthProfit, currency, lang)}`,
      open: () => setOpenSheet('FINANCE'),
    },
    {
      id: 'PACKAGES',
      show: perms.canEditStudioSettings,
      icon: <Package size={20} />,
      title: en ? 'Packages and prices' : 'الباقات والأسعار',
      hint: en ? `${packages.length} package(s)` : `${packages.length} باقة`,
      open: () => setOpenSheet('PACKAGES'),
    },
    {
      id: 'TEAM',
      show: true,
      icon: <Users size={20} />,
      title: en ? 'Team' : 'الفريق',
      hint: isSharedWorkspace
        ? en ? `You are in ${sharedOwnerEmail}'s studio` : `إنت في استوديو ${sharedOwnerEmail}`
        : en ? `${studioMembers.length} member(s)` : `${studioMembers.length} عضو`,
      open: () => {
        setLocalNameDraft(memberName);
        setOpenSheet('TEAM');
      },
    },
    {
      id: 'APPEARANCE',
      show: true,
      icon: <Palette size={20} />,
      title: en ? 'Studio details and look' : 'بيانات الاستوديو والشكل',
      hint: en ? 'Name, receipt terms, colors, language' : 'الاسم وشروط الإيصال والألوان واللغة',
      open: openStudioSheet,
    },
    {
      id: 'SHARE',
      show: !isSharedWorkspace || perms.canEditStudioSettings,
      icon: <Share2 size={20} />,
      title: en ? 'Send the app to the team' : 'ابعت التطبيق للفريق',
      hint: en ? 'The right link for Android and iPhone' : 'لينك الأندرويد ولينك الآيفون في رسالة واحدة',
      open: () => void shareText(appInviteText(lang)),
    },
  ].filter((m) => m.show);

  return (
    <div className="screen-body">
      <div className="card list-card">
        {menu.map((m) => (
          <button key={m.id} type="button" className="list-row" data-testid={`menu-${m.id}`} onClick={m.open}>
            <span className="list-icon">{m.icon}</span>
            <div>
              <strong>{m.title}</strong>
              <span className="muted-text">{m.hint}</span>
            </div>
            <ChevronIcon size={18} style={{ color: 'var(--muted)' }} />
          </button>
        ))}
      </div>

      <div className="row-between">
        <h2 className="section-title">{en ? `Phones online (${onlineCount})` : `الموبايلات المتصلة (${onlineCount})`}</h2>
        <button
          type="button"
          className="btn btn-sm btn-icon btn-soft"
          disabled={pinging}
          aria-label={en ? 'Refresh' : 'تحديث'}
          onClick={async () => {
            setPinging(true);
            try {
              await onPingDevices();
              onToast(en ? 'Updated ✓' : 'اتحدّث ✓');
            } finally {
              setPinging(false);
            }
          }}
        >
          <RefreshCw size={16} className={pinging ? 'spin' : ''} />
        </button>
      </div>
      <div className="card list-card">
        {deviceStatuses.map((dev) => (
          <div key={dev.deviceId} className="list-row" style={{ cursor: 'default' }}>
            <span className={`live-dot ${dev.isOnlineNow ? 'online' : 'offline'}`} />
            <div>
              <strong>{dev.photographerName}</strong>
              <span className="muted-text">
                {[
                  dev.isThisDevice ? (en ? 'This phone' : 'الموبايل ده') : formatRelativeSeenLabel(dev.lastSeenMillis, nowMillis, lang),
                  dev.deviceModelName,
                ]
                  .filter(Boolean)
                  .join(en ? ', ' : '، ')}
              </span>
              {dev.activeSession && (
                <div style={{ marginTop: 4 }}>
                  <span className={`pill ${dev.presenceState === 'ON_SITE_NOW' ? 'pill-emerald' : 'pill-amber'}`}>
                    {dev.presenceState === 'ON_SITE_NOW'
                      ? `${en ? 'At' : 'عند'} ${dev.activeClientName} ${formatElapsedDuration(computeLiveElapsedMillis(dev.activeSession, nowMillis), lang)}`
                      : `${en ? 'Finished today:' : 'خلّص النهارده:'} ${dev.activeClientName}`}
                  </span>
                </div>
              )}
            </div>
            {!dev.isThisDevice && (
              <button
                type="button"
                className="btn btn-sm btn-icon btn-soft"
                aria-label={en ? `Remove ${dev.photographerName}'s phone` : `شيل موبايل ${dev.photographerName}`}
                onClick={async () => {
                  const yes = await confirm({
                    title: en ? `Remove ${dev.photographerName}'s phone from the list?` : `تشيل موبايل ${dev.photographerName} من القايمة؟`,
                    message: en ? 'It comes back if the app is opened on it again.' : 'هيرجع يظهر لو فتحوا التطبيق عليه تاني.',
                    action: en ? 'Remove the phone' : 'شيل الموبايل',
                  });
                  if (yes) await onRemoveDevice(dev.deviceId);
                }}
              >
                <Trash2 size={15} />
              </button>
            )}
          </div>
        ))}
      </div>

      <div className="card row-between">
        <div style={{ minWidth: 0 }}>
          <strong>{memberName}</strong>
          <div className="muted-text" style={{ overflow: 'hidden', textOverflow: 'ellipsis' }}>{userEmail}</div>
        </div>
        <button type="button" className="btn btn-sm btn-danger" style={{ flex: 'none' }} onClick={() => void onSignOut()}>
          <LogOut size={16} />
          <span>{en ? 'Sign out' : 'خروج'}</span>
        </button>
      </div>

      {openSheet === 'FINANCE' && perms.canSeeProfitAndExpenses && (
        <FinanceSheet
          bookings={bookings}
          expenses={expenses}
          currency={currency}
          nowMillis={nowMillis}
          lang={lang}
          onSaveExpense={onSaveExpense}
          onDeleteExpense={onDeleteExpense}
          onToast={onToast}
          onClose={() => setOpenSheet(null)}
        />
      )}

      {/* Packages Sheet */}
      {openSheet === 'PACKAGES' && perms.canEditStudioSettings && (
        <Sheet title={lang === 'en' ? 'Studio Packages' : 'الباقات والأسعار'} lang={lang} onClose={() => setOpenSheet(null)}>
              <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                <strong style={{ fontSize: 14 }}>{lang === 'en' ? 'Add New Package' : 'إضافة باقة جديدة'}</strong>
                <div style={{ display: 'grid', gridTemplateColumns: 'minmax(0, 1.5fr) minmax(0, 1fr)', gap: 8 }}>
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
                    <strong className="mono" style={{ color: 'var(--accent-ink)' }}>
                      {formatMoney(p.price, currency, lang)}
                    </strong>
                    <button type="button" className="btn btn-sm btn-danger" aria-label={en ? `Delete ${p.name}` : `امسح ${p.name}`}
                      onClick={async () => {
                        const yes = await confirm({
                          title: en ? `Delete the package "${p.name}"?` : `تمسح باقة «${p.name}»؟`,
                          message: en ? 'Bookings that used it stay as they are.' : 'الحجوزات اللي عليها مش هتتأثر.',
                          action: en ? 'Delete the package' : 'امسح الباقة',
                        });
                        if (yes) await onDeletePackage(p.id);
                      }}>
                      <Trash2 size={14} />
                    </button>
                  </div>
                </div>
              ))}
        </Sheet>
      )}

      {/* Team Access Sheet */}
      {openSheet === 'TEAM' && (
        <Sheet title={lang === 'en' ? 'Team Access & Device Name' : 'صلاحيات الفريق واسم المصور'} lang={lang} onClose={() => setOpenSheet(null)}>
              <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                <label className="field-label">{lang === 'en' ? 'Your name on this phone' : 'اسمك على الموبايل ده'}</label>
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
                      const yes = await confirm({
                        title: en ? 'Leave this studio?' : 'تسيب الاستوديو ده؟',
                        message: en ? 'You need a new invitation to come back.' : 'علشان ترجع هتحتاج دعوة جديدة.',
                        action: en ? 'Leave the studio' : 'سيب الاستوديو',
                      });
                      if (!yes) return;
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
                        <button
                          type="button"
                          className="btn btn-sm btn-icon btn-danger"
                          aria-label={en ? `Remove ${m.label || m.memberEmail}` : `شيل ${m.label || m.memberEmail}`}
                          onClick={async () => {
                            const yes = await confirm({
                              title: en ? `Remove ${m.label || m.memberEmail} from the team?` : `تشيل ${m.label || m.memberEmail} من الفريق؟`,
                              message: en ? 'They stop seeing the studio and its orders right away.' : 'مش هيشوف الاستوديو ولا الأوردرات من اللحظة دي.',
                              action: en ? 'Remove from the team' : 'شيله من الفريق',
                            });
                            if (yes) await onRevokeMember(m.memberEmail);
                          }}
                        >
                          <Trash2 size={15} />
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
                      <button
                        type="button"
                        className="btn btn-sm btn-soft"
                        data-testid={`send-app-${m.memberEmail}`}
                        onClick={() => void shareText(appInviteText(lang, m.memberEmail))}
                      >
                        <Send size={15} />
                        {en ? 'Send them the app' : 'ابعتله التطبيق'}
                      </button>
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
        </Sheet>
      )}

      {/* Studio Profile & Appearance Sheet */}
      {openSheet === 'APPEARANCE' && (
        <Sheet title={lang === 'en' ? 'Studio Settings & Theme' : 'إعدادات الاستوديو والمظهر'} lang={lang} onClose={() => setOpenSheet(null)}>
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
                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 8 }}>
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

        </Sheet>
      )}
    </div>
  );
}

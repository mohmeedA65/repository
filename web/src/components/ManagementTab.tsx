import {
  ChartNoAxesCombined,
  ChevronLeft,
  ChevronRight,
  Globe,
  LogOut,
  Package,
  Palette,
  Plus,
  Send,
  Share2,
  Store,
  Trash2,
  UserPlus,
  Users,
  Wallet,
} from 'lucide-react';
import { useMemo, useState } from 'react';
import {
  formatMoney,
  normalizeToLatin,
  parseNumberOrZero,
  resolveTeamPresenceStatuses,
} from '../lib/studioLogic';
import type { OrderSources } from '../hooks/useOrderSources';
import type { AdRecord } from '../lib/adRecords';
import { businessAlerts, businessFacts } from '../lib/business';
import { financeReport, periodOf } from '../lib/finance';
import { arabicCount } from '../lib/moneyInsights';
import { appInviteText, shareText } from '../lib/share';
import { buildTeamPeople } from '../lib/teamPeople';
import { BusinessSheet } from './BusinessSheet';
import { PersonBadge, TeamPeople } from './TeamPeople';
import { FinanceSheet } from './FinanceSheet';
import { Sheet, useConfirm } from './ui';
import { STUDIO_THEME_PALETTES } from '../lib/theme';
import { ASSIGNABLE_ROLES, roleDescription, roleLabel, usePermissions } from '../lib/roles';
import type {
  AppLanguage,
  AppThemeMode,
  AppThemeStyle,
  Booking,
  ConnectedDevice,
  CrewAssignment,
  MemberRole,
  StudioExpense,
  StudioMember,
  StudioPackage,
  StudioProfile,
} from '../types/studio';

type MgmtSheet = null | 'FINANCE' | 'BUSINESS' | 'PACKAGES' | 'STUDIO' | 'TEAM' | 'APPEARANCE';

interface ManagementTabProps {
  userEmail: string;
  isSharedWorkspace: boolean;
  sharedOwnerEmail: string;
  effectiveStudioName: string;
  bookings: Booking[];
  packages: StudioPackage[];
  expenses: StudioExpense[];
  crewAssignments: CrewAssignment[];
  sources: OrderSources;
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
  onSaveAds: (records: AdRecord[]) => Promise<void>;
  onDeleteAds: (ids: string[]) => Promise<void>;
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
  onOpenBooking: (id: string) => void;
}

export function ManagementTab({
  userEmail,
  isSharedWorkspace,
  sharedOwnerEmail,
  effectiveStudioName,
  bookings,
  packages,
  expenses,
  crewAssignments,
  sources,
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
  onSaveAds,
  onDeleteAds,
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
  onOpenBooking,
}: ManagementTabProps) {
  const perms = usePermissions();
  const [openSheet, setOpenSheet] = useState<MgmtSheet>(null);
  const currency = profile.currency || 'ج.م';

  const people = useMemo(
    () =>
      buildTeamPeople(
        resolveTeamPresenceStatuses({
          connectedDevices,
          bookings,
          localDeviceId,
          localMemberName: memberName,
          localUserEmail: userEmail,
          localDeviceModelName: localDeviceName,
          nowMillis,
          includeLocalFallback: true,
        }),
        studioMembers,
        bookings,
        nowMillis
      ),
    [connectedDevices, bookings, localDeviceId, memberName, userEmail, localDeviceName, nowMillis, studioMembers]
  );

  const monthProfit = useMemo(
    () => financeReport(bookings, expenses, periodOf(nowMillis)).netProfit,
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [bookings, expenses, periodOf(nowMillis).month]
  );
  const day = new Date(nowMillis).toDateString();
  const alertCount = useMemo(
    () => (perms.canSeeProfitAndExpenses ? businessAlerts(businessFacts(bookings, expenses, crewAssignments, sources.list, nowMillis)).length : 0),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [perms.canSeeProfitAndExpenses, bookings, expenses, crewAssignments, sources.list, day]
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
    setOpenSheet('STUDIO');
  };

  const en = lang === 'en';
  const onSite = people.filter((p) => p.focus?.presenceState === 'ON_SITE_NOW');
  // The same groups as the Android app: the work, the team, this phone, the account.
  const groups = [
    {
      title: en ? 'The work' : 'الشغل',
      rows: [
        {
          id: 'FINANCE',
          show: perms.canSeeProfitAndExpenses,
          icon: <Wallet size={20} />,
          title: en ? 'Money and expenses' : 'الفلوس والمصاريف',
          hint: en ? `Profit this month: ${formatMoney(monthProfit, currency, lang)}` : `ربح الشهر ده: ${formatMoney(monthProfit, currency, lang)}`,
          open: () => setOpenSheet('FINANCE'),
        },
        {
          id: 'BUSINESS',
          show: perms.canSeeProfitAndExpenses,
          icon: <ChartNoAxesCombined size={20} />,
          title: 'AI Business Intelligence',
          hint:
            alertCount === 0
              ? en ? 'Profit, best ad days, forecast, advice' : 'الأرباح وأحسن أيام الإعلان والتوقعات'
              : en
                ? alertCount === 1 ? 'One thing needs a look' : `${alertCount} things need a look`
                : `محتاج تشوف ${arabicCount(alertCount, 'حاجة واحدة', 'حاجتين', 'حاجات')}`,
          open: () => setOpenSheet('BUSINESS'),
        },
        {
          id: 'PACKAGES',
          show: perms.canEditStudioSettings,
          icon: <Package size={20} />,
          title: en ? 'Packages and prices' : 'الباقات والأسعار',
          hint: packages.length
            ? en ? `${packages.length} package(s)` : `${packages.length} باقة`
            : en ? 'No packages yet, add the first one' : 'لسه مفيش باقات، ضيف أول واحدة',
          open: () => setOpenSheet('PACKAGES'),
        },
        {
          id: 'STUDIO',
          show: perms.canEditStudioSettings,
          icon: <Store size={20} />,
          title: en ? 'Studio details and receipt' : 'بيانات الاستوديو والإيصال',
          hint: en ? 'Name, phone, currency, receipt terms' : 'الاسم والتليفون والعملة وشروط الإيصال',
          open: openStudioSheet,
        },
      ],
    },
    {
      title: en ? 'Team' : 'الفريق',
      rows: [
        {
          id: 'TEAM',
          show: true,
          icon: <Users size={20} />,
          title: en ? 'Team and access' : 'الفريق والصلاحيات',
          hint:
            onSite.length === 1
              ? en ? `${onSite[0].name} is at a shoot now` : `${onSite[0].name} في التصوير دلوقتي`
              : onSite.length > 1
                ? en ? `${onSite.length} are at a shoot now` : `${onSite.length} في التصوير دلوقتي`
                : en ? `${people.length} in the team` : `${people.length} في الفريق`,
          open: () => {
            setLocalNameDraft(memberName);
            setOpenSheet('TEAM');
          },
        },
        {
          id: 'SHARE',
          show: !isSharedWorkspace || perms.canEditStudioSettings,
          icon: <Share2 size={20} />,
          title: en ? 'Send the app to the team' : 'ابعت التطبيق للفريق',
          hint: en ? 'The Android and iPhone links in one message' : 'لينك الأندرويد والآيفون في رسالة واحدة',
          open: () => void shareText(appInviteText(lang)),
        },
      ],
    },
    {
      title: en ? 'This phone' : 'الموبايل ده',
      rows: [
        {
          id: 'APPEARANCE',
          show: true,
          icon: <Palette size={20} />,
          title: en ? 'Look and language' : 'الشكل واللغة',
          hint: en ? 'Colors, dark mode, English' : 'الألوان والوضع الداكن واللغة',
          open: () => setOpenSheet('APPEARANCE'),
        },
      ],
    },
  ]
    .map((g) => ({ ...g, rows: g.rows.filter((r) => r.show) }))
    .filter((g) => g.rows.length > 0);

  return (
    <div className="screen-body">
      {groups.map((g) => (
        <section key={g.title} className="menu-group">
          <h2 className="section-title">{g.title}</h2>
          <div className="card list-card">
            {g.rows.map((m) => (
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
        </section>
      ))}

      <section className="menu-group">
        <h2 className="section-title">{en ? 'Account' : 'الحساب'}</h2>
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
      </section>

      {openSheet === 'FINANCE' && perms.canSeeProfitAndExpenses && (
        <FinanceSheet
          bookings={bookings}
          expenses={expenses}
          assignments={crewAssignments}
          profile={profile}
          nowMillis={nowMillis}
          lang={lang}
          onOpenBooking={onOpenBooking}
          onSaveExpense={onSaveExpense}
          onDeleteExpense={onDeleteExpense}
          onToast={onToast}
          onClose={() => setOpenSheet(null)}
        />
      )}

      {openSheet === 'BUSINESS' && perms.canSeeProfitAndExpenses && (
        <BusinessSheet
          bookings={bookings}
          expenses={expenses}
          assignments={crewAssignments}
          sources={sources}
          currency={currency}
          nowMillis={nowMillis}
          lang={lang}
          onOpenBooking={onOpenBooking}
          onSaveAds={onSaveAds}
          onDeleteAds={onDeleteAds}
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
        <Sheet title={en ? 'Team and access' : 'الفريق والصلاحيات'} lang={lang} onClose={() => setOpenSheet(null)}>
              <TeamPeople
                people={people}
                nowMillis={nowMillis}
                lang={lang}
                onRefresh={async () => {
                  await onPingDevices();
                  onToast(en ? 'Updated ✓' : 'اتحدّث ✓');
                }}
                onRemoveDevice={onRemoveDevice}
              />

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
                      {en ? 'Add someone to the team' : 'إضافة حد للفريق'}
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
                        <PersonBadge name={m.label || m.memberEmail} />
                        <div style={{ flex: 1, minWidth: 0 }}>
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

      {/* Look, language and studio details */}
      {openSheet === 'APPEARANCE' && (
        <Sheet title={en ? 'Look and language' : 'الشكل واللغة'} lang={lang} onClose={() => setOpenSheet(null)}>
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

        </Sheet>
      )}

      {openSheet === 'STUDIO' && perms.canEditStudioSettings && (
        <Sheet title={en ? 'Studio details and receipt' : 'بيانات الاستوديو والإيصال'} lang={lang} onClose={() => setOpenSheet(null)}>
              <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                <label className="form-field">
                  <span className="field-label">{en ? 'Studio name' : 'اسم الاستوديو'}</span>
                  <input
                    className="field-input"
                    value={studioDraft.studioName}
                    onChange={(e) => setStudioDraft((s) => ({ ...s, studioName: e.target.value }))}
                  />
                </label>
                <label className="form-field">
                  <span className="field-label">{en ? 'English name' : 'الاسم بالإنجليزي'}</span>
                  <input
                    className="field-input"
                    value={studioDraft.studioEnglishName}
                    onChange={(e) => setStudioDraft((s) => ({ ...s, studioEnglishName: e.target.value }))}
                  />
                </label>
                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 8 }}>
                  <label className="form-field">
                    <span className="field-label">{en ? 'Phone' : 'التليفون'}</span>
                    <input
                      className="field-input mono"
                      value={studioDraft.studioPhone}
                      onChange={(e) => setStudioDraft((s) => ({ ...s, studioPhone: e.target.value }))}
                    />
                  </label>
                  <label className="form-field">
                    <span className="field-label">{en ? 'Currency' : 'العملة'}</span>
                    <input
                      className="field-input"
                      value={studioDraft.currency}
                      onChange={(e) => setStudioDraft((s) => ({ ...s, currency: e.target.value }))}
                    />
                  </label>
                </div>
                <label className="form-field">
                  <span className="field-label">{en ? 'Receipt terms' : 'شروط الإيصال'}</span>
                  <textarea
                    className="field-textarea"
                    value={studioDraft.receiptTerms}
                    onChange={(e) => setStudioDraft((s) => ({ ...s, receiptTerms: e.target.value }))}
                  />
                </label>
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
                  {en ? 'Save' : 'حفظ'}
                </button>
              </div>
        </Sheet>
      )}
    </div>
  );
}

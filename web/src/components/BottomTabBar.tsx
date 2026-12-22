import { CalendarDays, Home, ListChecks, Plus, Settings, UserRound } from 'lucide-react';
import type { AppLanguage } from '../types/studio';
import { usePermissions } from '../lib/roles';

export type StudioTabId = 'HOME' | 'BOOKINGS' | 'FOLLOW_UPS' | 'MANAGEMENT';

interface TabItem {
  id: StudioTabId;
  label: string;
  Icon: typeof Home;
  badge?: number;
}

export function BottomTabBar({
  activeTab,
  onSelectTab,
  openFollowUpsCount,
  lang,
  photographer = false,
  onCreate,
}: {
  activeTab: StudioTabId;
  onSelectTab: (tab: StudioTabId) => void;
  openFollowUpsCount: number;
  lang: AppLanguage;
  /** A photographer's app has three tabs: their orders, their calendar and their account. */
  photographer?: boolean;
  /** Shows the round "new booking" button in the middle. */
  onCreate?: () => void;
}) {
  const perms = usePermissions();
  const t = (ar: string, en: string) => (lang === 'en' ? en : ar);
  const tabs: TabItem[] = photographer
    ? [
        { id: 'HOME', label: t('أوردراتي', 'My orders'), Icon: Home },
        { id: 'BOOKINGS', label: t('التقويم', 'Calendar'), Icon: CalendarDays },
        { id: 'MANAGEMENT', label: t('حسابي', 'Account'), Icon: UserRound },
      ]
    : [
        { id: 'HOME', label: t('الرئيسية', 'Home'), Icon: Home },
        { id: 'BOOKINGS', label: t('الحجوزات', 'Bookings'), Icon: CalendarDays },
        ...(perms.canUseFollowUps
          ? [{ id: 'FOLLOW_UPS' as const, label: t('المتابعة', 'Follow-up'), Icon: ListChecks, badge: openFollowUpsCount || undefined }]
          : []),
        { id: 'MANAGEMENT', label: t('الإدارة', 'Studio'), Icon: Settings },
      ];

  const tab = ({ id, label, Icon, badge }: TabItem) => (
    <button
      key={id}
      type="button"
      className={`nav-item ${activeTab === id ? 'active' : ''}`}
      aria-current={activeTab === id ? 'page' : undefined}
      data-testid={`tab-${id}`}
      onClick={() => onSelectTab(id)}
    >
      <Icon size={22} strokeWidth={activeTab === id ? 2.4 : 1.9} />
      <span>{label}</span>
      {badge !== undefined && <span className="nav-badge">{badge > 99 ? '99+' : badge}</span>}
    </button>
  );

  const middle = Math.floor(tabs.length / 2);
  return (
    <nav
      className="bottom-nav"
      aria-label={t('التنقل الرئيسي', 'Main navigation')}
      style={{ gridTemplateColumns: `repeat(${tabs.length + (onCreate ? 1 : 0)}, minmax(0, 1fr))` }}
    >
      {tabs.slice(0, onCreate ? middle : undefined).map(tab)}
      {onCreate && (
        <>
          <button type="button" className="nav-create" aria-label={t('حجز جديد', 'New booking')} data-testid="new-booking" onClick={onCreate}>
            <Plus size={26} />
          </button>
          {tabs.slice(middle).map(tab)}
        </>
      )}
    </nav>
  );
}

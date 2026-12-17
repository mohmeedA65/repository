import { CalendarDays, Home, ListChecks, Settings } from 'lucide-react';
import type { AppLanguage } from '../types/studio';
import { usePermissions } from '../lib/roles';

export type StudioTabId = 'HOME' | 'BOOKINGS' | 'FOLLOW_UPS' | 'MANAGEMENT';

interface BottomTabBarProps {
  activeTab: StudioTabId;
  onSelectTab: (tab: StudioTabId) => void;
  openFollowUpsCount: number;
  lang: AppLanguage;
}

export function BottomTabBar({
  activeTab,
  onSelectTab,
  openFollowUpsCount,
  lang,
}: BottomTabBarProps) {
  const perms = usePermissions();
  const tabs: Array<{ id: StudioTabId; ar: string; en: string; Icon: typeof Home; badge?: number }> = [
    { id: 'HOME', ar: 'الرئيسية', en: 'Home', Icon: Home },
    { id: 'BOOKINGS', ar: 'الحجوزات', en: 'Bookings', Icon: CalendarDays },
    {
      id: 'FOLLOW_UPS',
      ar: 'المتابعة',
      en: 'Follow-Up',
      Icon: ListChecks,
      badge: openFollowUpsCount > 0 ? openFollowUpsCount : undefined,
    },
    { id: 'MANAGEMENT', ar: 'الإدارة', en: 'Studio', Icon: Settings },
  ];

  const visibleTabs = tabs.filter((t) => t.id !== 'FOLLOW_UPS' || perms.canUseFollowUps);

  return (
    <nav className="bottom-nav" aria-label="Main navigation">
      {visibleTabs.map(({ id, ar, en, Icon, badge }) => {
        const isActive = activeTab === id;
        return (
          <button
            key={id}
            type="button"
            className={`nav-item ${isActive ? 'active' : ''}`}
            onClick={() => onSelectTab(id)}
          >
            <Icon size={21} strokeWidth={isActive ? 2.4 : 1.9} />
            <span>{lang === 'en' ? en : ar}</span>
            {badge !== undefined && <span className="nav-badge mono">{badge > 99 ? '99+' : badge}</span>}
          </button>
        );
      })}
    </nav>
  );
}

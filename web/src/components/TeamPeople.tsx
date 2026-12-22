import { ChevronDown, RefreshCw, Smartphone, Trash2, UserPlus } from 'lucide-react';
import { useState } from 'react';
import { appInviteText, shareText } from '../lib/share';
import { computeLiveElapsedMillis, formatElapsedDuration, formatRelativeSeenLabel } from '../lib/studioLogic';
import { initials, type TeamPerson } from '../lib/teamPeople';
import type { AppLanguage } from '../types/studio';
import { useConfirm } from './ui';

export function PersonBadge({ name, online = false }: { name: string; online?: boolean }) {
  return (
    <span className="person-badge" aria-hidden="true">
      {initials(name)}
      {online && <i />}
    </span>
  );
}

const clock = (millis: number, lang: AppLanguage) =>
  new Date(millis).toLocaleTimeString(lang === 'en' ? 'en-US' : 'ar-EG-u-nu-latn', { hour: 'numeric', minute: '2-digit' });

interface TeamPeopleProps {
  people: TeamPerson[];
  nowMillis: number;
  lang: AppLanguage;
  onRefresh: () => Promise<void>;
  onRemoveDevice: (deviceId: string) => Promise<void>;
  onManageTeam: () => void;
}

/** The studio's people and their phones. Whoever is at a shoot now comes first, with the time running. */
export function TeamPeople({ people, nowMillis, lang, onRefresh, onRemoveDevice, onManageTeam }: TeamPeopleProps) {
  const en = lang === 'en';
  const confirm = useConfirm();
  const [openKey, setOpenKey] = useState<string | null>(null);
  const [refreshing, setRefreshing] = useState(false);
  const online = people.filter((p) => p.isOnline).length;
  const onSite = people.filter((p) => p.focus?.presenceState === 'ON_SITE_NOW');
  const others = people.filter((p) => p.focus?.presenceState !== 'ON_SITE_NOW');

  return (
    <>
      <div className="row-between">
        <div>
          <h2 className="section-title">{en ? 'Team and phones' : 'الفريق والأجهزة'}</h2>
          <div className="muted-text">
            {en ? `${online} of ${people.length} have the app open now` : `التطبيق مفتوح دلوقتي عند ${online} من ${people.length}`}
          </div>
        </div>
        <button
          type="button"
          className="btn btn-sm btn-icon btn-soft"
          disabled={refreshing}
          aria-label={en ? 'Refresh' : 'تحديث'}
          onClick={async () => {
            setRefreshing(true);
            try {
              await onRefresh();
            } finally {
              setRefreshing(false);
            }
          }}
        >
          <RefreshCw size={16} className={refreshing ? 'spin' : ''} />
        </button>
      </div>

      {onSite.map((p) => (
        <div key={p.key} className="on-site-panel">
          <PersonBadge name={p.name} online={p.isOnline} />
          <div>
            <strong>{p.name}</strong>
            <span>{en ? `Shooting for ${p.focus!.activeClientName}` : `في التصوير: ${p.focus!.activeClientName}`}</span>
            {p.focus!.activeSession!.checkInMillis > 0 && (
              <span>
                {en ? 'Arrived' : 'الوصول'} {clock(p.focus!.activeSession!.checkInMillis, lang)}
              </span>
            )}
          </div>
          <b>{formatElapsedDuration(computeLiveElapsedMillis(p.focus!.activeSession!, nowMillis), lang)}</b>
        </div>
      ))}

      <div className="card list-card">
        {others.map((p) => {
          const open = openKey === p.key;
          const never = p.devices.length === 0;
          const doneClient = p.focus?.presenceState === 'COMPLETED_TODAY' ? p.focus.activeClientName : '';
          const next = p.nextToday && p.nextToday.id !== p.focus?.activeBookingId ? p.nextToday : null;
          const text = (
            <>
              <PersonBadge name={p.name} online={p.isOnline} />
              <div>
                <strong>{p.isMe ? `${p.name} (${en ? 'you' : 'إنت'})` : p.name}</strong>
                <span className={p.isOnline ? 'person-online' : 'muted-text'}>
                  {never
                    ? en ? 'Has not opened the app yet' : 'التطبيق لسه ما اتفتحش'
                    : p.isOnline
                      ? en ? 'Has the app open' : 'التطبيق مفتوح دلوقتي'
                      : `${en ? 'Last seen' : 'آخر ظهور'} ${formatRelativeSeenLabel(p.lastSeenMillis, nowMillis, lang)}`}
                </span>
                {(next || doneClient) && (
                  <span className="person-shoot">
                    {next
                      ? en
                        ? `Shoot today ${clock(next.sessionDateMillis, lang)}, ${next.clientName}`
                        : `تصوير النهارده ${clock(next.sessionDateMillis, lang)}، ${next.clientName}`
                      : en ? `Finished ${doneClient} today` : `تصوير ${doneClient} خلص النهارده`}
                  </span>
                )}
              </div>
            </>
          );
          if (never) {
            return (
              <div key={p.key} className="list-row" style={{ cursor: 'default' }}>
                {text}
                <button type="button" className="btn btn-sm btn-soft" onClick={() => void shareText(appInviteText(lang, p.email))}>
                  {en ? 'Send the app' : 'ابعت التطبيق'}
                </button>
              </div>
            );
          }
          return (
            <div key={p.key} className="person">
              <button type="button" className="list-row" aria-expanded={open} onClick={() => setOpenKey(open ? null : p.key)}>
                {text}
                {p.devices.length > 1 && (
                  <span className="muted-text" style={{ flex: 'none' }}>
                    {p.devices.length} {en ? 'phones' : 'أجهزة'}
                  </span>
                )}
                <ChevronDown size={18} className={`person-arrow ${open ? 'open' : ''}`} />
              </button>
              {open && (
                <ul className="person-phones">
                  {p.devices.map((d) => {
                    const model = d.deviceModelName || (en ? 'Phone' : 'موبايل');
                    return (
                      <li key={d.deviceId}>
                        <Smartphone size={20} />
                        <div>
                          <span>{model}</span>
                          <span className="muted-text">
                            {d.isThisDevice
                              ? en ? 'This phone' : 'الموبايل ده'
                              : d.isOnlineNow
                                ? en ? 'On now' : 'شغال دلوقتي'
                                : formatRelativeSeenLabel(d.lastSeenMillis, nowMillis, lang)}
                          </span>
                        </div>
                        {!d.isThisDevice && (
                          <button
                            type="button"
                            className="btn btn-sm btn-icon btn-soft"
                            aria-label={en ? `Remove ${model}` : `شيل ${model}`}
                            onClick={async () => {
                              const yes = await confirm({
                                title: en ? `Remove ${model} from ${p.name}'s phones?` : `تشيل ${model} من أجهزة ${p.name}؟`,
                                message: en ? 'It comes back if the app is opened on it again.' : 'هيرجع يظهر لو التطبيق اتفتح عليه تاني.',
                                action: en ? 'Remove the phone' : 'شيل الموبايل',
                              });
                              if (yes) await onRemoveDevice(d.deviceId);
                            }}
                          >
                            <Trash2 size={15} />
                          </button>
                        )}
                      </li>
                    );
                  })}
                </ul>
              )}
            </div>
          );
        })}
        <button type="button" className="list-row team-manage" onClick={onManageTeam}>
          <UserPlus size={18} />
          {en ? 'Manage the team or add a photographer' : 'إدارة الفريق وإضافة مصور'}
        </button>
      </div>
    </>
  );
}

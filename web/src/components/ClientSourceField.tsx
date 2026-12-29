import { campaignKey } from '../lib/adRecords';
import { SOURCE_KINDS, sourceLabel, type SourceKind } from '../lib/orderSources';
import type { AppLanguage } from '../types/studio';

/** "How did they find you?" in one tap, and for an ad which campaign it was when the reports are known. */
export function ClientSourceField({
  kind,
  campaign,
  campaigns,
  lang,
  onChange,
}: {
  kind: SourceKind | '';
  campaign: string;
  campaigns: string[];
  lang: AppLanguage;
  onChange: (kind: SourceKind | '', campaign: string) => void;
}) {
  const en = lang === 'en';
  // A campaign chosen before stays in the list even when its report was deleted.
  const names = campaign && !campaigns.some((c) => campaignKey(c) === campaignKey(campaign)) ? [campaign, ...campaigns] : campaigns;
  const chosen = names.find((c) => campaignKey(c) === campaignKey(campaign)) ?? '';
  return (
    <div className="stack">
      <div className="row-wrap" role="group" aria-label={en ? 'How did they find you?' : 'العميل جه منين؟'}>
        {SOURCE_KINDS.map((k) => (
          <button key={k} type="button" className={`chip${kind === k ? ' active' : ''}`} aria-pressed={kind === k} data-testid={`source-${k}`} onClick={() => onChange(kind === k ? '' : k, kind === k || k !== 'AD' ? '' : campaign)}>
            {sourceLabel(k, lang)}
          </button>
        ))}
      </div>
      {kind === 'AD' && names.length > 0 && (
        <select className="field-select" value={chosen} aria-label={en ? 'Which campaign?' : 'أنهي حملة؟'} data-testid="source-campaign" onChange={(e) => onChange('AD', e.target.value)}>
          <option value="">{en ? 'Which campaign? (not sure)' : 'أنهي حملة؟ (مش متأكد)'}</option>
          {names.map((c) => (
            <option key={campaignKey(c)} value={c}>{c}</option>
          ))}
        </select>
      )}
    </div>
  );
}

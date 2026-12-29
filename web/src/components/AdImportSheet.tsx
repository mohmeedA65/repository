import { FileUp } from 'lucide-react';
import { useMemo, useState } from 'react';
import { adsTypedByHand, planAdImport, type AdRecord } from '../lib/adRecords';
import { adCurrency, adProblemText, adSheetOf, currencyCode, guessAdColumns, isoDay, readAdReport, type AdColumn, type AdColumns, type AdSheet } from '../lib/adReport';
import { costPerMessage } from '../lib/business';
import type { BusinessWords } from '../lib/businessWords';
import { readSheetFile, SheetFileError } from '../lib/sheetFile';
import { normalizeToLatin, parseNumberOrZero } from '../lib/studioLogic';
import type { StudioExpense } from '../types/studio';
import { Figure } from './BusinessParts';
import { Expandable, Sheet } from './ui';

/** Brings in a campaigns report from Ads Manager: choose the file, check what was read, then save. */
export function AdImportSheet({
  expenses,
  t,
  nowMillis,
  onSave,
  onClose,
}: {
  expenses: StudioExpense[];
  t: BusinessWords;
  nowMillis: number;
  onSave: (records: AdRecord[]) => Promise<void>;
  onClose: () => void;
}) {
  const [sheet, setSheet] = useState<AdSheet | null>(null);
  const [fileName, setFileName] = useState('');
  const [columns, setColumns] = useState<AdColumns>({});
  const [choosing, setChoosing] = useState(false);
  const [rateText, setRateText] = useState('');
  const [sameAds, setSameAds] = useState<boolean | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const open = async (file: File | undefined) => {
    if (!file) return;
    setError('');
    setBusy(true);
    try {
      const read = adSheetOf(await readSheetFile(new Uint8Array(await file.arrayBuffer())));
      const found = guessAdColumns(read);
      setSheet(read);
      setFileName(file.name);
      setColumns(found);
      setChoosing(false);
      setRateText('');
      setSameAds(null);
    } catch (err) {
      setSheet(null);
      setError(err instanceof SheetFileError ? t.say(err.ar, err.en) : t.say('مقدرتش أفتح الملف. جرّب تصدّره تاني من نوع CSV.', 'The file could not be opened. Try exporting it again as CSV.'));
    } finally {
      setBusy(false);
    }
  };

  const today = new Date(nowMillis);
  const isoToday = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`;
  const written = sheet && columns.SPEND !== undefined ? adCurrency(sheet.headers[columns.SPEND] ?? '') : '';
  const foreign = written !== '' && written !== currencyCode(t.currency);
  const rate = foreign || rateText.trim() ? parseNumberOrZero(normalizeToLatin(rateText)) : 1;
  const report = useMemo(() => (sheet ? readAdReport(sheet, columns, rate > 0 ? rate : 1, isoToday) : null), [sheet, columns, rate, isoToday]);
  const good = report !== null && report.problems.length === 0;
  const typed = useMemo(() => (good ? adsTypedByHand(new Set(report.records.map((r) => r.month)), expenses) : []), [good, report, expenses]);
  const plan = useMemo(() => (good ? planAdImport(report.records, expenses, sameAds === true) : null), [good, report, expenses, sameAds]);
  const ready = good && plan !== null && plan.records.length > 0 && rate > 0 && (typed.length === 0 || sameAds !== null);
  const noMessages = good && columns.MESSAGES === undefined;
  const showColumns = sheet !== null && (choosing || noMessages || (report?.problems.some((p) => p.code.startsWith('NO_') && p.code !== 'NO_ROWS') ?? false));
  const each = report && good ? costPerMessage({ spend: report.records.filter((r) => r.messages !== null).reduce((a, r) => a + r.spend, 0), messages: report.messages }) : null;
  const typedTotal = typed.reduce((total, e) => total + e.amount, 0);

  const names: Array<[AdColumn, string]> = [
    ['CAMPAIGN', t.say('اسم الحملة', 'Campaign name')],
    ['SPEND', t.say('المبلغ اللي اتصرف', 'Amount spent')],
    ['DAY', t.say('اليوم', 'Day')],
    ['MESSAGES', t.say('الرسايل (محادثات بدأت)', 'Messages (conversations started)')],
    ['HOUR', t.say('الساعة', 'Time of day')],
    ['BUDGET', t.say('الميزانية', 'Budget')],
  ];

  return (
    <Sheet title={t.say('استيراد تقرير الحملات', 'Import a campaigns report')} subtitle={fileName || undefined} lang={t.lang} onTop onClose={onClose}>
      {!sheet && <ExportSteps t={t} />}
      {error && <div className="card" role="alert" style={{ color: 'var(--crimson)' }}>{error}</div>}

      {report && report.problems.length > 0 && (
        <div className="card stack" role="alert" data-testid="import-problems">
          <strong>{t.say('الملف محتاج تعديل قبل ما يتسجل', 'The file needs a fix before it can be saved')}</strong>
          <Expandable items={report.problems} first={4} lang={t.lang}>
            {(p) => <div key={adProblemText(p, t)}>{adProblemText(p, t)}</div>}
          </Expandable>
        </div>
      )}

      {sheet && showColumns && (
        <div className="card stack" data-testid="import-columns">
          <strong>{t.say('الأعمدة', 'Columns')}</strong>
          {noMessages && (
            <div className="muted-text">
              {t.say(
                'مش لاقي عمود الرسايل. اختاره لو موجود، أو كمّل من غيره: هيتحسب الصرف بس، من غير تكلفة الرسالة وأحسن الأيام.',
                'The messages column was not found. Choose it if it is there, or go on without it: only the spending will count, with no cost per message or best days.'
              )}
            </div>
          )}
          {names.map(([column, name]) => (
            <label key={column} className="field-group">
              <span className="field-label">{name}</span>
              <select
                className="field-select"
                value={columns[column] ?? ''}
                data-testid={`column-${column}`}
                onChange={(e) => {
                  setChoosing(true);
                  setColumns({ ...columns, [column]: e.target.value === '' ? undefined : Number(e.target.value) });
                }}
              >
                <option value="">{t.say('مش موجود في الملف', 'Not in the file')}</option>
                {sheet.headers.map((h, i) => h && <option key={i} value={i}>{h}</option>)}
              </select>
            </label>
          ))}
        </div>
      )}

      {report && good && (
        <>
          {(foreign || written === '') && (
            <div className="card stack">
              <strong>
                {foreign
                  ? t.say(`التقرير بعملة ${written}`, `The report is in ${written}`)
                  : t.say(`التقرير مش كاتب عملته، فهحسبه ${t.currency}`, `The report does not say its currency, so I read it as ${t.currency}`)}
              </strong>
              <label className="field-group">
                <span className="field-label">
                  {foreign ? t.say(`1 ${written} بكام ${t.currency}؟`, `1 ${written} is how many ${t.currency}?`) : t.say(`لو بعملة تانية، اكتب الواحد منها بكام ${t.currency}`, `If it is another currency, write what one of it is in ${t.currency}`)}
                </span>
                <input className="field-input mono" inputMode="decimal" value={rateText} data-testid="import-rate" onChange={(e) => setRateText(e.target.value)} />
              </label>
              {foreign && <div className="muted-text">{t.say('اكتب السعر اللي اتخصم منك فعلاً في الفترة دي.', 'Write the rate you were really charged in this period.')}</div>}
            </div>
          )}

          {rate > 0 && (
            <div className="card stack" data-testid="import-preview">
              <div>
                <strong>{t.say('اللي اتقرا من الملف', 'What the file says')}</strong>
                <div className="muted-text">{t.sentence(t.period({ from: isoDay(report.from), to: isoDay(report.to) }))}</div>
              </div>
              <div className="figures">
                <Figure name={t.say('الصرف', 'Spent')} value={t.money(report.spend)} />
                <Figure name={t.say('الرسايل', 'Messages')} value={report.messages === null ? t.say('مش في الملف', 'Not in the file') : report.messages.toLocaleString('en-US')} hint={each === null ? undefined : t.say(`الواحدة بـ ${t.money(each)}`, `${t.money(each)} each`)} />
              </div>
              <Expandable items={report.records} first={4} lang={t.lang}>
                {(r) => (
                  <div key={r.id} className="row-between">
                    <span style={{ minWidth: 0, overflowWrap: 'anywhere' }}>
                      {r.campaign}
                      <span className="muted-text">{t.say('، ', ', ')}{t.month(r.month)}</span>
                    </span>
                    <strong className="mono" style={{ flex: 'none' }}>{t.money(r.spend)}</strong>
                  </div>
                )}
              </Expandable>
              {!report.byDay && (
                <div className="muted-text">
                  {t.say('التقرير ده مش مقسوم بالأيام، فمش هيقول أحسن يوم للإعلان. لو عايز كده صدّره تاني ومعاه Breakdown بالأيام.', 'This report is not split by day, so it can not say which day is best. For that, export it again with a breakdown by day.')}
                </div>
              )}
              {!choosing && !noMessages && (
                <button type="button" className="link-btn" style={{ alignSelf: 'flex-start' }} onClick={() => setChoosing(true)}>{t.say('راجع الأعمدة', 'Check the columns')}</button>
              )}
            </div>
          )}

          {typed.length > 0 && (
            <div className="card stack" data-testid="import-same-ads">
              <strong>{t.say(`في إعلانات متسجلة بإيدك في نفس الشهور: ${t.money(typedTotal)}`, `You already wrote down ${t.money(typedTotal)} of ads in these months`)}</strong>
              <div className="muted-text">{t.say('هي نفس الحملات دي؟ محتاج أعرف عشان الصرف مايتحسبش مرتين.', 'Are they the same campaigns? I need to know so the cost is not counted twice.')}</div>
              <div className="row-wrap">
                <button type="button" className={`chip${sameAds === true ? ' active' : ''}`} aria-pressed={sameAds === true} onClick={() => setSameAds(true)}>{t.say('أيوه، نفس الإعلانات', 'Yes, the same ads')}</button>
                <button type="button" className={`chip${sameAds === false ? ' active' : ''}`} aria-pressed={sameAds === false} onClick={() => setSameAds(false)}>{t.say('لأ، إعلانات تانية', 'No, other ads')}</button>
              </div>
              {sameAds !== null && (
                <div className="muted-text">
                  {sameAds
                    ? t.say('المصاريف هتفضل زي ما كتبتها، والتقرير هيتستخدم في التحليل بس.', 'The expenses stay as you wrote them, and the report is used for the analysis only.')
                    : t.say('صرف التقرير هيتضاف على اللي كتبته.', "The report's cost is added to what you wrote.")}
                </div>
              )}
            </div>
          )}

          {plan && plan.conflicts.length > 0 && (
            <div className="card stack" role="alert">
              <strong>{t.say(`مش هتتسجل: ${t.list(plan.conflicts.map((c) => `«${c}»`))}`, `Will not be saved: ${t.list(plan.conflicts.map((c) => `"${c}"`))}`)}</strong>
              <div className="muted-text">
                {t.say('ليها تقرير أقدم مشترك معاه في كام يوم، ومش هعرف أفصلهم. صدّر الشهر كله من أوله، وهياخد مكان القديم.', 'An older report shares some of the same days and they can not be told apart. Export the whole month from its first day, and it will replace the old one.')}
              </div>
            </div>
          )}

          <button
            type="button"
            className="btn btn-primary"
            disabled={!ready || busy}
            data-testid="import-save"
            onClick={async () => {
              if (!plan) return;
              setBusy(true);
              try {
                await onSave(plan.records);
              } finally {
                setBusy(false);
              }
            }}
          >
            {t.say(`سجّل (${plan?.records.length ?? 0})`, `Save (${plan?.records.length ?? 0})`)}
          </button>
          {plan && plan.updated > 0 && (
            <div className="muted-text">{t.say(`${plan.updated} منهم متسجل قبل كده وهيتحدّث، مش هيتكرر.`, `${plan.updated} of them are already there and will be updated, not repeated.`)}</div>
          )}
        </>
      )}

      <label className={`btn ${sheet ? 'btn-soft' : 'btn-primary'}`} aria-disabled={busy}>
        <FileUp size={18} />
        {sheet ? t.say('اختار ملف تاني', 'Choose another file') : t.say('اختار الملف', 'Choose the file')}
        <input
          type="file"
          accept=".csv,.xlsx,text/csv,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
          style={{ display: 'none' }}
          data-testid="import-file"
          onChange={(e) => {
            const file = e.target.files?.[0];
            e.target.value = '';
            void open(file);
          }}
        />
      </label>
      <div className="muted-text">{t.say('الملف بيتقرا على موبايلك بس ومش بيتبعت لأي حد.', 'The file is read on this phone only and is not sent to anyone.')}</div>
    </Sheet>
  );
}

function ExportSteps({ t }: { t: BusinessWords }) {
  return (
    <div className="card stack">
      <strong>{t.say('إزاي تطلع التقرير من Ads Manager', 'How to get the report from Ads Manager')}</strong>
      <ol className="numbered">
        <li>{t.say('افتح Ads Manager من الكمبيوتر، على تبويب الحملات (Campaigns)، واختار الفترة.', 'Open Ads Manager on a computer, on the Campaigns tab, and choose the dates.')}</li>
        <li>{t.say('من Breakdown اختار By time وبعدين Day، عشان نعرف أحسن الأيام.', 'Under Breakdown choose By time, then Day, so the best days can be found.')}</li>
        <li>{t.say('من Columns اختار Customize columns، وضيف Messaging conversations started وBudget.', 'Under Columns choose Customize columns, and add Messaging conversations started and Budget.')}</li>
        <li>{t.say('دوس Export، واختار ‎.csv أو ‎.xlsx، وابعت الملف لموبايلك.', 'Press Export, choose .csv or .xlsx, and send the file to your phone.')}</li>
      </ol>
      <div className="muted-text">
        {t.say('عشان أحسن ساعات اليوم: صدّر ملف تاني، ومن Breakdown اختار Time of day بدل Day.', 'For the best time of day, export a second file with Time of day under Breakdown instead of Day.')}
      </div>
    </div>
  );
}

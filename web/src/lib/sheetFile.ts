// Opens an Excel (.xlsx) or CSV file on the phone itself, as rows of text. The file is never sent anywhere.

const MAX_BYTES = 20 * 1024 * 1024;
const MAX_UNPACKED = 150 * 1024 * 1024;
const MAX_ROWS = 20_000;

/** The file can't be read; both texts say what to do about it. */
export class SheetFileError extends Error {
  constructor(readonly ar: string, readonly en: string) {
    super(en);
  }
}
const damaged = () =>
  new SheetFileError('الملف تالف أو ناقص. افتحه في Excel واحفظه تاني، وبعدين اختاره.', 'The file is damaged or incomplete. Open it in Excel, save it again, then choose it.');

export async function readSheetFile(bytes: Uint8Array): Promise<string[][]> {
  if (bytes.length === 0) throw new SheetFileError('الملف فاضي', 'The file is empty');
  if (bytes.length > MAX_BYTES) throw new SheetFileError('الملف أكبر من 20 ميجا', 'The file is larger than 20 MB');
  const starts = (...magic: number[]) => magic.every((b, i) => bytes[i] === b);
  if (starts(0xd0, 0xcf, 0x11, 0xe0)) {
    throw new SheetFileError(
      'الملف ده Excel قديم (xls) أو عليه باسورد. احفظه من جديد من نوع xlsx أو CSV.',
      'This is an old Excel file (xls) or it has a password. Save it again as xlsx or CSV.'
    );
  }
  const rows = starts(0x50, 0x4b) ? await readXlsx(bytes) : readCsv(decodeText(bytes));
  if (rows.length > MAX_ROWS) {
    throw new SheetFileError(`الملف فيه أكتر من ${MAX_ROWS} صف. صدّر فترة أقصر.`, `The file has more than ${MAX_ROWS} rows. Export a shorter period.`);
  }
  if (!rows.some((r) => r.some((c) => c?.trim()))) throw new SheetFileError('الملف مفيهوش بيانات', 'The file has no data');
  return rows;
}

// --- CSV ---

function decodeText(bytes: Uint8Array): string {
  const as = (encoding: string, from = 0, fatal = false) => new TextDecoder(encoding, { fatal }).decode(bytes.subarray(from));
  if (bytes[0] === 0xff && bytes[1] === 0xfe) return as('utf-16le', 2);
  if (bytes[0] === 0xfe && bytes[1] === 0xff) return as('utf-16be', 2);
  let text: string;
  try {
    text = as('utf-8', 0, true);
  } catch {
    // What Excel on an Arabic Windows saves when you pick plain "CSV".
    text = as('windows-1256');
  }
  if (text.includes('\u0000')) {
    throw new SheetFileError('الملف ده مش جدول Excel. اختار ملف xlsx أو csv.', 'This is not a spreadsheet. Choose an xlsx or csv file.');
  }
  return text;
}

export function readCsv(raw: string): string[][] {
  let text = raw.replace(/^\ufeff/, '');
  let separator = '';
  const declared = /^sep=(.)\r?\n/i.exec(text);
  if (declared) {
    separator = declared[1];
    text = text.slice(declared[0].length);
  } else {
    const counts: Record<string, number> = { ',': 0, ';': 0, '\t': 0 };
    let quoted = false;
    let lines = 0;
    for (const ch of text) {
      if (ch === '"') quoted = !quoted;
      else if (!quoted && ch === '\n' && (lines += 1) >= 15) break;
      else if (!quoted && ch in counts) counts[ch] += 1;
    }
    separator = Object.entries(counts).sort((a, b) => b[1] - a[1])[0][0];
  }
  const rows: string[][] = [];
  let row: string[] = [];
  let cell = '';
  let quoted = false;
  const endRow = () => {
    row.push(cell);
    rows.push(row);
    row = [];
    cell = '';
  };
  for (let i = 0; i < text.length; i += 1) {
    const ch = text[i];
    if (quoted) {
      if (ch !== '"') cell += ch;
      else if (text[i + 1] === '"') {
        cell += '"';
        i += 1;
      } else quoted = false;
    } else if (ch === '"' && !cell.trim()) {
      cell = '';
      quoted = true;
    } else if (ch === separator) {
      row.push(cell);
      cell = '';
    } else if (ch === '\n' || (ch === '\r' && text[i + 1] !== '\n')) endRow();
    else if (ch !== '\r') cell += ch;
  }
  if (cell || row.length > 0) endRow();
  return rows;
}

// --- Excel: a zip of XML files ---

async function unzip(bytes: Uint8Array): Promise<Map<string, Uint8Array>> {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  let end = bytes.length - 22;
  while (end >= 0 && view.getUint32(end, true) !== 0x06054b50) end -= 1;
  if (end < 0) throw damaged();
  const files = new Map<string, Uint8Array>();
  let at = view.getUint32(end + 16, true);
  let total = 0;
  for (let n = view.getUint16(end + 10, true); n > 0; n -= 1) {
    if (view.getUint32(at, true) !== 0x02014b50) throw damaged();
    const method = view.getUint16(at + 10, true);
    const packed = view.getUint32(at + 20, true);
    const size = view.getUint32(at + 24, true);
    const nameLength = view.getUint16(at + 28, true);
    const name = new TextDecoder().decode(bytes.subarray(at + 46, at + 46 + nameLength)).replace(/\\/g, '/').replace(/^\//, '');
    const local = view.getUint32(at + 42, true);
    at += 46 + nameLength + view.getUint16(at + 30, true) + view.getUint16(at + 32, true);
    if (!name.startsWith('xl/') || !/\.(xml|rels)$/.test(name)) continue;
    total += size;
    if (total > MAX_UNPACKED) throw new SheetFileError('الملف كبير أوي. صدّر فترة أقصر.', 'The file is too big. Export a shorter period.');
    const start = local + 30 + view.getUint16(local + 26, true) + view.getUint16(local + 28, true);
    const data = bytes.slice(start, start + packed);
    if (method === 0 && packed === size) files.set(name, data);
    else if (method === 8) files.set(name, await inflate(data, size));
    else throw damaged();
  }
  return files;
}

async function inflate(data: Uint8Array<ArrayBuffer>, size: number): Promise<Uint8Array> {
  let stream: ReadableStream<Uint8Array>;
  try {
    stream = new Blob([data]).stream().pipeThrough(new DecompressionStream('deflate-raw'));
  } catch {
    // iPhones before iOS 16.4 can't unpack Excel files by themselves.
    throw new SheetFileError('الآيفون ده مايقدرش يفتح Excel. صدّر التقرير من نوع CSV.', 'This iPhone cannot open Excel files. Export the report as CSV.');
  }
  // Unpacked piece by piece: a file that says it is small and never stops growing is dropped at once.
  const out = new Uint8Array(size);
  const reader = stream.getReader();
  let filled = 0;
  for (let part = await reader.read(); !part.done; part = await reader.read()) {
    if (filled + part.value.length > size) {
      void reader.cancel().catch(() => undefined);
      throw damaged();
    }
    out.set(part.value, filled);
    filled += part.value.length;
  }
  if (filled !== size) throw damaged();
  return out;
}

const attribute = (el: Element, name: string) => el.getAttribute(name) ?? '';
const all = (node: Document | Element, name: string): Element[] => [...node.getElementsByTagNameNS('*', name)];

function xml(files: Map<string, Uint8Array>, name: string): Document | null {
  const data = files.get(name);
  if (!data) return null;
  const doc = new DOMParser().parseFromString(new TextDecoder().decode(data), 'application/xml');
  if (doc.getElementsByTagName('parsererror').length > 0 || doc.doctype) throw damaged();
  return doc;
}

const DATE_FORMATS = new Set([14, 15, 16, 17, 22, 27, 28, 29, 30, 31, 36, 50, 51, 52, 53, 54, 55, 56, 57, 58]);
const TIME_FORMATS = new Set([18, 19, 20, 21, 45, 46, 47]);

async function readXlsx(bytes: Uint8Array): Promise<string[][]> {
  try {
    const files = await unzip(bytes);
    const book = xml(files, 'xl/workbook.xml');
    if (!book) throw damaged();
    const targets = new Map(all(xml(files, 'xl/_rels/workbook.xml.rels') ?? book, 'Relationship').map((r) => [attribute(r, 'Id'), attribute(r, 'Target')]));
    const strings = all(xml(files, 'xl/sharedStrings.xml') ?? book, 'si').map((si) =>
      all(si, 't').filter((t) => t.parentElement?.localName !== 'rPh').map((t) => t.textContent ?? '').join('')
    );
    const styles = xml(files, 'xl/styles.xml');
    const custom = new Map((styles ? all(styles, 'numFmt') : []).map((f) => [Number(attribute(f, 'numFmtId')), attribute(f, 'formatCode')]));
    const looks = (styles ? all(styles, 'cellXfs').flatMap((x) => all(x, 'xf')) : []).map((xf) => {
      const id = Number(attribute(xf, 'numFmtId'));
      const code = (custom.get(id) ?? '').split(';')[0].replace(/"[^"]*"|\\.|\[[^\]]*\]/g, '').toLowerCase();
      if (DATE_FORMATS.has(id) || /[dy]/.test(code)) return 'DATE';
      return TIME_FORMATS.has(id) || code.includes('h') ? 'TIME' : 'NUMBER';
    });
    const from1904 = all(book, 'workbookPr').some((p) => ['1', 'true'].includes(attribute(p, 'date1904')));

    // The sheet with the most rows: some exports put a page of notes next to the numbers.
    let best: string[][] = [];
    for (const sheet of all(book, 'sheet')) {
      const target = targets.get(sheet.getAttributeNS('http://schemas.openxmlformats.org/officeDocument/2006/relationships', 'id') ?? '');
      if (!target) continue;
      const path = target.startsWith('/') ? target.slice(1) : target.startsWith('xl/') ? target : `xl/${target.replace(/^\.\//, '')}`;
      const doc = xml(files, path);
      const rows = doc ? readRows(doc, strings, looks, from1904) : [];
      if (rows.length > best.length) best = rows;
    }
    return best;
  } catch (err) {
    throw err instanceof SheetFileError ? err : damaged();
  }
}

function readRows(doc: Document, strings: string[], looks: string[], from1904: boolean): string[][] {
  const rows: string[][] = [];
  for (const row of all(doc, 'row')) {
    const index = Number(attribute(row, 'r')) || rows.length + 1;
    if (index > MAX_ROWS + 1) break;
    while (rows.length < index - 1) rows.push([]);
    const cells: string[] = [];
    for (const c of all(row, 'c')) {
      const letters = /^[A-Z]+/.exec(attribute(c, 'r'))?.[0];
      const column = letters ? [...letters].reduce((n, l) => n * 26 + l.charCodeAt(0) - 64, 0) - 1 : cells.length;
      if (column > 500) continue;
      while (cells.length < column) cells.push('');
      const value = all(c, 'v')[0]?.textContent?.trim() ?? '';
      const type = attribute(c, 't');
      if (type === 's') cells[column] = strings[Number(value)] ?? '';
      else if (type === 'inlineStr') cells[column] = all(c, 't').map((t) => t.textContent ?? '').join('');
      else if (type || !value) cells[column] = value;
      else cells[column] = numberText(Number(value), looks[Number(attribute(c, 's')) || 0], from1904) ?? value;
    }
    rows.push(cells);
  }
  return rows;
}

function numberText(value: number, look: string | undefined, from1904: boolean): string | null {
  if (!Number.isFinite(value)) return null;
  if (look === 'DATE' && value >= 1) return new Date(Date.UTC(from1904 ? 1904 : 1899, from1904 ? 0 : 11, (from1904 ? 1 : 30) + Math.floor(value))).toISOString().slice(0, 10);
  if (look === 'TIME') {
    const minutes = Math.round((value % 1) * 1440) % 1440;
    return `${String(Math.floor(minutes / 60)).padStart(2, '0')}:${String(minutes % 60).padStart(2, '0')}`;
  }
  // 0.1 + 0.2 in a cell is 0.3 to a person.
  return String(Number(value.toPrecision(15)));
}

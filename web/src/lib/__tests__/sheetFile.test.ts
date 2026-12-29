import { describe, expect, it } from 'vitest';
import { readCsv, readSheetFile } from '../sheetFile';

const utf8 = (text: string) => new TextEncoder().encode(text);
const utf16 = (text: string) => {
  const out = new Uint8Array(2 + text.length * 2);
  out.set([0xff, 0xfe]);
  for (let i = 0; i < text.length; i += 1) out.set([text.charCodeAt(i) & 0xff, text.charCodeAt(i) >> 8], 2 + i * 2);
  return out;
};

describe('files from Ads Manager', () => {
  it('reads quoted cells, line breaks inside them and Windows line ends', () => {
    expect(readCsv('a,"b, ""c"""\r\n"x\ny",2\r\n')).toEqual([['a', 'b, "c"'], ['x\ny', '2']]);
    expect(readCsv('a;b\n1,5;2')).toEqual([['a', 'b'], ['1,5', '2']]);
    expect(readCsv('sep=;\na;b')).toEqual([['a', 'b']]);
  });
  it('reads every encoding these files come in', async () => {
    const rows = [['اسم الحملة', 'اليوم'], ['أفراح', '1']];
    expect(await readSheetFile(utf8('\ufeffاسم الحملة,اليوم\nأفراح,1'))).toEqual(rows);
    expect(await readSheetFile(utf16('اسم الحملة\tاليوم\nأفراح\t1'))).toEqual(rows);
    // "أفراح" as an Arabic Windows writes it.
    expect(await readSheetFile(new Uint8Array([0xc3, 0xdd, 0xd1, 0xc7, 0xcd, 0x2c, 0x31]))).toEqual([['أفراح', '1']]);
  });
  it('says why a file cannot be read', async () => {
    await expect(readSheetFile(new Uint8Array())).rejects.toMatchObject({ en: 'The file is empty' });
    await expect(readSheetFile(new Uint8Array([0xd0, 0xcf, 0x11, 0xe0, 1]))).rejects.toThrow('old Excel file');
    await expect(readSheetFile(new Uint8Array([0x25, 0x50, 0, 0, 1]))).rejects.toThrow('not a spreadsheet');
    await expect(readSheetFile(utf8(' \n , \n'))).rejects.toThrow('no data');
  });
});

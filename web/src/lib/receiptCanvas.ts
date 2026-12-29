import QRCode from 'qrcode';
import type { AppLanguage, Booking, StudioProfile } from '../types/studio';
import {
  calculateFinancials,
  DEFAULT_RECEIPT_TERMS,
  extractPhones,
  formatMoney,
  getBookingStatusLabel,
  getPaymentMethodLabel,
  parseExtras,
} from './studioLogic';

function wrapLines(
  ctx: CanvasRenderingContext2D,
  text: string,
  maxWidth: number
): string[] {
  const lines: string[] = [];
  for (const paragraph of text.split('\n')) {
    const words = paragraph.trim().split(/\s+/).filter(Boolean);
    if (words.length === 0) {
      lines.push('');
      continue;
    }
    let current = words[0];
    for (let i = 1; i < words.length; i += 1) {
      const candidate = `${current} ${words[i]}`;
      if (ctx.measureText(candidate).width <= maxWidth) {
        current = candidate;
      } else {
        lines.push(current);
        current = words[i];
      }
    }
    lines.push(current);
  }
  return lines;
}

export async function generateReceiptPngBlob(
  booking: Booking,
  profile: StudioProfile,
  lang: AppLanguage = 'ar'
): Promise<Blob> {
  if (typeof document !== 'undefined' && 'fonts' in document) {
    try {
      await document.fonts.ready;
    } catch {
      // Proceed cleanly even if custom web fonts are offline
    }
  }

  const width = 1080;
  const extras = parseExtras(booking.extrasSummary);
  const termsLinesCount = Math.min(8, (profile.receiptTerms || '').split('\n').filter((l) => l.trim()).length);
  const height = 1480 + extras.length * 46 + termsLinesCount * 36;

  const canvas = document.createElement('canvas');
  canvas.width = width;
  canvas.height = height;
  const ctx = canvas.getContext('2d');
  if (!ctx) throw new Error('Canvas unavailable');
  // A canvas outside the page writes left to right, which puts an Arabic full stop and currency on the wrong side.
  const write = (text: string, x: number, y: number) => {
    ctx.direction = /[\u0600-\u06ff]/.test(text) ? 'rtl' : 'ltr';
    ctx.fillText(text, x, y);
  };

  const isEditorial = profile.receiptTheme === 'EDITORIAL';
  const bg = isEditorial ? '#FAF6EE' : '#FFFFFF';
  const ink = '#18181B';
  const muted = '#52525B';
  const gold = '#C9A45C';
  const goldDark = '#9A7735';
  const emerald = '#1F6F50';
  const crimson = '#991B1B';
  const hairline = '#E0DACF';

  // Background paper
  ctx.fillStyle = bg;
  ctx.fillRect(0, 0, width, height);

  // Outer double border
  ctx.strokeStyle = hairline;
  ctx.lineWidth = 3;
  ctx.strokeRect(28, 28, width - 56, height - 56);

  // Obsidian header band
  const headerGrad = ctx.createLinearGradient(28, 28, width - 28, 280);
  headerGrad.addColorStop(0, '#18181B');
  headerGrad.addColorStop(1, '#27272A');
  ctx.fillStyle = headerGrad;
  ctx.fillRect(28, 28, width - 56, 250);

  // Gold accent bar
  ctx.fillStyle = gold;
  ctx.fillRect(28, 274, width - 56, 6);

  // Studio Titles
  ctx.textAlign = 'center';
  ctx.fillStyle = gold;
  ctx.font = '700 46px "Playfair Display", Georgia, serif';
  write(profile.studioEnglishName || 'Photography', width / 2, 108);

  ctx.fillStyle = '#FFFFFF';
  ctx.font = '700 44px "Tajawal", sans-serif';
  write(profile.studioName || 'استوديو فاروق', width / 2, 174);

  const badgeText = `${lang === 'en' ? 'RECEIPT #' : 'إيصال رقم '} ${booking.receiptNumber || '—'}`;
  ctx.fillStyle = '#F6EDD9';
  ctx.font = '700 24px "Tajawal", sans-serif';
  write(badgeText, width / 2, 232);

  let y = 345;
  const padX = 72;
  const contentW = width - padX * 2;
  const isRtl = lang !== 'en';
  const fin = calculateFinancials(booking);
  const currency = profile.currency || 'ج.م';

  const drawRow = (label: string, value: string, highlightColor?: string) => {
    ctx.fillStyle = muted;
    ctx.font = '600 25px "Tajawal", sans-serif';
    ctx.textAlign = isRtl ? 'right' : 'left';
    write(label, isRtl ? width - padX : padX, y);
    const room = contentW - ctx.measureText(label).width - 28;

    ctx.fillStyle = highlightColor || ink;
    // A long value is set smaller instead of running over its label.
    let size = 27;
    do ctx.font = `700 ${size}px "Tajawal", sans-serif`;
    while (ctx.measureText(value || '—').width > room && --size > 14);
    ctx.textAlign = isRtl ? 'left' : 'right';
    write(value || '—', isRtl ? padX : width - padX, y);

    y += 22;
    ctx.strokeStyle = '#EFECE4';
    ctx.lineWidth = 1.5;
    ctx.beginPath();
    ctx.moveTo(padX, y);
    ctx.lineTo(width - padX, y);
    ctx.stroke();
    y += 42;
  };

  const sessionDateStr = booking.sessionDateMillis > 0
    ? new Intl.DateTimeFormat(lang === 'en' ? 'en-GB' : 'ar-EG-u-nu-latn', {
        weekday: 'short',
        year: 'numeric',
        month: 'short',
        day: 'numeric',
        ...(booking.hasExplicitTime ? { hour: '2-digit', minute: '2-digit' } : {}),
      }).format(new Date(booking.sessionDateMillis))
    : '—';

  const phonesStr = extractPhones(booking.clientPhone, booking.clientPhone2).join(' / ') || '—';

  drawRow(lang === 'en' ? 'Client Name' : 'اسم العميل', booking.clientName);
  drawRow(lang === 'en' ? 'Phone' : 'رقم الهاتف', phonesStr);
  drawRow(lang === 'en' ? 'Package' : 'الباقة / السيشن', booking.packageName);
  if (booking.occasionType) {
    drawRow(lang === 'en' ? 'Occasion' : 'المناسبة', booking.occasionType);
  }
  drawRow(lang === 'en' ? 'Session Date' : 'موعد الجلسة', sessionDateStr);
  if (booking.location) {
    drawRow(lang === 'en' ? 'Location' : 'المكان / اللوكيشن', booking.location.slice(0, 48));
  }
  if (booking.photographerName) {
    drawRow(lang === 'en' ? 'Photographer' : 'المصور', booking.photographerName);
  }
  drawRow(lang === 'en' ? 'Status' : 'حالة الحجز', getBookingStatusLabel(booking.status, lang), goldDark);

  // Extras section
  if (extras.length > 0) {
    y += 6;
    ctx.fillStyle = goldDark;
    ctx.font = '700 26px "Tajawal", sans-serif';
    ctx.textAlign = isRtl ? 'right' : 'left';
    write(lang === 'en' ? 'Extras' : 'الإضافات المختارة', isRtl ? width - padX : padX, y);
    y += 40;
    for (const ex of extras) {
      drawRow(`• ${ex.label}`, formatMoney(ex.price, currency, lang));
    }
  }

  // Financials box
  y += 12;
  ctx.fillStyle = '#F6EDD9';
  ctx.fillRect(padX, y, contentW, 210);
  ctx.strokeStyle = gold;
  ctx.lineWidth = 2;
  ctx.strokeRect(padX, y, contentW, 210);

  y += 54;
  const drawFinRow = (label: string, val: string, valColor: string, bold = false) => {
    ctx.fillStyle = ink;
    ctx.font = `${bold ? 700 : 600} 26px "Tajawal", sans-serif`;
    ctx.textAlign = isRtl ? 'right' : 'left';
    write(label, isRtl ? width - padX - 24 : padX + 24, y);

    ctx.fillStyle = valColor;
    ctx.font = '700 28px "Tajawal", sans-serif';
    ctx.textAlign = isRtl ? 'left' : 'right';
    write(val, isRtl ? padX + 24 : width - padX - 24, y);
    y += 54;
  };

  drawFinRow(lang === 'en' ? 'Total Amount' : 'الإجمالي النهائي', formatMoney(fin.finalTotal, currency, lang), ink, true);
  drawFinRow(
    `${lang === 'en' ? 'Paid' : 'المدفوع'} (${getPaymentMethodLabel(booking.paymentMethod, lang)})`,
    formatMoney(fin.depositAmount, currency, lang),
    emerald
  );
  drawFinRow(
    lang === 'en' ? 'Remaining Balance' : 'المبلغ المتبقي',
    formatMoney(fin.remaining, currency, lang),
    fin.remaining > 0 ? crimson : emerald,
    true
  );

  y += 38;

  // Terms + QR
  const qrSize = 156;
  const qrX = isRtl ? padX : width - padX - qrSize;
  const termsX = isRtl ? width - padX : padX;
  const termsMaxW = contentW - qrSize - 32;

  if (profile.qrUrl) {
    try {
      const qrCanvas = document.createElement('canvas');
      await QRCode.toCanvas(qrCanvas, profile.qrUrl, {
        width: qrSize,
        margin: 1,
        color: { dark: '#18181B', light: '#FFFFFF' },
      });
      ctx.drawImage(qrCanvas, qrX, y, qrSize, qrSize);
    } catch {
      // Skip QR if malformed URL
    }
  }

  ctx.fillStyle = muted;
  ctx.font = '500 21px "Tajawal", sans-serif';
  ctx.textAlign = isRtl ? 'right' : 'left';
  const termsLines = wrapLines(ctx, profile.receiptTerms || DEFAULT_RECEIPT_TERMS, termsMaxW).slice(0, 8);
  let termY = y + 22;
  for (const line of termsLines) {
    write(line, termsX, termY);
    termY += 32;
  }

  // Footer contact
  const footerY = height - 66;
  ctx.textAlign = 'center';
  ctx.fillStyle = goldDark;
  ctx.font = '700 22px "Tajawal", sans-serif';
  const contactParts = [profile.studioPhone, profile.studioPhone2, profile.studioAddress].filter(Boolean);
  write(contactParts.join('  •  '), width / 2, footerY);

  return new Promise<Blob>((resolve, reject) => {
    canvas.toBlob((blob) => {
      if (blob) resolve(blob);
      else reject(new Error('Could not export PNG receipt'));
    }, 'image/png');
  });
}

export async function shareOrDownloadReceiptPng(
  booking: Booking,
  profile: StudioProfile,
  lang: AppLanguage = 'ar'
): Promise<'shared' | 'downloaded'> {
  const blob = await generateReceiptPngBlob(booking, profile, lang);
  const fileName = `FaroukStudio-${(booking.receiptNumber || 'receipt').replace(/[^a-zA-Z0-9_-]/g, '_')}.png`;
  const file = new File([blob], fileName, { type: 'image/png' });

  if (typeof navigator !== 'undefined' && navigator.share && navigator.canShare?.({ files: [file] })) {
    await navigator.share({
      title: `${profile.studioName} — ${booking.receiptNumber}`,
      files: [file],
    });
    return 'shared';
  }

  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = fileName;
  document.body.appendChild(anchor);
  anchor.click();
  document.body.removeChild(anchor);
  setTimeout(() => URL.revokeObjectURL(url), 5000);
  return 'downloaded';
}

// Ready-made WhatsApp messages to clients, and the day's schedule for the team.
// Same messages as WhatsAppTemplates and DayScheduleText on Android. Clients read them in Arabic.
import type { AppLanguage, Booking, StudioProfile } from '../types/studio';
import { daysUntil } from './photographerOrders';
import { calculateFinancials, DEFAULT_STUDIO_NAME, extractPhones, formatMoney, isSameLocalDay, toWhatsAppDigits } from './studioLogic';

export type ClientMessageId =
  | 'confirm_receipt'
  | 'deposit_reminder'
  | 'reminder_24h'
  | 'remaining_balance'
  | 'gallery_ready'
  | 'post_delivery_thanks';

export interface ClientMessage {
  id: ClientMessageId;
  title: string;
  message: string;
}

export function arabicDate(millis: number): string {
  if (!millis) return '';
  return new Intl.DateTimeFormat('ar-EG-u-nu-latn', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' }).format(new Date(millis));
}

export function arabicTime(millis: number): string {
  return new Intl.DateTimeFormat('ar-EG-u-nu-latn', { hour: 'numeric', minute: '2-digit', hour12: true }).format(new Date(millis));
}

function whenText(b: Pick<Booking, 'sessionDateMillis' | 'hasExplicitTime'>): string {
  if (!b.sessionDateMillis) return 'يتحدد لاحقاً';
  const date = arabicDate(b.sessionDateMillis);
  return b.hasExplicitTime ? `${date} الساعة ${arabicTime(b.sessionDateMillis)}` : date;
}

/** "اليوم" / "غداً" / "بعد غد", or empty when the shoot is further away, past, or has no date. */
export function relativeDayWord(sessionMillis: number, nowMillis: number): string {
  if (!sessionMillis) return '';
  return ['اليوم', 'غداً', 'بعد غد'][daysUntil(sessionMillis, nowMillis)] ?? '';
}

export function buildClientMessages(
  booking: Booking,
  profile: Pick<StudioProfile, 'studioName' | 'currency'>,
  lang: AppLanguage,
  nowMillis: number
): ClientMessage[] {
  const t = (ar: string, en: string) => (lang === 'en' ? en : ar);
  const studio = profile.studioName.trim() || DEFAULT_STUDIO_NAME;
  const currency = profile.currency || 'ج.م';
  const fin = calculateFinancials(booking);
  const money = (n: number) => formatMoney(n, currency, 'ar');
  const when = whenText(booking);
  const day = relativeDayWord(booking.sessionDateMillis, nowMillis);
  const lines = (...parts: Array<string | false>) => parts.filter(Boolean).join('\n');

  const list: ClientMessage[] = [
    {
      id: 'confirm_receipt',
      title: t('تأكيد الحجز وتفاصيله', 'Booking confirmation'),
      message: lines(
        `أهلاً أ/ ${booking.clientName} ✨`,
        `يسعدنا تأكيد حجزك مع ${studio} 📸`,
        `• رقم الإيصال: #${booking.receiptNumber}`,
        `• الباقة: ${booking.packageName}`,
        `• الموعد: ${when}`,
        Boolean(booking.location) && `• المكان: ${booking.location}`,
        `• الإجمالي: ${money(fin.finalTotal)} | المدفوع: ${money(fin.depositAmount)} | المتبقي: ${money(fin.remaining)}`,
        'في انتظارك بكل حماس 🤍'
      ),
    },
  ];
  if (fin.depositAmount <= 0 && fin.finalTotal > 0) {
    list.push({
      id: 'deposit_reminder',
      title: t('طلب العربون لتثبيت الموعد', 'Ask for the deposit'),
      message: lines(
        `أهلاً أ/ ${booking.clientName} ✨`,
        `معك ${studio} بخصوص حجز #${booking.receiptNumber} بتاريخ ${when} 📸`,
        'لتأكيد وتثبيت الموعد نهائياً في جدول التصوير، برجاء تحويل العربون وإرسال صورة الإيصال.',
        `قيمة الباقة الإجمالية: ${money(fin.finalTotal)} — يسعدنا خدمتك دائماً 🤍`
      ),
    });
  }
  list.push(
    {
      id: 'reminder_24h',
      title: t('تذكير بالموعد وطلب اللوكيشن', 'Session reminder and location'),
      message: lines(
        `أهلاً أ/ ${booking.clientName} 👋`,
        day
          ? `معك ${studio} — نذكرك بأن موعد السيشن الخاص بك ${day} بإذن الله (${when}) 📸`
          : booking.sessionDateMillis
            ? `معك ${studio} — نذكرك بموعد السيشن الخاص بك بإذن الله: ${when} 📸`
            : `معك ${studio} — نود تحديد موعد السيشن الخاص بك 📸`,
        Boolean(booking.location) && `المكان المسجل لدينا: ${booking.location}`,
        'برجاء إرسال اللوكيشن الدقيق (GPS) وتأكيد الموعد لضمان أفضل تنظيم ✨'
      ),
    },
    {
      id: 'remaining_balance',
      title: t('تذكير بسداد المتبقي', 'Remaining balance'),
      message: lines(
        `أهلاً أ/ ${booking.clientName} 🌷`,
        `معك ${studio} بخصوص حجز رقم #${booking.receiptNumber} (${booking.packageName}).`,
        fin.remaining > 0
          ? `نود التذكير بأن المبلغ المتبقي هو ${money(fin.remaining)}.`
          : 'نشكرك على سداد كامل قيمة الحجز.',
        fin.remaining > 0 && 'في حالة التحويل عبر انستاباي أو فودافون كاش برجاء إرسال صورة الإيصال، وشكراً لتعاونك ✨'
      ),
    },
    {
      id: 'gallery_ready',
      title: t('الصور جاهزة', 'Photos are ready'),
      message: lines(
        `أهلاً أ/ ${booking.clientName} 🎉📸`,
        `بشرى سارة من ${studio}! صورك أصبحت جاهزة الآن بعد الفرز والمونتاج بأعلى جودة.`,
        booking.galleryLink.trim() ? `رابط تحميل الصور:\n${booking.galleryLink.trim()}` : 'سأرسل لك رابط الصور حالاً 📸',
        'نتمنى أن تنال الصور إعجابك وتبقى ذكرى جميلة دائماً 🤍'
      ),
    },
    {
      id: 'post_delivery_thanks',
      title: t('شكر وطلب رأي العميل', 'Thank you and feedback'),
      message: lines(
        `أهلاً أ/ ${booking.clientName} 🌟`,
        `تشرّفنا جداً بتصويرك في ${studio} ونتمنى تكون الصور نالت إعجابك الكامل 📸✨`,
        'رأيك يهمنا جداً، لو عندك أي ملاحظة أو حابب تشاركنا تقييمك لتجربتك معنا يسعدنا جداً نسمع منك 🤍'
      ),
    }
  );
  return list;
}

/** The message that fits where the order is now. */
export function recommendedMessageId(booking: Booking, nowMillis: number): ClientMessageId {
  const fin = calculateFinancials(booking);
  const days = booking.sessionDateMillis ? daysUntil(booking.sessionDateMillis, nowMillis) : null;
  if (booking.deliveryStage === 'DELIVERED') return 'post_delivery_thanks';
  if (booking.deliveryStage === 'READY' || booking.galleryLink.trim()) return 'gallery_ready';
  if (fin.remaining > 0 && days !== null && days < 0) return 'remaining_balance';
  if (fin.depositAmount <= 0 && fin.finalTotal > 0 && booking.status === 'PENDING') return 'deposit_reminder';
  if (days !== null && days >= 0 && days <= 2) return 'reminder_24h';
  return 'confirm_receipt';
}

export function whatsAppUrl(phone: string, text: string): string {
  const digits = toWhatsAppDigits(phone);
  return `https://wa.me/${digits}?text=${encodeURIComponent(text)}`;
}

/** What a photographer usually needs to tell the client before the shoot. */
export function photographerMessages(
  order: { clientName: string; sessionDateMillis: number; hasExplicitTime: boolean; location: string },
  photographer: string,
  studioName: string
): string[] {
  const hello = `أهلاً أ/ ${order.clientName}، أنا ${photographer} المصور من ${studioName} 📸`;
  const place = order.location ? ` في ${order.location}` : '';
  return [
    order.sessionDateMillis
      ? `${hello}\nحابب أأكد مع حضرتك ميعاد التصوير: ${whenText(order)}${place}. لو في أي تغيير بلغني.`
      : `${hello}\nحابب أحدد مع حضرتك ميعاد ومكان التصوير.`,
    `${hello}\nممكن حضرتك تبعتلي اللوكيشن على الخريطة؟`,
    `${hello}\nأنا في الطريق لحضرتك دلوقتي 🚗`,
    `${hello}\nأنا وصلت المكان ومستني حضرتك.`,
  ];
}

/** One day's shoots as text for the team's group. Never carries prices. */
export function dayScheduleText(
  bookings: Booking[],
  dayMillis: number,
  memberName: (email: string) => string
): string {
  const list = bookings
    .filter((b) => b.status !== 'CANCELLED' && b.sessionDateMillis > 0 && isSameLocalDay(b.sessionDateMillis, dayMillis))
    .sort((a, b) => Number(b.hasExplicitTime) - Number(a.hasExplicitTime) || a.sessionDateMillis - b.sessionDateMillis);
  if (list.length === 0) return '';
  const blocks = list.map((b, i) => {
    const team = b.assignedEmails.length > 0 ? b.assignedEmails.map(memberName).join('، ') : b.photographerName;
    const hasPin = b.venueLat != null && b.venueLng != null && !(b.venueLat === 0 && b.venueLng === 0);
    const map = hasPin ? `https://maps.google.com/?q=${b.venueLat},${b.venueLng}` : '';
    const phones = extractPhones(b.clientPhone, b.clientPhone2).join(' / ');
    return [
      `${i + 1}) ${b.hasExplicitTime ? arabicTime(b.sessionDateMillis) : 'الوقت لسه ما اتحددش'}: ${b.clientName}`,
      [b.occasionType, b.packageName].filter((v, k, a) => v && a.indexOf(v) === k).join(' - '),
      b.location && `المكان: ${b.location}`,
      map && `الخريطة: ${map}`,
      phones && `الموبايل: ${phones}`,
      team && `الفريق: ${team}`,
      b.crewNote && `المطلوب: ${b.crewNote}`,
    ]
      .filter(Boolean)
      .join('\n');
  });
  return [`📸 جدول التصوير: ${arabicDate(dayMillis)}`, ...blocks].join('\n\n');
}

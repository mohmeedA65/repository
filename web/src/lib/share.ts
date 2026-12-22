import type { AppLanguage } from '../types/studio';

export const ANDROID_APP_URL = 'https://github.com/mohmeedA65/repository/releases/download/latest-app/FaroukStudio-latest.apk';
export const IPHONE_APP_URL = 'https://mohmeeda65.github.io/repository/';

/** The invitation the admin sends a team member: the right link for each phone, and the Gmail to use. */
export function appInviteText(lang: AppLanguage, memberEmail = ''): string {
  const email = memberEmail.trim();
  return lang === 'en'
    ? [
        'Farouk Studio app 📸',
        `Android: ${ANDROID_APP_URL}`,
        `iPhone: open this link in Safari, tap Share, then "Add to Home Screen": ${IPHONE_APP_URL}`,
        email ? `Sign in with this Gmail: ${email}` : 'Sign in with the Gmail the studio added.',
      ].join('\n\n')
    : [
        'تطبيق استوديو فاروق 📸',
        `لو موبايلك أندرويد حمّله من هنا:\n${ANDROID_APP_URL}`,
        `لو موبايلك آيفون افتح اللينك ده في Safari، ودوس «مشاركة» وبعدها «إضافة إلى الشاشة الرئيسية»:\n${IPHONE_APP_URL}`,
        email ? `وادخل بحساب Gmail ده:\n${email}` : 'وادخل بحساب Gmail اللي اتضاف في الاستوديو.',
      ].join('\n\n');
}

/** The phone's share sheet, or WhatsApp where there is none. */
export async function shareText(text: string): Promise<void> {
  if (navigator.share) {
    try {
      await navigator.share({ text });
      return;
    } catch (err) {
      if ((err as { name?: string })?.name === 'AbortError') return;
    }
  }
  window.open(`https://wa.me/?text=${encodeURIComponent(text)}`, '_blank', 'noopener');
}

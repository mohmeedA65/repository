import { UserPlus } from 'lucide-react';
import { useState } from 'react';
import { buildClientVcard, saveClientToPhoneContacts } from '../lib/contacts';

/** «حفظ في جهات الاتصال»: hands the phone a contact card named "client - shoot date". */
export function SaveContactButton({
  clientName,
  sessionDateMillis,
  phone1,
  phone2,
  occasion,
  packageName,
  location,
  lang,
  onToast,
}: {
  clientName: string;
  sessionDateMillis: number;
  phone1: string;
  phone2?: string;
  occasion?: string;
  packageName?: string;
  location?: string;
  lang: 'ar' | 'en';
  onToast: (msg: string, tone?: 'info' | 'error') => void;
}) {
  const [busy, setBusy] = useState(false);
  const save = async () => {
    if (!clientName.trim()) {
      onToast(lang === 'en' ? "Enter the client's name first" : 'اكتب اسم العميل الأول', 'error');
      return;
    }
    const card = buildClientVcard({ clientName, sessionDateMillis, phone1, phone2, occasion, packageName, location });
    if (card.phones.length === 0) {
      onToast(lang === 'en' ? "Enter the client's phone number first" : 'اكتب رقم تليفون العميل الأول', 'error');
      return;
    }
    setBusy(true);
    try {
      const outcome = await saveClientToPhoneContacts(card);
      if (outcome === 'cancelled') return;
      onToast(
        lang === 'en'
          ? `Contact card ready: ${card.displayName}. Tap "Create New Contact" (or "Add to Existing Contact") to finish ✓`
          : `جهة الاتصال جاهزة باسم «${card.displayName}». اضغط «إنشاء جهة اتصال جديدة» أو «إضافة لجهة اتصال موجودة» ✓`
      );
    } catch {
      onToast(lang === 'en' ? 'Could not save to contacts' : 'تعذر الحفظ في جهات الاتصال', 'error');
    } finally {
      setBusy(false);
    }
  };
  return (
    <button type="button" className="btn btn-sm btn-outline" disabled={busy} onClick={() => void save()} data-testid="save-to-contacts">
      <UserPlus size={14} />
      <span>{lang === 'en' ? 'Save to Contacts' : 'حفظ في جهات الاتصال'}</span>
    </button>
  );
}

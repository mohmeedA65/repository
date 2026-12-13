import { Share, PlusSquare, X } from 'lucide-react';
import { useState } from 'react';
import type { AppLanguage } from '../types/studio';

interface IosInstallBannerProps {
  lang: AppLanguage;
}

export function isIosSafariNotStandalone(): boolean {
  if (typeof navigator === 'undefined') return false;
  const ua = navigator.userAgent || '';
  const isIos = /iPhone|iPad|iPod/i.test(ua) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1);
  const nav = navigator as Navigator & { standalone?: boolean };
  const isStandalone =
    Boolean(nav.standalone) || window.matchMedia?.('(display-mode: standalone)').matches === true;
  return isIos && !isStandalone;
}

export function IosInstallBanner({ lang }: IosInstallBannerProps) {
  const [dismissed, setDismissed] = useState(false);
  if (dismissed || !isIosSafariNotStandalone()) return null;

  return (
    <div
      className="card"
      style={{
        borderColor: 'color-mix(in srgb, var(--accent) 55%, transparent)',
        background: 'var(--accent-soft)',
        color: 'var(--on-accent-soft)',
      }}
    >
      <div className="row-between" style={{ alignItems: 'flex-start' }}>
        <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
          <div style={{ fontWeight: 800, fontSize: 14 }}>
            {lang === 'en' ? 'Install on iPhone Home Screen' : 'تثبيت كتطبيق على شاشة الآيفون'}
          </div>
          <div style={{ fontSize: 13, lineHeight: 1.6, display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: 5 }}>
            {lang === 'en' ? (
              <>
                <span>Tap</span>
                <Share size={15} />
                <strong>Share</strong>
                <span>then choose</span>
                <PlusSquare size={15} />
                <strong>Add to Home Screen</strong>
              </>
            ) : (
              <>
                <span>من Safari اضغط على</span>
                <Share size={15} />
                <strong>مشاركة</strong>
                <span>ثم اختر</span>
                <PlusSquare size={15} />
                <strong>إضافة إلى الشاشة الرئيسية</strong>
              </>
            )}
          </div>
        </div>
        <button
          type="button"
          className="btn btn-sm btn-soft"
          aria-label="Close"
          onClick={() => setDismissed(true)}
          style={{ minWidth: 34, padding: 0 }}
        >
          <X size={16} />
        </button>
      </div>
    </div>
  );
}

import { Globe, LogIn, ShieldCheck, Smartphone } from 'lucide-react';
import { useState } from 'react';
import { signInWithEmailAndPassword } from 'firebase/auth';
import { auth, USE_FIREBASE_EMULATOR } from '../firebase';
import type { AppLanguage } from '../types/studio';
import { IosInstallBanner } from './IosInstallBanner';

interface AuthScreenProps {
  lang: AppLanguage;
  onToggleLang: () => void;
  busy: boolean;
  error: string | null;
  onSignIn: () => void;
}

export function AuthScreen({ lang, onToggleLang, busy, error, onSignIn }: AuthScreenProps) {
  return (
    <div
      className="app-shell"
      style={{
        display: 'flex',
        flexDirection: 'column',
        justifyContent: 'center',
        padding: 'calc(var(--safe-top) + 20px) 18px calc(var(--safe-bottom) + 24px)',
        gap: 16,
      }}
    >
      <div className="row-between">
        <span className="pill pill-accent">iOS &amp; Android Live Sync</span>
        <button type="button" className="btn btn-sm btn-outline" onClick={onToggleLang}>
          <Globe size={15} />
          <span>{lang === 'en' ? 'العربية' : 'English'}</span>
        </button>
      </div>

      <div className="hero-card" style={{ padding: '26px 20px' }}>
        <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', textAlign: 'center', gap: 14 }}>
          <div
            style={{
              width: 78,
              height: 78,
              borderRadius: 20,
              overflow: 'hidden',
              border: '2px solid var(--hero-accent)',
              boxShadow: '0 10px 26px rgba(0,0,0,0.45)',
            }}
          >
            <img src="./icons/icon-192.png" alt="Farouk Studio" style={{ width: '100%', height: '100%', display: 'block' }} />
          </div>

          <div>
            <div className="wordmark" style={{ color: 'var(--hero-accent)', fontSize: 15, letterSpacing: 1 }}>
              MOHAMED FAROUK STUDIO
            </div>
            <h1 style={{ margin: '4px 0 6px', fontSize: 27, fontWeight: 800 }}>
              {lang === 'en' ? 'Farouk Studio — iOS Edition' : 'استوديو فاروق — نسخة الآيفون'}
            </h1>
            <p style={{ margin: 0, fontSize: 13.5, opacity: 0.85, lineHeight: 1.65 }}>
              {lang === 'en'
                ? 'Manage bookings, receipts, follow-ups, and live photographer presence synced instantly with your Android devices.'
                : 'إدارة الحجوزات، الإيصالات، المتابعة، وتواجد المصورين لحظياً مع مزامنة فورية ومشتركة مع هواتف الأندرويد.'}
            </p>
          </div>

          <button
            type="button"
            className="btn btn-primary"
            disabled={busy}
            onClick={onSignIn}
            style={{ width: '100%', minHeight: 50, fontSize: 15.5, borderRadius: 15 }}
          >
            <LogIn size={18} />
            <span>
              {busy
                ? lang === 'en'
                  ? 'Signing in...'
                  : 'جاري تسجيل الدخول...'
                : lang === 'en'
                  ? 'Sign in with Google'
                  : 'تسجيل الدخول بحساب Google'}
            </span>
          </button>

          {USE_FIREBASE_EMULATOR && <EmulatorTestSignIn />}

          {error && (
            <div
              className="pill pill-crimson"
              style={{ width: '100%', justifyContent: 'center', whiteSpace: 'normal', padding: '10px 12px' }}
            >
              {error}
            </div>
          )}

          <div
            style={{
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              gap: 6,
              fontSize: 12,
              opacity: 0.78,
            }}
          >
            <ShieldCheck size={15} />
            <span>
              {lang === 'en'
                ? 'Sign in with the same Gmail used on Android for instant sync'
                : 'سجّل بنفس حساب Gmail أو الحساب المضاف في الفريق للمزامنة اللحظية'}
            </span>
          </div>
        </div>
      </div>

      <IosInstallBanner lang={lang} />

      <div className="card" style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
        <Smartphone size={20} style={{ color: 'var(--accent)', flexShrink: 0 }} />
        <div className="muted-text" style={{ fontSize: 12.5, lineHeight: 1.55 }}>
          {lang === 'en'
            ? 'Works directly on iPhone & iPad with no Apple Developer certificate or 7-day expiry.'
            : 'يعمل مباشرة على iPhone و iPad كتطبيق شاشة رئيسية كامل بدون شهادة مطور أو انتهاء صلاحية كل 7 أيام.'}
        </div>
      </div>
    </div>
  );
}

/** Local emulator testing only: sign in with a test account. Never shown in the published app. */
function EmulatorTestSignIn() {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [testError, setTestError] = useState('');
  return (
    <form
      style={{ display: 'flex', flexDirection: 'column', gap: 8, width: '100%' }}
      onSubmit={(e) => {
        e.preventDefault();
        setTestError('');
        signInWithEmailAndPassword(auth, email.trim(), password).catch((err: unknown) =>
          setTestError((err as { message?: string })?.message ?? 'error')
        );
      }}
    >
      <input className="field-input" placeholder="Test email" value={email} onChange={(e) => setEmail(e.target.value)} data-testid="test-email" />
      <input className="field-input" placeholder="Test password" type="password" value={password} onChange={(e) => setPassword(e.target.value)} data-testid="test-password" />
      <button type="submit" className="btn btn-outline" data-testid="test-sign-in">Test sign-in (emulator)</button>
      {testError && <div className="pill pill-crimson">{testError}</div>}
    </form>
  );
}

import { Globe, LogIn } from 'lucide-react';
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

/** Google refuses to sign in inside the browsers built into WhatsApp, Facebook and Instagram. */
function isInAppBrowser(): boolean {
  return /FBAN|FBAV|Instagram|WhatsApp|Line\/|; wv\)/i.test(navigator.userAgent || '');
}

export function AuthScreen({ lang, onToggleLang, busy, error, onSignIn }: AuthScreenProps) {
  const en = lang === 'en';
  return (
    <div
      className="app-shell"
      style={{
        display: 'flex',
        flexDirection: 'column',
        padding: 'calc(var(--safe-top) + 14px) 16px calc(var(--safe-bottom) + 24px)',
        gap: 14,
      }}
    >
      <button type="button" className="btn btn-sm btn-soft" style={{ alignSelf: 'flex-end' }} onClick={onToggleLang}>
        <Globe size={15} />
        <span>{en ? 'العربية' : 'English'}</span>
      </button>

      <div className="hero-card" style={{ flex: 1, display: 'flex', flexDirection: 'column', minHeight: 440 }}>
        <div style={{ margin: 'auto 0' }}>
          <img
            src="./icons/icon-192.png"
            alt=""
            style={{ width: 84, height: 84, display: 'block', borderRadius: 24 }}
          />
          <h1 style={{ margin: '22px 0 8px', fontSize: 34, fontWeight: 800, lineHeight: 1.2 }}>
            {en ? 'Farouk Studio' : 'استوديو فاروق'}
          </h1>
          <p style={{ margin: 0, fontSize: 16, opacity: 0.8, lineHeight: 1.7 }}>
            {en
              ? 'Your bookings, clients and team, the same on every phone.'
              : 'حجوزاتك وعملاؤك وفريقك، على كل الموبايلات أول بأول.'}
          </p>
        </div>

        <div className="stack">
          {isInAppBrowser() && (
            <div className="order-notes" style={{ color: 'var(--ink)' }}>
              {en
                ? 'Open this page in Safari or Chrome first. Google does not allow signing in from here.'
                : 'افتح الصفحة دي في Safari أو Chrome الأول. جوجل مش بيسمح بالدخول من هنا.'}
            </div>
          )}
          {error && (
            <div className="order-notes" role="alert" style={{ background: 'var(--crimson-soft)', color: 'var(--crimson)', fontWeight: 700 }}>
              {error}
            </div>
          )}
          <button type="button" className="btn btn-primary" disabled={busy} onClick={onSignIn} style={{ minHeight: 54, fontSize: 16.5 }}>
            <LogIn size={19} />
            <span>{busy ? (en ? 'Signing in' : 'بيدخّلك') : en ? 'Sign in with Google' : 'ادخل بحساب Google'}</span>
          </button>
          <p style={{ margin: 0, fontSize: 13.5, opacity: 0.75, textAlign: 'center' }}>
            {en ? 'Use the Gmail the studio added for you.' : 'استخدم حساب Gmail اللي اتضاف في الاستوديو.'}
          </p>
          {USE_FIREBASE_EMULATOR && <EmulatorTestSignIn />}
        </div>
      </div>

      <IosInstallBanner lang={lang} />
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

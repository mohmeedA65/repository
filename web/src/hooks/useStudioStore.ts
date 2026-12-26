import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  getRedirectResult,
  onAuthStateChanged,
  signInWithPopup,
  signOut,
  type User,
} from 'firebase/auth';
import { auth, googleProvider } from '../firebase';
import {
  acceptSharedWorkspaceInvite,
  applyCrewAssignmentOps,
  defaultStudioProfile,
  detectIosDeviceDisplayName,
  getLocalMemberName,
  getOrCreateIosDeviceId,
  leaveSharedWorkspace,
  observeBookings,
  observeConnectedDevices,
  observeCrewAssignments,
  observeExpenses,
  observeFollowUps,
  observePackages,
  observeSharedWorkspaceAccess,
  observeStudioOwnership,
  isKnownStudioOwner,
  type StudioOwnership,
  observeStudioMembers,
  observeStudioProfile,
  observeWorkspaceSyncState,
  setLocalMemberName,
  upsertDeviceHeartbeat,
} from '../lib/repository';
import { DEFAULT_STUDIO_NAME } from '../lib/studioLogic';
import { permissionsFor, stripBookingMoney } from '../lib/roles';
import { assignmentToMemberBooking, planCrewAssignments } from '../lib/crew';
import type {
  Booking,
  ConnectedDevice,
  CrewAssignment,
  FollowUpTask,
  SharedWorkspaceAccess,
  StudioExpense,
  StudioMember,
  StudioPackage,
  StudioProfile,
  StudioRole,
  WorkspaceSyncState,
} from '../types/studio';

export interface ToastNotice {
  id: number;
  message: string;
  tone?: 'info' | 'error';
}

/** Sign-in failures in the person's words: what happened and what to do now. */
export function signInErrorText(code: string, lang: 'ar' | 'en'): string {
  const t = (ar: string, en: string) => (lang === 'en' ? en : ar);
  switch (code) {
    case 'auth/popup-blocked':
    case 'auth/operation-not-supported-in-this-browser':
      return t(
        'المتصفح منع صفحة جوجل. دوس الزرار تاني، ولو فضلت المشكلة افتح اللينك في Safari أو Chrome مش من جوه واتساب.',
        'The browser blocked the Google page. Tap the button again. If it still fails, open the link in Safari or Chrome, not inside WhatsApp.'
      );
    case 'auth/network-request-failed':
    case 'auth/timeout':
      return t('مفيش اتصال بالإنترنت. اتأكد من النت وجرّب تاني.', 'No internet connection. Check it and try again.');
    case 'auth/user-disabled':
      return t('الحساب ده موقوف. جرّب حساب تاني.', 'This account is disabled. Try another one.');
    case 'auth/too-many-requests':
      return t('محاولات كتير ورا بعض. استنى شوية وجرّب تاني.', 'Too many tries. Wait a little and try again.');
    case 'auth/unauthorized-domain':
      return t('اللينك ده مش مسموح بالدخول منه. افتح لينك التطبيق الأصلي.', 'Sign-in is not allowed from this link. Open the original app link.');
    default:
      return t(`الدخول ماكملش. جرّب تاني.${code ? ` (${code})` : ''}`, `Sign-in did not finish. Try again.${code ? ` (${code})` : ''}`);
  }
}

export function useStudioStore(lang: 'ar' | 'en') {
  const [user, setUser] = useState<User | null>(auth.currentUser);
  const [authReady, setAuthReady] = useState(false);
  const [authBusy, setAuthBusy] = useState(false);
  const [authError, setAuthError] = useState<string | null>(null);

  const [rawSharedAccess, setSharedAccess] = useState<SharedWorkspaceAccess | null>(null);
  const [sharedAccessLoaded, setSharedAccessLoaded] = useState(false);
  const [ownership, setOwnership] = useState<StudioOwnership>('CHECKING');
  const [bookings, setBookings] = useState<Booking[]>([]);
  /** Admin side: every member's copy. Member side: only their own. */
  const [crewAssignments, setCrewAssignments] = useState<CrewAssignment[]>([]);
  const [bookingsLoaded, setBookingsLoaded] = useState(false);
  const [assignmentsLoaded, setAssignmentsLoaded] = useState(false);
  const [followUps, setFollowUps] = useState<FollowUpTask[]>([]);
  const [packages, setPackages] = useState<StudioPackage[]>([]);
  const [expenses, setExpenses] = useState<StudioExpense[]>([]);
  const [profile, setProfile] = useState<StudioProfile>(() => defaultStudioProfile(''));
  const [studioMembers, setStudioMembers] = useState<StudioMember[]>([]);
  const [connectedDevices, setConnectedDevices] = useState<ConnectedDevice[]>([]);
  const [syncState, setSyncState] = useState<WorkspaceSyncState | null>(null);
  const [dataLoading, setDataLoading] = useState(false);
  const [isOnline, setIsOnline] = useState(() => (typeof navigator !== 'undefined' ? navigator.onLine : true));
  const [nowMillis, setNowMillis] = useState(() => Date.now());
  const [toast, setToast] = useState<ToastNotice | null>(null);

  const localDeviceId = useMemo(() => getOrCreateIosDeviceId(), []);
  const localDeviceName = useMemo(() => detectIosDeviceDisplayName(), []);
  const [memberName, setMemberNameState] = useState(() => getLocalMemberName(localDeviceName));
  const toastTimerRef = useRef<number | null>(null);
  const langRef = useRef(lang);
  langRef.current = lang;

  const showToast = useCallback((message: string, tone: 'info' | 'error' = 'info') => {
    setToast({ id: Date.now(), message, tone });
    if (toastTimerRef.current) window.clearTimeout(toastTimerRef.current);
    toastTimerRef.current = window.setTimeout(() => setToast(null), 4200);
  }, []);

  const updateMemberName = useCallback((nextName: string) => {
    setLocalMemberName(nextName);
    setMemberNameState(getLocalMemberName(localDeviceName));
  }, [localDeviceName]);

  // Surface failed actions: UI handlers use try/finally without catch, so a rejected
  // Firestore write (permission denied, offline transaction, validation) would
  // otherwise fail silently with no feedback to the user.
  useEffect(() => {
    const onUnhandled = (event: PromiseRejectionEvent) => {
      const err = event.reason as { code?: string; message?: string } | undefined;
      const code = String(err?.code ?? '');
      let message: string;
      if (code === 'offline') {
        message = lang === 'en'
          ? 'No internet, so nothing was recorded. Try again when it is back.'
          : 'مفيش إنترنت، فما اتسجلش حاجة. جرّب تاني لما النت يرجع.';
      } else if (code === 'order-gone' || code.endsWith('not-found')) {
        message = lang === 'en' ? 'This was deleted on another phone.' : 'ده اتمسح من موبايل تاني.';
      } else if (code.endsWith('permission-denied')) {
        message = lang === 'en' ? 'You do not have permission for this action.' : 'ليس لديك صلاحية لتنفيذ هذا الإجراء.';
      } else if (code.endsWith('unavailable') || code.endsWith('failed-precondition')) {
        message = lang === 'en' ? 'Connection problem. Please try again.' : 'مشكلة في الاتصال، يرجى المحاولة مجدداً.';
      } else {
        console.error(event.reason);
        message = (lang === 'en' ? 'Something went wrong. Please try again.' : 'حدث خطأ، يرجى المحاولة مجدداً.');
      }
      showToast(message, 'error');
    };
    window.addEventListener('unhandledrejection', onUnhandled);
    return () => window.removeEventListener('unhandledrejection', onUnhandled);
  }, [lang, showToast]);

  // Someone is at a venue now: only then does the screen need to move every second.
  const timerRunning = useMemo(
    () => bookings.some((b) => Object.values(b.locationSessions ?? {}).some((session) => session.isOnSite)),
    [bookings]
  );

  // Network online/offline + clock tick while foreground visible
  useEffect(() => {
    const onOnline = () => setIsOnline(true);
    const onOffline = () => setIsOnline(false);
    window.addEventListener('online', onOnline);
    window.addEventListener('offline', onOffline);
    const tick = window.setInterval(() => {
      if (document.visibilityState === 'visible') {
        setNowMillis(Date.now());
      }
    }, timerRunning ? 1000 : 15_000);
    return () => {
      window.removeEventListener('online', onOnline);
      window.removeEventListener('offline', onOffline);
      window.clearInterval(tick);
    };
  }, [timerRunning]);

  // Auth listener + redirect callback resolution
  useEffect(() => {
    getRedirectResult(auth).catch((err) => {
      if (err?.code && err.code !== 'auth/null-user') {
        setAuthError(signInErrorText(err.code, lang));
      }
    });
    const unsub = onAuthStateChanged(auth, (nextUser) => {
      setUser(nextUser);
      setAuthReady(true);
      if (nextUser) {
        setAuthError(null);
        setMemberNameState(getLocalMemberName(localDeviceName));
      } else {
        setSharedAccess(null);
        setBookings([]);
        setCrewAssignments([]);
        setFollowUps([]);
        setPackages([]);
        setExpenses([]);
        setStudioMembers([]);
        setConnectedDevices([]);
        setSyncState(null);
      }
    });
    return unsub;
  }, [lang, localDeviceName]);

  const signInWithGoogle = useCallback(async () => {
    setAuthBusy(true);
    setAuthError(null);
    try {
      await signInWithPopup(auth, googleProvider);
    } catch (err: unknown) {
      const code = (err as { code?: string })?.code ?? '';
      // No full-page redirect as a fallback: phones block it for sites outside Google's own domain,
      // and the person comes back to the sign-in screen with no explanation.
      if (code !== 'auth/popup-closed-by-user' && code !== 'auth/cancelled-popup-request') {
        setAuthError(signInErrorText(code, lang));
      }
    } finally {
      setAuthBusy(false);
    }
  }, [lang]);

  const signOutUser = useCallback(async () => {
    await signOut(auth);
    // The next person on this phone starts with their own name.
    setLocalMemberName('');
  }, []);

  // Observe shared workspace access by signed-in email
  useEffect(() => {
    if (!user?.email) {
      setSharedAccess(null);
      return;
    }
    setSharedAccessLoaded(false);
    return observeSharedWorkspaceAccess(user.email, (acc) => {
      setSharedAccess(acc);
      setSharedAccessLoaded(true);
    });
  }, [user?.uid, user?.email]);

  useEffect(() => {
    if (!user?.uid) return;
    setOwnership(isKnownStudioOwner(user.uid) ? 'OWNER' : 'CHECKING');
    return observeStudioOwnership(user.uid, setOwnership);
  }, [user?.uid]);

  // The admin can suspend a member: they then see a "suspended" screen, not the studio.
  const suspendedAccess =
    rawSharedAccess && !rawSharedAccess.active && rawSharedAccess.accepted !== false ? rawSharedAccess : null;
  const sharedAccess = rawSharedAccess?.active ? rawSharedAccess : null;

  const isInviteAccepted = Boolean(sharedAccess && sharedAccess.accepted === true);
  const pendingWorkspaceInvite = sharedAccess && sharedAccess.accepted !== true ? sharedAccess : null;
  const workspaceOwnerId = isInviteAccepted && sharedAccess ? sharedAccess.ownerUid : user?.uid ?? '';
  const isSharedWorkspace = Boolean(user && workspaceOwnerId && workspaceOwnerId !== user.uid);
  const memberRole: StudioRole = isSharedWorkspace && sharedAccess ? sharedAccess.role : 'OWNER';
  const permissions = useMemo(() => permissionsFor(memberRole), [memberRole]);
  const memberEmail = (user?.email ?? '').trim().toLowerCase();

  const acceptInvite = useCallback(async () => {
    if (!user?.email) return;
    await acceptSharedWorkspaceInvite(user.email);
    showToast(lang === 'en' ? 'Joined shared studio workspace ✓' : 'تم الانضمام لمساحة الاستوديو المشتركة ✓');
  }, [user?.email, lang, showToast]);

  const declineOrLeaveShared = useCallback(async () => {
    if (!user?.email) return;
    await leaveSharedWorkspace(user.email, sharedAccess?.ownerUid ?? '');
    showToast(lang === 'en' ? 'Left shared studio workspace' : 'تم مغادرة مساحة الاستوديو المشتركة');
  }, [user?.email, sharedAccess?.ownerUid, lang, showToast]);

  // Observe all workspace collections once owner UID is resolved
  useEffect(() => {
    if (!user || !workspaceOwnerId) return;
    setDataLoading(true);
    let settled = false;
    const markSettled = () => {
      if (!settled) {
        settled = true;
        setDataLoading(false);
      }
    };

    // The listener tries again by itself; this only says why something may look empty.
    const loadFailed = (ar: string, en: string) => () => {
      markSettled();
      showToast(langRef.current === 'en' ? `Could not load ${en}. Trying again…` : `تعذر تحميل ${ar}. بنحاول تاني…`, 'error');
    };

    // Listen only to what this role may read; the rules refuse the rest.
    const perms = permissionsFor(memberRole);
    setBookingsLoaded(false);
    setAssignmentsLoaded(false);
    const unsubs = [
      perms.seesOnlyAssignedBookings
        ? // A team member never reads bookings (they hold the client's price): their orders
          // are their own copies, which carry only their fee.
          observeCrewAssignments(
            workspaceOwnerId,
            (list) => {
              setCrewAssignments(list);
              setBookings(list.map(assignmentToMemberBooking));
              markSettled();
            },
            memberEmail || 'none@invalid.local',
            loadFailed('أوردراتك', 'your orders')
          )
        : observeBookings(
            workspaceOwnerId,
            (list) => {
              setBookings(perms.canSeeBookingMoney ? list : list.map(stripBookingMoney));
              setBookingsLoaded(true);
              markSettled();
            },
            loadFailed('الأوردرات', 'orders')
          ),
      observeConnectedDevices(workspaceOwnerId, setConnectedDevices),
      observeWorkspaceSyncState(workspaceOwnerId, setSyncState),
    ];
    if (perms.canUseFollowUps) unsubs.push(observeFollowUps(workspaceOwnerId, setFollowUps, loadFailed('المتابعات', 'follow-ups')));
    else setFollowUps([]);
    if (perms.canSeeBookingMoney) {
      unsubs.push(observePackages(workspaceOwnerId, setPackages, loadFailed('الباقات', 'packages')));
      unsubs.push(
        observeStudioProfile(workspaceOwnerId, (p) => {
          setProfile(p);
          markSettled();
        }, loadFailed('إعدادات الاستوديو', 'studio settings'))
      );
    } else {
      // The studio settings doc holds the Sheets secret and team link token: photographers cannot read it.
      setPackages([]);
      setProfile(defaultStudioProfile(workspaceOwnerId));
    }
    if (perms.canSeeProfitAndExpenses) unsubs.push(observeExpenses(workspaceOwnerId, setExpenses, loadFailed('المصاريف', 'expenses')));
    else setExpenses([]);
    unsubs.push(observeStudioMembers(workspaceOwnerId, setStudioMembers, perms.canCreateAndEditBookings));
    if (perms.canCreateAndEditBookings) {
      unsubs.push(
        observeCrewAssignments(workspaceOwnerId, (list) => {
          setCrewAssignments(list);
          setAssignmentsLoaded(true);
        })
      );
    }

    return () => {
      unsubs.forEach((u) => u());
    };
  }, [user?.uid, workspaceOwnerId, memberRole, memberEmail, showToast]);

  // Admin side: keep every member's copy of an order in step with the bookings (only what differs).
  const crewSyncBlockedUntil = useRef(0);
  const crewSyncRunning = useRef(false);
  useEffect(() => {
    if (!permissions.canCreateAndEditBookings || !workspaceOwnerId || !bookingsLoaded || !assignmentsLoaded) return;
    if (Date.now() < crewSyncBlockedUntil.current) return;
    const names: Record<string, string> = {};
    for (const m of studioMembers) names[m.memberEmail.trim().toLowerCase()] = m.label;
    const ops = planCrewAssignments(workspaceOwnerId, bookings, crewAssignments, names);
    if (ops.length === 0) return;
    const timer = window.setTimeout(async () => {
      if (crewSyncRunning.current) return;
      crewSyncRunning.current = true;
      try {
        await applyCrewAssignmentOps(workspaceOwnerId, ops);
      } catch (err) {
        // One refused copy fails the whole batch, so send them one by one. If every one is
        // refused, wait a few minutes instead of asking again on each change.
        let sent = 0;
        for (const op of ops) {
          try {
            await applyCrewAssignmentOps(workspaceOwnerId, [op]);
            sent += 1;
          } catch {
            // the next change retries it
          }
        }
        if (sent === 0 && String((err as { code?: string })?.code ?? '').endsWith('permission-denied')) {
          crewSyncBlockedUntil.current = Date.now() + 5 * 60_000;
        }
      } finally {
        crewSyncRunning.current = false;
      }
    }, 1200);
    return () => window.clearTimeout(timer);
  }, [permissions.canCreateAndEditBookings, workspaceOwnerId, bookingsLoaded, assignmentsLoaded, bookings, crewAssignments, studioMembers]);

  // Live 30s device presence heartbeat
  const pingPresence = useCallback(async () => {
    if (!user || !workspaceOwnerId) return;
    try {
      await upsertDeviceHeartbeat({
        ownerUid: workspaceOwnerId,
        deviceId: localDeviceId,
        deviceName: localDeviceName,
        memberName,
      });
    } catch {
      // Offline or rules pending — ignore quietly in background loop
    }
  }, [user, workspaceOwnerId, localDeviceId, localDeviceName, memberName]);

  useEffect(() => {
    if (!user || !workspaceOwnerId) return;
    void pingPresence();
    const interval = window.setInterval(() => {
      if (document.visibilityState === 'visible') {
        void pingPresence();
      }
    }, 30_000);
    const onVisible = () => {
      if (document.visibilityState === 'visible') {
        setNowMillis(Date.now());
        void pingPresence();
      }
    };
    document.addEventListener('visibilitychange', onVisible);
    return () => {
      window.clearInterval(interval);
      document.removeEventListener('visibilitychange', onVisible);
    };
  }, [user?.uid, workspaceOwnerId, pingPresence]);

  const effectiveStudioName = useMemo(() => {
    if (isSharedWorkspace && sharedAccess?.studioName) return sharedAccess.studioName;
    return profile.studioName || DEFAULT_STUDIO_NAME;
  }, [isSharedWorkspace, sharedAccess?.studioName, profile.studioName]);

  return {
    user,
    authReady,
    authBusy,
    authError,
    signInWithGoogle,
    signOutUser,
    sharedAccess,
    suspendedAccess,
    sharedAccessLoaded,
    ownership,
    pendingWorkspaceInvite,
    acceptInvite,
    declineOrLeaveShared,
    workspaceOwnerId,
    isSharedWorkspace,
    memberRole,
    permissions,
    effectiveStudioName,
    bookings,
    crewAssignments,
    followUps,
    packages,
    expenses,
    profile,
    studioMembers,
    connectedDevices,
    syncState,
    dataLoading,
    isOnline,
    nowMillis,
    localDeviceId,
    localDeviceName,
    memberName,
    updateMemberName,
    pingPresence,
    toast,
    dismissToast: () => setToast(null),
    showToast,
  };
}

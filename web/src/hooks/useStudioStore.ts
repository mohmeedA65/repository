import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  getRedirectResult,
  onAuthStateChanged,
  signInWithPopup,
  signInWithRedirect,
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
      if (code.endsWith('permission-denied')) {
        message = lang === 'en' ? 'You do not have permission for this action.' : 'ليس لديك صلاحية لتنفيذ هذا الإجراء.';
      } else if (code.endsWith('unavailable') || code.endsWith('failed-precondition')) {
        message = lang === 'en' ? 'Connection problem. Please try again.' : 'مشكلة في الاتصال، يرجى المحاولة مجدداً.';
      } else {
        message = err?.message || (lang === 'en' ? 'Something went wrong. Please try again.' : 'حدث خطأ، يرجى المحاولة مجدداً.');
      }
      showToast(message, 'error');
    };
    window.addEventListener('unhandledrejection', onUnhandled);
    return () => window.removeEventListener('unhandledrejection', onUnhandled);
  }, [lang, showToast]);

  // Network online/offline + 1s live timer tick while foreground visible
  useEffect(() => {
    const onOnline = () => setIsOnline(true);
    const onOffline = () => setIsOnline(false);
    window.addEventListener('online', onOnline);
    window.addEventListener('offline', onOffline);
    const tick = window.setInterval(() => {
      if (document.visibilityState === 'visible') {
        setNowMillis(Date.now());
      }
    }, 1000);
    return () => {
      window.removeEventListener('online', onOnline);
      window.removeEventListener('offline', onOffline);
      window.clearInterval(tick);
    };
  }, []);

  // Auth listener + redirect callback resolution
  useEffect(() => {
    getRedirectResult(auth).catch((err) => {
      if (err?.code && err.code !== 'auth/null-user') {
        setAuthError(err.message || (lang === 'en' ? 'Google sign-in failed.' : 'تعذر تسجيل الدخول بحساب Google.'));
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
      if (code === 'auth/popup-blocked' || code === 'auth/operation-not-supported-in-this-browser') {
        try {
          await signInWithRedirect(auth, googleProvider);
          return;
        } catch (redirErr: unknown) {
          setAuthError((redirErr as { message?: string })?.message || 'Google sign-in failed.');
        }
      } else if (code !== 'auth/popup-closed-by-user' && code !== 'auth/cancelled-popup-request') {
        setAuthError(
          code === 'auth/unauthorized-domain'
            ? lang === 'en'
              ? 'This domain is not authorized in Firebase Auth.'
              : 'هذا الدومين غير مضاف في Authorized Domains بـ Firebase.'
            : (err as { message?: string })?.message ||
                (lang === 'en' ? 'Google sign-in failed. Please try again.' : 'تعذر تسجيل الدخول بحساب Google، يرجى المحاولة مجدداً.')
        );
      }
    } finally {
      setAuthBusy(false);
    }
  }, [lang]);

  const signOutUser = useCallback(async () => {
    await signOut(auth);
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
            memberEmail || 'none@invalid.local'
          )
        : observeBookings(
            workspaceOwnerId,
            (list) => {
              setBookings(perms.canSeeBookingMoney ? list : list.map(stripBookingMoney));
              setBookingsLoaded(true);
              markSettled();
            },
            (err) => {
              markSettled();
              showToast(err.message, 'error');
            }
          ),
      observeConnectedDevices(workspaceOwnerId, setConnectedDevices),
      observeWorkspaceSyncState(workspaceOwnerId, setSyncState),
    ];
    if (perms.canUseFollowUps) unsubs.push(observeFollowUps(workspaceOwnerId, setFollowUps));
    else setFollowUps([]);
    if (perms.canSeeBookingMoney) {
      unsubs.push(observePackages(workspaceOwnerId, setPackages));
      unsubs.push(
        observeStudioProfile(workspaceOwnerId, (p) => {
          setProfile(p);
          markSettled();
        })
      );
    } else {
      // The studio settings doc holds the Sheets secret and team link token: photographers cannot read it.
      setPackages([]);
      setProfile(defaultStudioProfile(workspaceOwnerId));
    }
    if (perms.canSeeProfitAndExpenses) unsubs.push(observeExpenses(workspaceOwnerId, setExpenses));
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
  const crewSyncBlocked = useRef(false);
  const crewSyncRunning = useRef(false);
  useEffect(() => {
    if (!permissions.canCreateAndEditBookings || !workspaceOwnerId || !bookingsLoaded || !assignmentsLoaded) return;
    if (crewSyncBlocked.current) return;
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
        if (String((err as { code?: string })?.code ?? '').endsWith('permission-denied')) {
          crewSyncBlocked.current = true; // rules without assignments still live
        } else {
          for (const op of ops) {
            try {
              await applyCrewAssignmentOps(workspaceOwnerId, [op]);
            } catch {
              // one stale copy; the next change retries it
            }
          }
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

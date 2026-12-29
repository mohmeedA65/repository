import { X } from 'lucide-react';
import { useEffect, useMemo, useState } from 'react';
import { AuthScreen } from './components/AuthScreen';
import { BookingDetailModal } from './components/BookingDetailModal';
import { BookingEditorModal } from './components/BookingEditorModal';
import { BookingsTab, type BookingFilter } from './components/BookingsTab';
import { BottomTabBar, type StudioTabId } from './components/BottomTabBar';
import { FollowUpsTab } from './components/FollowUpsTab';
import { HomeTab } from './components/HomeTab';
import { ManagementTab } from './components/ManagementTab';
import { PhotographerAccount, PhotographerCalendar, PhotographerHome } from './components/PhotographerApp';
import { ConfirmProvider } from './components/ui';
import { useOrderSources } from './hooks/useOrderSources';
import { useStudioStore } from './hooks/useStudioStore';
import {
  createBooking,
  deleteBooking,
  deleteExpense,
  deleteFollowUp,
  deletePackage,
  grantStudioMemberAccess,
  recordBookingPayment,
  removeConnectedDevice,
  revokeStudioMemberAccess,
  saveAdRecords,
  saveExpense,
  saveFollowUp,
  savePackage,
  saveStudioProfile,
  toggleFollowUpDone,
  toggleVenueCheckInOut,
  setCrewAssignmentFeePaid,
  receiveCrewCash,
  CashAmountChangedError,
  recordMyClientCollection,
  setStudioMemberActive,
  updateMyCrewAssignmentStatus,
  changeBookingStatus,
  saveEditedBooking,
  setCrewFee,
  updateBookingDelivery,
  updateStudioMemberRole,
} from './lib/repository';
import { campaignNames, costsToRestore, type AdRecord } from './lib/adRecords';
import { PermissionsContext } from './lib/roles';
import { assignmentId, assignmentToMemberBooking } from './lib/crew';
import { shareOrDownloadReceiptPng } from './lib/receiptCanvas';
import { applyDocumentTheme, loadSavedPreferences, savePreferences } from './lib/theme';
import type { AppLanguage, AppThemeMode, AppThemeStyle, Booking, BookingStatus } from './types/studio';

export function App() {
  const initialPrefs = useMemo(() => loadSavedPreferences(), []);
  const [themeStyle, setThemeStyle] = useState<AppThemeStyle>(initialPrefs.style);
  const [themeMode, setThemeMode] = useState<AppThemeMode>(initialPrefs.mode);
  const [lang, setLang] = useState<AppLanguage>(initialPrefs.lang);
  const [activeTab, setActiveTab] = useState<StudioTabId>('HOME');
  const [bookingFilter, setBookingFilter] = useState<BookingFilter>('UPCOMING');
  const [selectedBookingId, setSelectedBookingId] = useState<string | null>(null);
  const [editingBooking, setEditingBooking] = useState<Booking | null | undefined>(undefined);

  useEffect(() => {
    applyDocumentTheme(themeStyle, themeMode, lang);
    savePreferences(themeStyle, themeMode, lang);
  }, [themeStyle, themeMode, lang]);

  useEffect(() => {
    if (themeMode !== 'SYSTEM' || !window.matchMedia) return;
    const mq = window.matchMedia('(prefers-color-scheme: dark)');
    const handler = () => applyDocumentTheme(themeStyle, themeMode, lang);
    mq.addEventListener('change', handler);
    return () => mq.removeEventListener('change', handler);
  }, [themeStyle, themeMode, lang]);

  const store = useStudioStore(lang);
  const sources = useOrderSources(store.workspaceOwnerId, store.permissions.canCreateAndEditBookings);
  const saveAds = (records: AdRecord[]) => saveAdRecords(store.workspaceOwnerId, records, new Set(store.expenses.map((e) => e.id)));
  const selectedBooking = useMemo(
    () => (selectedBookingId ? store.bookings.find((b) => b.id === selectedBookingId) ?? null : null),
    [store.bookings, selectedBookingId]
  );

  const openFollowUpsCount = useMemo(
    () => store.followUps.filter((t) => !t.done).length,
    [store.followUps]
  );

  const selectTab = (tab: StudioTabId) => {
    setBookingFilter('UPCOMING');
    setActiveTab(tab);
    window.scrollTo(0, 0);
  };

  const toggleLanguage = () => setLang((prev) => (prev === 'ar' ? 'en' : 'ar'));

  if (!store.authReady) {
    return (
      <div className="app-shell" style={{ display: 'flex', alignItems: 'center', justifyContent: 'center', minHeight: '100dvh' }}>
        <div style={{ textAlign: 'center' }}>
          <div className="wordmark" style={{ color: 'var(--accent-ink)', fontSize: 19, fontWeight: 700 }}>
            FAROUK STUDIO
          </div>
          <div className="muted-text" style={{ marginTop: 6 }}>
            {lang === 'en' ? 'Connecting to studio cloud...' : 'جاري الاتصال بسيرفر الاستوديو...'}
          </div>
        </div>
      </div>
    );
  }

  if (!store.user) {
    return (
      <AuthScreen
        lang={lang}
        onToggleLang={toggleLanguage}
        busy={store.authBusy}
        error={store.authError}
        onSignIn={() => void store.signInWithGoogle()}
      />
    );
  }

  if (store.suspendedAccess) {
    return (
      <div className="app-shell" style={{ display: 'flex', alignItems: 'center', justifyContent: 'center', minHeight: '100dvh', padding: 24 }}>
        <div className="card" data-testid="suspended-screen" style={{ textAlign: 'center', display: 'flex', flexDirection: 'column', gap: 10 }}>
          <strong style={{ fontSize: 18 }}>{lang === 'en' ? 'Your account is suspended' : 'حسابك موقوف مؤقتًا'}</strong>
          <div className="muted-text">
            {lang === 'en'
              ? `${store.suspendedAccess.studioName} paused your access. Contact ${store.suspendedAccess.ownerEmail || 'the studio owner'}.`
              : `${store.suspendedAccess.studioName} وقّف حسابك. كلّم ${store.suspendedAccess.ownerEmail || 'صاحب الاستوديو'}.`}
          </div>
          <button type="button" className="btn btn-outline" onClick={() => void store.signOutUser()}>
            {lang === 'en' ? 'Sign out' : 'تسجيل الخروج'}
          </button>
        </div>
      </div>
    );
  }

  // Only the studio's own account gets the admin app; anyone else who signs in is a photographer.
  const notLinked = !store.isSharedWorkspace && store.ownership !== 'OWNER';
  if (notLinked && (store.ownership === 'CHECKING' || !store.sharedAccessLoaded)) {
    return (
      <div className="app-shell" style={{ display: 'flex', alignItems: 'center', justifyContent: 'center', minHeight: '100dvh' }}>
        <div className="muted-text">{lang === 'en' ? 'Loading...' : 'جاري التحميل...'}</div>
      </div>
    );
  }
  const photographerApp = notLinked || store.permissions.seesOnlyAssignedBookings;
  const photographerName =
    (!notLinked && store.crewAssignments[0]?.memberName) ||
    store.user.displayName ||
    (store.user.email ?? '').split('@')[0] ||
    (lang === 'en' ? 'Photographer' : 'مصور');
  const photographerStudio = notLinked ? (lang === 'en' ? 'Farouk Studio' : 'استوديو فاروق') : store.effectiveStudioName;

  return (
    <PermissionsContext.Provider value={store.permissions}>
    <ConfirmProvider lang={lang}>
    <div className="app-shell">
      {store.toast && (
        <div className="toast-banner" role="status" data-tone={store.toast.tone}>
          <span>{store.toast.message}</span>
          <button
            type="button"
            onClick={store.dismissToast}
            aria-label={lang === 'en' ? 'Dismiss' : 'إخفاء'}
            style={{ background: 'transparent', border: 'none', color: '#fff', cursor: 'pointer', padding: 2 }}
          >
            <X size={16} />
          </button>
        </div>
      )}

      <header className="top-header">
        <div className="brand-row">
          <div className="brand-avatar">
            <img src="./icons/icon-192.png" alt="Farouk Studio" />
          </div>
          <div className="brand-name">{store.effectiveStudioName}</div>
        </div>
        {!store.isOnline ? (
          <span className="pill pill-amber">{lang === 'en' ? 'No internet' : 'مفيش إنترنت'}</span>
        ) : store.dataLoading ? (
          <span className="pill pill-muted">{lang === 'en' ? 'Loading' : 'بيحمّل'}</span>
        ) : null}
      </header>

      {store.pendingWorkspaceInvite && (
        <div className="screen-body" style={{ paddingBottom: 0 }}>
          <div className="card" style={{ borderColor: 'var(--accent)', background: 'var(--accent-soft)', color: 'var(--on-accent-soft)' }}>
            <div style={{ fontWeight: 800, fontSize: 15 }}>
              {lang === 'en' ? 'Shared Studio Invitation' : 'دعوة للانضمام إلى استوديو مشترك'}
            </div>
            <div style={{ fontSize: 13, marginTop: 4, marginBottom: 10 }}>
              {lang === 'en'
                ? `${store.pendingWorkspaceInvite.ownerEmail || 'Owner'} invited you to join "${store.pendingWorkspaceInvite.studioName}".`
                : `دعاك ${store.pendingWorkspaceInvite.ownerEmail || 'صاحب الاستوديو'} للانضمام إلى "${store.pendingWorkspaceInvite.studioName}".`}
            </div>
            <div className="row-wrap">
              <button type="button" className="btn btn-sm btn-primary" onClick={() => void store.acceptInvite()}>
                {lang === 'en' ? 'Accept & Join' : 'قبول والانضمام'}
              </button>
              <button type="button" className="btn btn-sm btn-outline" onClick={() => void store.declineOrLeaveShared()}>
                {lang === 'en' ? 'Decline' : 'رفض'}
              </button>
            </div>
          </div>
        </div>
      )}

      {activeTab === 'HOME' && photographerApp && (
        <PhotographerHome
          displayName={photographerName}
          studioName={photographerStudio}
          assignments={notLinked ? [] : store.crewAssignments}
          currency={store.profile.currency || 'ج.م'}
          nowMillis={store.nowMillis}
          lang={lang}
          notLinked={notLinked ? { email: store.user.email ?? '' } : null}
          onOpenOrder={(id) => setSelectedBookingId(id)}
          onMark={async (a, status) => {
            await updateMyCrewAssignmentStatus(store.workspaceOwnerId, a.id, status);
            store.showToast(
              status === 'DONE'
                ? lang === 'en' ? 'Marked as done ✓' : 'تم: خلصت التصوير ✓'
                : lang === 'en' ? 'Marked as received ✓' : 'تم: استلمت الأوردر ✓'
            );
          }}
          onRecordCollection={async (a, amount) => {
            await recordMyClientCollection(store.workspaceOwnerId, a.id, amount);
          }}
          onShareReceipt={async (a) => {
            try {
              const outcome = await shareOrDownloadReceiptPng(
                assignmentToMemberBooking(a),
                { ...store.profile, studioName: photographerStudio },
                lang
              );
              if (outcome === 'downloaded') store.showToast(lang === 'en' ? 'Receipt saved ✓' : 'اتحفظت صورة الإيصال ✓');
            } catch (err) {
              if ((err as { name?: string })?.name !== 'AbortError') {
                store.showToast(lang === 'en' ? 'Could not make the receipt' : 'تعذر تجهيز الإيصال', 'error');
              }
            }
          }}
          onToast={store.showToast}
        />
      )}

      {activeTab === 'BOOKINGS' && photographerApp && (
        <PhotographerCalendar
          assignments={notLinked ? [] : store.crewAssignments}
          nowMillis={store.nowMillis}
          lang={lang}
          onOpenOrder={(id) => setSelectedBookingId(id)}
        />
      )}

      {activeTab === 'MANAGEMENT' && photographerApp && (
        <PhotographerAccount
          displayName={photographerName}
          email={store.user.email ?? ''}
          studioName={photographerStudio}
          lang={lang}
          themeMode={themeMode}
          onToggleLang={toggleLanguage}
          onChangeThemeMode={setThemeMode}
          onSignOut={() => void store.signOutUser()}
        />
      )}

      {activeTab === 'HOME' && !photographerApp && (
        <HomeTab
          bookings={store.bookings}
          profile={store.profile}
          localDeviceId={store.localDeviceId}
          nowMillis={store.nowMillis}
          lang={lang}
          onCreateBooking={() => setEditingBooking(null)}
          onOpenBooking={(b) => setSelectedBookingId(b.id)}
          members={store.studioMembers}
          onOpenList={(filter) => {
            selectTab('BOOKINGS');
            setBookingFilter(filter);
          }}
          onToggleCheckIn={async (b) => {
            const checkedIn = await toggleVenueCheckInOut({
              ownerUid: store.workspaceOwnerId,
              bookingId: b.id,
              deviceId: store.localDeviceId,
              memberName: store.memberName,
              canChangeStatus: store.permissions.canCreateAndEditBookings,
              memberAssignmentId: store.permissions.seesOnlyAssignedBookings
                ? assignmentId(b.id, store.user?.email ?? '')
                : undefined,
            });
            store.showToast(
              checkedIn
                ? lang === 'en'
                  ? 'Checked in at venue — timer started ✓'
                  : 'تم تسجيل الوصول وبدء العداد اللحظي ✓'
                : lang === 'en'
                  ? 'Checked out from venue ✓'
                  : 'تم تسجيل الانصراف وحفظ المدة ✓'
            );
          }}
        />
      )}

      {activeTab === 'BOOKINGS' && !photographerApp && (
        <BookingsTab
          bookings={store.bookings}
          profile={store.profile}
          nowMillis={store.nowMillis}
          lang={lang}
          initialFilter={bookingFilter}
          onOpenBooking={(b) => setSelectedBookingId(b.id)}
        />
      )}

      {activeTab === 'FOLLOW_UPS' && !photographerApp && store.permissions.canUseFollowUps && (
        <FollowUpsTab
          tasks={store.followUps}
          nowMillis={store.nowMillis}
          lang={lang}
          onToggleDone={async (id, done) => {
            await toggleFollowUpDone(store.workspaceOwnerId, id, done);
          }}
          onSaveTask={async (task) => {
            await saveFollowUp(store.workspaceOwnerId, task);
            store.showToast(lang === 'en' ? 'Follow-up saved ✓' : 'تم حفظ مهمة المتابعة ✓');
          }}
          onDeleteTask={async (id) => {
            await deleteFollowUp(store.workspaceOwnerId, id);
            store.showToast(lang === 'en' ? 'Task deleted' : 'تم حذف المهمة');
          }}
          onToast={store.showToast}
        />
      )}

      {activeTab === 'MANAGEMENT' && !photographerApp && (
        <ManagementTab
          userEmail={store.user.email ?? ''}
          isSharedWorkspace={store.isSharedWorkspace}
          sharedOwnerEmail={store.sharedAccess?.ownerEmail ?? ''}
          effectiveStudioName={store.effectiveStudioName}
          bookings={store.bookings}
          packages={store.packages}
          expenses={store.expenses}
          crewAssignments={store.crewAssignments}
          onOpenBooking={(id) => setSelectedBookingId(id)}
          profile={store.profile}
          studioMembers={store.studioMembers}
          connectedDevices={store.connectedDevices}
          localDeviceId={store.localDeviceId}
          localDeviceName={store.localDeviceName}
          memberName={store.memberName}
          nowMillis={store.nowMillis}
          themeStyle={themeStyle}
          themeMode={themeMode}
          lang={lang}
          onChangeMemberName={store.updateMemberName}
          onPingDevices={store.pingPresence}
          onRemoveDevice={async (devId) => {
            await removeConnectedDevice(store.workspaceOwnerId, devId);
            store.showToast(lang === 'en' ? 'Device removed' : 'تمت إزالة الجهاز');
          }}
          onSaveExpense={async (exp) => {
            await saveExpense(store.workspaceOwnerId, exp);
            store.showToast(lang === 'en' ? 'Expense saved ✓' : 'تم تسجيل المصروف ✓');
          }}
          onDeleteExpense={async (id) => {
            await deleteExpense(store.workspaceOwnerId, id);
            store.showToast(lang === 'en' ? 'Expense deleted' : 'تم حذف المصروف');
            // The ads it stood for may also be in a campaigns report: from now on that report's cost counts.
            const counted = costsToRestore(store.expenses.filter((e) => e.id !== id));
            if (counted.length > 0) await saveAds(counted);
          }}
          sources={sources}
          onSaveAds={saveAds}
          onDeleteAds={async (ids) => {
            await Promise.all(ids.map((id) => deleteExpense(store.workspaceOwnerId, id)));
            store.showToast(lang === 'en' ? 'Reports deleted' : 'اتمسحت التقارير');
          }}
          onSavePackage={async (pkg) => {
            await savePackage(store.workspaceOwnerId, pkg);
            store.showToast(lang === 'en' ? 'Package saved ✓' : 'تم حفظ الباقة ✓');
          }}
          onDeletePackage={async (id) => {
            await deletePackage(store.workspaceOwnerId, id);
            store.showToast(lang === 'en' ? 'Package deleted' : 'تم حذف الباقة');
          }}
          onGrantMember={async (email, label) => {
            try {
              const role = await grantStudioMemberAccess(email, label, store.effectiveStudioName);
              store.showToast(
                role === 'PHOTOGRAPHER'
                  ? lang === 'en'
                    ? 'Added as a photographer ✓ You can change the role below.'
                    : 'اتضاف كمصور ✓ تقدر تغيّر دوره من تحت.'
                  : lang === 'en'
                    ? 'Member added ✓'
                    : 'تمت إضافة العضو وصلاحيته الفورية ✓'
              );
            } catch (err: unknown) {
              store.showToast((lang === 'en' ? 'Could not save. Check the internet and try again.' : 'ماتحفظش. اتأكد من الإنترنت وجرّب تاني.'), 'error');
            }
          }}
          onChangeMemberRole={
            store.permissions.canManageTeam
              ? async (email, role) => {
                  try {
                    await updateStudioMemberRole(email, role);
                    store.showToast(lang === 'en' ? 'Role updated ✓' : 'تم تغيير الدور ✓');
                  } catch (err: unknown) {
                    const code = (err as { code?: string })?.code;
                    store.showToast(
                      code === 'permission-denied'
                        ? lang === 'en'
                          ? 'Roles need the new Firebase rules to be published first.'
                          : 'الأدوار محتاجة قواعد Firebase الجديدة تتنشر الأول.'
                        : (lang === 'en' ? 'Could not save. Check the internet and try again.' : 'ماتحفظش. اتأكد من الإنترنت وجرّب تاني.'),
                      'error'
                    );
                  }
                }
              : undefined
          }
          onSetMemberActive={
            store.permissions.canManageTeam
              ? async (email, active) => {
                  await setStudioMemberActive(email, active);
                  store.showToast(
                    active
                      ? lang === 'en' ? 'Member is active again ✓' : 'رجّعنا حساب العضو ✓'
                      : lang === 'en' ? 'Member suspended ✓' : 'اتوقف حساب العضو ✓ مش هيقدر يشوف أي حاجة لحد ما ترجّعه'
                  );
                }
              : undefined
          }
          onRevokeMember={async (email) => {
            await revokeStudioMemberAccess(email);
            store.showToast(lang === 'en' ? 'Member revoked' : 'تم إلغاء صلاحية العضو');
          }}
          onLeaveSharedWorkspace={store.declineOrLeaveShared}
          onSaveProfile={async (nextProfile) => {
            await saveStudioProfile(store.workspaceOwnerId, store.profile, nextProfile);
            store.showToast(lang === 'en' ? 'Studio settings saved ✓' : 'تم حفظ إعدادات الاستوديو ✓');
          }}
          onChangeThemeStyle={setThemeStyle}
          onChangeThemeMode={setThemeMode}
          onToggleLanguage={toggleLanguage}
          onSignOut={store.signOutUser}
          onToast={store.showToast}
        />
      )}

      <BottomTabBar
        activeTab={activeTab}
        onSelectTab={selectTab}
        openFollowUpsCount={openFollowUpsCount}
        lang={lang}
        photographer={photographerApp}
        onCreate={!photographerApp && store.permissions.canCreateAndEditBookings ? () => setEditingBooking(null) : undefined}
      />

      {selectedBooking && !notLinked && (
        <BookingDetailModal
          booking={selectedBooking}
          profile={store.profile}
          localDeviceId={store.localDeviceId}
          nowMillis={store.nowMillis}
          lang={lang}
          onClose={() => setSelectedBookingId(null)}
          onEdit={(b) => {
            setSelectedBookingId(null);
            setEditingBooking(b);
          }}
          onDelete={async (id) => {
            const target = store.bookings.find((x) => x.id === id);
            if (!target) return;
            const tasks = store.followUps.filter((f) => f.bookingId === id).map((f) => f.id);
            await deleteBooking(store.workspaceOwnerId, target, tasks, store.profile);
            if (sources.list.some((s) => s.bookingId === id)) sources.set(id, '');
            setSelectedBookingId(null);
            store.showToast(lang === 'en' ? 'Booking deleted' : 'تم حذف الحجز');
          }}
          onRecordPayment={async (id, amt, method, note, atMillis, paymentId) => {
            await recordBookingPayment({
              ownerUid: store.workspaceOwnerId,
              bookingId: id,
              addedAmount: amt,
              paymentMethod: method,
              note,
              atMillis,
              paymentId,
            });
            store.showToast(lang === 'en' ? 'Payment recorded ✓' : 'تم تسجيل الدفعة بنجاح ✓');
          }}
          onChangeStatus={async (b, nextStatus: BookingStatus) => {
            await changeBookingStatus(store.workspaceOwnerId, b.id, nextStatus);
            store.showToast(lang === 'en' ? 'Status updated ✓' : 'تم تحديث حالة الحجز ✓');
          }}
          onToggleCheckIn={async (b) => {
            const checkedIn = await toggleVenueCheckInOut({
              ownerUid: store.workspaceOwnerId,
              bookingId: b.id,
              deviceId: store.localDeviceId,
              memberName: store.memberName,
              canChangeStatus: store.permissions.canCreateAndEditBookings,
              memberAssignmentId: store.permissions.seesOnlyAssignedBookings
                ? assignmentId(b.id, store.user?.email ?? '')
                : undefined,
            });
            store.showToast(
              checkedIn
                ? lang === 'en'
                  ? 'Checked in at venue ✓'
                  : 'تم تسجيل الوصول للوكيشن ✓'
                : lang === 'en'
                  ? 'Checked out from venue ✓'
                  : 'تم تسجيل الانصراف من اللوكيشن ✓'
            );
          }}
          onSaveDelivery={async (b, stage, galleryLink) => {
            await updateBookingDelivery(store.workspaceOwnerId, b.id, stage, galleryLink);
            store.showToast(lang === 'en' ? 'Delivery updated ✓' : 'اتحدّثت حالة التسليم ✓');
          }}
          onToast={store.showToast}
          myAssignment={
            store.permissions.seesOnlyAssignedBookings
              ? store.crewAssignments.find((a) => a.bookingId === selectedBooking.id) ?? null
              : null
          }
          onMarkMyAssignment={async (status) => {
            const mine = store.crewAssignments.find((a) => a.bookingId === selectedBooking.id);
            if (!mine) return;
            await updateMyCrewAssignmentStatus(store.workspaceOwnerId, mine.id, status);
            store.showToast(
              status === 'DONE'
                ? lang === 'en' ? 'Marked as done ✓' : 'تم: خلصت التصوير ✓'
                : lang === 'en' ? 'Marked as received ✓' : 'تم: استلمت الأوردر ✓'
            );
          }}
          crewAssignments={
            store.permissions.canCreateAndEditBookings
              ? store.crewAssignments.filter((a) => a.bookingId === selectedBooking.id)
              : []
          }
          onReceiveCrewCash={async (a) => {
            try {
              const amount = await receiveCrewCash({
                ownerUid: store.workspaceOwnerId,
                assignmentId: a.id,
                bookingId: a.bookingId,
                expectedAmount: a.collectedAmount,
                note: (who) => (lang === 'en' ? `Collected by ${who}` : `حصّلها ${who} من العميل`),
              });
              store.showToast(
                amount > 0
                  ? lang === 'en' ? 'Cash received and added to the order ✓' : 'اتسجل إنك استلمت الفلوس واتخصمت من المتبقي ✓'
                  : lang === 'en' ? 'This was already recorded' : 'الفلوس دي اتسجلت قبل كده'
              );
            } catch (err) {
              store.showToast(
                err instanceof CashAmountChangedError
                  ? lang === 'en'
                    ? 'The photographer just changed the amount. Check it and tap again.'
                    : 'المصور لسه مغيّر المبلغ. راجعه ودوس تاني.'
                  : lang === 'en' ? 'Could not record the cash' : 'تعذر تسجيل استلام الفلوس',
                'error'
              );
            }
          }}
          onSetCrewFee={async (a, fee) => {
            const b = store.bookings.find((x) => x.id === a.bookingId);
            if (!b) return;
            try {
              await setCrewFee(store.workspaceOwnerId, b, a.memberEmail, fee);
              store.showToast(lang === 'en' ? 'Fee saved ✓' : 'اتحفظ الأجر ✓');
            } catch {
              store.showToast(lang === 'en' ? 'Could not save the fee' : 'تعذر حفظ الأجر', 'error');
              throw new Error('fee');
            }
          }}
          onSetCrewFeePaid={async (id, paid) => {
            await setCrewAssignmentFeePaid(store.workspaceOwnerId, id, paid);
            store.showToast(
              paid
                ? lang === 'en' ? 'Member fee marked paid ✓' : 'اتسجل إن أجر العضو اتدفع ✓'
                : lang === 'en' ? 'Payment mark removed' : 'اتلغى تسجيل الدفع'
            );
          }}
        />
      )}

      {editingBooking !== undefined && store.permissions.canCreateAndEditBookings && (
        <BookingEditorModal
          initialBooking={editingBooking}
          existingBookings={store.bookings}
          packages={store.packages}
          profile={store.profile}
          teamMembers={store.studioMembers}
          source={sources.list.find((s) => s.bookingId === editingBooking?.id)}
          campaigns={campaignNames(store.expenses)}
          lang={lang}
          onClose={() => setEditingBooking(undefined)}
          onSave={async (draft, existing, source) => {
            let id = existing?.id ?? '';
            if (existing) {
              await saveEditedBooking(store.workspaceOwnerId, existing, { ...existing, ...draft });
              store.showToast(lang === 'en' ? 'Booking updated ✓' : 'تم تحديث الحجز بنجاح ✓');
            } else {
              id = await createBooking(store.workspaceOwnerId, draft);
              store.showToast(lang === 'en' ? 'Booking created ✓' : 'تم إنشاء الحجز والإيصال ✓');
            }
            const before = sources.list.find((s) => s.bookingId === id);
            if ((before?.kind ?? '') !== source.kind || (before?.campaign ?? '') !== source.campaign) sources.set(id, source.kind, source.campaign);
            setEditingBooking(undefined);
          }}
          onToast={store.showToast}
        />
      )}
    </div>
    </ConfirmProvider>
    </PermissionsContext.Provider>
  );
}
export default App;

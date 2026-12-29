import { describe, expect, it } from 'vitest';
import type { Booking, ConnectedDevice } from '../../types/studio';
import {
  applyPaymentDelta,
  hasPayment,
  BOOKING_COMPLETED_ACTION2_KEYS,
  bookingSearchWords,
  buildConnectedDevicePayload,
  buildCreateBookingPayload,
  buildUpdateBookingPayload,
  calculateFinancials,
  CONNECTED_DEVICE_KEYS,
  containsArabicQuery,
  formatMoney,
  normalizeArabicSearch,
  normalizeToLatin,
  parsePaymentHistory,
  resolveTeamPresenceStatuses,
  serializePaymentHistory,
  splitBookingPhones,
  toWhatsAppDigits,
} from '../studioLogic';

function makeSampleBooking(overrides: Partial<Booking> = {}): Booking {
  return {
    id: 'bk_1',
    userId: 'owner_1',
    receiptNumber: 'FS-260001',
    clientName: 'أحمد فاروق',
    clientPhone: '01113162053',
    clientPhone2: '',
    occasionType: 'زفاف',
    packageName: 'سيشن كامل',
    sessionDateMillis: 1_800_000_000_000,
    hasExplicitTime: true,
    deliveryDate: '',
    location: 'فندق الماسة',
    totalAmount: 5000,
    depositAmount: 1500,
    extrasSummary: '',
    extrasTotal: 0,
    photographerName: 'محمد فاروق',
    printCost: 500,
    photographerFee: 1000,
    paymentMethod: 'CASH',
    status: 'CONFIRMED',
    reminderMinutesBefore: 1440,
    notes: '',
    followUpNote: '',
    followUpDone: false,
    pendingSync: false,
    syncedToSheet: false,
    deliveryStage: 'NOT_STARTED',
    galleryLink: '',
    paymentHistory: '',
    photographerPaid: false,
    venueLat: null,
    venueLng: null,
    venueRadiusMeters: 250,
    locationSessions: {},
    assignedEmails: [],
    crewFees: {},
    crewNote: '',
    createdAtMillis: 1_799_000_000_000,
    updatedAtMillis: 1_799_000_000_000,
    ...overrides,
  };
}

describe('Farouk Studio iOS PWA domain logic', () => {
  it('saves any occasion as written and finds the order by it', () => {
    const own = 'حنة + Henna night في البيت';
    const booking = makeSampleBooking({ occasionType: own });
    expect(buildCreateBookingPayload(booking, 'owner_1', 0).occasionType).toBe(own);
    expect(bookingSearchWords(booking)).toContain(normalizeArabicSearch('henna night في البيت'));
    expect(bookingSearchWords(booking)).toContain(normalizeArabicSearch('حنه'));
    expect(bookingSearchWords(booking)).not.toContain('فاروق حنه');
  });

  it('normalizes Arabic text, diacritics, and Indic digits for forgiving search', () => {
    expect(normalizeToLatin('٠١١١٣١٦٢٠٥٣')).toBe('01113162053');
    expect(normalizeArabicSearch('أَحْمَد إِبْرَاهِيم')).toBe('احمد ابراهيم');
    expect(normalizeArabicSearch('فاطمة الشامى')).toBe('فاطمه الشامي');

    expect(containsArabicQuery('إيصال رقم ١٢٣ - أحمد محمود', normalizeArabicSearch('رقم 123'))).toBe(true);
    expect(containsArabicQuery('إيصال رقم ١٢٣ - أحمد محمود', normalizeArabicSearch('احمد محمود'))).toBe(true);
    expect(containsArabicQuery('قاعة ليلة عمر', normalizeArabicSearch('قاعه'))).toBe(true);
  });

  it('cleans, splits multi-phone strings, and formats WhatsApp Egypt numbers', () => {
    const [p1, p2] = splitBookingPhones('٠١٠٠١٩٢٤٩٨٠ / 1033000431', '');
    expect(p1).toBe('01001924980');
    expect(p2).toBe('01033000431');
    expect(toWhatsAppDigits('01113162053')).toBe('201113162053');
    expect(toWhatsAppDigits('00201096783469')).toBe('201096783469');
  });

  it('serializes payment history and computes atomic delta with PENDING->CONFIRMED promotion', () => {
    const encoded = serializePaymentHistory([
      { amount: 1000, method: 'CASH', dateMillis: 100, note: 'عربون' },
      { amount: 500, method: 'INSTAPAY', dateMillis: 200, note: 'دفعة ثانية' },
    ]);
    const parsed = parsePaymentHistory(encoded);
    expect(parsed).toHaveLength(2);
    expect(parsed[1].method).toBe('INSTAPAY');

    const mut = applyPaymentDelta({
      currentDeposit: 0,
      totalAmount: 5000,
      currentStatus: 'PENDING',
      currentPaymentMethod: 'CASH',
      currentHistory: '',
      createdAtMillis: 100,
      sessionDateMillis: 200,
      addedAmount: 1500,
      paymentMethod: 'VODAFONE_CASH',
      nowMillis: 300,
    });
    expect(mut.newDepositAmount).toBe(1500);
    expect(mut.newStatus).toBe('CONFIRMED');
    expect(mut.effectiveMethod).toBe('VODAFONE_CASH');
    expect(parsePaymentHistory(mut.updatedHistory)).toHaveLength(1);
    expect(hasPayment(mut.updatedHistory, '', 300)).toBe(true);
    expect(hasPayment(mut.updatedHistory, '', 301)).toBe(false);
  });

  it('calculates financials, remaining balance, net profit, and payment status', () => {
    const fin = calculateFinancials(
      makeSampleBooking({
        totalAmount: 6500,
        depositAmount: 2500,
        extrasSummary: 'ألبوم إضافي:1000|فيديو ريلز:500',
        extrasTotal: 1500,
        printCost: 800,
        photographerFee: 1200,
      })
    );
    expect(fin.baseAmount).toBe(5000);
    expect(fin.extrasTotal).toBe(1500);
    expect(fin.remaining).toBe(4000);
    expect(fin.netProfit).toBe(4500);
    expect(fin.paymentStatus).toBe('DEPOSIT_PAID');
  });

  it('enforces 90s online threshold with server updatedAt immunity and sorts ON_SITE -> online -> offline', () => {
    const now = 1_800_000_100_000;
    const offlineDevice: ConnectedDevice = {
      id: 'dev_old',
      deviceId: 'dev_old',
      deviceName: 'Galaxy A55',
      memberName: 'حسن',
      userEmail: 'hassan@gmail.com',
      appVersionName: '2.0.51',
      appVersionCode: 61,
      lastSyncedAtMillis: now - 120_000,
      lastSeenAtMillis: now - 120_000,
      autoTrackingEnabled: true,
      updatedAtMillis: now - 120_000,
    };
    const skewedOnlineDevice: ConnectedDevice = {
      id: 'ios_skewed',
      deviceId: 'ios_skewed',
      deviceName: 'iPhone (Safari PWA)',
      memberName: 'محمد',
      userEmail: 'ba4aam2sr@gmail.com',
      appVersionName: 'iOS PWA 1.0',
      appVersionCode: 1,
      lastSyncedAtMillis: now - 600_000,
      lastSeenAtMillis: now - 600_000,
      autoTrackingEnabled: true,
      updatedAtMillis: now - 15_000,
    };
    const onSiteDevice: ConnectedDevice = {
      id: 'dev_onsite',
      deviceId: 'dev_onsite',
      deviceName: 'realme C55',
      memberName: 'كريم',
      userEmail: 'kareem@gmail.com',
      appVersionName: '2.0.51',
      appVersionCode: 61,
      lastSyncedAtMillis: now - 20_000,
      lastSeenAtMillis: now - 20_000,
      autoTrackingEnabled: true,
      updatedAtMillis: now - 20_000,
    };
    const onSiteBooking = makeSampleBooking({
      id: 'b_live',
      clientName: 'حجز شغال الآن',
      locationSessions: {
        dev_onsite: {
          deviceId: 'dev_onsite',
          memberName: 'كريم',
          checkInMillis: now - 500_000,
          checkOutMillis: 0,
          totalMinutes: 0,
          isOnSite: true,
          segmentStartMillis: now - 500_000,
          lastUpdatedMillis: now - 20_000,
        },
      },
    });

    const statuses = resolveTeamPresenceStatuses({
      connectedDevices: [offlineDevice, skewedOnlineDevice, onSiteDevice],
      bookings: [onSiteBooking],
      localDeviceId: 'ios_local',
      localMemberName: 'أحمد',
      localUserEmail: 'shuruhatnew1999@gmail.com',
      localDeviceModelName: 'iPhone (Safari PWA)',
      nowMillis: now,
      includeLocalFallback: true,
    });

    expect(statuses).toHaveLength(4);
    expect(statuses[0].deviceId).toBe('dev_onsite');
    expect(statuses[0].presenceState).toBe('ON_SITE_NOW');
    expect(statuses[1].isOnlineNow).toBe(true);
    expect(statuses[2].isOnlineNow).toBe(true);
    expect(statuses[3].deviceId).toBe('dev_old');
    expect(statuses[3].isOnlineNow).toBe(false);
  });

  it('produces firestore.rules-compliant payloads for bookings and connected devices', () => {
    const devPayload = buildConnectedDevicePayload({
      deviceId: 'ios_1234',
      deviceName: 'iPhone',
      memberName: 'أحمد',
      userEmail: 'ShuruhatNew1999@Gmail.com',
      appVersionName: 'iOS PWA 1.0',
      appVersionCode: 1,
      lastSyncedAtMillis: 1000,
      lastSeenAtMillis: 1000,
      updatedAtToken: 'TS',
    });
    expect(Object.keys(devPayload).sort()).toEqual([...CONNECTED_DEVICE_KEYS].sort());
    expect(devPayload.userEmail).toBe('shuruhatnew1999@gmail.com');

    const createPayload = buildCreateBookingPayload(makeSampleBooking(), 'owner_1', 'TS');
    expect(createPayload.userId).toBe('owner_1');
    expect(createPayload.createdAt).toBe('TS');
    expect(createPayload.updatedAt).toBe('TS');

    const completedAction2 = buildUpdateBookingPayload(
      'COMPLETED',
      makeSampleBooking({ status: 'COMPLETED', depositAmount: 5000 }),
      'TS'
    );
    for (const k of Object.keys(completedAction2)) {
      expect(BOOKING_COMPLETED_ACTION2_KEYS).toContain(k);
    }
    expect(completedAction2.status).toBeUndefined();

    const completedReopenAction3 = buildUpdateBookingPayload(
      'COMPLETED',
      makeSampleBooking({ status: 'IN_PROGRESS' }),
      'TS'
    );
    expect(Object.keys(completedReopenAction3).sort()).toEqual(
      ['pendingSync', 'status', 'syncedToSheet', 'updatedAt'].sort()
    );
  });

  it('shows half pounds as the Android app does', () => {
    expect(formatMoney(8000.5)).toBe('8,000.5 ج.م');
    expect(formatMoney(1234567)).toBe('1,234,567 ج.م');
    expect(formatMoney(-0.001)).toBe('0 ج.م');
    expect(formatMoney(NaN)).toBe('0 ج.م');
  });
});

describe('payments', () => {
  const pay = (history: string, id: string, at: number, amount = 10.5) =>
    applyPaymentDelta({
      currentDeposit: parsePaymentHistory(history).reduce((s, p) => s + p.amount, 0),
      totalAmount: 100_000, currentStatus: 'CONFIRMED', currentPaymentMethod: 'CASH', currentHistory: history,
      createdAtMillis: 1, sessionDateMillis: 2, addedAmount: amount, paymentMethod: 'CASH', nowMillis: at, paymentId: id,
      note: 'ملاحظة طويلة '.repeat(6),
    }).updatedHistory;

  it('tells two payments of the same moment apart by their id, and an old one by its moment', () => {
    const history = pay('', 'p_a', 5);
    expect(hasPayment(history, 'p_a', 5)).toBe(true);
    expect(hasPayment(history, 'p_b', 5)).toBe(false);
    expect(hasPayment('5|100|CASH|x', 'p_b', 5)).toBe(true);
  });

  it('still adds up after more payments than the order can list', () => {
    let history = '';
    for (let i = 1; i <= 90; i += 1) history = pay(history, `p_${i}`, i);
    const records = parsePaymentHistory(history);
    expect(records.reduce((s, p) => s + p.amount, 0)).toBeCloseTo(90 * 10.5);
    expect(records.length).toBeLessThanOrEqual(40);
    expect(history.length).toBeLessThanOrEqual(4000);
  });
});

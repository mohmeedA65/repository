import { describe, expect, it } from 'vitest';
import type { Booking, StudioExpense } from '../../types/studio';
import { buildCalendarFile } from '../calendarFile';
import { buildClientMessages, dayScheduleText, recommendedMessageId, relativeDayWord } from '../clientMessages';
import { financeReport } from '../finance';
import {
  buildEditedFieldsPayload,
  crewCost,
  findNextSession,
  parsePaymentHistory,
  pendingDeliveries,
  reconcilePaymentHistory,
  serializePaymentHistory,
} from '../studioLogic';

const at = (y: number, m: number, d: number, h = 12) => new Date(y, m - 1, d, h).getTime();

function booking(over: Partial<Booking> = {}): Booking {
  return {
    id: 'b1', userId: 'o', receiptNumber: 'FS-1', clientName: 'منى', clientPhone: '01000000001', clientPhone2: '',
    occasionType: 'زفاف', packageName: 'سيشن', sessionDateMillis: at(2026, 12, 23, 17), hasExplicitTime: true, deliveryDate: '',
    location: 'النيل', totalAmount: 5000, depositAmount: 1000, extrasSummary: '', extrasTotal: 0, photographerName: '',
    printCost: 500, photographerFee: 800, paymentMethod: 'CASH', status: 'CONFIRMED', reminderMinutesBefore: 1440, notes: '',
    followUpNote: '', followUpDone: false, pendingSync: false, syncedToSheet: false, deliveryStage: 'NOT_STARTED', galleryLink: '',
    paymentHistory: '', photographerPaid: false, venueLat: null, venueLng: null, venueRadiusMeters: 250, locationSessions: {},
    assignedEmails: [], crewFees: {}, crewNote: '', createdAt: 1, updatedAt: 1, ...over,
  } as Booking;
}

describe('money', () => {
  it('counts each member fee, or the single fee when none is set', () => {
    expect(crewCost(booking())).toBe(800);
    expect(crewCost(booking({ crewFees: { 'a@x.com': 700, 'b@x.com': 600 } }))).toBe(1300);
  });

  it('reports one month without cancelled orders', () => {
    const list = [
      booking({ crewFees: { 'a@x.com': 1000 } }),
      booking({ id: 'b2', sessionDateMillis: at(2026, 11, 3) }),
      booking({ id: 'b3', status: 'CANCELLED' }),
    ];
    const expenses = [{ id: 'e', title: 'x', amount: 300, category: 'OTHER', dateMillis: at(2026, 12, 1) }] as StudioExpense[];
    const dec = financeReport(list, expenses, { year: 2026, month: 11 });
    expect(dec).toMatchObject({ bookingsCount: 1, revenue: 5000, collected: 1000, crewCosts: 1000, expenses: 300, netProfit: 3200, collectedPercent: 20 });
    expect(financeReport(list, expenses, null).bookingsCount).toBe(2);
  });

  it('keeps the payment log equal to a typed-over paid amount', () => {
    const history = serializePaymentHistory([
      { amount: 1000, method: 'CASH', dateMillis: 1, note: 'عربون' },
      { amount: 500, method: 'CASH', dateMillis: 2, note: 'دفعة' },
    ]);
    const total = (newDeposit: number) =>
      parsePaymentHistory(reconcilePaymentHistory({ history, newDeposit, method: 'CASH', totalAmount: 5000, nowMillis: 9 })).reduce((s, r) => s + r.amount, 0);
    expect(total(2000)).toBe(2000);
    expect(total(1200)).toBe(1200);
    expect(total(900)).toBe(900);
    expect(total(0)).toBe(0);
  });

  it('sends only what the editor changed', () => {
    const before = booking();
    const fields = buildEditedFieldsPayload(before, { ...before, location: 'المعادي' }, 'now');
    expect(fields.location).toBe('المعادي');
    expect(fields).not.toHaveProperty('depositAmount');
    expect(fields).not.toHaveProperty('paymentHistory');
    expect(fields).not.toHaveProperty('status');
  });
});

describe('what is next', () => {
  it('keeps a shoot with no set hour until its day ends', () => {
    const b = booking({ sessionDateMillis: at(2026, 12, 22, 12), hasExplicitTime: false });
    expect(findNextSession([b], at(2026, 12, 22, 21))?.id).toBe('b1');
    expect(findNextSession([b], at(2026, 12, 23, 9))).toBeNull();
    expect(findNextSession([{ ...b, hasExplicitTime: true }], at(2026, 12, 22, 21))).toBeNull();
  });

  it('lists shot orders until they are delivered', () => {
    const now = at(2026, 12, 22);
    const shot = booking({ sessionDateMillis: at(2026, 12, 10), status: 'COMPLETED' });
    expect(pendingDeliveries([shot], now)).toHaveLength(1);
    expect(pendingDeliveries([{ ...shot, deliveryStage: 'DELIVERED' }, booking()], now)).toHaveLength(0);
    expect(pendingDeliveries([{ ...shot, sessionDateMillis: at(2026, 6, 1) }], now)).toHaveLength(0);
  });
});

describe('messages', () => {
  const profile = { studioName: 'استوديو فاروق', currency: 'ج.م' };
  const reminder = (sessionDateMillis: number, now: number) =>
    buildClientMessages(booking({ sessionDateMillis }), profile, 'ar', now).find((m) => m.id === 'reminder_24h')!.message;

  it('names the right day in the reminder', () => {
    const now = at(2026, 12, 22, 9);
    expect(relativeDayWord(at(2026, 12, 22, 20), now)).toBe('اليوم');
    expect(reminder(at(2026, 12, 23, 17), now)).toContain('غداً');
    expect(reminder(at(2026, 12, 22, 20), now)).not.toContain('غداً');
    expect(reminder(at(2026, 12, 30, 20), now)).not.toContain('غداً');
  });

  it('suggests the message that fits the order', () => {
    const now = at(2026, 12, 22);
    expect(recommendedMessageId(booking(), now)).toBe('reminder_24h');
    expect(recommendedMessageId(booking({ deliveryStage: 'READY' }), now)).toBe('gallery_ready');
    expect(recommendedMessageId(booking({ sessionDateMillis: at(2026, 12, 20) }), now)).toBe('remaining_balance');
  });

  it('sends the team a schedule without prices', () => {
    const text = dayScheduleText([booking({ assignedEmails: ['a@x.com'] })], at(2026, 12, 23), () => 'كريم');
    expect(text).toContain('منى');
    expect(text).toContain('كريم');
    expect(text).not.toMatch(/5,?000|ج\.م/);
    expect(dayScheduleText([booking()], at(2026, 12, 25), () => '')).toBe('');
  });
});

describe('calendar file', () => {
  it('writes a timed event, an all-day one, and short lines', () => {
    const timed = buildCalendarFile({ id: 'x', title: 'تصوير: منى, وأحمد', startMillis: Date.UTC(2026, 11, 23, 15), hasTime: true }, 0);
    expect(timed).toContain('DTSTART:20261223T150000Z');
    expect(timed).toContain('منى\\,');
    const allDay = buildCalendarFile({ id: 'x', title: 'ت'.repeat(120), startMillis: at(2026, 12, 23), hasTime: false }, 0);
    expect(allDay).toContain('DTEND;VALUE=DATE:20261224');
    for (const line of allDay.split('\r\n')) expect(new TextEncoder().encode(line).length).toBeLessThanOrEqual(75);
  });
});

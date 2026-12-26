import { describe, expect, it } from 'vitest';
import { assignmentId, assignmentToMemberBooking, memberEarnings, planCrewAssignments } from '../crew';
import { buildClientVcard, cleanContactPhones, contactDisplayName } from '../contacts';
import type { Booking, CrewAssignment } from '../../types/studio';

const owner = 'owner_uid';
const ahmed = 'ahmed@gmail.com';
const sara = 'sara@gmail.com';

function booking(overrides: Partial<Booking> = {}): Booking {
  return {
    id: 'b1',
    userId: owner,
    receiptNumber: 'FS-1',
    clientName: 'أحمد علي',
    clientPhone: '01001234567',
    clientPhone2: '',
    occasionType: 'زفاف',
    packageName: 'باقة ذهبية',
    sessionDateMillis: 1_800_000_000_000,
    hasExplicitTime: true,
    deliveryDate: '',
    location: 'قاعة الماسة',
    totalAmount: 20000,
    depositAmount: 5000,
    extrasSummary: '',
    extrasTotal: 0,
    photographerName: '',
    printCost: 0,
    photographerFee: 900,
    paymentMethod: 'CASH',
    status: 'CONFIRMED',
    reminderMinutesBefore: 1440,
    notes: 'سعر خاص للعميل',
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
    assignedEmails: [ahmed],
    crewFees: { [ahmed]: 1500 },
    crewNote: 'الزفة والكوشة',
    createdAtMillis: 0,
    updatedAtMillis: 0,
    ...overrides,
  };
}

function asCopy(fields: Record<string, unknown>, id: string): CrewAssignment {
  return {
    ...(fields as unknown as CrewAssignment),
    id,
    feePaid: false,
    status: 'ASSIGNED',
    acceptedAtMillis: 0,
    doneAtMillis: 0,
    locationSessions: {},
    collectedAmount: 0,
    collectedAtMillis: 0,
    cashHandedOver: false,
    createdAtMillis: 0,
    updatedAtMillis: 0,
  };
}

describe('crew assignments', () => {
  it('uses the same ids as the Android app', () => {
    // Same value is asserted in app/src/test/.../CrewAssignmentPlannerTest.kt
    expect(assignmentId('b1', 'Ahmed@Gmail.com')).toBe('b1__ahmed_gmail_com_0440ca27');
    expect(assignmentId('b1', 'a.b@x.com')).not.toBe(assignmentId('b1', 'a_b@x.com'));
  });

  it("creates one copy per member with their own fee and the order's money and notes, never other fees or payment history", () => {
    const ops = planCrewAssignments(owner, [booking({ assignedEmails: [ahmed, sara], crewFees: { [ahmed]: 1500, [sara]: 800 } })], [], {
      [ahmed]: 'أحمد',
    });
    expect(ops).toHaveLength(2);
    const created = ops.filter((o) => o.kind === 'create') as Array<{ kind: 'create'; id: string; fields: Record<string, unknown> }>;
    const byEmail: Record<string, Record<string, unknown>> = Object.fromEntries(created.map((o) => [o.fields.memberEmail, o.fields]));
    expect(byEmail[ahmed].fee).toBe(1500);
    expect(byEmail[sara].fee).toBe(800);
    expect(byEmail[ahmed].memberName).toBe('أحمد');
    for (const f of Object.values(byEmail)) {
      expect(f.orderTotal).toBe(20000);
      expect(f.orderPaid).toBe(5000);
      expect(f.clientNotes).toBe('سعر خاص للعميل');
      expect(f).not.toHaveProperty('crewFees');
      expect(f).not.toHaveProperty('paymentHistory');
      expect(f).not.toHaveProperty('status');
    }
  });

  it('gives what the client still owes to the first person on the order only', () => {
    const b = booking({ assignedEmails: [ahmed, sara], crewFees: { [ahmed]: 1500, [sara]: 800 } });
    const creates = planCrewAssignments(owner, [b], [], {}) as Array<{ kind: 'create'; id: string; fields: Record<string, unknown> }>;
    const byEmail = Object.fromEntries(creates.map((c) => [c.fields.memberEmail, c]));
    expect(byEmail[ahmed].fields.clientDue).toBe(15000);
    expect(byEmail[sara].fields.clientDue).toBe(0);
    const copy = asCopy(byEmail[ahmed].fields, byEmail[ahmed].id);
    const paidMore = planCrewAssignments(owner, [{ ...b, depositAmount: 14000 }], [copy], {});
    expect(paidMore.find((op) => op.id === copy.id)).toEqual({ kind: 'update', id: copy.id, changed: { clientDue: 6000, orderPaid: 14000 } });
  });

  it('writes nothing when unchanged, only the changed fields otherwise, and deletes safely', () => {
    const b = booking();
    const [create] = planCrewAssignments(owner, [b], [], {}) as Array<{ kind: 'create'; id: string; fields: Record<string, unknown> }>;
    const copy = asCopy(create.fields, create.id);
    expect(planCrewAssignments(owner, [b], [copy], {})).toEqual([]);
    const moved = planCrewAssignments(owner, [booking({ sessionDateMillis: b.sessionDateMillis + 86_400_000, crewFees: { [ahmed]: 2000 } })], [copy], {});
    expect(moved).toEqual([{ kind: 'update', id: copy.id, changed: { sessionDateMillis: b.sessionDateMillis + 86_400_000, fee: 2000 } }]);
    expect(planCrewAssignments(owner, [booking({ assignedEmails: [] })], [copy], {})).toEqual([{ kind: 'delete', id: copy.id }]);
    expect(planCrewAssignments(owner, [], [copy], {})).toEqual([{ kind: 'deleteIfBookingGone', id: copy.id, bookingId: 'b1' }]);
  });

  it("turns a copy into a booking with the order's money and sums a member’s earnings", () => {
    const [create] = planCrewAssignments(owner, [booking()], [], {}) as Array<{ kind: 'create'; id: string; fields: Record<string, unknown> }>;
    const copy = { ...asCopy(create.fields, create.id), status: 'DONE' as const, feePaid: true };
    const asBooking = assignmentToMemberBooking(copy);
    expect(asBooking.totalAmount).toBe(20000);
    expect(asBooking.depositAmount).toBe(5000);
    expect(asBooking.status).toBe('COMPLETED');
    expect(asBooking.notes).toBe('سعر خاص للعميل');
    expect(asBooking.crewNote).toBe('الزفة والكوشة');
    const pending = { ...copy, id: 'x', fee: 700, feePaid: false, status: 'ASSIGNED' as const };
    expect(memberEarnings([copy, pending])).toEqual({ unpaid: 700, paid: 1500, newCount: 1 });
  });
});

describe('save to contacts', () => {
  it('names the contact with the client and shoot date only', () => {
    const date = new Date(2027, 9, 20, 18, 0).getTime();
    expect(contactDisplayName('  أحمد   علي ', date)).toBe('أحمد علي - 20/10/2027');
    expect(contactDisplayName('أحمد علي', 0)).toBe('أحمد علي');
    const card = buildClientVcard({ clientName: 'أحمد علي', sessionDateMillis: date, phone1: '٠١٠٠١٢٣٤٥٦٧', occasion: 'زفاف' });
    expect(card.vcard).toContain('FN:أحمد علي - 20/10/2027');
    expect(card.vcard).toContain('TEL;TYPE=CELL:01001234567');
    expect(card.vcard).not.toMatch(/ج\.م|EGP/);
  });

  it('cleans and dedupes phone numbers', () => {
    expect(cleanContactPhones('010 0123 4567', '01001234567')).toEqual(['01001234567']);
    expect(cleanContactPhones('12', '')).toEqual([]);
  });
});

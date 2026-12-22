import { createContext, useContext } from 'react';
import type { MemberRole, StudioRole } from '../types/studio';

/**
 * What each role may see and do. Mirrors StudioRoles.kt on Android; the Firestore rules
 * enforce the same split, this only keeps the screens in step with them.
 */
export interface StudioPermissions {
  role: StudioRole;
  /** Booking prices, deposits, remaining balances, payments and receipts. */
  canSeeBookingMoney: boolean;
  /** Expenses, net profit, analytics and photographer payouts. */
  canSeeProfitAndExpenses: boolean;
  canCreateAndEditBookings: boolean;
  canDeleteBookings: boolean;
  canUseFollowUps: boolean;
  canSeeClientsDirectory: boolean;
  canEditStudioSettings: boolean;
  canManageTeam: boolean;
  /** Photographers only receive the bookings they are assigned to. */
  seesOnlyAssignedBookings: boolean;
}

export const ASSIGNABLE_ROLES: MemberRole[] = ['FULL_ACCESS', 'MANAGER', 'PHOTOGRAPHER'];

/** Members who joined before roles existed have no role, or FULL_ACCESS: keep them as they were. */
export function roleFromStored(raw: unknown): MemberRole {
  const clean = String(raw ?? '').trim().toUpperCase();
  if (clean === 'MANAGER') return 'MANAGER';
  if (clean === 'PHOTOGRAPHER') return 'PHOTOGRAPHER';
  return 'FULL_ACCESS';
}

export function permissionsFor(role: StudioRole): StudioPermissions {
  switch (role) {
    case 'OWNER':
    case 'FULL_ACCESS':
      return {
        role,
        canSeeBookingMoney: true,
        canSeeProfitAndExpenses: true,
        canCreateAndEditBookings: true,
        canDeleteBookings: true,
        canUseFollowUps: true,
        canSeeClientsDirectory: true,
        canEditStudioSettings: true,
        canManageTeam: role === 'OWNER',
        seesOnlyAssignedBookings: false,
      };
    case 'MANAGER':
      return {
        role,
        canSeeBookingMoney: true,
        canSeeProfitAndExpenses: false,
        canCreateAndEditBookings: true,
        canDeleteBookings: false,
        canUseFollowUps: true,
        canSeeClientsDirectory: true,
        canEditStudioSettings: false,
        canManageTeam: false,
        seesOnlyAssignedBookings: false,
      };
    case 'PHOTOGRAPHER':
      return {
        role,
        canSeeBookingMoney: false,
        canSeeProfitAndExpenses: false,
        canCreateAndEditBookings: false,
        canDeleteBookings: false,
        canUseFollowUps: false,
        canSeeClientsDirectory: false,
        canEditStudioSettings: false,
        canManageTeam: false,
        seesOnlyAssignedBookings: true,
      };
  }
}

export function roleLabel(role: StudioRole, lang: 'ar' | 'en'): string {
  const en = lang === 'en';
  switch (role) {
    case 'OWNER':
      return en ? 'Studio owner' : 'صاحب الاستوديو';
    case 'FULL_ACCESS':
      return en ? 'Full access' : 'صلاحية كاملة';
    case 'MANAGER':
      return en ? 'Manager' : 'مدير / سكرتارية';
    case 'PHOTOGRAPHER':
      return en ? 'Photographer' : 'مصور';
  }
}

export function roleDescription(role: StudioRole, lang: 'ar' | 'en'): string {
  const en = lang === 'en';
  switch (role) {
    case 'OWNER':
      return en ? 'Everything, including the team.' : 'كل حاجة، بما فيها إدارة الفريق.';
    case 'FULL_ACCESS':
      return en
        ? 'Everything except managing the team: bookings, money, expenses, reports and settings.'
        : 'كل حاجة ما عدا إدارة الفريق: الحجوزات والفلوس والمصاريف والتقارير والإعدادات.';
    case 'MANAGER':
      return en
        ? 'Bookings, clients, payments and follow-ups. No expenses, profit, photographer payouts or settings, and no deleting bookings.'
        : 'الحجوزات والعملاء والدفعات والمتابعات. من غير المصاريف والأرباح وحسابات المصورين والإعدادات، ومن غير مسح حجوزات.';
    case 'PHOTOGRAPHER':
      return en
        ? 'Only the orders sent to them, with the client\'s details, what is left to collect and their own fee. No other orders, expenses or profit.'
        : 'الأوردرات اللي اتبعتت له بس: بيانات العميل والباقي عليه وأجره هو. مش بيشوف باقي الأوردرات ولا المصاريف ولا الأرباح.';
  }
}

/** A photographer's copy of a booking carries no prices, so no screen can show them. */
export function stripBookingMoney<T extends {
  totalAmount: number;
  depositAmount: number;
  extrasSummary: string;
  extrasTotal: number;
  printCost: number;
  photographerFee: number;
  paymentHistory: string;
}>(booking: T): T {
  return {
    ...booking,
    totalAmount: 0,
    depositAmount: 0,
    extrasSummary: '',
    extrasTotal: 0,
    printCost: 0,
    photographerFee: 0,
    paymentHistory: '',
  };
}

/** The signed-in person's permissions, provided once by App. */
export const PermissionsContext = createContext<StudioPermissions>(permissionsFor('OWNER'));

export function usePermissions(): StudioPermissions {
  return useContext(PermissionsContext);
}

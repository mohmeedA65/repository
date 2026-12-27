export type AppLanguage = 'ar' | 'en';

export type AppThemeStyle =
  | 'OBSIDIAN_GOLD'
  | 'ROYAL_SAPPHIRE'
  | 'EMERALD_VELVET'
  | 'ROSE_CHAMPAGNE'
  | 'AMETHYST_LUXE';

export type AppThemeMode = 'SYSTEM' | 'DARK' | 'LIGHT';

export type BookingStatus =
  | 'PENDING'
  | 'CONFIRMED'
  | 'IN_PROGRESS'
  | 'COMPLETED'
  | 'CANCELLED';

export type PaymentMethod =
  | 'CASH'
  | 'INSTAPAY'
  | 'VODAFONE_CASH'
  | 'BANK_TRANSFER'
  | 'CARD';

export type FollowUpStage =
  | 'PRE_BOOKING'
  | 'DEPOSIT_REMINDER'
  | 'BEFORE_EVENT'
  | 'POST_DELIVERY';

export type FollowUpPriority = 'HIGH' | 'MEDIUM' | 'LOW';

export type ExpenseCategory =
  | 'RENT'
  | 'EQUIPMENT'
  | 'ADS'
  | 'PRINTING'
  | 'TRANSPORT'
  | 'OTHER';

export interface ReceiptExtra {
  label: string;
  price: number;
}

export interface PaymentRecord {
  amount: number;
  method: PaymentMethod;
  dateMillis: number;
  note: string;
  /** Tells this payment apart from any other; missing on payments from before ids existed. */
  id?: string;
}

/** One change to what a client paid, kept for good. Same record as PaymentEntry on Android. */
export interface PaymentEntry {
  id: string;
  bookingId: string;
  kind: 'OPENING' | 'PAYMENT' | 'CREW_CASH' | 'CORRECTION' | 'SHEET' | 'IMPORT';
  amount: number;
  before: number;
  after: number;
  method: PaymentMethod;
  note: string;
  atMillis: number;
  source: string;
  device: string;
  byEmail: string;
}

export interface LocationSession {
  deviceId: string;
  memberName: string;
  checkInMillis: number;
  checkOutMillis: number;
  totalMinutes: number;
  isOnSite: boolean;
  segmentStartMillis: number;
  lastUpdatedMillis: number;
}

export interface Booking {
  id: string;
  userId: string;
  receiptNumber: string;
  clientName: string;
  clientPhone: string;
  clientPhone2: string;
  occasionType: string;
  packageName: string;
  sessionDateMillis: number;
  hasExplicitTime: boolean;
  deliveryDate: string;
  location: string;
  totalAmount: number;
  depositAmount: number;
  extrasSummary: string;
  extrasTotal: number;
  photographerName: string;
  printCost: number;
  photographerFee: number;
  paymentMethod: PaymentMethod;
  status: BookingStatus;
  reminderMinutesBefore: number;
  notes: string;
  followUpNote: string;
  followUpDone: boolean;
  pendingSync: boolean;
  syncedToSheet: boolean;
  deliveryStage: string;
  galleryLink: string;
  paymentHistory: string;
  photographerPaid: boolean;
  venueLat: number | null;
  venueLng: number | null;
  venueRadiusMeters: number;
  locationSessions: Record<string, LocationSession>;
  /** Team members on this shoot. A photographer only receives bookings they are on. */
  assignedEmails: string[];
  /** Each team member's fee for this order, keyed by email (admin side only). */
  crewFees: Record<string, number>;
  /** Instructions the team sees on their copy of the order. */
  crewNote: string;
  createdAtMillis: number;
  updatedAtMillis: number;
}

export type CrewAssignmentStatus = 'ASSIGNED' | 'ACCEPTED' | 'DONE';

/**
 * One team member's copy of one order (users/{owner}/assignments/{id}). Written by the admin's app
 * from the booking: the client's details, the order's price, what was paid and the notes, plus the
 * member's own fee. The booking itself (other members' fees, payment history, costs) stays admin-only.
 */
export interface CrewAssignment {
  id: string;
  ownerUid: string;
  bookingId: string;
  memberEmail: string;
  memberName: string;
  receiptNumber: string;
  clientName: string;
  clientPhone: string;
  clientPhone2: string;
  occasionType: string;
  packageName: string;
  sessionDateMillis: number;
  hasExplicitTime: boolean;
  location: string;
  venueLat: number | null;
  venueLng: number | null;
  venueRadiusMeters: number;
  crewNote: string;
  reminderMinutesBefore: number;
  bookingStatus: BookingStatus;
  fee: number;
  feePaid: boolean;
  /** What the client still owes, for the member who collects it (the first on the order). */
  clientDue: number;
  /** The order's price and what the client paid so far. */
  orderTotal: number;
  orderPaid: number;
  /** The order's notes, as the admin wrote them. */
  clientNotes: string;
  /** What the member says they took from the client, and when. */
  collectedAmount: number;
  collectedAtMillis: number;
  /** The admin has received that cash from the member. */
  cashHandedOver: boolean;
  status: CrewAssignmentStatus;
  acceptedAtMillis: number;
  doneAtMillis: number;
  locationSessions: Record<string, LocationSession>;
  createdAtMillis: number;
  updatedAtMillis: number;
}

export interface StudioExpense {
  id: string;
  userId: string;
  title: string;
  category: ExpenseCategory;
  amount: number;
  dateMillis: number;
  note: string;
  createdAtMillis: number;
  updatedAtMillis: number;
}

export interface FollowUpTask {
  id: string;
  userId: string;
  bookingId: string;
  clientName: string;
  clientPhone: string;
  dueDateMillis: number;
  stage: FollowUpStage;
  priority: FollowUpPriority;
  done: boolean;
  note: string;
  createdAtMillis: number;
  updatedAtMillis: number;
}

export interface StudioPackage {
  id: string;
  userId: string;
  name: string;
  category: string;
  price: number;
  defaultPrintCost: number;
  deliveryDays: number;
  durationHours: number;
  deliverables: string;
  createdAtMillis: number;
  updatedAtMillis: number;
}

export interface StudioProfile {
  id: string;
  userId: string;
  studioName: string;
  studioEnglishName: string;
  studioPhone: string;
  studioPhone2: string;
  studioAddress: string;
  qrUrl: string;
  googleSheetsUrl: string;
  deletedReceiptNumbers: string[];
  receiptTheme: 'CLASSIC' | 'EDITORIAL';
  currency: string;
  receiptTerms: string;
  defaultReminderMinutes: number;
  createdAtMillis: number;
  updatedAtMillis: number;
}

/** What a person is in the workspace they are looking at. Same names as the Android app. */
export type StudioRole = 'OWNER' | 'FULL_ACCESS' | 'MANAGER' | 'PHOTOGRAPHER';
/** Roles the owner can give a member; the owner role is never stored. */
export type MemberRole = Exclude<StudioRole, 'OWNER'>;

export interface StudioMember {
  id: string;
  ownerUid: string;
  ownerEmail: string;
  memberEmail: string;
  label: string;
  role: MemberRole;
  active: boolean;
  createdAtMillis: number;
  updatedAtMillis: number;
}

export interface SharedWorkspaceAccess {
  id: string;
  ownerUid: string;
  ownerEmail: string;
  memberEmail: string;
  studioName: string;
  role: MemberRole;
  active: boolean;
  accepted: boolean | null;
}

export interface ConnectedDevice {
  id: string;
  deviceId: string;
  deviceName: string;
  memberName: string;
  userEmail: string;
  appVersionName: string;
  appVersionCode: number;
  lastSyncedAtMillis: number;
  lastSeenAtMillis: number;
  autoTrackingEnabled: boolean;
  updatedAtMillis: number;
}

export interface WorkspaceSyncState {
  syncNonce: number;
  triggeredByDeviceId: string;
  triggeredByDeviceName: string;
  lastSyncAtMillis: number;
  latestAppVersionCode: number;
  latestAppVersionName: string;
  latestApkUrl: string;
  updateNotes: string;
  updatedAtMillis: number;
}

export type PaymentStatus = 'UNPAID' | 'DEPOSIT_PAID' | 'FULLY_PAID' | 'OVERPAID';

export interface ReceiptFinancials {
  baseAmount: number;
  extrasTotal: number;
  finalTotal: number;
  depositAmount: number;
  remaining: number;
  printCost: number;
  photographerFee: number;
  netProfit: number;
  profitMarginPercent: number;
  paymentStatus: PaymentStatus;
}

export type DeviceVenuePresenceState = 'ON_SITE_NOW' | 'COMPLETED_TODAY' | 'NOT_AT_VENUE_YET';

export interface DeviceLivePresenceStatus {
  deviceId: string;
  deviceModelName: string;
  userEmail: string;
  photographerName: string;
  appVersionName: string;
  lastSeenMillis: number;
  isThisDevice: boolean;
  isOnlineNow: boolean;
  presenceState: DeviceVenuePresenceState;
  activeBookingId: string | null;
  activeClientName: string;
  activeSession: LocationSession | null;
  totalMinutesToday: number;
}

export interface ClientProfileSummary {
  key: string;
  name: string;
  primaryPhone: string;
  secondaryPhone: string;
  bookingsCount: number;
  totalSpent: number;
  totalPaid: number;
  remaining: number;
  lastSessionMillis: number;
}

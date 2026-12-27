/**
 * Farouk Studio: the script behind the studio's Google Sheet, version 2.
 *
 * What is different from the first version:
 *  - The password travels inside the request. It is never part of a link.
 *  - Orders with a zero total are kept like any other order.
 *  - One receipt number is one row: sending an order again updates its row.
 *  - Columns are found by their title, so moving a column does no harm. A missing title stops the
 *    script with a message instead of writing in the wrong place.
 *
 * Set up in the script editor, Project settings, Script properties:
 *  STUDIO_TOKEN  the sheet password, the same one written in the app
 *  SHEET_NAME    the tab with the orders (empty: the first tab)
 *  OLD_APPS      "yes" only while some phones still run an app older than 2.0.80
 */
var API = 2;

var COLUMNS = {
  receiptId: ['receiptId', 'رقم الإيصال', 'رقم الايصال', 'الإيصال', 'Receipt'],
  clientName: ['clientName', 'اسم العميل', 'العميل', 'Client'],
  phone: ['phone', 'رقم الهاتف', 'التليفون', 'الهاتف', 'الموبايل', 'Phone'],
  occasion: ['occasion', 'المناسبة', 'نوع المناسبة', 'Occasion'],
  eventDate: ['eventDate', 'تاريخ المناسبة', 'التاريخ', 'Date'],
  location: ['location', 'المكان', 'الموقع', 'Location'],
  totalAmount: ['totalAmount', 'المبلغ الإجمالي', 'الإجمالي', 'إجمالي المبلغ', 'Total'],
  deposit: ['deposit', 'العربون', 'المدفوع', 'Deposit'],
  remaining: ['remaining', 'المتبقي', 'الباقي', 'Remaining'],
  photographer: ['photographer', 'المصور', 'Photographer'],
  printCost: ['printCost', 'تكلفة الطباعة', 'الطباعة', 'Print cost'],
  netProfit: ['netProfit', 'صافي الربح', 'Net profit'],
  calendarStatus: ['calendarStatus', 'حالة التقويم', 'الحالة', 'Calendar'],
  offer: ['offer', 'العرض', 'الباقة', 'تفاصيل العرض', 'Offer']
};
var REQUIRED = ['receiptId', 'clientName', 'totalAmount', 'deposit'];

function doPost(e) {
  var data;
  try {
    data = JSON.parse(e.postData.contents);
  } catch (err) {
    return text_('Error: Bad request');
  }
  // Answered before the password is checked: it says only which script this is, so that an app with a
  // wrong password never takes it for the older script and puts the password in a link.
  if (data.action === 'hello') return json_({ api: API });
  var inUrl = e.parameter && e.parameter.token;
  if (!allowed_(data.token) && !(oldApps_() && allowed_(inUrl))) return text_('Error: Unauthorized');

  // Two phones writing at once wait for each other, so a row is never added twice.
  var lock = LockService.getScriptLock();
  if (!lock.tryLock(20000)) return text_('Error: The sheet is busy, try again');
  try {
    if (data.action === 'all') return json_(readAll_());
    if (data.action === 'delete') return text_(remove_(data));
    return text_(save_(data));
  } catch (err) {
    return text_('Error: ' + err.message);
  } finally {
    lock.releaseLock();
  }
}

/** Only for phones that still run the older app, which put the password in the link. */
function doGet(e) {
  if (!oldApps_() || !allowed_(e.parameter && e.parameter.token)) return text_('Error: Unauthorized');
  try {
    return json_(readAll_());
  } catch (err) {
    return text_('Error: ' + err.message);
  }
}

function property_(name) {
  return String(PropertiesService.getScriptProperties().getProperty(name) || '').trim();
}

function oldApps_() {
  return property_('OLD_APPS').toLowerCase() === 'yes';
}

/** Without a password set, nobody gets in: an open sheet would show every client. */
function allowed_(token) {
  var secret = property_('STUDIO_TOKEN');
  return secret !== '' && String(token || '').trim() === secret;
}

function text_(message) {
  return ContentService.createTextOutput(message).setMimeType(ContentService.MimeType.TEXT);
}

function json_(value) {
  return ContentService.createTextOutput(JSON.stringify(value)).setMimeType(ContentService.MimeType.JSON);
}

function key_(value) {
  return String(value === null || value === undefined ? '' : value)
    .replace(/[٠-٩]/g, function (d) { return String(d.charCodeAt(0) - 0x0660); })
    .replace(/[۰-۹]/g, function (d) { return String(d.charCodeAt(0) - 0x06f0); })
    .replace(/[\s\u200e\u200f]+/g, '')
    .toLowerCase();
}

/** The orders tab: its values, and which column holds what. */
function table_() {
  var book = SpreadsheetApp.getActiveSpreadsheet();
  var name = property_('SHEET_NAME');
  var sheet = name ? book.getSheetByName(name) : book.getSheets()[0];
  if (!sheet) throw new Error('No tab called ' + name);
  var values = sheet.getDataRange().getValues();
  var titles = (values[0] || []).map(key_);
  var at = {};
  Object.keys(COLUMNS).forEach(function (field) {
    for (var i = 0; i < COLUMNS[field].length && at[field] === undefined; i++) {
      var found = titles.indexOf(key_(COLUMNS[field][i]));
      if (found >= 0) at[field] = found;
    }
  });
  var missing = REQUIRED.filter(function (field) { return at[field] === undefined; });
  if (missing.length) throw new Error('Column not found: ' + missing.map(function (f) { return COLUMNS[f][1]; }).join(', '));
  return { sheet: sheet, values: values, at: at };
}

/** Rows (counted as in the sheet) whose receipt is this one. */
function rowsOf_(table, receipt) {
  var wanted = key_(receipt);
  var rows = [];
  for (var i = 1; i < table.values.length; i++) {
    if (key_(table.values[i][table.at.receiptId]) === wanted) rows.push(i + 1);
  }
  return rows;
}

function cell_(value) {
  if (value instanceof Date) return Utilities.formatDate(value, Session.getScriptTimeZone(), 'dd/MM/yyyy');
  return value === null || value === undefined ? '' : value;
}

function readAll_() {
  var table = table_();
  var next = 1001;
  var bookings = [];
  for (var i = 1; i < table.values.length; i++) {
    var row = {};
    Object.keys(table.at).forEach(function (field) { row[field] = cell_(table.values[i][table.at[field]]); });
    if (key_(row.receiptId) === '' && key_(row.clientName) === '') continue;
    var number = Number(key_(row.receiptId));
    if (number >= next && number < 1e9) next = number + 1;
    bookings.push(row);
  }
  return { api: API, nextReceiptId: next, bookings: bookings };
}

function save_(data) {
  if (key_(data.receiptId) === '' || String(data.clientName || '').trim() === '') return 'Error: Missing Data';
  // Zero is a real total. A missing or unreadable one is not.
  if (data.totalAmount === undefined || data.totalAmount === '' || isNaN(Number(data.totalAmount))) return 'Error: Missing Data';
  var table = table_();
  var rows = rowsOf_(table, data.receiptId);
  if (rows.length > 1) return 'Error: Receipt ' + data.receiptId + ' is in rows ' + rows.join(', ');
  var row = rows[0] || table.values.length + 1;
  Object.keys(table.at).forEach(function (field) {
    if (data[field] === undefined) return;
    var cell = table.sheet.getRange(row, table.at[field] + 1);
    // The studio's own formulas (what is left, the profit) stay.
    if (rows.length && cell.getFormula()) return;
    // Text columns stay text, so a phone keeps its first zero and a date keeps its order.
    if (['receiptId', 'phone', 'eventDate'].indexOf(field) >= 0) cell.setNumberFormat('@');
    var money = ['totalAmount', 'deposit', 'remaining', 'printCost', 'netProfit'].indexOf(field) >= 0;
    cell.setValue(money && data[field] !== '' ? Number(data[field]) : String(data[field]));
  });
  return 'Success';
}

function remove_(data) {
  if (key_(data.receiptId) === '') return 'Error: Missing Data';
  var table = table_();
  var rows = rowsOf_(table, data.receiptId);
  if (!rows.length) return 'NotFound';
  if (rows.length > 1) return 'Error: Receipt ' + data.receiptId + ' is in rows ' + rows.join(', ');
  table.sheet.deleteRow(rows[0]);
  return 'Deleted';
}

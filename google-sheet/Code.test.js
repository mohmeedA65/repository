// Runs Code.gs against a sheet in memory: node --test google-sheet/Code.test.js
const { test } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

const TITLES = ["رقم الإيصال", "اسم العميل", "رقم الهاتف", "التاريخ", "الإجمالي", "العربون", "المتبقي", "العرض"];

function studio(rows = [], { titles = TITLES, props = { STUDIO_TOKEN: "pass" }, formulas = {} } = {}) {
  const grid = [titles, ...rows].map((r) => [...r]);
  const sheet = {
    getDataRange: () => ({ getValues: () => grid.map((r) => [...r]) }),
    getRange: (r, c) => ({
      getFormula: () => formulas[`${r},${c}`] || "",
      setNumberFormat() {},
      setValue(v) {
        while (grid.length < r) grid.push(titles.map(() => ""));
        grid[r - 1][c - 1] = v;
      },
    }),
    deleteRow: (r) => grid.splice(r - 1, 1),
  };
  const reply = (body) => ({ body, setMimeType() { return this; } });
  const context = vm.createContext({
    SpreadsheetApp: { getActiveSpreadsheet: () => ({ getSheets: () => [sheet], getSheetByName: () => null }) },
    PropertiesService: { getScriptProperties: () => ({ getProperty: (k) => props[k] }) },
    LockService: { getScriptLock: () => ({ tryLock: () => true, releaseLock() {} }) },
    ContentService: { createTextOutput: reply, MimeType: { TEXT: 1, JSON: 2 } },
    Utilities: { formatDate: (d) => d.toISOString().slice(0, 10).split("-").reverse().join("/") },
    Session: { getScriptTimeZone: () => "Africa/Cairo" },
    Date,
  });
  vm.runInContext(fs.readFileSync(path.join(__dirname, "Code.gs"), "utf8"), context);
  return {
    rows: () => grid.slice(1),
    post: (data, parameter = {}) => context.doPost({ postData: { contents: JSON.stringify(data) }, parameter }).body,
    get: (parameter = {}) => context.doGet({ parameter }).body,
  };
}
const order = (more = {}) => ({
  token: "pass", receiptId: "FS-1", clientName: "منى", phone: "01001234567", eventDate: "05/01/2027",
  totalAmount: "0", deposit: "0", remaining: "0", offer: "سيشن", ...more,
});

test("an order with a zero total is saved", () => {
  const s = studio();
  assert.equal(s.post(order()), "Success");
  assert.deepEqual(s.rows(), [["FS-1", "منى", "01001234567", "05/01/2027", 0, 0, 0, "سيشن"]]);
});

test("sending an order again updates its row, with Arabic digits too", () => {
  const s = studio();
  s.post(order());
  assert.equal(s.post(order({ receiptId: "fs-١", totalAmount: "5000", deposit: "1000" })), "Success");
  assert.equal(s.rows().length, 1);
  assert.equal(s.rows()[0][4], 5000);
});

test("without the password nothing is read or written, and the link never carries it", () => {
  const s = studio([["FS-1", "منى", "", "", 5, 1, 4, ""]]);
  for (const token of [undefined, "", "wrong"]) {
    for (const action of [undefined, "hello", "all", "delete"]) {
      assert.equal(s.post(order({ token, action })), "Error: Unauthorized");
    }
    assert.equal(s.post(order({ token }), { token: "pass" }), "Error: Unauthorized");
  }
  assert.equal(s.get({ token: "pass" }), "Error: Unauthorized");
  assert.equal(s.rows().length, 1);
  assert.equal(studio([], { props: {} }).post(order({ token: "" })), "Error: Unauthorized");
});

test("older apps keep working only while they are allowed", () => {
  const s = studio([["FS-1", "منى", "", "", 5, 1, 4, ""]], { props: { STUDIO_TOKEN: "pass", OLD_APPS: "yes" } });
  assert.equal(JSON.parse(s.get({ token: "pass" })).bookings.length, 1);
  assert.equal(s.post(order({ token: undefined, receiptId: "FS-2" }), { token: "pass" }), "Success");
  assert.equal(s.get({ token: "x" }), "Error: Unauthorized");
});

test("reading gives every order and the next number", () => {
  const s = studio([["1004", "منى", "", new Date("2027-01-05T10:00:00Z"), 5, 1, 4, ""], ["", "", "", "", "", "", "", ""], ["FS-2", "علي", "", "", 0, 0, 0, ""]]);
  const all = JSON.parse(s.post({ token: "pass", action: "all" }));
  assert.equal(all.api, 2);
  assert.equal(all.nextReceiptId, 1005);
  assert.deepEqual(all.bookings.map((b) => b.receiptId), ["1004", "FS-2"]);
  assert.equal(all.bookings[0].eventDate, "05/01/2027");
});

test("deleting removes that receipt only, and a second try is harmless", () => {
  const s = studio([["FS-1", "منى", "", "", 5, 1, 4, ""], ["FS-11", "منى", "", "", 5, 1, 4, ""]]);
  const del = { token: "pass", action: "delete", receiptId: "FS-1" };
  assert.equal(s.post(del), "Deleted");
  assert.equal(s.post(del), "NotFound");
  assert.deepEqual(s.rows().map((r) => r[0]), ["FS-11"]);
});

test("a repeated receipt, a missing amount or an unknown column stops before writing", () => {
  const twice = studio([["FS-1", "منى", "", "", 5, 1, 4, ""], ["FS-1", "علي", "", "", 7, 1, 6, ""]]);
  assert.match(twice.post(order()), /^Error: Receipt FS-1 is in rows 2, 3/);
  assert.match(twice.post({ token: "pass", action: "delete", receiptId: "FS-1" }), /^Error:/);
  assert.equal(twice.rows().length, 2);
  const s = studio();
  assert.equal(s.post(order({ totalAmount: "" })), "Error: Missing Data");
  assert.equal(s.post(order({ totalAmount: "#REF!" })), "Error: Missing Data");
  assert.equal(s.rows().length, 0);
  const other = studio([], { titles: ["a", "b"] });
  assert.match(other.post(order()), /^Error: Column not found/);
});

test("the studio's formulas and columns the app does not know stay", () => {
  const s = studio([["FS-1", "منى", "", "", 5, 1, 4, "", "ملاحظتي"]], { titles: [...TITLES, "ملاحظات"], formulas: { "2,7": "=E2-F2" } });
  assert.equal(s.post(order({ totalAmount: "9", deposit: "2", remaining: "7" })), "Success");
  assert.deepEqual(s.rows()[0].slice(4), [9, 2, 4, "سيشن", "ملاحظتي"]);
});

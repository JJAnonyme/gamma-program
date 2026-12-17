/**
 * Gamma Program: sync endpoint for the "Gamma Program Data" sheet.
 *
 * Setup (once, ~5 minutes): see SETUP.md in this folder.
 *   1. In the sheet: Extensions > Apps Script. Replace everything with this file. Save.
 *   2. Run `setup` once (pick it in the function dropdown, press Run, allow access).
 *      It prints a secret token in the execution log.
 *   3. Deploy > New deployment > Web app. Execute as: Me. Who has access: Anyone.
 *   4. In the phone app's Settings, paste the web app URL and the token.
 *
 * The app sends a list of ops (upsert/delete rows by key) and gets every tab back.
 */

const TABS = ['Schedule', 'Program', 'Exercises', 'Sessions', 'Log', 'Activities', 'Gyms',
  'Injury Watch', 'Athlete Notes', 'Body Weight'];

/** Key columns per tab. Must match Keys.columns in the app (core/TrainingData.kt). */
const KEYS = {
  'Sessions': ['session_id'],
  'Log': ['session_id', 'exercise', 'set'],
  'Activities': ['id'],
};

const DATE_COLUMNS = ['date', 'active_from', 'next_check', 'last_updated'];

function setup() {
  const props = PropertiesService.getScriptProperties();
  let token = props.getProperty('TOKEN');
  if (!token) {
    token = Utilities.getUuid().replace(/-/g, '');
    props.setProperty('TOKEN', token);
  }
  // Activities needs an id column so the app can update its own rows.
  const act = SpreadsheetApp.getActiveSpreadsheet().getSheetByName('Activities');
  if (act) {
    const header = act.getRange(1, 1, 1, Math.max(1, act.getLastColumn())).getValues()[0]
      .map(function (h) { return String(h).trim().toLowerCase(); });
    if (header.indexOf('id') < 0) act.getRange(1, header.length + 1).setValue('id');
  }
  Logger.log('Your token (paste it into the app): ' + token);
}

function doGet(e) {
  return handle_(e && e.parameter ? e.parameter.token : '', []);
}

function doPost(e) {
  let body;
  try {
    body = JSON.parse(e.postData.contents);
  } catch (err) {
    return json_({ ok: false, error: 'Request was not JSON.' });
  }
  return handle_(body.token, body.ops || []);
}

function handle_(token, ops) {
  const expected = PropertiesService.getScriptProperties().getProperty('TOKEN');
  if (!expected) return json_({ ok: false, error: 'Run setup() in the Apps Script editor first.' });
  if (token !== expected) return json_({ ok: false, error: 'Wrong token.' });

  const lock = LockService.getScriptLock();
  lock.waitLock(20000);
  try {
    const ss = SpreadsheetApp.getActiveSpreadsheet();
    const cache = {};
    const applied = [];
    const errors = [];
    ops.forEach(function (op) {
      try {
        applyOp_(ss, cache, op);
        applied.push(op.id);
      } catch (err) {
        errors.push({ id: op.id, error: String(err) });
      }
    });
    SpreadsheetApp.flush();
    const tables = {};
    TABS.forEach(function (name) {
      const sh = ss.getSheetByName(name);
      if (sh) tables[name] = readSheet_(ss, sh);
    });
    return json_({ ok: true, applied: applied, errors: errors, tables: tables });
  } finally {
    lock.releaseLock();
  }
}

/** Whole tab as strings: dates as yyyy-MM-dd, times as HH:mm, numbers as plain numbers. */
function readSheet_(ss, sh) {
  const tz = ss.getSpreadsheetTimeZone();
  if (sh.getLastRow() === 0) return [];
  return sh.getDataRange().getValues().map(function (row) {
    return row.map(function (v) { return cellToString_(v, tz); });
  });
}

function cellToString_(v, tz) {
  if (v instanceof Date) {
    return v.getFullYear() < 1901
      ? Utilities.formatDate(v, tz, 'HH:mm')
      : Utilities.formatDate(v, tz, 'yyyy-MM-dd');
  }
  if (v === null || v === undefined) return '';
  return String(v).trim();
}

function normalize_(v) {
  const s = String(v === undefined || v === null ? '' : v).trim();
  if (s !== '' && !isNaN(Number(s))) return String(Number(s));
  return s;
}

function keyOf_(cols, get) {
  return cols.map(function (c) { return normalize_(get(c)); }).join('|');
}

function tabState_(ss, cache, name) {
  if (cache[name]) return cache[name];
  const sh = ss.getSheetByName(name);
  if (!sh) throw new Error('No tab named ' + name);
  const grid = readSheet_(ss, sh);
  const header = (grid[0] || []).map(function (h) { return String(h).trim().toLowerCase(); });
  cache[name] = { sh: sh, header: header, rows: grid.slice(1) };
  return cache[name];
}

function applyOp_(ss, cache, op) {
  const cols = KEYS[op.tab];
  if (!cols) throw new Error('The app may not write to ' + op.tab);
  const st = tabState_(ss, cache, op.tab);
  const row = op.row || {};
  const want = keyOf_(cols, function (c) { return row[c]; });
  if (want.replace(/\|/g, '') === '') throw new Error('Missing key');

  let idx = -1;
  for (let i = 0; i < st.rows.length; i++) {
    const r = st.rows[i];
    const k = keyOf_(cols, function (c) { return r[st.header.indexOf(c)]; });
    if (k === want) { idx = i; break; }
  }

  if (op.kind === 'delete') {
    if (idx >= 0) {
      st.sh.deleteRow(idx + 2);
      st.rows.splice(idx, 1);
    }
    return;
  }

  if (idx >= 0) {
    const sheetRow = idx + 2;
    st.header.forEach(function (h, c) {
      if (h && Object.prototype.hasOwnProperty.call(row, h)) {
        writeCell_(st.sh.getRange(sheetRow, c + 1), h, row[h]);
        st.rows[idx][c] = String(row[h]);
      }
    });
  } else {
    const sheetRow = st.rows.length + 2;
    const values = st.header.map(function (h) { return h && row[h] !== undefined ? safe_(row[h]) : ''; });
    st.sh.getRange(sheetRow, 1, 1, values.length).setValues([values]);
    st.header.forEach(function (h, c) {
      if (DATE_COLUMNS.indexOf(h) >= 0 && values[c] !== '') st.sh.getRange(sheetRow, c + 1).setNumberFormat('yyyy-mm-dd');
    });
    st.rows.push(values.map(String));
  }
}

function writeCell_(range, header, value) {
  range.setValue(safe_(value));
  if (DATE_COLUMNS.indexOf(header) >= 0 && value !== '') range.setNumberFormat('yyyy-mm-dd');
}

/** Text that starts with "=" would become a formula. */
function safe_(v) {
  const s = v === null || v === undefined ? '' : String(v);
  return s.charAt(0) === '=' ? "'" + s : s;
}

function json_(obj) {
  return ContentService.createTextOutput(JSON.stringify(obj)).setMimeType(ContentService.MimeType.JSON);
}

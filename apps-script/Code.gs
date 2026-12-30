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
 * It can also upload a workout photo (saved to Drive), and the script keeps Strava in sync:
 * finished workouts are posted to Strava, and Strava activities (ultimate, runs…) are copied in.
 * Strava setup: see SETUP.md, "Strava".
 */

const TABS = ['Schedule', 'Program', 'Exercises', 'Sessions', 'Log', 'Activities', 'Gyms',
  'Injury Watch', 'Athlete Notes', 'Body Weight', 'App Settings'];

/** Key columns per tab. Must match Keys.columns in the app (core/TrainingData.kt). */
const KEYS = {
  'Sessions': ['session_id'],
  'Log': ['session_id', 'exercise', 'set'],
  'Activities': ['id'],
  'Gyms': ['gym'],
  'Body Weight': ['date'],
};

/** Columns added by setup() if a tab doesn't have them yet. */
const EXTRA_COLUMNS = {
  'Activities': ['id', 'gym', 'photo'],
  'Sessions': ['duration_min', 'strava_post', 'photo', 'strava_id'],
  'Gyms': ['lat', 'lng', 'radius_m'],
};

const DATE_COLUMNS = ['date', 'active_from', 'next_check', 'last_updated'];

function setup() {
  const props = PropertiesService.getScriptProperties();
  let token = props.getProperty('TOKEN');
  if (!token) {
    token = Utilities.getUuid().replace(/-/g, '');
    props.setProperty('TOKEN', token);
  }
  const ss = SpreadsheetApp.getActiveSpreadsheet();
  Object.keys(EXTRA_COLUMNS).forEach(function (name) {
    const sh = ss.getSheetByName(name);
    if (!sh) return;
    const header = sh.getRange(1, 1, 1, Math.max(1, sh.getLastColumn())).getValues()[0]
      .map(function (h) { return String(h).trim().toLowerCase(); });
    let next = header.filter(String).length ? header.length : 0;
    EXTRA_COLUMNS[name].forEach(function (col) {
      if (header.indexOf(col) < 0) sh.getRange(1, ++next).setValue(col);
    });
  });
  photoFolder_(); // asks for Drive access now rather than on the first photo
  Logger.log('Your token (paste it into the app): ' + token);
}

function doGet(e) {
  const p = (e && e.parameter) || {};
  if (p.code && p.state) return stravaCallback_(p);
  if (p.action === 'strava') return stravaConnectPage_(p.token);
  return handle_(p.token, []);
}

function doPost(e) {
  let body;
  try {
    body = JSON.parse(e.postData.contents);
  } catch (err) {
    return json_({ ok: false, error: 'Request was not JSON.' });
  }
  if (body.action === 'photo') return handlePhoto_(body);
  return handle_(body.token, body.ops || []);
}

function checkToken_(token) {
  const expected = PropertiesService.getScriptProperties().getProperty('TOKEN');
  if (!expected) return 'Run setup() in the Apps Script editor first.';
  if (token !== expected) return 'Wrong token.';
  return null;
}

function handle_(token, ops) {
  const bad = checkToken_(token);
  if (bad) return json_({ ok: false, error: bad });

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
    const strava = stravaSync_(ss, false);
    const tables = {};
    TABS.forEach(function (name) {
      const sh = ss.getSheetByName(name);
      if (sh) tables[name] = readSheet_(ss, sh);
    });
    return json_({ ok: true, applied: applied, errors: errors, tables: tables, strava: strava });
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

// ==================================================================== photos

function photoFolder_() {
  const props = PropertiesService.getScriptProperties();
  const id = props.getProperty('PHOTO_FOLDER');
  if (id) {
    try { return DriveApp.getFolderById(id); } catch (err) { /* deleted: make a new one */ }
  }
  const sheetFile = DriveApp.getFileById(SpreadsheetApp.getActiveSpreadsheet().getId());
  const parents = sheetFile.getParents();
  const parent = parents.hasNext() ? parents.next() : DriveApp.getRootFolder();
  const folder = parent.createFolder('Gamma Program Photos');
  props.setProperty('PHOTO_FOLDER', folder.getId());
  return folder;
}

/** { token, tab: 'Sessions'|'Activities', key, mime, base64 } -> saves to Drive, links it in the row's photo column. */
function handlePhoto_(body) {
  const bad = checkToken_(body.token);
  if (bad) return json_({ ok: false, error: bad });
  if (['Sessions', 'Activities'].indexOf(body.tab) < 0) return json_({ ok: false, error: 'Photos go on Sessions or Activities.' });
  const lock = LockService.getScriptLock();
  lock.waitLock(20000);
  try {
    const ss = SpreadsheetApp.getActiveSpreadsheet();
    const keyCol = KEYS[body.tab][0];
    const st = tabState_(ss, {}, body.tab);
    const kc = st.header.indexOf(keyCol);
    const pc = st.header.indexOf('photo');
    if (pc < 0) return json_({ ok: false, error: 'No photo column: run setup() again.' });
    const idx = st.rows.findIndex(function (r) { return normalize_(r[kc]) === normalize_(body.key); });
    if (idx < 0) return json_({ ok: false, error: 'That workout is not in the sheet yet; try again after it syncs.' });
    const blob = Utilities.newBlob(Utilities.base64Decode(body.base64), body.mime || 'image/jpeg',
      String(body.key).replace(/[^\w.-]/g, '_') + '.jpg');
    const file = photoFolder_().createFile(blob);
    st.sh.getRange(idx + 2, pc + 1).setValue(file.getUrl());
    return json_({ ok: true, url: file.getUrl() });
  } catch (err) {
    return json_({ ok: false, error: String(err) });
  } finally {
    lock.releaseLock();
  }
}

// ==================================================================== Strava
// Needs Script properties STRAVA_CLIENT_ID and STRAVA_CLIENT_SECRET (Project Settings).
// Tokens are kept in Script properties too; the phone never sees them.

const STRAVA = 'https://www.strava.com';

function stravaProps_() { return PropertiesService.getScriptProperties(); }

function stravaConfigured_() {
  const p = stravaProps_();
  return !!(p.getProperty('STRAVA_CLIENT_ID') && p.getProperty('STRAVA_CLIENT_SECRET'));
}

/** Opened from the app (Settings > Strava > Connect). Shows a button to Strava's consent page. */
function stravaConnectPage_(token) {
  const bad = checkToken_(token);
  if (bad) return html_('<p>' + bad + '</p>');
  if (!stravaConfigured_()) return html_('<p>Add STRAVA_CLIENT_ID and STRAVA_CLIENT_SECRET to the script\'s Script properties first (see SETUP.md).</p>');
  const state = Utilities.getUuid();
  stravaProps_().setProperty('STRAVA_STATE', state);
  const url = STRAVA + '/oauth/authorize?client_id=' + encodeURIComponent(stravaProps_().getProperty('STRAVA_CLIENT_ID')) +
    '&response_type=code&approval_prompt=auto&scope=activity:read_all,activity:write' +
    '&redirect_uri=' + encodeURIComponent(ScriptApp.getService().getUrl()) + '&state=' + state;
  return html_('<p>Connect Gamma Program to your Strava account.</p><p><a target="_top" href="' + url + '" style="font-size:20px">Connect with Strava</a></p>');
}

function stravaCallback_(p) {
  const props = stravaProps_();
  if (!props.getProperty('STRAVA_STATE') || p.state !== props.getProperty('STRAVA_STATE')) return html_('<p>This link expired. Start again from the app.</p>');
  props.deleteProperty('STRAVA_STATE');
  if (String(p.scope || '').indexOf('activity:write') < 0) return html_('<p>Please allow both reading and uploading activities, then try again from the app.</p>');
  const res = UrlFetchApp.fetch(STRAVA + '/oauth/token', {
    method: 'post', muteHttpExceptions: true,
    payload: { client_id: props.getProperty('STRAVA_CLIENT_ID'), client_secret: props.getProperty('STRAVA_CLIENT_SECRET'), code: p.code, grant_type: 'authorization_code' },
  });
  if (res.getResponseCode() !== 200) return html_('<p>Strava said no: ' + res.getContentText() + '</p>');
  const t = JSON.parse(res.getContentText());
  saveStravaTokens_(t);
  props.setProperty('STRAVA_ATHLETE', t.athlete ? (t.athlete.firstname + ' ' + t.athlete.lastname).trim() : 'connected');
  // Only workouts from today on are posted, so your history isn't flooded into Strava.
  props.setProperty('STRAVA_SINCE', Utilities.formatDate(new Date(), SpreadsheetApp.getActiveSpreadsheet().getSpreadsheetTimeZone(), 'yyyy-MM-dd'));
  ensureStravaTrigger_();
  return html_('<p>✓ Strava connected. You can close this page and go back to the app.</p>');
}

function saveStravaTokens_(t) {
  const props = stravaProps_();
  props.setProperty('STRAVA_ACCESS', t.access_token);
  props.setProperty('STRAVA_REFRESH', t.refresh_token);
  props.setProperty('STRAVA_EXPIRES', String(t.expires_at));
}

function stravaToken_() {
  const props = stravaProps_();
  if (!props.getProperty('STRAVA_REFRESH')) return null;
  if (Number(props.getProperty('STRAVA_EXPIRES') || 0) > Date.now() / 1000 + 120) return props.getProperty('STRAVA_ACCESS');
  const res = UrlFetchApp.fetch(STRAVA + '/oauth/token', {
    method: 'post', muteHttpExceptions: true,
    payload: { client_id: props.getProperty('STRAVA_CLIENT_ID'), client_secret: props.getProperty('STRAVA_CLIENT_SECRET'), grant_type: 'refresh_token', refresh_token: props.getProperty('STRAVA_REFRESH') },
  });
  if (res.getResponseCode() !== 200) throw new Error('Strava sign-in expired; reconnect it in the app (' + res.getResponseCode() + ').');
  saveStravaTokens_(JSON.parse(res.getContentText()));
  return props.getProperty('STRAVA_ACCESS');
}

function stravaApi_(method, path, payload) {
  const opts = { method: method, muteHttpExceptions: true, headers: { Authorization: 'Bearer ' + stravaToken_() } };
  if (payload) opts.payload = payload;
  const res = UrlFetchApp.fetch(STRAVA + '/api/v3' + path, opts);
  return { code: res.getResponseCode(), body: res.getContentText() ? JSON.parse(res.getContentText()) : null };
}

/** Hourly, so Strava activities arrive even when the app isn't opened. */
function ensureStravaTrigger_() {
  const exists = ScriptApp.getProjectTriggers().some(function (t) { return t.getHandlerFunction() === 'stravaHourly'; });
  if (!exists) ScriptApp.newTrigger('stravaHourly').timeBased().everyHours(1).create();
}

function stravaHourly() {
  const lock = LockService.getScriptLock();
  if (!lock.tryLock(30000)) return;
  try { stravaSync_(SpreadsheetApp.getActiveSpreadsheet(), true); } finally { lock.releaseLock(); }
}

/** Push finished workouts, then (at most every 15 min unless forced) pull new Strava activities. */
function stravaSync_(ss, force) {
  const props = stravaProps_();
  if (!props.getProperty('STRAVA_REFRESH')) return { connected: false, configured: stravaConfigured_() };
  const status = { connected: true, athlete: props.getProperty('STRAVA_ATHLETE') || '' };
  try {
    stravaPush_(ss);
    const last = Number(props.getProperty('STRAVA_PULLED_AT') || 0);
    if (force || Date.now() - last > 15 * 60 * 1000) {
      stravaPull_(ss);
      props.setProperty('STRAVA_PULLED_AT', String(Date.now()));
    }
    SpreadsheetApp.flush();
  } catch (err) {
    status.error = String(err && err.message || err);
  }
  return status;
}

function stravaPush_(ss) {
  const tz = ss.getSpreadsheetTimeZone();
  const since = stravaProps_().getProperty('STRAVA_SINCE') || '9999';
  const sessions = tabState_(ss, {}, 'Sessions');
  const h = function (name) { return sessions.header.indexOf(name); };
  if (h('strava_id') < 0) return;
  let logRows = null;
  sessions.rows.forEach(function (r, i) {
    const status = r[h('status')];
    // Posting is opt-in per workout: the app writes strava_post = yes when you leave the switch on.
    if (String(r[h('strava_post')] || '').toLowerCase() !== 'yes') return;
    if (r[h('strava_id')] || (status !== 'done' && status !== 'partial') || !r[h('end_time')] || r[h('date')] < since) return;
    if (!logRows) logRows = tabState_(ss, {}, 'Log');
    const act = workoutToStrava_(sessionObj_(sessions.header, r), logObjs_(logRows, r[h('session_id')]));
    const res = stravaApi_('post', '/activities', act);
    let mark;
    if (res.code === 201) mark = String(res.body.id);
    else if (res.code >= 400 && res.code < 500 && res.code !== 401 && res.code !== 429) mark = 'error ' + res.code; // won't succeed by retrying
    else throw new Error('Strava upload failed (' + res.code + ')');
    sessions.sh.getRange(i + 2, h('strava_id') + 1).setValue(mark);
  });
}

function sessionObj_(header, r) {
  const o = {};
  header.forEach(function (k, c) { o[k] = r[c]; });
  return o;
}

function logObjs_(logState, sessionId) {
  return logState.rows.filter(function (r) { return normalize_(r[logState.header.indexOf('session_id')]) === normalize_(sessionId); })
    .map(function (r) { return sessionObj_(logState.header, r); });
}

/** The Strava activity for a finished workout: sets go in the description. */
function workoutToStrava_(s, logs) {
  const start = String(s.start_time || '12:00').slice(0, 5);
  const end = String(s.end_time || start).slice(0, 5);
  const mins = function (t) { const p = t.split(':'); return Number(p[0]) * 60 + Number(p[1]); };
  let elapsed = mins(end) - mins(start);
  if (elapsed <= 0) elapsed += 24 * 60;
  // The app's own clock leaves out pauses; prefer it.
  if (Number(s.duration_min) > 0) elapsed = Number(s.duration_min);
  const byEx = {};
  const order = [];
  logs.sort(function (a, b) { return Number(a.set) - Number(b.set); }).forEach(function (l) {
    if (!byEx[l.exercise]) { byEx[l.exercise] = []; order.push(l.exercise); }
    const w = l.weight_lb === '' || l.weight_lb === undefined ? '' : Number(l.weight_lb) + '×';
    byEx[l.exercise].push(w + (l.reps === '' ? '—' : l.reps));
  });
  const lines = order.map(function (e) { return e + ': ' + byEx[e].join(', '); });
  if (s.notes) lines.push('', s.notes);
  lines.push('', 'Logged with Gamma Program');
  return {
    name: 'Workout ' + s.workout + (s.gym ? ' · ' + s.gym : ''),
    sport_type: 'WeightTraining',
    start_date_local: s.date + 'T' + start + ':00',
    elapsed_time: String(Math.max(60, elapsed * 60)),
    description: lines.join('\n'),
  };
}

/** Strava sport -> the app's sport names. Ultimate has no Strava type, so the title decides. */
function stravaSport_(a) {
  const name = String(a.name || '').toLowerCase();
  if (/ultimate|frisbee/.test(name)) return 'ultimate';
  const t = String(a.sport_type || a.type || '');
  const map = { RockClimbing: 'climbing', Run: 'running', TrailRun: 'running', Ride: 'cycling', Walk: 'walking', Hike: 'hiking', Swim: 'swimming', WeightTraining: 'lifting', Soccer: 'soccer' };
  return map[t] || t.toLowerCase() || 'other';
}

function stravaPull_(ss) {
  const tz = ss.getSpreadsheetTimeZone();
  const acts = tabState_(ss, {}, 'Activities');
  const sessions = tabState_(ss, {}, 'Sessions');
  const mine = {};
  const sc = sessions.header.indexOf('strava_id');
  sessions.rows.forEach(function (r) { if (sc >= 0 && r[sc]) mine[r[sc]] = true; });
  const ec = acts.header.indexOf('external_id');
  acts.rows.forEach(function (r) { if (r[ec]) mine[r[ec]] = true; });
  const since = stravaProps_().getProperty('STRAVA_SINCE');
  const after = Math.floor(new Date(since + 'T00:00:00').getTime() / 1000) - 30 * 24 * 3600; // a month before connecting
  const res = stravaApi_('get', '/athlete/activities?per_page=100&after=' + after);
  if (res.code !== 200) throw new Error('Could not read Strava activities (' + res.code + ')');
  const cache = { 'Activities': acts };
  res.body.forEach(function (a) {
    const id = String(a.id);
    if (mine[id]) return; // already here, or one of our own workouts
    applyOp_(ss, cache, { kind: 'upsert', tab: 'Activities', row: {
      id: 'strava-' + id,
      date: String(a.start_date_local).slice(0, 10),
      sport: stravaSport_(a),
      duration_min: String(Math.round((a.moving_time || a.elapsed_time || 0) / 60)),
      notes: a.name || '',
      source: 'strava',
      external_id: id,
    } });
  });
}

function html_(body) {
  return HtmlService.createHtmlOutput('<div style="font-family:sans-serif;padding:24px">' + body + '</div>')
    .addMetaTag('viewport', 'width=device-width, initial-scale=1');
}

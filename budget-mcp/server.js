#!/usr/bin/env node
'use strict';
// Read-only MCP server (stdio, newline-delimited JSON-RPC 2.0) exposing the phone's budget snapshot.
// Zero dependencies. stdout carries protocol messages only; logs go to stderr.
const fs = require('fs');
const path = require('path');

const VERSION = '1.0.0';
const SUPPORTED = ['2025-06-18', '2025-03-26', '2024-11-05'];
const STALE_MS = 24 * 3600 * 1000;

function dataDir() {
  if (process.env.BUDGET_DATA_DIR) return process.env.BUDGET_DATA_DIR;
  const base = process.env.LOCALAPPDATA || path.join(require('os').homedir(), 'AppData', 'Local');
  return path.join(base, 'BudgetSync');
}
const log = (...a) => process.stderr.write('[budget-mcp] ' + a.join(' ') + '\n');

// ---------- formatting helpers ----------
const pad = (n) => String(n).padStart(2, '0');
const ymd = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
const DOW = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
const MON = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
function money(n) {
  if (typeof n !== 'number' || !isFinite(n)) return 'n/a';
  const r = Math.round(n * 100) / 100 || 0;   // || 0 turns -0 (a tiny negative rounded away) into 0, never "-0 EGP"
  return r.toLocaleString('en-US', { maximumFractionDigits: 2 }) + ' EGP';
}
const pct = (x) => (Math.round(x * 10) / 10) + '%';
function stamp(d) {
  return `${DOW[d.getDay()]} ${d.getDate()} ${MON[d.getMonth()]} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
}
function ago(ms) {
  const m = Math.max(0, Math.round(ms / 60000));
  if (m < 1) return 'just now';
  if (m < 60) return `${m} min ago`;
  const h = Math.round(m / 60);
  if (h < 48) return `${h} h ago`;
  return `${Math.round(h / 24)} d ago`;
}
function parseDay(s) {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(s || ''));
  if (!m) return null;
  const d = new Date(+m[1], +m[2] - 1, +m[3]);
  return ymd(d) === s ? d : null;
}
function dayLabel(s) {
  const d = parseDay(s);
  return d ? `${DOW[d.getDay()]} ${d.getDate()} ${MON[d.getMonth()]}` : String(s);
}
const lc = (s) => String(s == null ? '' : s).toLowerCase();
const cell = (s) => String(s == null || s === '' ? '-' : s).replace(/\|/g, '/').replace(/\r?\n/g, ' ');
function table(head, rows) {
  if (!rows.length) return '';
  return ['| ' + head.join(' | ') + ' |', '|' + head.map(() => '---').join('|') + '|']
    .concat(rows.map((r) => '| ' + r.map(cell).join(' | ') + ' |')).join('\n');
}
function jsonBlock(o) { return '```json\n' + JSON.stringify(o) + '\n```'; }

// ---------- data loading (every call, no cache) ----------
function readJson(file) {
  try {
    return { value: JSON.parse(fs.readFileSync(file, 'utf8').replace(/^﻿/, '')) };
  } catch (e) {
    return { error: e.code === 'ENOENT' ? 'missing' : 'unreadable: ' + e.message };
  }
}
// Returns {msg} (problem, plain message) or {snap, status, freshness, stale}
function load() {
  const dir = dataDir();
  const s = readJson(path.join(dir, 'snapshot.json'));
  const st = readJson(path.join(dir, 'sync-status.json'));
  if (s.error === 'missing') {
    return { msg: `No budget data yet: ${path.join(dir, 'snapshot.json')} does not exist. The phone has not synced to this PC. Open the Budget app on the phone while on the same Wi-Fi as the PC to sync.` };
  }
  if (s.error) return { msg: `The budget snapshot could not be read (${s.error}). It may be mid-write; try again in a moment.` };
  const snap = s.value;
  if (!snap || typeof snap !== 'object' || snap.version !== 2 || !Array.isArray(snap.accounts) || !snap.summary) {
    return { msg: "The phone hasn't sent a version-2 sync yet (only an old version-1 snapshot is on the PC, which has no accounts). Update the Budget app on the phone and open it on the same Wi-Fi as the PC to sync." };
  }
  const status = st.value || {};
  const t = typeof status.receivedAt === 'number' ? status.receivedAt
    : typeof snap.generatedAt === 'number' ? snap.generatedAt : null;
  let freshness, stale = false;
  if (t == null) {
    freshness = 'Sync time unknown.';
  } else {
    const age = Date.now() - t;
    freshness = `Synced from the phone ${ago(age)} (${stamp(new Date(t))})`;
    if (age > STALE_MS) {
      stale = true;
      freshness += '\n\n> WARNING: this data may be out of date, open the Budget app on the same Wi-Fi as the PC to sync.';
    }
  }
  snap.entries = Array.isArray(snap.entries) ? snap.entries : [];
  return { snap, status, freshness, stale };
}

const text = (t, isError) => ({ content: [{ type: 'text', text: t }], ...(isError ? { isError: true } : {}) });
const withFresh = (d, body) => text(d.freshness + '\n\n' + body);

function statusOf(planned, actual) {
  if (!(planned > 0)) return actual > 0 ? 'UNPLANNED' : 'OK';
  if (actual >= planned) return 'OVER';
  if (actual >= planned * 0.8) return 'WATCH';
  return 'OK';
}
const entryAmt = (e) => (typeof e.amount === 'number' ? e.amount : 0);
function acctText(e) {
  if (e.kind === 'TRANSFER') return `${e.account || '?'} → ${e.toAccount || '?'}`;
  return e.account || '-';
}
function sortNewest(a, b) {
  return a.day < b.day ? 1 : a.day > b.day ? -1 : (b.createdAt || 0) - (a.createdAt || 0);
}
function entryRows(list) {
  return list.map((e) => [dayLabel(e.day), e.kind, money(entryAmt(e)), e.category, e.description, e.place, acctText(e)]);
}
const ENTRY_HEAD = ['Day', 'Kind', 'Amount', 'Category', 'Description', 'Place', 'Account'];
const entryJson = (e) => ({ day: e.day, kind: e.kind, amount: e.amount, category: e.category, description: e.description, place: e.place, account: e.account, toAccount: e.toAccount });

// ---------- tools ----------
function overview() {
  const d = load(); if (d.msg) return text(d.msg);
  const { snap } = d, s = snap.summary;
  const cats = Array.isArray(s.categories) ? s.categories : [];
  const risk = Array.isArray(s.atRisk) ? s.atRisk : [];
  const watch = cats.filter((c) => ['WATCH', 'OVER', 'UNPLANNED'].includes(c.status));
  const total = snap.accounts.reduce((a, x) => a + (typeof x.balance === 'number' ? x.balance : 0), 0);
  const L = [];
  L.push(`# Budget overview, ${s.month || ''}`);
  // From phone app 1.19 on, leftToSpend is the total of the four account balances (not a monthly running balance).
  L.push(`- Left to spend (total across your accounts): **${money(s.leftToSpend)}**`);
  L.push(`- Safe to spend per day: **${money(s.safePerDay)}** (${s.daysLeft} day(s) left, ${s.monthEnd ? 'month ends ' + dayLabel(s.monthEnd) : ''})`);
  L.push(`- Spent today (${dayLabel(snap.today)}): ${money(s.spentToday)}`);
  if (typeof s.projectedSpend === 'number') {
    L.push(`- Projected spend: ${money(s.projectedSpend)} vs planned ${money(s.planned)} (${s.projectedSpend > s.planned ? 'over plan by ' + money(s.projectedSpend - s.planned) : 'within plan, ' + money(s.planned - s.projectedSpend) + ' to spare'})`);
  } else {
    // The phone only projects from day 5 of the month; before that there is no honest forecast.
    L.push(`- Projected spend: not available yet (the phone starts forecasting on day 5 of the month); planned ${money(s.planned)}`);
  }
  L.push(`- Month so far: received ${money(s.received)}, spent ${money(s.spent)}` +
    (s.carriedIn ? `, carried in ${money(s.carriedIn)}` : ''));   // carriedIn is always 0 from 1.19 (no carry-over)
  L.push('\n## Accounts');
  L.push(table(['Account', 'Balance'], snap.accounts.map((a) => [a.name + (a.hub ? ' (main hub)' : ''), money(a.balance)])));
  L.push(`\nTotal across accounts: **${money(total)}**`);
  L.push('\n## Categories');
  L.push(cats.length ? table(['Category', 'Planned', 'Actual', 'Status'], cats.map((c) => [c.name, money(c.planned), money(c.actual), c.status])) : 'No categories.');
  L.push('\n## Watch your spending');
  if (!watch.length && !risk.length) L.push('Nothing to watch.');
  else {
    watch.forEach((c) => L.push(`- ${c.name}: ${c.status} (${money(c.actual)} of ${money(c.planned)} planned)`));
    risk.forEach((r) => L.push(`- At risk: ${r.name} is projected to reach ${money(r.projected)} against a plan of ${money(r.planned)}`));
  }
  L.push('\n' + jsonBlock({
    leftToSpend: s.leftToSpend, safePerDay: s.safePerDay, daysLeft: s.daysLeft, spentToday: s.spentToday,
    projectedSpend: s.projectedSpend, planned: s.planned,
    accounts: snap.accounts.map((a) => ({ name: a.name, hub: !!a.hub, balance: a.balance })), totalBalance: total,
    categories: cats, atRisk: risk,
  }));
  return withFresh(d, L.join('\n'));
}

function listEntries(a) {
  const d = load(); if (d.msg) return text(d.msg);
  const now = new Date();
  const wk = new Date(now.getFullYear(), now.getMonth(), now.getDate() - 7);
  const from = a.from || ymd(wk), to = a.to || ymd(now);
  if (!parseDay(from) || !parseDay(to)) return text('from/to must be yyyy-MM-dd dates.', true);
  const kind = String(a.kind || 'ALL').toUpperCase();
  if (!['EXPENSE', 'INCOME', 'TRANSFER', 'ALL'].includes(kind)) return text('kind must be EXPENSE, INCOME, TRANSFER or ALL.', true);
  let limit = Number.isFinite(+a.limit) && +a.limit > 0 ? Math.floor(+a.limit) : 50;
  limit = Math.min(limit, 500);
  const q = a.search ? lc(a.search) : null;
  let list = d.snap.entries.filter((e) =>
    e.day >= from && e.day <= to &&
    (kind === 'ALL' || e.kind === kind) &&
    (!a.category || lc(e.category) === lc(a.category)) &&
    (!a.account || lc(e.account) === lc(a.account) || lc(e.toAccount) === lc(a.account)) &&
    (!q || lc(e.description).includes(q) || lc(e.place).includes(q))
  ).sort(sortNewest);
  const total = list.length;
  list = list.slice(0, limit);
  const sum = (k) => list.filter((e) => e.kind === k).reduce((x, e) => x + entryAmt(e), 0);
  const L = [`# Entries ${from} to ${to}${kind !== 'ALL' ? ', ' + kind : ''}`];
  if (!total) L.push('No entries match.');
  else {
    L.push(`${total} match${total > limit ? `, showing the newest ${limit}` : ''}. Expenses ${money(sum('EXPENSE'))}, income ${money(sum('INCOME'))}, transfers ${money(sum('TRANSFER'))} (shown rows).`);
    L.push('\n' + table(ENTRY_HEAD, entryRows(list)));
    L.push('\n' + jsonBlock(list.map(entryJson)));
  }
  return withFresh(d, L.join('\n'));
}

function breakdown(a) {
  const d = load(); if (d.msg) return text(d.msg);
  const s = d.snap.summary;
  const now = new Date();
  const from = a.from || s.monthStart || ymd(new Date(now.getFullYear(), now.getMonth(), 1));
  const to = a.to || s.monthEnd || ymd(new Date(now.getFullYear(), now.getMonth() + 1, 0));
  if (!parseDay(from) || !parseDay(to)) return text('from/to must be yyyy-MM-dd dates.', true);
  const by = String(a.group_by || 'category').toLowerCase();
  const keys = { category: (e) => e.category || '(none)', place: (e) => e.place || '(unknown)', account: (e) => e.account || '(none)', day: (e) => e.day };
  // hasOwn: "constructor" or "__proto__" would otherwise pick up something every object has.
  if (!Object.hasOwn(keys, by)) return text('group_by must be category, place, account or day.', true);
  const keyf = keys[by];
  const ex = d.snap.entries.filter((e) => e.kind === 'EXPENSE' && e.day >= from && e.day <= to);
  const total = ex.reduce((x, e) => x + entryAmt(e), 0);
  const g = new Map();
  ex.forEach((e) => {
    const k = keyf(e); const r = g.get(k) || { key: k, total: 0, count: 0 };
    r.total += entryAmt(e); r.count++; g.set(k, r);
  });
  const rows = [...g.values()].sort((x, y) => by === 'day' ? (x.key < y.key ? 1 : -1) : y.total - x.total);
  const L = [`# Spending by ${by}, ${from} to ${to}`];
  if (!ex.length) L.push('No expenses in this period.');
  else {
    L.push(`Total spent: **${money(total)}** across ${ex.length} expense(s). Income and transfers excluded.\n`);
    L.push(table([by[0].toUpperCase() + by.slice(1), 'Total', 'Count', 'Share'],
      rows.map((r) => [by === 'day' ? dayLabel(r.key) : r.key, money(r.total), r.count, pct(total ? r.total / total * 100 : 0)])));
    L.push('\n' + jsonBlock({ from, to, groupBy: by, total, count: ex.length, groups: rows.map((r) => ({ key: r.key, total: r.total, count: r.count, sharePct: total ? Math.round(r.total / total * 1000) / 10 : 0 })) }));
  }
  return withFresh(d, L.join('\n'));
}

function dailyReview(a) {
  const d = load(); if (d.msg) return text(d.msg);
  const { snap } = d, s = snap.summary;
  // Default to the phone's own "today" (the contract's phone-local date), so a stale sync is reviewed as the day it covers.
  const date = a.date || snap.today || ymd(new Date());
  if (!parseDay(date)) return text('date must be yyyy-MM-dd.', true);
  const day = snap.entries.filter((e) => e.day === date).sort(sortNewest);
  const ex = day.filter((e) => e.kind === 'EXPENSE'), inc = day.filter((e) => e.kind === 'INCOME'), tr = day.filter((e) => e.kind === 'TRANSFER');
  const spent = ex.reduce((x, e) => x + entryAmt(e), 0);
  const received = inc.reduce((x, e) => x + entryAmt(e), 0);
  const safe = s.safePerDay;
  const L = [`# Daily review, ${dayLabel(date)}`];
  // Nobody asked for a particular day, so they expect today: say so when the phone has not synced since an earlier one.
  const pcToday = ymd(new Date());
  const note = !a.date && date < pcToday
    ? `The phone last synced on ${dayLabel(date)}, so this is that day's review. Nothing from today (${dayLabel(pcToday)}) has arrived yet.` : null;
  if (note) L.push(`> NOTE: ${note}`);
  if (snap.today && snap.today !== date) L.push(`(Phone's own date at last sync: ${dayLabel(snap.today)}.)`);
  if (!day.length) L.push('No entries recorded for this day.');
  if (ex.length) L.push('\n## Spent\n' + table(['Amount', 'Category', 'What', 'Where', 'Account'], ex.map((e) => [money(e.amount), e.category, e.description, e.place, e.account])));
  if (inc.length) L.push('\n## Received\n' + table(['Amount', 'Category', 'What', 'From', 'Account'], inc.map((e) => [money(e.amount), e.category, e.description, e.place, e.account])));
  if (tr.length) L.push('\n## Transfers (not spending)\n' + table(['Amount', 'Move', 'Note'], tr.map((e) => [money(e.amount), acctText(e), e.description])));
  L.push(`\nTotal spent: **${money(spent)}**. Total received: ${money(received)}. Safe daily amount: ${money(safe)}.`);
  const cats = Array.isArray(s.categories) ? s.categories : [];
  const hit = [...new Set(ex.map((e) => e.category))].map((n) => cats.find((c) => lc(c.name) === lc(n))).filter((c) => c && ['WATCH', 'OVER', 'UNPLANNED'].includes(c.status));
  if (hit.length) L.push('\nCategories touched today that are in trouble:\n' + hit.map((c) => `- ${c.name}: ${c.status} (${money(c.actual)} of ${money(c.planned)})`).join('\n'));
  let verdict;
  if (!ex.length) verdict = 'No spending recorded';
  else if (typeof safe !== 'number') verdict = 'Spending recorded (no safe daily amount available)';
  else if (spent > safe) verdict = `Above your safe daily amount by ${money(spent - safe)}`;
  else verdict = 'On track';
  if (hit.some((c) => c.status === 'OVER')) verdict += '; at least one category is over plan';
  if (note) verdict += `; for ${dayLabel(date)}, not today`;
  L.push(`\n**Verdict:** ${verdict}.`);
  L.push('\n' + jsonBlock({ date, ...(note ? { note } : {}), spent, received, safePerDay: safe, verdict, expenses: ex.map(entryJson), income: inc.map(entryJson), transfers: tr.map(entryJson) }));
  return withFresh(d, L.join('\n'));
}

function canAfford(a) {
  // Numbers, or numbers written as text; +true and +[5] would pass for amounts too.
  const amount = typeof a.amount === 'number' || typeof a.amount === 'string' ? +a.amount : NaN;
  if (!(amount > 0) || !isFinite(amount)) return text('amount must be a number greater than 0.', true);
  const d = load(); if (d.msg) return text(d.msg);
  const { snap } = d, s = snap.summary;
  const days = s.daysLeft;
  const leftAfter = s.leftToSpend - amount;
  const perDay = (x) => (days > 0 ? x / days : x);
  const L = [`# Can I afford ${money(amount)}? (facts only)`];
  L.push(`- Left to spend: ${money(s.leftToSpend)} before, **${money(leftAfter)}** after${leftAfter < 0 ? ' (below zero)' : ''}`);
  L.push(`- Safe per day over the remaining ${days} day(s): ${money(s.safePerDay)} before, **${money(perDay(leftAfter))}** after`);
  const out = { amount, leftToSpendBefore: s.leftToSpend, leftToSpendAfter: leftAfter, safePerDayBefore: s.safePerDay, safePerDayAfter: perDay(leftAfter), daysLeft: days };
  if (a.category) {
    const cats = Array.isArray(s.categories) ? s.categories : [];
    const c = cats.find((x) => lc(x.name) === lc(a.category));
    const cfg = Array.isArray(snap.categories) ? snap.categories.find((x) => lc(x.name) === lc(a.category)) : null;
    const planned = c ? c.planned : cfg ? cfg.planned : 0, actual = c ? c.actual : 0;
    const after = actual + amount, st = statusOf(planned, after);
    L.push(`- Category ${c ? c.name : a.category}: planned ${money(planned)}, spent ${money(actual)} (${c ? c.status : 'not listed'}) -> ${money(after)} after, status **${st}**${c || cfg ? '' : ' (category not found, treated as unplanned)'}`);
    out.category = { name: c ? c.name : a.category, planned, actualBefore: actual, actualAfter: after, statusBefore: c ? c.status : null, statusAfter: st };
  }
  if (a.account) {
    const ac = snap.accounts.find((x) => lc(x.name) === lc(a.account));
    if (!ac) L.push(`- Account "${a.account}" not found. Known: ${snap.accounts.map((x) => x.name).join(', ')}.`);
    else {
      const bal = ac.balance - amount;
      L.push(`- ${ac.name} balance: ${money(ac.balance)} before, **${money(bal)}** after${bal < 0 ? '. WARNING: this would go negative.' : ''}`);
      out.account = { name: ac.name, before: ac.balance, after: bal, negative: bal < 0 };
    }
  }
  L.push('\n' + jsonBlock(out));
  return withFresh(d, L.join('\n'));
}

const DATE = { type: 'string', description: 'yyyy-MM-dd' };
const TOOLS = [
  { name: 'budget_overview', fn: overview,
    description: "The user's personal budget right now: money left to spend this month, safe amount per day, days left, projection vs plan, account balances (one is marked the main hub) with total, spent today, category statuses, and what to watch. Call this BEFORE giving any advice or decision involving money, purchases, affordability, saving or spending.",
    inputSchema: { type: 'object', properties: {}, additionalProperties: false } },
  { name: 'list_entries', fn: listEntries,
    description: "List the user's recorded expenses, income and transfers, newest first, with optional filters. Use to look up specific transactions (what/where/which account).",
    inputSchema: { type: 'object', properties: { from: { ...DATE, description: 'yyyy-MM-dd, default 7 days ago' }, to: { ...DATE, description: 'yyyy-MM-dd, default today' }, kind: { type: 'string', enum: ['EXPENSE', 'INCOME', 'TRANSFER', 'ALL'], description: 'default ALL' }, category: { type: 'string' }, account: { type: 'string', description: 'Checking, Savings, Card or Cash; also matches transfer destination' }, search: { type: 'string', description: 'case-insensitive match on description or place' }, limit: { type: 'integer', description: 'default 50, max 500' } }, additionalProperties: false } },
  { name: 'spending_breakdown', fn: breakdown,
    description: 'Where the money went: expenses only (income and transfers excluded) grouped by category, place, account or day, with totals, counts and share %. Defaults to the current budget month.',
    inputSchema: { type: 'object', properties: { from: { ...DATE, description: 'default: budget month start' }, to: { ...DATE, description: 'default: budget month end' }, group_by: { type: 'string', enum: ['category', 'place', 'account', 'day'], description: 'default category' } }, additionalProperties: false } },
  { name: 'daily_review', fn: dailyReview,
    description: "Evening review of one day: everything spent and received (what, where, which account), total vs the safe daily amount, categories in WATCH/OVER, and a one-line verdict. Defaults to today.",
    inputSchema: { type: 'object', properties: { date: { ...DATE, description: 'default today' } }, additionalProperties: false } },
  { name: 'can_afford', fn: canAfford,
    description: 'Facts for a prospective purchase: left to spend and safe-per-day before/after, the category plan/actual/status after, and the chosen account balance after (warns if negative). Gives numbers only; judge for yourself. Call budget_overview too for the full picture.',
    inputSchema: { type: 'object', properties: { amount: { type: 'number', description: 'EGP, greater than 0' }, category: { type: 'string' }, account: { type: 'string' } }, required: ['amount'], additionalProperties: false } },
];

// ---------- JSON-RPC ----------
const send = (o) => process.stdout.write(JSON.stringify(o) + '\n');
const ok = (id, result) => send({ jsonrpc: '2.0', id, result });
const fail = (id, code, message) => send({ jsonrpc: '2.0', id, error: { code, message } });

function handle(msg) {
  if (!msg || typeof msg !== 'object' || Array.isArray(msg)) return fail(null, -32600, 'Invalid Request');
  const { id, method, params } = msg;
  const isNote = id === undefined || id === null;
  if (typeof method !== 'string') { if (!isNote) fail(id, -32600, 'Invalid Request'); return; }
  switch (method) {
    case 'initialize': {
      const want = params && params.protocolVersion;
      return ok(id, { protocolVersion: SUPPORTED.includes(want) ? want : SUPPORTED[0], capabilities: { tools: {} }, serverInfo: { name: 'budget', version: VERSION } });
    }
    case 'ping': return isNote ? undefined : ok(id, {});
    case 'tools/list':
      return ok(id, { tools: TOOLS.map(({ name, description, inputSchema }) => ({ name, description, inputSchema })) });
    case 'tools/call': {
      const t = TOOLS.find((x) => x.name === (params && params.name));
      if (!t) return fail(id, -32602, `Unknown tool: ${params && params.name}`);
      try { return ok(id, t.fn((params && params.arguments) || {})); }
      catch (e) { log('tool error', e.stack || e); return ok(id, text('Internal error: ' + e.message, true)); }
    }
    default:
      if (method.startsWith('notifications/') || isNote) return;
      return fail(id, -32601, `Method not found: ${method}`);
  }
}

let buf = '';
process.stdin.setEncoding('utf8');
process.stdin.on('data', (chunk) => {
  buf += chunk;
  let i;
  while ((i = buf.indexOf('\n')) >= 0) {
    const line = buf.slice(0, i).trim(); buf = buf.slice(i + 1);
    if (!line) continue;
    let msg;
    try { msg = JSON.parse(line); } catch { fail(null, -32700, 'Parse error'); continue; }
    try { handle(msg); } catch (e) { log('handler error', e.stack || e); if (msg && msg.id != null) fail(msg.id, -32603, 'Internal error'); }
  }
});
process.stdin.on('end', () => process.exit(0));

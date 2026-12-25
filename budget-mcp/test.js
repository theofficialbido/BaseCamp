'use strict';
// Run with: node test.js
const { spawn } = require('child_process');
const fs = require('fs');
const os = require('os');
const path = require('path');

const pad = (n) => String(n).padStart(2, '0');
const ymd = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
const now = new Date();
const daysAgo = (n) => ymd(new Date(now.getFullYear(), now.getMonth(), now.getDate() - n));
const today = daysAgo(0);

function sample() {
  let n = 0;
  const e = (day, kind, category, description, place, amount, account, toAccount = null) =>
    ({ id: 'id' + (++n), day, kind, category, description, place, amount, account, toAccount, source: 'MANUAL', createdAt: Date.now() - n * 1000 });
  const entries = [
    e(today, 'EXPENSE', 'Going out', 'Dinner', 'Talabat', 320, 'Card'),
    e(today, 'EXPENSE', 'Groceries', 'Weekly shop', 'Carrefour', 180, 'Checking'),
    e(today, 'INCOME', 'Income', 'Freelance', 'ClientCo', 2000, 'Checking'),
    e(daysAgo(1), 'EXPENSE', 'Transport', 'Uber', 'Uber', 90, 'Cash'),
    e(daysAgo(1), 'TRANSFER', 'Transfer', 'Top up', '', 1000, 'Checking', 'Savings'),
    e(daysAgo(2), 'EXPENSE', 'Going out', 'Coffee', 'Cilantro', 75, 'Card'),
    e(daysAgo(2), 'EXPENSE', 'Subscriptions', 'Spotify', 'Spotify', 60, 'Checking'),
    e(daysAgo(3), 'EXPENSE', 'Groceries', 'Veg', 'Seoudi', 210, 'Cash'),
    e(daysAgo(3), 'EXPENSE', 'Misc', 'Gift', 'Mall', 400, 'Checking'),
    e(daysAgo(4), 'EXPENSE', 'Going out', 'Lunch', 'Talabat', 250, 'Card'),
    e(daysAgo(4), 'TRANSFER', 'Transfer', 'ATM', '', 500, 'Checking', 'Cash'),
    e(daysAgo(5), 'EXPENSE', 'Transport', 'Metro', '', 20, 'Cash'),
    e(daysAgo(5), 'EXPENSE', 'Going out', 'Cinema', 'VOX', 300, 'Card'),
    e(daysAgo(6), 'INCOME', 'Income', 'Salary', 'Employer', 15000, 'Checking'),
    e(daysAgo(6), 'EXPENSE', 'Groceries', 'Fruit', 'Seoudi', 130, 'Savings'),
    e(daysAgo(6), 'EXPENSE', 'Going out', 'Dinner', 'Zooba', 280, 'Card'),
    e(daysAgo(7), 'EXPENSE', 'Transport', 'Fuel', 'Misr', 500, 'Cash'),
    e(daysAgo(10), 'EXPENSE', 'Going out', 'Old brunch', 'Maison', 650, 'Checking'),
    e(daysAgo(12), 'EXPENSE', 'Groceries', 'Old shop', 'Spinneys', 900, 'Checking'),
    e(daysAgo(15), 'TRANSFER', 'Transfer', 'Rainy day', '', 2000, 'Checking', 'Savings'),
  ];
  return {
    version: 2, device: 'phone', appVersion: '1.16', appVersionCode: 123456, generatedAt: Date.now(), today,
    accounts: [
      { name: 'Checking', hub: true, openingBalance: 10000, openingDay: daysAgo(20), balance: 7450.5 },
      { name: 'Savings', hub: false, openingBalance: 0, openingDay: daysAgo(20), balance: 1200 },
      { name: 'Card', hub: false, openingBalance: 0, openingDay: daysAgo(20), balance: 300 },
      { name: 'Cash', hub: false, openingBalance: 0, openingDay: daysAgo(20), balance: 850 },
    ],
    entries,
    categories: [{ name: 'Going out', planned: 2000 }],
    closings: [],
    summary: {
      month: today.slice(0, 7), monthStart: today.slice(0, 8) + '01', monthEnd: today.slice(0, 8) + '30',
      leftToSpend: 2450, carriedIn: 300, received: 17000, spent: 12850, planned: 14000, spentToday: 500,
      safePerDay: 245, daysLeft: 10, projectedSpend: 15100,
      categories: [
        { name: 'Going out', planned: 2000, actual: 1850, status: 'WATCH' },
        { name: 'Groceries', planned: 1000, actual: 1100, status: 'OVER' },
        { name: 'Transport', planned: 800, actual: 100, status: 'OK' },
        { name: 'Misc', planned: 0, actual: 400, status: 'UNPLANNED' },
      ],
      atRisk: [{ name: 'Going out', projected: 2300, planned: 2000 }],
    },
  };
}

function mkdir() { return fs.mkdtempSync(path.join(os.tmpdir(), 'budget-mcp-')); }
function write(dir, snap, receivedAt) {
  if (snap) fs.writeFileSync(path.join(dir, 'snapshot.json'), JSON.stringify(snap));
  if (receivedAt != null) fs.writeFileSync(path.join(dir, 'sync-status.json'), JSON.stringify({ receivedAt, generatedAt: receivedAt, appVersion: '1.16', version: 2 }));
}

class Client {
  constructor(dir) {
    this.p = spawn(process.execPath, [path.join(__dirname, 'server.js')], { env: { ...process.env, BUDGET_DATA_DIR: dir }, stdio: ['pipe', 'pipe', 'pipe'] });
    this.buf = ''; this.waiters = new Map(); this.id = 0; this.raw = [];
    this.p.stdout.setEncoding('utf8');
    this.p.stdout.on('data', (c) => {
      this.buf += c; let i;
      while ((i = this.buf.indexOf('\n')) >= 0) {
        const line = this.buf.slice(0, i); this.buf = this.buf.slice(i + 1);
        const m = JSON.parse(line); // throws if stdout is polluted
        this.raw.push(m);
        const w = this.waiters.get(m.id); if (w) { this.waiters.delete(m.id); w(m); }
      }
    });
  }
  req(method, params) {
    const id = ++this.id;
    return new Promise((res, rej) => {
      const t = setTimeout(() => rej(new Error('timeout ' + method)), 5000);
      this.waiters.set(id, (m) => { clearTimeout(t); res(m); });
      this.p.stdin.write(JSON.stringify({ jsonrpc: '2.0', id, method, params }) + '\n');
    });
  }
  note(method) { this.p.stdin.write(JSON.stringify({ jsonrpc: '2.0', method }) + '\n'); }
  async tool(name, args) { const r = await this.req('tools/call', { name, arguments: args || {} }); return r.result.content[0].text; }
  close() { this.p.stdin.end(); }
}

let pass = 0, failed = 0;
function check(name, cond, extra) {
  if (cond) { pass++; console.log('  ok   ' + name); } else { failed++; console.log('  FAIL ' + name + (extra ? '\n' + extra : '')); }
}
const has = (t, ...subs) => subs.every((s) => t.includes(s));

(async () => {
  const dir = mkdir();
  write(dir, sample(), Date.now() - 2 * 3600 * 1000);
  const c = new Client(dir);

  console.log('protocol');
  let r = await c.req('initialize', { protocolVersion: '2025-03-26', capabilities: {}, clientInfo: { name: 't', version: '0' } });
  check('initialize echoes supported version', r.result.protocolVersion === '2025-03-26' && r.result.serverInfo.name === 'budget' && !!r.result.capabilities.tools);
  r = await c.req('initialize', { protocolVersion: '1999-01-01' });
  check('initialize falls back to 2025-06-18', r.result.protocolVersion === '2025-06-18');
  c.note('notifications/initialized');
  r = await c.req('ping');
  check('ping', r.result && Object.keys(r.result).length === 0);
  r = await c.req('nope/nothing');
  check('unknown method -> -32601', r.error && r.error.code === -32601);
  r = await c.req('tools/list');
  const names = r.result.tools.map((t) => t.name).sort();
  check('tools/list has 5 tools', names.join() === 'budget_overview,can_afford,daily_review,list_entries,spending_breakdown', names.join());
  check('overview description mentions advice', /BEFORE giving any advice/.test(r.result.tools.find((t) => t.name === 'budget_overview').description));

  console.log('budget_overview');
  let t = await c.tool('budget_overview');
  check('freshness line', t.startsWith('Synced from the phone 2 h ago ('), t.slice(0, 120));
  check('no stale warning', !/WARNING/.test(t));
  check('left/safe/spent today', has(t, '2,450 EGP', '245 EGP', '500 EGP'));
  check('accounts with hub + total', has(t, 'Checking (main hub)', '7,450.5 EGP', '9,800.5 EGP'));
  check('watch list', has(t, 'Going out: WATCH', 'Groceries: OVER', 'Misc: UNPLANNED', 'At risk: Going out'));
  check('JSON block', /```json/.test(t));

  console.log('list_entries');
  t = await c.tool('list_entries');
  check('default 7 days newest first', t.indexOf('Dinner') < t.indexOf('Uber') && !t.includes('Old brunch'));
  check('transfer arrow', t.includes('Checking → Savings'));
  t = await c.tool('list_entries', { kind: 'INCOME', from: daysAgo(30) });
  check('kind filter', has(t, 'Salary', 'Freelance') && !t.includes('Dinner'));
  t = await c.tool('list_entries', { search: 'TALABAT', from: daysAgo(30) });
  check('search case-insensitive on place', has(t, 'Dinner', 'Lunch') && !t.includes('Uber'));
  t = await c.tool('list_entries', { account: 'Savings', from: daysAgo(30) });
  check('account filter incl. transfer dest', has(t, 'Top up', 'Fruit') && !t.includes('Uber'));
  t = await c.tool('list_entries', { category: 'going out', limit: 2, from: daysAgo(30) });
  check('category + limit', t.includes('showing the newest 2') && t.includes('Dinner'));

  console.log('spending_breakdown');
  t = await c.tool('spending_breakdown', { from: daysAgo(30), to: today });
  check('excludes income/transfers', !t.includes('Salary') && has(t, 'Going out', 'Groceries'));
  const expTotal = sample().entries.filter((x) => x.kind === 'EXPENSE').reduce((a, x) => a + x.amount, 0);
  check('total + count', has(t, expTotal.toLocaleString('en-US') + ' EGP', '15 expense(s)'), t);
  check('share %', /\d+(\.\d)?%/.test(t));
  t = await c.tool('spending_breakdown', { from: daysAgo(30), group_by: 'place' });
  check('group by place', has(t, 'Talabat', '(unknown)'));
  t = await c.tool('spending_breakdown', { from: daysAgo(30), group_by: 'account' });
  check('group by account', has(t, 'Card', 'Cash'));
  t = await c.tool('spending_breakdown', { group_by: 'day' });
  check('default range works (month)', t.includes('Spending by day'));

  console.log('daily_review');
  t = await c.tool('daily_review');
  check('today entries', has(t, 'Dinner', 'Talabat', 'Weekly shop', 'Freelance', 'Card'));
  check('total vs safe', has(t, '500 EGP', '245 EGP'));
  check('verdict above', t.includes('Above your safe daily amount by 255 EGP'));
  check('trouble categories', has(t, 'Going out: WATCH', 'Groceries: OVER'));
  check('no note when the phone synced today', !t.includes('NOTE'));
  write(dir, { ...sample(), today: daysAgo(1) }, Date.now() - 20 * 3600 * 1000);
  t = await c.tool('daily_review');
  check('a phone last synced yesterday is not reviewed as today', has(t, 'NOTE: The phone last synced on', 'Nothing from today', 'not today'), t);
  t = await c.tool('daily_review', { date: daysAgo(1) });
  check('no note for a day asked for', !t.includes('NOTE'), t);
  write(dir, sample(), Date.now() - 2 * 3600 * 1000);
  t = await c.tool('daily_review', { date: daysAgo(2) });
  check('on track day', t.includes('On track'), t);
  t = await c.tool('daily_review', { date: daysAgo(1) });
  check('transfer shown separately', has(t, 'Transfers (not spending)', 'Checking → Savings'));

  console.log('can_afford');
  t = await c.tool('can_afford', { amount: 500, category: 'Going out', account: 'Card' });
  check('left before/after', has(t, '2,450 EGP before', '1,950 EGP'));
  check('safe per day after', has(t, '245 EGP before', '195 EGP'));
  check('category after', has(t, 'planned 2,000 EGP', 'spent 1,850 EGP', '2,350 EGP after', 'OVER'));
  check('negative account warning', has(t, 'WARNING', 'would go negative') && t.includes('-200 EGP'));
  t = await c.tool('can_afford', { amount: 100, account: 'Checking' });
  check('no warning when fine', !t.includes('would go negative') && t.includes('7,350.5 EGP'));
  r = await c.req('tools/call', { name: 'can_afford', arguments: { amount: true } });
  check('a yes/no is not an amount', r.result.isError === true);
  for (const bad of ['constructor', '__proto__']) {
    r = await c.req('tools/call', { name: 'spending_breakdown', arguments: { group_by: bad } });
    check(`group_by ${bad} is refused`, r.result.isError === true && r.result.content[0].text.includes('group_by must be'));
  }
  r = await c.req('tools/call', { name: 'can_afford', arguments: { amount: -5 } });
  check('invalid amount is tool error', r.result.isError === true);
  r = await c.req('tools/call', { name: 'nope', arguments: {} });
  check('unknown tool -> error', !!r.error);

  console.log('staleness');
  write(dir, null, Date.now() - 30 * 3600 * 1000);
  t = await c.tool('budget_overview');
  check('>24h warning (no caching)', has(t, '30 h ago', 'may be out of date', 'same Wi-Fi'), t.slice(0, 200));
  t = await c.tool('can_afford', { amount: 10 });
  check('warning on every tool', t.includes('may be out of date'));

  console.log('v1 / missing / bad');
  fs.writeFileSync(path.join(dir, 'snapshot.json'), JSON.stringify({ generatedAt: 1, entries: [{ day: '2025-10-01', amount: 5 }] }));
  t = await c.tool('budget_overview');
  check('v1 snapshot message', has(t, "hasn't sent a version-2 sync"), t);
  t = await c.tool('list_entries');
  check('v1 message on other tools', t.includes("hasn't sent a version-2 sync"));
  fs.unlinkSync(path.join(dir, 'snapshot.json')); fs.unlinkSync(path.join(dir, 'sync-status.json'));
  t = await c.tool('daily_review');
  check('missing files message', has(t, 'No budget data yet', 'Wi-Fi'), t);
  fs.writeFileSync(path.join(dir, 'snapshot.json'), '{ broken');
  t = await c.tool('budget_overview');
  check('corrupt file handled', t.includes('could not be read'), t);
  write(dir, sample(), Date.now() - 60 * 1000);
  t = await c.tool('budget_overview');
  check('recovers once data appears', t.startsWith('Synced from the phone 1 min ago'), t.slice(0, 100));

  c.close();
  fs.rmSync(dir, { recursive: true, force: true });
  console.log(`\n${pass} passed, ${failed} failed`);
  process.exit(failed ? 1 : 0);
})().catch((e) => { console.error(e); process.exit(1); });

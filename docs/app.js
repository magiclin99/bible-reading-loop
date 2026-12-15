// ── 一年讀經一遍 · 靜態閱讀器 ────────────────────────────────
'use strict';

const TOTAL = 364;                 // day 365 source is a 404; plan is 364 days
const LS_STATE = 'blr:state';
const LS_READ  = 'blr:read';
const LS_STAMPS = 'blr:stamps';    // 已讀標記的時間戳，跨裝置合併用
const LS_SYNC  = 'blr:sync';       // 這台裝置登入過同步 -> 開機時才載 Firebase
                                   // 'link' = 剛登入，位置還沒跟帳號對過；'1' = 已對過
const LS_ONETAP = 'blr:onetap';    // 關掉過 One Tap 或登出過 -> 不再自動跳登入
const LS_VIEW  = 'blr:view';       // 'daily' | 'bible'：上次停在哪個分頁
const LS_BIBLE = 'blr:bible';      // 聖經分頁讀到哪：{ab, ch, top}
const LS_PREFS = 'blr:prefs';      // 閱讀設定：{theme, size, lh, serif}（index.html 開頭先套一次）

// ── Deep link ────────────────────────────────────────────────
// #ref=創5:1 或 #ref=伯9:5&n=1
// href 存的是聖經座標而非天數：天數是讀經計畫的產物，計畫一改就全爛了。
// 天數在載入時才用 index.loc 反查。
function parseHash() {
  const m = /^#ref=([^&]+)(?:&n=(\d+))?/.exec(location.hash || '');
  if (!m) return null;
  const r = /^(.+?)(\d+):(\d+)$/.exec(decodeURIComponent(m[1]));
  return r ? { abbr: r[1], ch: +r[2], v: +r[3], note: m[2] || null } : null;
}
// 查考分頁：由註解的連結開新分頁而來。localStorage 是跨分頁共用的，若這裡
// 照常存檔，就會把原分頁的閱讀位置蓋掉 —— 開新分頁反而弄丟進度，正好與
// 「不打擾閱讀」的用意相反。故 peek 時一律不寫 state。
//
// PEEK 恆定（這個分頁永遠不准寫入）；peekView 則是「此刻仍停在被查考的
// 那一節」。使用者一旦在查考分頁換日，頂部列就該顯示正常的天數，否則
// 標題會繼續說「查考 · 創世記 22:17」而內容早就換了。
const PEEK = parseHash();
let peekView = !!PEEK;

// ── State ────────────────────────────────────────────────────
// posAt：閱讀位置（startDay/currentDay/currentTrack）最後一次被使用者改動的
// 時間，跨裝置同步時整組比新舊。
// startDay 是舊版「設為第一天」留下的，現在天數就是計畫的天數（同 App）；
// 它只為與雲端文件相容而原樣保留、原樣寫回，不再影響顯示。
const defaults = { startDay: 1, currentDay: 1, currentTrack: 'nt', scroll: {}, posAt: 0 };
let state = loadState();
let read  = loadRead();
let stamps = loadStamps();         // readKey -> 最後一次標記或取消的時間
const posSig = () => `${state.startDay}|${state.currentDay}|${state.currentTrack}`;
let lastPos = posSig();            // 上次存檔時的位置，用來判斷位置是否真的變了
let index = null;                  // data/index.json
const cache = new Map();           // origDay -> day bundle
let restoreScrollTo = null;        // px to restore after first render
let pendingFlash = null;           // {book,ch,v} 待定位高亮的經節
const openNotes = new Set();       // 展開中的註解，key = vkey()
const vkey = (bk, ch, v) => `${bk}-${ch}-${v}`;
// 收合中的綱目。只放記憶體：每次開啟都是「綱目＋經文」全展開，也不必碰
// localStorage（查考分頁不可寫 state，見 saveState）。
const folded = new Set();          // key = fkey(日段內的綱目序號)
const fkey = (sec) => `${cur.key}-${sec}`;

// ── 每日讀經 / 聖經 ──────────────────────────────────────────
// 兩個分頁共用同一個閱讀區與同一套經文顯示（綱目、註解、朗讀）。聖經分頁讀到
// 哪章、在哪個分頁都只存本機、不跨裝置同步（同 App）。查考分頁一律不寫（同 saveState）。
let view = PEEK ? 'daily' : (lsGet(LS_VIEW) === 'bible' ? 'bible' : 'daily');
let bpos = loadBible();
let cur = { key: '', verses: [] };  // 目前頁面上的日段或章：註解展開、綱目收合、朗讀用
let renderTok = 0;                  // 載入中又換頁時，只讓最後一次 render 畫上去

function loadBible() {
  try { const b = JSON.parse(lsGet(LS_BIBLE) || 'null'); if (b && b.ab && b.ch) return b; } catch {}
  return { ab: '創', ch: 1, top: 0 };
}
function saveBible() {
  if (PEEK) return;
  lsSet(LS_BIBLE, JSON.stringify(bpos));
}

function loadState() {
  let s;
  try { s = Object.assign({}, defaults, JSON.parse(localStorage.getItem(LS_STATE) || '{}')); }
  catch { s = Object.assign({}, defaults); }
  // 有同步之前就存下的位置沒有 posAt。給它最小的正值：年代不明，但確實是
  // 使用者讀到的地方，要贏過另一台全新裝置的預設值（posAt 0）。
  if (!s.posAt && (s.startDay !== 1 || s.currentDay !== 1 || s.currentTrack !== 'nt')) s.posAt = 1;
  return s;
}
function saveState() {
  if (PEEK) return;                // 見上：查考分頁不可覆蓋閱讀位置
  // render() 每次都會存檔（標記已讀、捲動也會），只有位置真的變了才算改動
  if (posSig() !== lastPos) { lastPos = posSig(); state.posAt = Date.now(); syncSoon(); }
  try { localStorage.setItem(LS_STATE, JSON.stringify(state)); } catch {}
}

// 聖經座標 -> {day, track}。index.loc 每卷書記錄各天區段的起點，
// 找「最後一個起點 <= 目標」即得。730 筆涵蓋全部 31103 節。
function resolve(abbr, ch, v) {
  const segs = index.loc[abbr];
  if (!segs) return null;
  let best = -1;
  for (let i = 0; i < segs.length; i++) {
    const [c, vv] = segs[i];
    if (c < ch || (c === ch && vv <= v)) best = i; else break;
  }
  return best < 0 ? null : { day: segs[best][2], track: segs[best][3] };
}
function loadRead() {
  try { return new Set(JSON.parse(localStorage.getItem(LS_READ) || '[]')); }
  catch { return new Set(); }
}
function loadStamps() {
  try { return JSON.parse(localStorage.getItem(LS_STAMPS) || '{}') || {}; }
  catch { return {}; }
}
function saveRead() {
  try {
    localStorage.setItem(LS_STAMPS, JSON.stringify(stamps));
    localStorage.setItem(LS_READ, JSON.stringify([...read]));
  } catch {}
}

// ── Day numbering (loop) ─────────────────────────────────────
// 天數就是計畫的天數（拿掉了「設為第一天」，見 defaults 的說明）。
const nextOrig  = (orig) => (orig % TOTAL) + 1;
const prevOrig  = (orig) => ((orig - 2 + TOTAL) % TOTAL) + 1;
const readKey   = (orig, track) => `${orig}-${track}`;
const isRead    = (orig, track) => read.has(readKey(orig, track));

// ── Progress (accumulation, not dates) ───────────────────────
// Total readable portions of a track, and how many are marked read.
const trackTotal = (track) => index.days.filter(d => d[track]).length;
const trackRead  = (track) => index.days.filter(d => d[track] && isRead(d.day, track)).length;

// Where the current day sits inside its Bible book, and how much of that
// book is already read — a near-term milestone, gentler than the 364 total.
function bookProgress(orig, track) {
  const book = index.days[orig - 1][track].book;
  const days = index.days.filter(d => d[track] && d[track].book === book).map(d => d.day);
  return {
    book,
    pos:   days.indexOf(orig) + 1,
    total: days.length,
    readN: days.filter(o => isRead(o, track)).length,
  };
}

// ── Data loading ─────────────────────────────────────────────
async function loadIndex() {
  const r = await fetch('data/index.json');
  index = await r.json();
}
async function loadDay(orig) {
  if (cache.has(orig)) return cache.get(orig);
  const r = await fetch(`data/day-${String(orig).padStart(3, '0')}.json`);
  const d = await r.json();
  cache.set(orig, d);
  return d;
}
function prefetch(orig) {
  loadDay(nextOrig(orig)).catch(() => {});
  loadDay(prevOrig(orig)).catch(() => {});
}

// ── Elements ─────────────────────────────────────────────────
const el = (id) => document.getElementById(id);
const pager = el('pager'), page = el('page');

// ── Render ───────────────────────────────────────────────────
function render(slideDir) { return view === 'bible' ? renderBible(slideDir) : renderDaily(slideDir); }

const trackLabel = (t) => t === 'nt' ? '新約' : '舊約';

// 頂列、底列、分頁列跟著分頁換。每日讀經：日程／天數／切新舊約／前後一天＋標記讀完；
// 聖經：書卷目錄／書卷與章／搜尋／前後一章＋目錄。
function setChrome() {
  const bible = view === 'bible';
  document.body.classList.toggle('bible', bible);
  document.querySelectorAll('#tabs .tab').forEach(b => {
    const on = b.dataset.view === view;
    b.classList.toggle('on', on);
    b.setAttribute('aria-current', on ? 'page' : 'false');
  });
  el('btn-track').hidden = bible;
  el('btn-search').hidden = !bible;
  el('btn-browse').setAttribute('aria-label', bible ? '書卷目錄' : '瀏覽全部日程');
  el('btn-browse').title = bible ? '書卷目錄' : '全部日程';
  el('bar-center').classList.toggle('pick', bible);
  if (bible) { el('bar-center').setAttribute('role', 'button'); el('bar-center').tabIndex = 0; }
  else { el('bar-center').removeAttribute('role'); el('bar-center').removeAttribute('tabindex'); }
}

async function renderDaily(slideDir) {
  const tok = ++renderTok;
  const orig = state.currentDay;
  let day;
  try { day = await loadDay(orig); }
  catch { if (tok === renderTok) page.innerHTML = `<p style="text-align:center;color:var(--ink-soft)">載入失敗，請檢查網路。</p>`; return; }
  if (tok !== renderTok) return;
  setChrome();

  const track = pickTrack(day);
  state.currentTrack = track;
  const t = day[track];

  // top bar (no date — progress, not schedule)
  if (peekView) {
    el('bar-day').textContent = '查考';
    el('bar-ref').textContent = `${index.abbr[PEEK.abbr]} ${PEEK.ch}:${PEEK.v}`;
  } else {
    el('bar-day').textContent = `第 ${orig} 天`;
    el('bar-ref').textContent = t ? t.ref : '（無內容）';
  }
  updateProgress(track);
  // 切換鈕顯示「按下去會到哪」，顏色也是那一約的（同 App）
  const other = track === 'nt' ? 'ot' : 'nt';
  const tk = el('btn-track');
  tk.className = `track-toggle ${other}`;
  tk.textContent = trackLabel(other);
  tk.title = `切換到${trackLabel(other)}`;
  tk.setAttribute('aria-label', tk.title);

  // footer
  el('btn-prev').textContent = '‹ 前一天';
  el('btn-prev').setAttribute('aria-label', '前一天');
  el('btn-next').textContent = '下一天 ›';
  el('btn-next').setAttribute('aria-label', '下一天');
  el('btn-prev').disabled = el('btn-next').disabled = false;
  renderReadBtn();

  // body
  cur = { key: `${orig}-${track}`, verses: t ? t.verses : [] };
  page.innerHTML = buildDayHTML(day, track);
  syncFold();
  page.className = slideDir === 'next' ? 'slide-left' : slideDir === 'prev' ? 'slide-right' : '';
  placeScroll();

  saveState();
  prefetch(orig);
  audioOnRender('daily', cur.key, (t && t.audio) || []);
}

// scroll: 定位高亮 > 還原上次位置 > 回到頂端（三者互斥，不可各自搶捲動）
function placeScroll() {
  if (pendingFlash) {
    const f = pendingFlash; pendingFlash = null;
    flashTo(f.book, f.ch, f.v, f.note);
  } else if (restoreScrollTo != null) {
    pager.scrollTop = restoreScrollTo; restoreScrollTo = null;
  } else {
    pager.scrollTop = 0;
  }
}

function renderReadBtn() {
  const rb = el('btn-read');
  if (view === 'bible') {
    rb.className = 'read-btn toc';
    rb.textContent = '書卷目錄';
    rb.setAttribute('aria-label', '書卷目錄');
    return;
  }
  const done = isRead(state.currentDay, state.currentTrack), label = trackLabel(state.currentTrack);
  rb.className = `read-btn${done ? ' done' : ''}`;
  rb.textContent = done ? `✓ ${label}已讀完` : `標記${label}讀完`;
  rb.setAttribute('aria-label', rb.textContent);
}

// overall accumulation strip under the top bar
function updateProgress(track) {
  const fill = el('progress-fill');
  const total = trackTotal(track), done = trackRead(track);
  fill.className = track;
  fill.style.width = total ? (done / total * 100) + '%' : '0';
}

// choose which track to show: honor stored track if it exists this day
function pickTrack(day) {
  if (day[state.currentTrack]) return state.currentTrack;
  return day.nt ? 'nt' : 'ot';
}

function buildDayHTML(day, track) {
  const t = day[track];
  if (!t) return `<p style="text-align:center;color:var(--ink-soft)">這一天沒有${trackLabel(track)}內容。</p>`;

  // In-page header: book progress (near milestone) + running total (accumulation)
  const bp = bookProgress(day.day, track);
  const total = trackTotal(track), done = trackRead(track);
  const bookPct = bp.total ? Math.round(bp.readN / bp.total * 100) : 0;
  return `<div class="day-head">
      <div class="dh-title">${escapeHTML(bp.book)}</div>
      <div class="dh-bookbar ${track}"><span style="width:${bookPct}%"></span></div>
      <div class="dh-sub">本卷 第 ${bp.pos} / ${bp.total} 天　·　${trackLabel(track)}累積 ${done} / ${total}</div>
    </div>` + passageHTML(t.verses);
}

// 一段經文（一天的日段或聖經的一章）：章標、綱目、經文、展開中的註解。
function passageHTML(verses) {
  // Book name + range live in the fixed top bar; only label books inline when
  // a day spans more than one book (so the two books can be told apart).
  const multiBook = new Set(verses.map(v => v.book)).size > 1;
  let h = '';
  // 綱目與經文是平鋪的兄弟節點：[綱目][經文區塊][綱目][經文區塊]…
  // 每個 .ol-body 記著它屬於哪一條綱目（data-sec），收合就是藏掉 body。
  // 章標、卷標放在 body 之外，全部收合後仍留著當路標。
  let curCh = null, curBook = null;
  let sec = -1, nSec = 0, bodyOpen = false;
  const openBody  = () => { if (!bodyOpen) { h += `<div class="ol-body" data-sec="${sec}">`; bodyOpen = true; } };
  const closeBody = () => { if (bodyOpen) { h += `</div>`; bodyOpen = false; } };
  const heading = (lv, text, carry, at) => { closeBody(); sec = nSec++; h += outlineHTML(sec, lv, text, carry, at); };
  for (const vs of verses) {
    if (vs.book !== curBook) {           // book change within a day (cross-book)
      curBook = vs.book; curCh = null;
      if (multiBook) {
        closeBody();
        h += `<div class="book-mark">${escapeHTML(vs.book)}</div>`;
      }
    }
    if (vs.ch !== curCh) {
      curCh = vs.ch;
      const unit = vs.abbr === '詩' ? '篇' : '章';
      closeBody();
      h += `<div class="ch-mark" data-bk="${escapeHTML(vs.book)}" data-ch="${curCh}">第 ${curCh} ${unit}</div>`;
    }
    for (const [lv, text] of vs.carry || []) heading(lv, text, true);

    const hasNote = vs.notes && vs.notes.length;
    const k = vkey(vs.book, vs.ch, vs.v);
    const open = openNotes.has(k);
    // 綱目可能落在一節的中間（如創1:2「…淵面黑暗。‖神的靈…」），那一節就
    // 切成上下兩塊，各自歸屬不同的綱目。兩塊帶同樣的 data-bk/ch/v。
    let pos = 0, part = 0;
    const chunk = (end) => {
      openBody();
      h += `<p class="verse${hasNote ? ' has-note' : ''}${open ? ' open' : ''}${part ? ' cont' : ''}" data-bk="${escapeHTML(vs.book)}" data-ch="${vs.ch}" data-v="${vs.v}">`
         + `<span class="vn">${vs.v}${part ? '下' : ''}</span><span class="vtext">${markers(escapeHTML(vs.text.slice(pos, end)))}</span></p>`;
      pos = end; part++;
    };
    // 綱目帶著它屬於哪一節的第幾條，朗讀到它時才找得到（見 audioTargets）
    (vs.outline || []).forEach(([at, lv, text], i) => {
      if (at > pos) chunk(at);
      heading(lv, text, false, `data-bk="${escapeHTML(vs.book)}" data-ch="${vs.ch}" data-v="${vs.v}" data-i="${i}"`);
    });
    chunk(vs.text.length);
    // 展開狀態存在 openNotes 而非只在 DOM，否則任何一次 render（例如按
    // 「標記讀完」）都會把使用者展開的註解全部清空。
    if (open) h += notesHTML(vs);
  }
  closeBody();
  return h;
}
// 經文裡的 ¹²³ 是註解標號：另外上色，淡一點不搶經文
const markers = (h) => h.replace(/[⁰¹²³⁴⁵⁶⁷⁸⁹]+/g, m => `<span class="mk">${m}</span>`);

// ── 聖經：按書卷一章一章讀 ───────────────────────────────────
// 一章的內容由涵蓋它的一或兩個日段拼起來（同 App 的 Repository.chapter）。
// 書卷順序與各章節數在 index.chap（apply_bible.py 產生）。
const chapCache = new Map();
let bookOrder = null;
const books = () => bookOrder || (bookOrder = Object.keys(index.chap));
const isOT = (ab) => books().indexOf(ab) < 39;
const unitOf = (ab) => ab === '詩' ? '篇' : '章';

async function loadChapter(ab, ch) {
  const k = `${ab}${ch}`;
  if (chapCache.has(k)) return chapCache.get(k);
  const book = index.abbr[ab], last = index.chap[ab][ch - 1];
  const segs = index.loc[ab];
  // 第 1 節所在的日段（最後一個起點 <= ch:1），加上這章中間才開始的日段
  let first = -1;
  segs.forEach(([c, v], i) => { if (c < ch || (c === ch && v <= 1)) first = i; });
  const parts = segs.filter(([c, v], i) => i === first || (c === ch && v >= 2 && v <= last));
  const days = await Promise.all(parts.map(s => loadDay(s[2])));
  const verses = [], clips = [];
  parts.forEach(([, , , track], i) => {
    const seg = days[i][track];
    if (!seg) return;
    for (const vs of seg.verses) {
      if (vs.abbr !== ab || vs.ch !== ch) continue;
      // 「承接」是日段開頭補的綱目（續），在整章閱讀裡只有章首那一節才有意義
      verses.push(verses.length && vs.carry ? Object.assign({}, vs, { carry: null }) : vs);
    }
    for (const c of seg.audio || []) if (c.bk === book && c.ch === ch) clips.push(c);
  });
  const out = { ab, ch, book, verses, audio: mergeClips(clips) };
  chapCache.set(k, out);
  return out;
}

// 同一章被切在兩天時，兩段音訊合成一段：起點取早的、終點取晚的、提示取聯集
function mergeClips(cs) {
  if (cs.length <= 1) return cs;
  const seen = new Set(), cues = [];
  for (const x of cs.flatMap(c => c.c)) {
    const k = x.join(',');
    if (!seen.has(k)) { seen.add(k); cues.push(x); }
  }
  cues.sort((a, b) => a[0] - b[0]);
  return [Object.assign({}, cs[0], {
    s: Math.min(...cs.map(c => c.s)),
    e: cs.some(c => c.e == null) ? null : Math.max(...cs.map(c => c.e)),
    eof: cs.some(c => c.eof) ? 1 : 0,
    c: cues,
  })];
}

// 正典順序裡的前後一章（跨卷接得上）；到頭了回傳 null
function chapterStep(ab, ch, d) {
  const bs = books();
  let i = bs.indexOf(ab);
  ch += d;
  if (ch < 1) { if (--i < 0) return null; ab = bs[i]; ch = index.chap[ab].length; }
  else if (ch > index.chap[ab].length) { if (++i >= bs.length) return null; ab = bs[i]; ch = 1; }
  return { ab, ch };
}

async function renderBible(slideDir) {
  const tok = ++renderTok;
  const { ab, ch } = bpos;
  let c;
  try { c = await loadChapter(ab, ch); }
  catch { if (tok === renderTok) page.innerHTML = `<p style="text-align:center;color:var(--ink-soft)">載入失敗，請檢查網路。</p>`; return; }
  if (tok !== renderTok) return;
  setChrome();

  const n = index.chap[ab].length;
  el('bar-day').textContent = `聖經 · ${isOT(ab) ? '舊約' : '新約'}`;
  el('bar-ref').textContent = `${c.book} ${ch}`;
  el('bar-center').setAttribute('aria-label', `${c.book} 第 ${ch} ${unitOf(ab)}，點一下選擇書卷`);
  const fill = el('progress-fill');            // 在這卷書裡讀到哪
  fill.className = '';
  fill.style.width = (ch / n * 100) + '%';

  const p = chapterStep(ab, ch, -1), q = chapterStep(ab, ch, 1);
  el('btn-prev').textContent = p ? `‹ ${p.ab} ${p.ch}` : '‹';
  el('btn-prev').setAttribute('aria-label', p ? `上一章：${index.abbr[p.ab]} ${p.ch}` : '沒有上一章');
  el('btn-prev').disabled = !p;
  el('btn-next').textContent = q ? `${q.ab} ${q.ch} ›` : '›';
  el('btn-next').setAttribute('aria-label', q ? `下一章：${index.abbr[q.ab]} ${q.ch}` : '沒有下一章');
  el('btn-next').disabled = !q;
  renderReadBtn();

  cur = { key: `b-${ab}-${ch}`, verses: c.verses };
  page.innerHTML = `<div class="day-head">
      <div class="dh-title">${escapeHTML(c.book)}</div>
      <div class="dh-sub">第 ${ch} / ${n} ${unitOf(ab)}</div>
    </div>` + passageHTML(c.verses);
  syncFold();
  page.className = slideDir === 'next' ? 'slide-left' : slideDir === 'prev' ? 'slide-right' : '';
  placeScroll();

  saveBible();
  if (q) loadChapter(q.ab, q.ch).catch(() => {});
  audioOnRender('bible', cur.key, c.audio);
}

// 打開某一章（從目錄、搜尋、前後一章）。v：要定位高亮的節
function openChapter(ab, ch, dir, v) {
  leavePeek();
  if (view !== 'bible') { rememberScroll(); view = 'bible'; if (!PEEK) lsSet(LS_VIEW, view); }
  bpos = { ab, ch, top: 0 };
  restoreScrollTo = null;
  if (v) pendingFlash = { book: index.abbr[ab], ch, v };
  return render(dir);
}
function stepChapter(d) {
  const t = chapterStep(bpos.ab, bpos.ch, d);
  if (!t) return false;
  openChapter(t.ab, t.ch, d > 0 ? 'next' : 'prev');
  return true;
}

// 換分頁：記住這邊捲到哪，回到那邊時接著讀
function rememberScroll() {
  if (view === 'bible') { bpos.top = pager.scrollTop; saveBible(); }
  else { state.scroll = { day: state.currentDay, track: state.currentTrack, top: pager.scrollTop }; saveState(); }
}
function switchView(v) {
  if (v === view) return;
  rememberScroll();
  view = v;
  if (!PEEK) lsSet(LS_VIEW, v);
  const sc = state.scroll;
  restoreScrollTo = v === 'bible' ? (bpos.top || 0)
    : (sc && sc.day === state.currentDay && sc.track === state.currentTrack ? sc.top || 0 : null);
  render();
}
document.querySelectorAll('#tabs .tab').forEach(b => { b.onclick = () => switchView(b.dataset.view); });

// ── 綱目 ─────────────────────────────────────────────────────
function outlineHTML(sec, lv, text, carry, at) {
  // 「壹　神的創造　一1～二25」以全形空白分段；末段帶數字的是經節範圍
  const parts = text.split('\u3000');
  const range = parts.length >= 3 && /[0-9０-９]/.test(parts[parts.length - 1]) ? parts.pop() : '';
  let title = parts.join('\u3000');
  // 承接自前幾天的綱目：沿用紙本「（續）」的標法
  if (carry && !title.includes('續')) title += '（續）';
  return `<button type="button" class="ol ol-l${lv}${carry ? ' carry' : ''}" data-sec="${sec}" data-lv="${lv}"${at ? ' ' + at : ''}>`
       + `<span class="ol-tw" aria-hidden="true"></span>`
       + `<span class="ol-t">${escapeHTML(title)}${range ? `<span class="ol-r">${escapeHTML(range)}</span>` : ''}</span>`
       + `</button>`;
}

// 綱目恆顯示，收合的只有經文。點一條綱目，收起它底下（含各層子綱目）的
// 經文，子綱目本身留著 —— 所以全部收合後剩下的正是當日的綱目骨架。
function foldScope() {
  const heads = [...page.querySelectorAll('.ol')];
  const bodies = [...page.querySelectorAll('.ol-body')];
  const owns = new Set(bodies.map(b => +b.dataset.sec).filter(i => i >= 0));
  // 某條綱目轄下、且真的帶有經文的綱目（含自己）
  const under = (i) => {
    const lv = +heads[i].dataset.lv, out = [];
    for (let j = i; j < heads.length && (j === i || +heads[j].dataset.lv > lv); j++) {
      if (owns.has(j)) out.push(j);
    }
    return out;
  };
  return { heads, bodies, owns: [...owns], under };
}
const allFolded = (secs) => secs.length > 0 && secs.every(j => folded.has(fkey(j)));
function setFolded(secs, on) {
  for (const j of secs) on ? folded.add(fkey(j)) : folded.delete(fkey(j));
  syncFold();
}
function syncFold() {
  const { heads, bodies, owns, under } = foldScope();
  bodies.forEach(b => b.classList.toggle('folded', folded.has(fkey(b.dataset.sec))));
  heads.forEach((x, i) => {
    const secs = under(i), shut = allFolded(secs);
    // 原始綱目有少數幾條在同一節上連續並列（如啟22:3 的 a、b、c），前幾條
    // 底下沒有經文可收，就不給收合箭頭
    x.classList.toggle('empty', !secs.length);
    x.classList.toggle('folded', shut);
    x.setAttribute('aria-expanded', String(!shut));
  });
  const btn = el('btn-fold');
  btn.hidden = !owns.length;
  const shut = allFolded(owns);
  btn.classList.toggle('on', shut);
  btn.textContent = shut ? '展開' : '收合';
  btn.title = shut ? '展開全部經文' : '收合全部經文，只看綱目';
}
function toggleFold(i) {
  const secs = foldScope().under(i);
  setFolded(secs, !allFolded(secs));
}
function toggleFoldAll() {
  const { owns } = foldScope();
  if (!owns.length) return;
  const shut = allFolded(owns);
  setFolded(owns, !shut);
  if (!shut) pager.scrollTop = 0;      // 收合後內容短很多，從頭看綱目
}

function escapeHTML(s) {
  return s.replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
}

// ── Notes + 引用連結 ─────────────────────────────────────────
function notesHTML(vs) {
  if (!vs.notes || !vs.notes.length) return '';
  return `<div class="notes">` + vs.notes.map(n =>
    `<div class="note" data-label="${escapeHTML(n.label)}">` +
    `<span class="note-label">註${escapeHTML(n.label)}</span>` +
    noteBodyHTML(n) + `</div>`
  ).join('') + `</div>`;
}

// links 的位移是相對於 body 全文，但 body 是以 \n\n 分段渲染的，
// 所以逐段推進累計位移，換算成段內位置。
function noteBodyHTML(n) {
  const links = n.links || [];
  let off = 0, h = '';
  for (const p of n.body.split('\n\n')) {
    h += `<p>${linkify(p, off, links)}</p>`;
    off += p.length + 2;
  }
  return h;
}

function linkify(text, off, links) {
  const end = off + text.length;
  const here = links.filter(l => l[0] >= off && l[1] <= end);
  if (!here.length) return escapeHTML(text);
  let h = '', cur = 0;
  for (const [s, e, ab, ch, v, note] of here) {
    const a = s - off, b = e - off;
    if (a < cur) continue;                       // 保險：重疊就跳過
    h += escapeHTML(text.slice(cur, a));
    const href = `#ref=${encodeURIComponent(`${ab}${ch}:${v}`)}` + (note ? `&n=${note}` : '');
    h += `<a class="ref" href="${href}" target="_blank" rel="noopener">`
       + escapeHTML(text.slice(a, b)) + `</a>`;
    cur = b;
  }
  return h + escapeHTML(text.slice(cur));
}

// 捲到某節並短暫高亮「就是這裡」
// 一節可能被綱目切成兩塊（見 buildDayHTML），註解框接在最後一塊之後
function verseEls(book, ch, v) {
  return [...page.querySelectorAll(
    `.verse[data-bk="${CSS.escape(book)}"][data-ch="${ch}"][data-v="${v}"]`)];
}

function flashTo(book, ch, v, label) {
  const els = verseEls(book, ch, v);
  const t = els[0];
  if (!t) return;
  const shut = els.map(x => x.closest('.ol-body.folded')).filter(Boolean);
  if (shut.length) setFolded(shut.map(b => +b.dataset.sec), false);
  t.scrollIntoView({ block: 'center' });
  if (label) {
    const box = els[els.length - 1].nextElementSibling;
    const nt = box && box.classList.contains('notes')
      && box.querySelector(`.note[data-label="${CSS.escape(label)}"]`);
    if (nt) nt.classList.add('flash');
  }
  els.forEach(x => x.classList.add('flash'));
  setTimeout(() => {
    els.forEach(x => x.classList.remove('flash'));
    page.querySelectorAll('.note.flash').forEach(x => x.classList.remove('flash'));
  }, 1800);
}

// ── Verse note expand (event delegation) ─────────────────────
page.addEventListener('click', (e) => {
  if (e.target.closest('a.ref')) return;      // 引用連結自己開新分頁
  if (Date.now() - pressedAt < 600) return;   // 剛長按「從這節播放」，別再展開註解
  const ol = e.target.closest('.ol');
  if (ol) { toggleFold(+ol.dataset.sec); return; }
  const v = e.target.closest('.verse');
  if (!v) return;
  const k = vkey(v.dataset.bk, +v.dataset.ch, +v.dataset.v);
  const els = verseEls(v.dataset.bk, v.dataset.ch, v.dataset.v);
  const last = els[els.length - 1];
  const existing = last.nextElementSibling;
  if (existing && existing.classList.contains('notes')) {
    existing.remove(); els.forEach(x => x.classList.remove('open')); openNotes.delete(k); return;
  }
  const vs = cur.verses.find(
    x => x.book === v.dataset.bk && x.ch == v.dataset.ch && x.v == v.dataset.v);
  const html = vs && notesHTML(vs);
  if (!html) return;
  els.forEach(x => x.classList.add('open'));
  last.insertAdjacentHTML('afterend', html);
  openNotes.add(k);                            // 讓展開狀態撐過下一次 render
});

// ── Navigation ───────────────────────────────────────────────
// 一離開被查考的那一節，頂部列就回到正常的天數顯示（但 PEEK 的存檔封鎖
// 不解除 —— 這個分頁自始至終都不該覆蓋原分頁的閱讀位置）。
function leavePeek() {
  if (!peekView) return;
  peekView = false;
  document.body.classList.remove('peek');
}
function go(orig, dir) { leavePeek(); state.currentDay = orig; render(dir); }
// 前後一天，或聖經分頁的前後一章
function next() { if (view === 'bible') stepChapter(1); else go(nextOrig(state.currentDay), 'next'); }
function prev() { if (view === 'bible') stepChapter(-1); else go(prevOrig(state.currentDay), 'prev'); }

function toggleTrack() {
  if (view !== 'daily') return;
  const day = cache.get(state.currentDay);
  const other = state.currentTrack === 'nt' ? 'ot' : 'nt';
  if (!day[other]) { toast(`這一天沒有${other === 'nt' ? '新約' : '舊約'}`); return; }
  leavePeek();
  state.currentTrack = other;
  render();
}

function toggleRead() {
  if (view !== 'daily') return;
  const orig = state.currentDay, track = state.currentTrack;
  const k = readKey(orig, track);
  const label = track === 'nt' ? '新約' : '舊約';
  stamps[k] = Date.now();
  if (read.has(k)) { read.delete(k); toast(`已取消：${label}`); }
  else {
    read.add(k);
    const bp = bookProgress(orig, track);            // readN now includes this day
    if (bp.readN === bp.total) toast(`🎉 ${bp.book} 讀完了！`);
    else toast(`✓ 標記${label}讀完`);
  }
  saveRead();
  syncSoon();
  render();
}

el('btn-next').onclick = next;
el('btn-prev').onclick = prev;
el('btn-track').onclick = toggleTrack;
el('btn-read').onclick = () => (view === 'bible' ? openBooks() : toggleRead());
el('btn-fold').onclick = toggleFoldAll;
el('btn-search').onclick = openSearch;
el('btn-text').onclick = openSettings;
el('bar-center').onclick = () => { if (view === 'bible') openBooks(); };
el('bar-center').onkeydown = (e) => { if (view === 'bible' && (e.key === 'Enter' || e.key === ' ')) { e.preventDefault(); openBooks(); } };

// keyboard
const LAYERS = ['link', 'settings', 'search', 'books', 'browse'];   // 上層的先關
window.addEventListener('keydown', (e) => {
  const open = LAYERS.find(id => !el(id).hidden);
  if (open) {
    if (e.key === 'Escape' && open !== 'link') closeLayer(open);
    return;
  }
  if (e.target.closest && e.target.closest('input, textarea')) return;
  if (e.key === 'ArrowRight') next();
  else if (e.key === 'ArrowLeft') prev();
  else if (e.key === 't' || e.key === 'T') toggleTrack();
  else if (e.key === 'o' || e.key === 'O') toggleFoldAll();
  else if (e.key === 'p' || e.key === 'P') togglePlay();
});

// ── Scroll persistence (throttled) ───────────────────────────
let scrollTimer = null;
pager.addEventListener('scroll', () => {
  if (scrollTimer) return;
  scrollTimer = setTimeout(() => {
    scrollTimer = null;
    if (view === 'bible') { bpos.top = pager.scrollTop; saveBible(); return; }
    state.scroll = { day: state.currentDay, track: state.currentTrack, top: pager.scrollTop };
    saveState();
  }, 220);
}, { passive: true });

// ── Browse ───────────────────────────────────────────────────
let browseTrack = 'nt';
function openBrowse() {
  browseTrack = state.currentTrack;
  renderBrowse();
  el('browse').hidden = false;
  loadFirebase().catch(() => {});      // 先載好，按登入時才能同步開視窗（見 btn-sync）
}
function closeBrowse() { el('browse').hidden = true; }

function renderBrowse() {
  el('browse-track').textContent = browseTrack === 'nt' ? '看新約' : '看舊約';
  const total = trackTotal(browseTrack), done = trackRead(browseTrack);
  const pct = total ? Math.round(done / total * 100) : 0;
  el('browse-progress').innerHTML =
    `<div class="bp-bar ${browseTrack}"><span style="width:${pct}%"></span></div>` +
    `<div class="bp-txt">${trackLabel(browseTrack)} 已讀 ${done} / ${total}（${pct}%）</div>`;
  let html = '';
  for (let orig = 1; orig <= TOTAL; orig++) {
    const tk = index.days[orig - 1][browseTrack];
    if (!tk) continue;
    const done = isRead(orig, browseTrack);
    const isCur = orig === state.currentDay;
    html += `<div class="card${isCur ? ' is-current' : ''}">
      <div class="card-main" data-orig="${orig}">
        <div class="card-day">第 ${orig} 天${isCur ? ' · <span class="cur-tag">閱讀中</span>' : ''}</div>
        <div class="card-ref">${tk.ref}<span class="rmark ${done ? 'read' : 'unread'}">${done ? '✓ 已讀' : '未讀'}</span></div>
      </div>
    </div>`;
  }
  el('browse-list').innerHTML = html;
}

el('browse-list').addEventListener('click', (e) => {
  const main = e.target.closest('.card-main');
  if (!main) return;
  leavePeek();
  state.currentDay = +main.dataset.orig;
  state.currentTrack = browseTrack;
  closeBrowse(); render();
});
el('browse-track').onclick = () => {
  browseTrack = browseTrack === 'nt' ? 'ot' : 'nt';
  renderBrowse();
};
el('btn-browse').onclick = () => (view === 'bible' ? openBooks() : openBrowse());
el('btn-close').onclick = closeBrowse;

// ── 書卷目錄 ─────────────────────────────────────────────────
// 舊約／新約分頁，點書卷展開章號格子，點章去讀（同 App 的 BookPickerScreen）
let booksTab = 'ot', booksOpen = null;
function openBooks() {
  booksTab = isOT(bpos.ab) ? 'ot' : 'nt';
  booksOpen = bpos.ab;
  renderBooks();
  el('books').hidden = false;
  const o = el('books-list').querySelector('.book.open');
  if (o) o.scrollIntoView({ block: 'start' });
}
function closeBooks() { el('books').hidden = true; }
function renderBooks() {
  el('books-ot').classList.toggle('on', booksTab === 'ot');
  el('books-nt').classList.toggle('on', booksTab === 'nt');
  el('books-ot').setAttribute('aria-selected', String(booksTab === 'ot'));
  el('books-nt').setAttribute('aria-selected', String(booksTab === 'nt'));
  let h = '';
  for (const ab of books()) {
    if ((isOT(ab) ? 'ot' : 'nt') !== booksTab) continue;
    const n = index.chap[ab].length, open = ab === booksOpen;
    h += `<div class="book${open ? ' open' : ''}">`
       + `<button class="book-row" data-book="${ab}" aria-expanded="${open}">`
       + `<span class="b-ab">${ab}</span><span class="b-name">${escapeHTML(index.abbr[ab])}</span>`
       + `<span class="b-n">${n} ${unitOf(ab)}</span><span class="b-tw" aria-hidden="true">${open ? '▴' : '▾'}</span></button>`;
    if (open) {
      h += `<div class="ch-grid">`;
      for (let c = 1; c <= n; c++) {
        const isCur = ab === bpos.ab && c === bpos.ch;
        h += `<button data-ab="${ab}" data-ch="${c}"${isCur ? ' class="cur" aria-current="true"' : ''}>${c}</button>`;
      }
      h += `</div>`;
    }
    h += `</div>`;
  }
  el('books-list').innerHTML = h;
}
el('books-list').addEventListener('click', (e) => {
  const row = e.target.closest('.book-row');
  if (row) {
    booksOpen = booksOpen === row.dataset.book ? null : row.dataset.book;
    renderBooks();
    const o = el('books-list').querySelector('.book.open');
    if (o) o.scrollIntoView({ block: 'nearest' });
    return;
  }
  const b = e.target.closest('.ch-grid button');
  if (!b) return;
  closeBooks();
  openChapter(b.dataset.ab, +b.dataset.ch);
});
el('books-ot').onclick = () => { booksTab = 'ot'; renderBooks(); el('books-list').scrollTop = 0; };
el('books-nt').onclick = () => { booksTab = 'nt'; renderBooks(); el('books-list').scrollTop = 0; };
el('books-close').onclick = closeBooks;
el('books-search').onclick = openSearch;

// ── 搜尋 ─────────────────────────────────────────────────────
// 多個詞用空白隔開＝都要出現；輸入「約3:16」「詩23」這類位置則給「前往」（同 App）。
// 全本經文 data/bible.tsv（apply_bible.py 產生）只在第一次搜尋時才載。
const SHOW_MAX = 500;
let bibleLines = null, bibleLoading = null, sScope = '', sTimer = null;
function loadBibleText() {
  return bibleLoading || (bibleLoading = fetch('data/bible.tsv')
    .then(r => { if (!r.ok) throw new Error(r.status); return r.text(); })
    .then(t => (bibleLines = t.split('\n').map(l => l.split('\t'))))
    .catch(e => { bibleLoading = null; throw e; }));
}
function openSearch() {
  el('search').hidden = false;
  el('search-clear').hidden = !el('search-q').value;
  el('search-q').focus();
  el('search-q').select();
  loadBibleText().catch(() => {});
  renderSearch();
}
function closeSearch() { el('search').hidden = true; }

// 「約3:16」「約翰福音 3」「詩23」「約 3 16」→ {ab, ch, v}；簡稱與全名都收
function parseRef(q) {
  const m = /^\s*(\D+?)\s*(\d+)(?:\s*[:：章篇\s]\s*(\d+)\s*節?)?\s*$/.exec(q);
  if (!m) return null;
  const name = m[1].trim();
  const ab = index.chap[name] ? name : books().find(k => index.abbr[k] === name);
  if (!ab) return null;
  const ch = +m[2], chs = index.chap[ab];
  if (ch < 1 || ch > chs.length) return null;
  const v = m[3] ? +m[3] : 1;
  if (v < 1 || v > chs[ch - 1]) return null;
  return { ab, ch, v };
}
function markTerms(text, terms) {
  const on = new Uint8Array(text.length);
  for (const t of terms) {
    for (let i = text.indexOf(t); i >= 0; i = text.indexOf(t, i + t.length)) on.fill(1, i, i + t.length);
  }
  let h = '';
  for (let i = 0; i < text.length;) {
    let j = i;
    while (j < text.length && on[j] === on[i]) j++;
    const seg = escapeHTML(text.slice(i, j));
    h += on[i] ? `<mark>${seg}</mark>` : seg;
    i = j;
  }
  return h;
}
async function renderSearch() {
  document.querySelectorAll('.search-scope .chip-sel').forEach(b => {
    b.classList.toggle('on', b.dataset.scope === sScope);
    b.setAttribute('aria-pressed', String(b.dataset.scope === sScope));
  });
  const q = el('search-q').value, list = el('search-list');
  const terms = q.trim().split(/\s+/).filter(Boolean);
  const r = terms.length ? parseRef(q) : null;
  let h = r ? `<button class="s-jump" data-ab="${r.ab}" data-ch="${r.ch}" data-v="${r.v}">前往 ${escapeHTML(index.abbr[r.ab])} ${r.ch}:${r.v}</button>` : '';
  if (!terms.length) { list.innerHTML = `<div class="s-count">多個詞用空白隔開，表示都要出現</div>`; return; }
  if (!bibleLines) {
    list.innerHTML = h + `<div class="s-count">載入經文中…</div>`;
    try { await loadBibleText(); } catch { list.innerHTML = h + `<div class="s-count">經文載入失敗，請檢查網路</div>`; return; }
    if (el('search-q').value !== q) return;      // 載入期間又改了字，交給下一輪
  }
  const hits = bibleLines.filter(l => l.length > 5 && (!sScope || (isOT(l[0]) ? 'ot' : 'nt') === sScope)
                                     && terms.every(t => l[5].includes(t)));
  if (hits.length) h += `<div class="s-count">共 ${hits.length} 節${hits.length > SHOW_MAX ? `，顯示前 ${SHOW_MAX} 節` : ''}</div>`;
  else if (!r) h += `<div class="s-count">找不到「${escapeHTML(q.trim())}」</div>`;
  for (const l of hits.slice(0, SHOW_MAX)) {
    h += `<button class="s-hit" data-ab="${l[0]}" data-ch="${l[1]}" data-v="${l[2]}">`
       + `<span class="s-ref">${escapeHTML(index.abbr[l[0]])} ${l[1]}:${l[2]}</span>${markTerms(l[5], terms)}</button>`;
  }
  list.innerHTML = h;
  list.scrollTop = 0;
}
el('search-q').addEventListener('input', () => {
  el('search-clear').hidden = !el('search-q').value;
  clearTimeout(sTimer); sTimer = setTimeout(renderSearch, 250);
});
el('search-clear').onclick = () => {
  el('search-q').value = ''; el('search-clear').hidden = true;
  renderSearch(); el('search-q').focus();
};
el('search-q').addEventListener('keydown', (e) => {
  if (e.key !== 'Enter') return;
  clearTimeout(sTimer);
  renderSearch();
  el('search-q').blur();                         // 手機上收起鍵盤，看得到結果
});
document.querySelectorAll('.search-scope .chip-sel').forEach(b => {
  b.onclick = () => { sScope = b.dataset.scope; renderSearch(); };
});
el('search-list').addEventListener('click', (e) => {
  const b = e.target.closest('.s-hit, .s-jump');
  if (!b) return;
  closeSearch(); closeBooks();
  openChapter(b.dataset.ab, +b.dataset.ch, null, +b.dataset.v);
});
el('search-close').onclick = closeSearch;

// ── 閱讀設定 ─────────────────────────────────────────────────
// 主題、字體大小、行距、字型（同 App 的 ReaderSettingsSheet；配色理由見 style.css 檔頭）。
// 存在自己的 key，不放 state：不是閱讀位置，查考分頁改了也無妨，也不跨裝置同步。
const PREF_DEF = { theme: 'system', size: 18, lh: 1.8, serif: false };
let prefs = loadPrefs();
const THEMES = [['system', '跟隨系統'], ['paper', '米白'], ['sepia', '護眼'], ['night', '夜間'], ['black', '純黑']];
const SWATCH = { paper: ['#f6f1e7', '#2b2620'], sepia: ['#f1e7d0', '#3a2e20'], night: ['#1c1a16', '#dcd5c7'], black: ['#000000', '#bdb6a8'] };
const darkMQ = window.matchMedia('(prefers-color-scheme: dark)');
function loadPrefs() {
  try { return Object.assign({}, PREF_DEF, JSON.parse(lsGet(LS_PREFS) || '{}')); }
  catch { return Object.assign({}, PREF_DEF); }
}
function applyPrefs() {
  const r = document.documentElement;
  if (prefs.theme === 'system' || !SWATCH[prefs.theme]) delete r.dataset.theme;
  else r.dataset.theme = prefs.theme;
  r.style.setProperty('--fs', prefs.size + 'px');
  r.style.setProperty('--lh', String(prefs.lh));
  r.classList.toggle('serif', !!prefs.serif);
  // 手機瀏覽器的網址列顏色跟著頂列
  const meta = document.querySelector('meta[name="theme-color"]');
  if (meta) meta.content = getComputedStyle(r).getPropertyValue('--paper-2').trim();
}
function setPref(k, v) {
  prefs[k] = v;
  lsSet(LS_PREFS, JSON.stringify(prefs));
  applyPrefs();
  renderSettings();
}
function openSettings() { renderSettings(); el('settings').hidden = false; }
function closeSettings() { el('settings').hidden = true; }
function renderSettings() {
  el('set-themes').innerHTML = THEMES.map(([k, label]) => {
    const [bg, ink] = SWATCH[k === 'system' ? (darkMQ.matches ? 'night' : 'paper') : k];
    const on = prefs.theme === k;
    return `<button class="swatch${on ? ' on' : ''}" data-theme-key="${k}" aria-pressed="${on}">`
         + `<span class="sw" style="background:${bg};color:${ink}">文</span>${label}</button>`;
  }).join('');
  el('set-size').value = prefs.size;
  el('set-size-v').textContent = prefs.size;
  el('set-size-reset').disabled = prefs.size === PREF_DEF.size;
  el('set-lh').querySelectorAll('button').forEach(b => b.classList.toggle('on', Math.abs(+b.dataset.lh - prefs.lh) < .01));
  el('set-font').querySelectorAll('button').forEach(b => b.classList.toggle('on', (b.dataset.serif === '1') === !!prefs.serif));
}
el('set-themes').addEventListener('click', (e) => {
  const b = e.target.closest('.swatch');
  if (b) setPref('theme', b.dataset.themeKey);
});
el('set-size').addEventListener('input', () => setPref('size', +el('set-size').value));
el('set-size-reset').onclick = () => setPref('size', PREF_DEF.size);
el('set-lh').addEventListener('click', (e) => { const b = e.target.closest('button'); if (b) setPref('lh', +b.dataset.lh); });
el('set-font').addEventListener('click', (e) => { const b = e.target.closest('button'); if (b) setPref('serif', b.dataset.serif === '1'); });
el('set-close').onclick = closeSettings;
el('settings').addEventListener('click', (e) => { if (e.target === el('settings')) closeSettings(); });
darkMQ.addEventListener('change', () => { applyPrefs(); if (!el('settings').hidden) renderSettings(); });
applyPrefs();

function closeLayer(id) {
  ({ settings: closeSettings, search: closeSearch, books: closeBooks, browse: closeBrowse })[id]();
}

// ── Toast ────────────────────────────────────────────────────
let toastTimer = null;
function toast(msg) {
  const t = el('toast');
  t.textContent = msg; t.hidden = false;
  requestAnimationFrame(() => t.classList.add('show'));
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => {
    t.classList.remove('show');
    setTimeout(() => { t.hidden = true; }, 300);
  }, 2200);
}

// ── 跨分頁同步 ───────────────────────────────────────────────
// 開新分頁查考成為常態後，兩個分頁各自 saveRead() 會整包互相覆蓋。
function refreshReadUI() {
  if (view !== 'daily') return;             // 聖經分頁的進度條是「本卷讀到第幾章」
  updateProgress(state.currentTrack);
  renderReadBtn();
}
window.addEventListener('storage', (e) => {
  if (e.key === LS_PREFS) { prefs = loadPrefs(); applyPrefs(); if (!el('settings').hidden) renderSettings(); return; }
  if (e.key !== LS_READ && e.key !== LS_STAMPS) return;
  read = loadRead();
  stamps = loadStamps();
  refreshReadUI();
  syncSoon();                      // 查考分頁不連雲端，它標的已讀由原分頁代傳
});

// ── 跨裝置同步（Firebase，選用）──────────────────────────────
// localStorage 仍是唯一的真相來源，雲端只是另一份拿來合併的副本。沒設定
// firebase-config.js、沒登入、離線時，閱讀器的行為完全不變。
//
// 合併規則：
//   已讀標記 —— 逐筆比時間戳，新的贏。不可取聯集：取消已讀會在另一台復活。
//              時間戳相同時已讀贏；舊資料沒有時間戳，一律當 0，所以兩台
//              舊裝置第一次登入的結果正好是聯集。
//   閱讀位置 —— startDay/currentDay/currentTrack 整組比 posAt，新的贏。
//              例外是剛登入的第一次同步：這台和帳號各有各的位置時，時間戳
//              分不出誰才是真正的進度（在新裝置上隨手翻兩頁就會比讀了
//              23 天的舊位置「新」），所以問使用者，見 askLink()。
//   捲動位置 —— 不同步。px 在手機與電腦上對不到同一處。
//
// 查考分頁完全不碰雲端（loadFirebase 單點擋掉），理由同 saveState 的 guard。
const FB_CFG = window.FIREBASE_CONFIG || null;
const FB_VER = '12.4.0';
let fb = null, fbLoading = null;   // SDK 只在登入過或打開日程頁時才載
let user = null;
let expectUser = false;            // 這台登入過，等 SDK 回報登入狀態中
let syncTimer = null, syncBusy = false, syncAgain = false, syncErr = false;

function loadFirebase() {
  if (!FB_CFG || PEEK) return Promise.resolve(null);
  return fbLoading || (fbLoading = (async () => {
    const base = `https://www.gstatic.com/firebasejs/${FB_VER}/firebase-`;
    const [app, auth, fs] = await Promise.all(
      ['app', 'auth', 'firestore-lite'].map(m => import(`${base}${m}.js`)));
    const { emulator, googleClientId, ...cfg } = FB_CFG;
    const a = app.initializeApp(cfg);
    const f = { auth: auth.getAuth(a), db: fs.getFirestore(a), authApi: auth, fs };
    if (emulator) {                // 本機測試：firebase emulators:start（見 CLAUDE.md）
      auth.connectAuthEmulator(f.auth, 'http://127.0.0.1:9099', { disableWarnings: true });
      fs.connectFirestoreEmulator(f.db, '127.0.0.1', 8088);
    }
    auth.onAuthStateChanged(f.auth, (u) => {
      user = u; expectUser = false;
      try {
        if (!u) localStorage.removeItem(LS_SYNC);
        else if (!localStorage.getItem(LS_SYNC)) localStorage.setItem(LS_SYNC, 'link');
      } catch {}
      renderSync();
      if (u) syncNow();
    });
    return fb = f;
  })().catch((e) => { fbLoading = null; throw e; }));
}

const validMark = (k) => { const m = /^([1-9]\d{0,2})-(nt|ot)$/.exec(k); return !!m && +m[1] <= TOTAL; };
const validDay  = (n) => Number.isInteger(n) && n >= 1 && n <= TOTAL;

// 把雲端那份併進本機；回傳要寫回雲端的整份文件，雲端已是最新則回傳 null。
function mergeRemote(remote) {
  const rMarks = (remote && remote.marks) || {}, rPos = (remote && remote.pos) || {};
  let push = !remote, marksChanged = false;

  for (const k of new Set([...read, ...Object.keys(stamps), ...Object.keys(rMarks)])) {
    if (!validMark(k)) continue;
    const lr = read.has(k), lt = stamps[k] || 0;
    const rr = !!(rMarks[k] && rMarks[k].r), rt = +(rMarks[k] && rMarks[k].t) || 0;
    if (rt > lt || (rt === lt && rr && !lr)) {
      rr ? read.add(k) : read.delete(k);
      if (rt) stamps[k] = rt;
      marksChanged = true;
    } else if (lt > rt || lr !== rr) push = true;
  }

  const lt = state.posAt || 0, rt = +rPos.at || 0;
  const rValid = validDay(rPos.startDay) && validDay(rPos.currentDay) &&
                 (rPos.currentTrack === 'nt' || rPos.currentTrack === 'ot');
  const rSig = `${rPos.startDay}|${rPos.currentDay}|${rPos.currentTrack}`;
  let moved = false, hold = false;
  if (linking() && rValid && lt > 0 && rt > 0 && rSig !== posSig()) {
    hold = true;                   // 兩邊都動過位置：先擱著，等使用者選
    askLink(rPos);
  } else if (rt > lt && rValid) {
    const before = posSig();
    state.startDay = rPos.startDay;
    state.currentDay = rPos.currentDay;
    state.currentTrack = rPos.currentTrack;
    state.posAt = rt;
    lastPos = posSig();            // 這是別台的改動，不可在 saveState 被蓋成現在
    moved = lastPos !== before;
    if (moved) state.scroll = {};
    saveState();
  } else if (lt > rt) push = true;
  if (!hold) linked();

  if (marksChanged) saveRead();
  if (moved) {
    const msg = `已接續其他裝置的進度：第 ${state.currentDay} 天 · ${trackLabel(state.currentTrack)}`;
    // 正在讀聖經分頁就不重畫（會把捲動位置歸零），回到每日讀經時自然是新位置
    if (view === 'daily') render().then(() => toast(msg)); else toast(msg);
  } else if (marksChanged) refreshReadUI();
  if ((moved || marksChanged) && !el('browse').hidden) renderBrowse();

  if (!push) return null;
  const marks = {};
  for (const k of new Set([...read, ...Object.keys(stamps)])) {
    if (validMark(k)) marks[k] = { r: read.has(k), t: stamps[k] || 0 };
  }
  // 位置擱著時，已讀照常上傳，雲端的位置原封不動寫回去
  const p = hold ? { ...rPos, posAt: rt } : state;
  return { v: 1, marks, pos: {
    startDay: p.startDay, currentDay: p.currentDay,
    currentTrack: p.currentTrack, at: p.posAt || 0,
  } };
}

// 剛登入、這台和帳號的位置不一樣時問一次。已讀標記不受影響，兩邊照常合併。
// 選擇只是調整本機的 posAt，讓下一輪同步照平常的「新的贏」得出使用者要的結果。
const linking = () => { try { return localStorage.getItem(LS_SYNC) === 'link'; } catch { return false; } };
function linked() { try { if (linking()) localStorage.setItem(LS_SYNC, '1'); } catch {} }
function posLabel(p) {
  const t = index.days[p.currentDay - 1][p.currentTrack];
  return `第 ${p.currentDay} 天 · ${t ? t.ref : trackLabel(p.currentTrack)}`;
}
function askLink(rPos) {
  el('link-local').textContent = `這台裝置：${posLabel(state)}`;
  el('link-remote').textContent = `帳號裡的：${posLabel(rPos)}`;
  el('link').hidden = false;
}
function chooseLink(keepLocal) {
  state.posAt = keepLocal ? Date.now() : 0;
  saveState();
  linked();
  el('link').hidden = true;
  syncNow();
}
el('link-local').onclick  = () => chooseLink(true);
el('link-remote').onclick = () => chooseLink(false);

// 每次都是「拉 → 併 → 有差才寫」，所以重複呼叫是安全的。
async function syncNow() {
  clearTimeout(syncTimer); syncTimer = null;
  if (!user) return;
  if (syncBusy) { syncAgain = true; return; }
  syncBusy = true;
  try {
    const { doc, getDoc, setDoc } = fb.fs;
    const ref = doc(fb.db, 'progress', user.uid);
    const snap = await getDoc(ref);
    const out = mergeRemote(snap.exists() ? snap.data() : null);
    if (out) await setDoc(ref, out);
    syncErr = false;
  } catch (e) {
    syncErr = true;
    console.warn('同步失敗', e);
  }
  syncBusy = false;
  renderSync();
  if (syncAgain) { syncAgain = false; syncSoon(); }
}
function syncSoon() {
  if (!user) return;
  clearTimeout(syncTimer);
  syncTimer = setTimeout(syncNow, 2500);
}

// 回到分頁時拉一次（另一台可能讀過了）；離開時把還沒送出的變更趕快送掉
function syncWake() {
  if (user) syncNow();
  else if (expectUser) loadFirebase().catch(() => {});   // 開機時離線沒載到 SDK
}
document.addEventListener('visibilitychange', () => {
  if (document.visibilityState === 'visible') syncWake();
  else if (syncTimer) syncNow();
});
window.addEventListener('online', syncWake);

function renderSync() {
  if (!FB_CFG || PEEK) return;
  el('sync').hidden = false;
  el('sync-txt').textContent =
    user ? `${syncErr ? '同步失敗，會自動重試' : '已開啟跨裝置同步'} · ${user.email || ''}`
         : expectUser ? '同步連線中…' : '登入後，閱讀進度會跨裝置同步';
  const btn = el('btn-sync');
  btn.hidden = !user && expectUser;
  btn.textContent = user ? '登出' : '以 Google 登入';
}
el('btn-sync').onclick = async () => {
  try {
    if (user) {
      await fb.authApi.signOut(fb.auth);
      oneTapOff();                 // 自己登出的人，下次開頁別再跳出來問
      toast('已登出，這台裝置的進度仍保留');
      return;
    }
    // Safari 只准在點擊的同一拍開視窗；SDK 若還沒載完，await 之後就會被擋，
    // 所以 openBrowse 先預載，這裡的 await 只是保底。
    const f = fb || await loadFirebase();
    await f.authApi.signInWithPopup(f.auth, new f.authApi.GoogleAuthProvider());
  } catch (e) {
    const code = e && e.code;
    if (code === 'auth/popup-closed-by-user' || code === 'auth/cancelled-popup-request') return;
    toast(code === 'auth/popup-blocked' ? '登入視窗被擋下，請再按一次' : '登入失敗，請稍後再試');
  }
};

// ── Google One Tap ───────────────────────────────────────────
// 一進頁面就浮出的「以 XXX 的身分繼續」。只給還沒登入過的裝置看，而且只問
// 一次：關掉就記在 LS_ONETAP，之後要登入走日程頁的按鈕。查考分頁不問。
// 這裡只載 Google 的登入腳本；Firebase SDK 等使用者真的點了才載。
function oneTapOff() { try { localStorage.setItem(LS_ONETAP, 'off'); } catch {} }
function offerOneTap() {
  if (!FB_CFG || !FB_CFG.googleClientId || PEEK || expectUser) return;
  try { if (localStorage.getItem(LS_ONETAP)) return; } catch { return; }
  const s = document.createElement('script');
  s.src = 'https://accounts.google.com/gsi/client';
  s.async = true;
  s.onload = () => {
    google.accounts.id.initialize({
      client_id: FB_CFG.googleClientId,
      use_fedcm_for_prompt: true,
      callback: async (resp) => {
        try {
          const f = await loadFirebase();
          await f.authApi.signInWithCredential(
            f.auth, f.authApi.GoogleAuthProvider.credential(resp.credential));
          toast('已登入，閱讀進度會跨裝置同步');
        } catch (e) {
          console.warn('One Tap 登入失敗', e);
          toast('登入失敗，請稍後再試');
        }
      },
    });
    // FedCM 下只剩 skipped / dismissed 兩種通知可查；skipped = 使用者按了關閉
    google.accounts.id.prompt((n) => { if (n.isSkippedMoment()) oneTapOff(); });
  };
  document.head.appendChild(s);
}

// ── 朗讀音檔 ─────────────────────────────────────────────────
// 音檔與時間軸來自網上聖經恢復本（recoveryversion.twgbr.org），一章一個 mp3。
// 每個日段的 audio 是依序要播的片段（日段跨幾章就幾段），各帶 [起, 迄, 節,
// 種類, 序] 的提示，由 apply_audio.py 編進 docs/data，格式見該檔檔頭。
// 播放中每 100ms 用 currentTime 找提示、替經文/綱目/章標題加 .speaking。
//
// 偏好（自動下一天、語速）存在自己的 key，不放 state：它們不是閱讀位置，
// 查考分頁改了也無妨，也不必跨裝置同步。
const AUDIO_BASE = 'https://plan.bible365.today/plan/mp3/bible/';
const LS_AUTONEXT = 'blr:autonext';
const LS_RATE = 'blr:rate';
const LEAD = 0.18;                 // 提示比實際發音略早，晚一點才換高亮
const RATES = [1, 1.25, 1.5, 2, 0.75];
const audio = new Audio();
audio.preload = 'none';
const ap = {
  key: null,                       // 目前載的是哪一段：日段 `${day}-${track}` 或章 `b-${ab}-${ch}`
  view: 'daily',                   // 這段是哪個分頁的
  clips: [], i: 0, src: '',
  want: false,                     // 使用者要它播（換日時據此決定要不要接著播）
  sig: '', els: [],                // 目前高亮的提示與元素
  timer: null,
  holdUntil: 0,                    // 換檔、換日時自己發的 pause 不算使用者暫停
};
let autoNext = lsGet(LS_AUTONEXT) === '1';
let rate = +lsGet(LS_RATE) || 1;
let manualScrollAt = 0;            // 使用者自己捲過頁面 -> 暫停跟讀捲動
let pressedAt = 0;                 // 長按「從這節播放」的時間，用來吃掉隨後的 click

function lsGet(k) { try { return localStorage.getItem(k); } catch { return null; } }
function lsSet(k, v) { try { localStorage.setItem(k, v); } catch {} }

const clipEnd = (c) => c.e != null ? c.e : (c === ap.clips[ap.i] && audio.duration) || c.s;
const clipLen = (c) => Math.max(0, clipEnd(c) - c.s);
const dayLen = () => ap.clips.reduce((n, c) => n + clipLen(c), 0);
function dayPos() {
  let n = 0;
  for (let j = 0; j < ap.i; j++) n += clipLen(ap.clips[j]);
  const c = ap.clips[ap.i];
  return c ? n + Math.max(0, Math.min(audio.currentTime, clipEnd(c)) - c.s) : 0;
}

// render() 的尾巴：換了日段（或章）就換片段；使用者原本在聽，就接著播新的這一段。
// 換到另一個分頁則停下：每日讀經與聖經各播各的，不會一切分頁就換成另一段在唸。
function audioOnRender(v, key, clips) {
  el('player').hidden = !clips.length;
  if (key !== ap.key) {
    const keep = ap.want && ap.view === v;
    stopAudio();
    ap.key = key;
    ap.view = v;
    ap.clips = clips;
    if (keep && ap.clips.length) playClip(0);
  }
  ap.sig = '';                     // render 重建了 DOM，高亮要重新套上
  if (ap.src) highlight(true);
  updatePlayer();
}

function stopAudio() {
  audio.pause();
  ap.want = false; ap.i = 0; ap.src = '';
  audio.removeAttribute('src'); audio.load();
  clearHighlight();
  stopTick();
}

// 從第 i 段的 at 秒開始播。換檔時用 #t= 讓瀏覽器直接從那裡開始抓，
// play() 也必須在點擊的同一拍呼叫（iOS），所以不等 loadedmetadata。
function playClip(i, at) {
  const c = ap.clips[i];
  if (!c) return;
  ap.i = i; ap.want = true;
  const start = at != null ? at : c.s;
  const src = AUDIO_BASE + c.f + '.mp3';
  if (src !== ap.src) {
    ap.src = src;
    ap.holdUntil = Date.now() + 1500;
    clearHighlight();              // 換章了，上一章最後一節別一直亮著
    audio.src = src + (start > 0 ? `#t=${start}` : '');
    audio.addEventListener('loadedmetadata', () => {
      if (Math.abs(audio.currentTime - start) > 0.5) audio.currentTime = start;
    }, { once: true });
  } else {
    audio.currentTime = start;
  }
  audio.defaultPlaybackRate = audio.playbackRate = rate;
  const p = audio.play();
  if (p) p.catch((e) => { if (e.name !== 'AbortError') { ap.want = false; updatePlayer(); } });
  ap.sig = '';
  setMediaMeta();
  updatePlayer();
}

function togglePlay() {
  if (!ap.clips.length) return;
  if (!audio.paused) { ap.want = false; audio.pause(); return; }
  if (!ap.src) { playClip(0); return; }
  ap.want = true;
  audio.play().catch(() => { ap.want = false; updatePlayer(); });
}

// 一段播完：下一段；整天（整章）播完：自動下一天（下一章）或停下
function advance() {
  if (ap.i + 1 < ap.clips.length) { playClip(ap.i + 1); return; }
  const bible = view === 'bible';
  if (autoNext && (!bible || chapterStep(bpos.ab, bpos.ch, 1))) {
    // ap.want 仍為 true，render 換到下一段時 audioOnRender 會接著播
    ap.holdUntil = Date.now() + 1500;
    audio.pause();
    next();
    toast(bible ? `自動播放下一${unitOf(bpos.ab)}：${index.abbr[bpos.ab]} ${bpos.ch}`
                : `自動播放下一天：第 ${state.currentDay} 天`);
  } else {
    stopAudio();
    updatePlayer();
  }
}

function tick() {
  const c = ap.clips[ap.i];
  if (!c || !ap.src) return;
  // 唸到章末的片段（eof）播到檔尾，交給 ended 換下一段：音檔是 VBR，跳轉後
  // currentTime 會比實際快 0～2 秒，照 e 切會吃掉最後一兩秒（見 apply_audio.py）
  if (!c.eof && !audio.paused && audio.currentTime >= clipEnd(c) - 0.05 && audio.readyState >= 2) {
    advance();
    return;
  }
  highlight();
  updateTime();
}
function startTick() { if (!ap.timer) ap.timer = setInterval(tick, 100); }
function stopTick() { clearInterval(ap.timer); ap.timer = null; }

// ── 高亮 ──
// 提示對到頁面上的元素。一節可能被綱目切成兩塊（地雷 10），序 K 就是第 K 塊。
function audioTargets(c, [, , v, kind, idx]) {
  const bk = CSS.escape(c.bk);
  if (kind === 0) {
    const els = verseEls(c.bk, c.ch, v);
    return idx && els[idx - 1] ? [els[idx - 1]] : els;
  }
  if (kind === 1) return [...page.querySelectorAll(`.ol[data-bk="${bk}"][data-ch="${c.ch}"][data-v="${v}"][data-i="${idx}"]`)];
  return [...page.querySelectorAll(`.ch-mark[data-bk="${bk}"][data-ch="${c.ch}"]`)];
}
function highlight(force) {
  const c = ap.clips[ap.i];
  if (!c || !c.c.length) return;
  const t = Math.max(0, audio.currentTime - LEAD);
  const hit = c.c.filter(x => x[0] <= t && t < x[1]);
  if (!hit.length) return;         // 句與句之間的空檔：留著上一個高亮
  const sig = ap.i + '|' + hit.map(x => x.join(',')).join('|');
  if (sig === ap.sig && !force) return;
  ap.sig = sig;
  const els = new Set(hit.flatMap(x => audioTargets(c, x)));
  ap.els.forEach(x => { if (!els.has(x)) x.classList.remove('speaking'); });
  els.forEach(x => x.classList.add('speaking'));
  ap.els = [...els];
  follow(ap.els.find(x => x.offsetParent));
}
function clearHighlight() {
  ap.els.forEach(x => x.classList.remove('speaking'));
  ap.els = []; ap.sig = '';
}
// 跟讀：唸到的地方捲出畫面就捲回來；使用者自己捲過就先不搶，6 秒後再跟
function follow(x) {
  if (!x || audio.paused || Date.now() - manualScrollAt < 6000) return;
  const r = x.getBoundingClientRect(), v = pager.getBoundingClientRect();
  if (r.top >= v.top + 40 && r.bottom <= v.bottom - 40) return;
  x.scrollIntoView({ block: 'center', behavior: 'smooth' });
}
['wheel', 'touchmove'].forEach(ev =>
  pager.addEventListener(ev, () => { manualScrollAt = Date.now(); }, { passive: true }));

// ── 從這節播放（右鍵 / 長按經節）──
function playFromVerse(v) {
  const bk = v.dataset.bk, ch = +v.dataset.ch, n = +v.dataset.v;
  const i = ap.clips.findIndex(c => c.bk === bk && c.ch === ch);
  const c = ap.clips[i];
  const hits = c ? c.c.filter(x => x[2] === n && x[3] === 0) : [];
  if (!hits.length) { toast('這一節沒有對應的朗讀時間'); return; }
  manualScrollAt = 0;
  playClip(i, Math.min(...hits.map(x => x[0])));
  toast(`▶ 從 ${ch}:${n} 開始朗讀`);
}
page.addEventListener('contextmenu', (e) => {
  const v = e.target.closest('.verse');
  if (!v || !ap.clips.length || e.target.closest('a.ref')) return;
  e.preventDefault();
  pressedAt = Date.now();
  playFromVerse(v);
});
// iOS 不對長按發 contextmenu，自己計時
let pressTimer = null, pressXY = null;
page.addEventListener('pointerdown', (e) => {
  if (e.pointerType !== 'touch') return;
  const v = e.target.closest('.verse');
  if (!v || !ap.clips.length) return;
  pressXY = [e.clientX, e.clientY];
  pressTimer = setTimeout(() => { pressTimer = null; pressedAt = Date.now(); playFromVerse(v); }, 550);
});
const cancelPress = () => { clearTimeout(pressTimer); pressTimer = null; };
page.addEventListener('pointerup', cancelPress);
page.addEventListener('pointercancel', cancelPress);
page.addEventListener('pointermove', (e) => {
  if (pressTimer && pressXY && Math.hypot(e.clientX - pressXY[0], e.clientY - pressXY[1]) > 10) cancelPress();
});

// ── 播放列 ──
const fmt = (s) => { s = Math.max(0, Math.floor(s)); return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`; };
let seeking = false;
function updateTime() {
  const total = dayLen(), pos = dayPos();
  if (!seeking) el('pl-seek').value = total ? Math.round(pos / total * 1000) : 0;
  el('pl-time').textContent = `${fmt(pos)} / ${fmt(total)}`;
}
function updatePlayer() {
  const playing = ap.want;
  const b = el('pl-play');
  b.textContent = playing ? '❚❚' : '▶';
  b.setAttribute('aria-label', playing ? '暫停朗讀' : '播放朗讀');
  b.classList.toggle('on', playing);
  el('pl-rate').textContent = `${rate}×`;
  const an = el('pl-auto');
  an.textContent = view === 'bible' ? '自動下一章' : '自動下一天';
  an.title = view === 'bible' ? '整章讀完自動播下一章' : '整天讀完自動播下一天';
  an.classList.toggle('on', autoNext);
  an.setAttribute('aria-pressed', String(autoNext));
  updateTime();
  if ('mediaSession' in navigator) navigator.mediaSession.playbackState = ap.src ? (playing ? 'playing' : 'paused') : 'none';
}
function seekDay(pos) {
  let n = 0;
  for (let j = 0; j < ap.clips.length; j++) {
    const len = clipLen(ap.clips[j]);
    if (pos < n + len || j === ap.clips.length - 1) {
      manualScrollAt = 0;
      const was = ap.want || !ap.src;
      playClip(j, ap.clips[j].s + Math.max(0, pos - n));
      if (!was) { ap.want = false; audio.pause(); updatePlayer(); }
      return;
    }
    n += len;
  }
}
el('pl-play').onclick = togglePlay;
el('pl-seek').addEventListener('input', () => { seeking = true; el('pl-time').textContent = `${fmt(el('pl-seek').value / 1000 * dayLen())} / ${fmt(dayLen())}`; });
el('pl-seek').addEventListener('change', () => { seeking = false; seekDay(el('pl-seek').value / 1000 * dayLen()); });
el('pl-rate').onclick = () => {
  rate = RATES[(RATES.indexOf(rate) + 1) % RATES.length];
  audio.defaultPlaybackRate = audio.playbackRate = rate;
  lsSet(LS_RATE, String(rate));
  updatePlayer();
};
el('pl-auto').onclick = () => {
  autoNext = !autoNext;
  lsSet(LS_AUTONEXT, autoNext ? '1' : '0');
  updatePlayer();
  const unit = view === 'bible' ? '章' : '天';
  toast(autoNext ? `整${unit}讀完會自動播下一${unit}` : `已關閉自動下一${unit}`);
};

audio.addEventListener('play', () => { ap.want = true; startTick(); updatePlayer(); });
// 耳機拔掉、系統插播等外來的暫停也要反映在按鈕上。
// 播到檔尾時瀏覽器會先發 pause 再發 ended（HTML 規範），那不是使用者暫停：
// 這裡若清掉 ap.want，ended 就不會換下一段（唸到章末的 eof 片段全靠 ended 換段）。
audio.addEventListener('pause', () => {
  if (Date.now() < ap.holdUntil || audio.ended) return;
  ap.want = false;
  updatePlayer();
});
audio.addEventListener('seeked', () => { ap.sig = ''; highlight(true); updateTime(); });
audio.addEventListener('ended', () => { if (ap.want) advance(); });
audio.addEventListener('loadedmetadata', updateTime);
audio.addEventListener('error', () => {
  if (!ap.src) return;
  ap.want = false; stopTick(); updatePlayer();
  toast('朗讀音檔載入失敗，請檢查網路');
});

// 鎖定畫面、耳機按鍵：上一首/下一首 = 前後一天
function setMediaMeta() {
  if (!('mediaSession' in navigator) || !window.MediaMetadata) return;
  const c = ap.clips[ap.i];
  navigator.mediaSession.metadata = new MediaMetadata({
    title: `${c.bk} ${c.ch}`,
    artist: view === 'bible' ? `聖經 · ${isOT(bpos.ab) ? '舊約' : '新約'}`
                             : `第 ${state.currentDay} 天 · ${trackLabel(state.currentTrack)}`,
    album: '一年讀經一遍',
  });
}
if ('mediaSession' in navigator) {
  const ms = navigator.mediaSession, on = (a, f) => { try { ms.setActionHandler(a, f); } catch {} };
  on('play', togglePlay);
  on('pause', togglePlay);
  on('nexttrack', next);
  on('previoustrack', prev);
}

// ── Boot ─────────────────────────────────────────────────────
(async function boot() {
  await loadIndex();

  // 查考分頁：由引用座標反查天數，跳過去、定位、高亮。不動閱讀位置。
  if (PEEK) {
    const hit = resolve(PEEK.abbr, PEEK.ch, PEEK.v);
    const book = index.abbr[PEEK.abbr];
    if (!hit || !book) {
      page.innerHTML = `<p style="text-align:center;color:var(--ink-soft)">找不到這處經文。</p>`;
      return;
    }
    state.currentDay = hit.day;
    state.currentTrack = hit.track;
    if (PEEK.note) openNotes.add(vkey(book, PEEK.ch, PEEK.v));   // 自動展開該註
    pendingFlash = { book, ch: PEEK.ch, v: PEEK.v, note: PEEK.note };
    document.body.classList.add('peek');
    await render();
    return;
  }

  // 聖經分頁存的位置若已不存在（資料改版），回到創世記 1 章
  if (!index.chap[bpos.ab] || !(bpos.ch >= 1 && bpos.ch <= index.chap[bpos.ab].length)) bpos = { ab: '創', ch: 1, top: 0 };

  // resume: restore day/track/scroll and announce
  const resumed = view === 'bible' ? !!lsGet(LS_BIBLE)
    : state.currentDay !== defaults.currentDay ||
      state.currentTrack !== defaults.currentTrack ||
      (state.scroll && state.scroll.top);
  if (view === 'bible') restoreScrollTo = bpos.top || 0;
  else if (state.scroll && state.scroll.day === state.currentDay &&
      state.scroll.track === state.currentTrack) {
    restoreScrollTo = state.scroll.top || 0;
  }

  await render();

  // 登入過的裝置才在開機時載 Firebase；沒用同步的人不必多下載 SDK
  try { expectUser = !!FB_CFG && !!localStorage.getItem(LS_SYNC); } catch {}
  renderSync();
  if (expectUser) loadFirebase().catch(() => {});
  else offerOneTap();

  if (resumed) {
    toast(view === 'bible' ? `已恢復上次閱讀：${index.abbr[bpos.ab]} ${bpos.ch}`
                           : `已恢復上次閱讀：第 ${state.currentDay} 天 · ${trackLabel(state.currentTrack)}`);
  }
})();

/* Anepse Web PWA — 1:1 Android-style mobile UI + live SSE updates */
(() => {
  const LS = {
    apiBase: 'anepse_api_base',
    watchlist: 'anepse_watchlist',
    portfolio: 'anepse_portfolio',
    notes: 'anepse_notes',
    alerts: 'anepse_alerts',
  };

  const state = {
    stack: [{ name: 'home' }],
    home: null,
    stocks: [],
    bySymbol: {},
    news: [],
    health: null,
    homeIndexSym: 'NEPSE',
    homeChartRange: '1D',
    homeChartCandle: false,
    moverTab: 'gainers',
    serviceZone: 'all',
    detailTab: 'info',
    detailRange: '1D',
    detailCandle: false,
    fsPage: 1,
    hmMetric: 'turnover',
    hmSector: 'ALL',
    sse: null,
  };

  const SVG = {
    back: `<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M19 12H5"/><path d="m12 19-7-7 7-7"/></svg>`,
    news: `<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 22h16a2 2 0 0 0 2-2V4a2 2 0 0 0-2-2H8a2 2 0 0 0-2 2v16a2 2 0 0 1-2 2Zm0 0a2 2 0 0 1-2-2v-9c0-1.1.9-2 2-2h2"/><path d="M18 14h-8"/><path d="M15 18h-5"/><path d="M10 6h8v4h-8V6Z"/></svg>`,
    bell: `<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9"/><path d="M10.3 21a1.94 1.94 0 0 0 3.4 0"/></svg>`,
    search: `<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><circle cx="11" cy="11" r="8"/><path d="m21 21-4.3-4.3"/></svg>`,
    refresh: `<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 12a9 9 0 1 1-9-9c2.52 0 4.93 1 6.74 2.74L21 8"/><path d="M21 3v5h-5"/></svg>`,
    portfolio: `<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect width="20" height="14" x="2" y="7" rx="2"/><path d="M16 21V5a2 2 0 0 0-2-2h-4a2 2 0 0 0-2 2v16"/></svg>`,
    watch: `<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M2 12s3-7 10-7 10 7 10 7-3 7-10 7-10-7-10-7Z"/><circle cx="12" cy="12" r="3"/></svg>`,
    services: `<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect width="7" height="7" x="3" y="3" rx="1"/><rect width="7" height="7" x="14" y="3" rx="1"/><rect width="7" height="7" x="14" y="14" rx="1"/><rect width="7" height="7" x="3" y="14" rx="1"/></svg>`,
    learn: `<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M15 14c.2-1 .7-1.7 1.5-2.5 1-.9 1.5-2.2 1.5-3.5A6 6 0 0 0 6 8c0 1 .2 2.2 1.5 3.5.7.7 1.3 1.5 1.5 2.5"/><path d="M9 18h6"/><path d="M10 22h4"/></svg>`,
    profile: `<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M19 21v-2a4 4 0 0 0-4-4H9a4 4 0 0 0-4 4v2"/><circle cx="12" cy="7" r="4"/></svg>`,
  };

  // ---------- Helpers ----------
  const getJSON = (k, def) => { try { return JSON.parse(localStorage.getItem(k) || 'null') ?? def; } catch { return def; } };
  const setJSON = (k, v) => localStorage.setItem(k, JSON.stringify(v));
  const apiBase = () => (localStorage.getItem(LS.apiBase) || '').replace(/\/+$/, '');
  const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

  async function api(path) {
    const res = await fetch(apiBase() + path);
    if (!res.ok) {
      let msg = `HTTP ${res.status}`;
      try { const j = await res.json(); if (j.error) msg = j.error; } catch {}
      throw new Error(msg);
    }
    return res.json();
  }

  function showToast(msg) {
    const el = document.getElementById('toast');
    el.textContent = msg;
    el.classList.remove('hidden');
    clearTimeout(showToast._t);
    showToast._t = setTimeout(() => el.classList.add('hidden'), 2600);
  }

  const fmtNum = (n, d = 2) => Number.isFinite(Number(n)) ? Number(n).toLocaleString('en-US', { minimumFractionDigits: d, maximumFractionDigits: d }) : '—';
  const fmtInt = (n) => Number.isFinite(Number(n)) ? Math.round(Number(n)).toLocaleString('en-US') : '—';
  const fmtCompact = (n) => {
    const v = Number(n);
    if (!Number.isFinite(v) || v === 0) return 'Rs 0';
    if (Math.abs(v) >= 1e9) return `Rs ${(v / 1e9).toFixed(2)} Ar`;
    if (Math.abs(v) >= 1e7) return `Rs ${(v / 1e7).toFixed(2)} Cr`;
    if (Math.abs(v) >= 1e5) return `Rs ${(v / 1e5).toFixed(2)} L`;
    return `Rs ${fmtInt(v)}`;
  };
  const fmtTimeNPT = (iso) => {
    if (!iso) return '';
    try {
      const d = new Date(iso);
      if (isNaN(d.getTime())) return iso;
      return d.toLocaleString('en-US', { timeZone: 'Asia/Kathmandu', month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' });
    } catch { return iso; }
  };

  // ---------- Router ----------
  const current = () => state.stack[state.stack.length - 1];
  const openRoute = (r) => { state.stack.push(r); render(); window.scrollTo(0, 0); };
  const goBack = () => { if (state.stack.length > 1) { state.stack.pop(); render(); } };

  // ---------- Boot & Live SSE ----------
  async function init() {
    if ('serviceWorker' in navigator && location.protocol.startsWith('http')) {
      navigator.serviceWorker.register('./sw.js').catch(() => {});
    }
    await loadAll();
    connectSSE();
  }

  async function loadAll(silent = false) {
    try {
      const [health, home, stocksRes, newsRes] = await Promise.all([
        api('/api/v1/health').catch(() => null),
        api('/api/v1/home'),
        api('/api/v1/stocks').catch(() => null),
        api('/api/v1/news?limit=15').catch(() => null),
      ]);
      state.health = health;
      state.home = home;
      const list = (stocksRes && stocksRes.stocks) || home.stocks || [];
      state.stocks = list;
      state.bySymbol = Object.fromEntries(list.map((s) => [s.symbol, s]));
      state.news = (newsRes && (newsRes.news || newsRes.items)) || [];
      render();
    } catch (e) {
      if (!silent) {
        renderTopBar('ANEPSE');
        document.getElementById('screenBody').innerHTML = `
          <div class="card">
            <div class="card-h">Cannot reach Anepse backend</div>
            <p style="color:var(--gray-text);font-size:13px">${esc(e.message)}</p>
            <button class="primary-btn" id="cfgBtn">Configure Backend URL</button>
          </div>`;
        document.getElementById('cfgBtn').onclick = () => openRoute({ name: 'profile' });
      }
    }
  }

  function connectSSE() {
    if (state.sse) { try { state.sse.close(); } catch {} }
    try {
      const es = new EventSource(apiBase() + '/api/v1/stream');
      es.addEventListener('quotes', async () => {
        await loadAll(true);
        const r = current();
        if (r.name === 'detail') refreshActiveDetail();
      });
      state.sse = es;
    } catch {}
  }

  // ---------- TopBar & BottomNav ----------
  function renderTopBar(title, opts = {}) {
    const tb = document.getElementById('topBar');
    const isHome = current().name === 'home';
    tb.innerHTML = `
      <div class="tb-left">
        ${isHome
          ? `<button class="tb-icon-btn" id="tbNews" title="News">${SVG.news}</button>`
          : `<button class="tb-icon-btn" id="tbBack" title="Back">${SVG.back}</button>`}
      </div>
      <div class="tb-title">${esc(title)}</div>
      <div class="tb-right">
        ${isHome ? `
          <button class="tb-icon-btn" id="tbRefresh" title="Refresh NEPSE">${SVG.refresh}</button>
          <button class="tb-icon-btn" id="tbNotif" title="Alerts">${SVG.bell}</button>
          <button class="tb-icon-btn" id="tbSearch" title="Search">${SVG.search}</button>
        ` : (opts.rightHtml || '')}
      </div>`;

    if (isHome) {
      document.getElementById('tbNews').onclick = () => openRoute({ name: 'news' });
      document.getElementById('tbRefresh').onclick = async () => {
        showToast('Refreshing live NEPSE...');
        try {
          const r = await api('/api/v1/admin/refresh');
          showToast(r.note || `Updated (${r.marketStatus || 'OK'}, +${r.tradesInserted || 0} trades)`);
          await loadAll();
        } catch (e) { showToast('Refresh failed: ' + e.message); }
      };
      document.getElementById('tbNotif').onclick = () => openRoute({ name: 'alerts' });
      document.getElementById('tbSearch').onclick = () => openRoute({ name: 'search' });
    } else {
      document.getElementById('tbBack').onclick = goBack;
      if (opts.onMount) opts.onMount();
    }
  }

  function renderBottomNav() {
    const bn = document.getElementById('bottomNav');
    const isHome = current().name === 'home';
    bn.classList.toggle('hidden', !isHome);
    if (!isHome) return;
    const tabs = [
      ['portfolio', 'Portfolio', SVG.portfolio],
      ['watchlist', 'Watchlist', SVG.watch],
      ['services', 'Services', SVG.services],
      ['learn', 'Learn', SVG.learn],
      ['profile', 'Profile', SVG.profile],
    ];
    bn.innerHTML = tabs.map(([name, lbl, ico]) => `
      <button class="bn-item" data-nav="${name}">${ico}<span>${lbl}</span></button>`).join('');
    bn.querySelectorAll('[data-nav]').forEach((b) => {
      b.onclick = () => openRoute({ name: b.dataset.nav });
    });
  }

  // ---------- Main Render ----------
  function render() {
    renderBottomNav();
    const r = current();
    if (!state.home && r.name !== 'profile') return;
    if (r.name === 'home') renderHome();
    else if (r.name === 'search') renderSearch();
    else if (r.name === 'news') renderNews();
    else if (r.name === 'indices') renderIndices();
    else if (r.name === 'detail') renderDetail(r.symbol);
    else if (r.name === 'services') renderServices();
    else if (r.name === 'tool') renderTool(r.toolId);
    else if (r.name === 'heatmap') renderHeatMap();
    else if (r.name === 'portfolio') renderPortfolio();
    else if (r.name === 'watchlist') renderWatchlist();
    else if (r.name === 'alerts') renderAlerts();
    else if (r.name === 'learn') renderLearn();
    else if (r.name === 'profile') renderProfile();
  }

  // ---------- HOME SCREEN (matches HomeScreen.kt) ----------
  function renderHome() {
    renderTopBar('ANEPSE');
    const h = state.home;
    const allIdx = h.indices || [];
    const idx = allIdx.find((i) => i.symbol === state.homeIndexSym) || allIdx[0] || { name: 'NEPSE', symbol: 'NEPSE', currentValue: 0, change: 0, changePercent: 0 };
    const up = Number(idx.change) >= 0;
    const chipBg = up ? 'bg-green' : 'bg-red';
    const ss = h.stockSummary || {};
    const tover = (h.marketSummary || []).find((m) => (m.name || '').toLowerCase().includes('turnover'))?.value || 0;

    const moversMap = {
      gainers: h.gainers || [],
      losers: h.losers || [],
      turnover: h.turnover || [],
      traded: h.traded || [],
      transactions: h.transactions || [],
    };
    const movers = moversMap[state.moverTab] || [];

    const body = document.getElementById('screenBody');
    body.innerHTML = `
      <div class="all-access-banner">
        <div class="aab-title">Anepse Premium र Traders Zone unlocked! 📈🔥</div>
        <div class="aab-sub">NEPSE का advanced tools, stock analysis, breakout signals र portfolio tracking सबैको फाइदा लिनुहोस् — कुनै subscription आवश्यक छैन।</div>
      </div>

      <div class="card">
        <div class="card-title-row" style="margin-bottom:8px">
          <div style="display:flex;align-items:center;gap:4px;cursor:pointer" id="homeIdxSwitch">
            <span style="font-size:20px;font-weight:700">${esc(idx.name || 'NEPSE')}</span>
            <span style="font-size:14px">▾</span>
          </div>
          <span style="font-size:20px;cursor:pointer" id="openIndicesBtn">→</span>
        </div>
        <div class="chip-row">
          <span class="chip ${chipBg}">${fmtNum(idx.currentValue, 1)}</span>
          <span class="chip ${chipBg}">${up ? '+' : ''}${fmtNum(idx.change)}</span>
          <span class="chip ${chipBg}">${up ? '+' : ''}${fmtNum(idx.changePercent)}%</span>
          <span class="chip ${chipBg}" style="margin-left:auto">${esc(h.marketStatus?.status || 'CLOSE')}</span>
        </div>
        <div style="display:flex;justify-content:space-between;margin-top:10px;font-size:14px;font-weight:600">
          <span>${esc(fmtTimeNPT(h.marketStatus?.time) || state.health?.latestTradeDate || '')}</span>
          <span>T.Over: ${fmtCompact(tover)}</span>
        </div>
      </div>

      <div class="summary-strip">
        <div class="strip-cell bg-green"><span class="lbl">ADVANCED</span><span class="val">${ss.advanced || 0}</span></div>
        <div class="strip-cell bg-red"><span class="lbl">DECLINED</span><span class="val">${ss.declined || 0}</span></div>
        <div class="strip-cell bg-blue"><span class="lbl">UNCHANGED</span><span class="val">${ss.unchanged || 0}</span></div>
        <div class="strip-cell bg-green"><span class="lbl">+ve CIRCUIT</span><span class="val">${ss.positiveCircuit || 0}</span></div>
        <div class="strip-cell bg-red"><span class="lbl">-ve CIRCUIT</span><span class="val">${ss.negativeCircuit || 0}</span></div>
      </div>

      <div class="card">
        <div style="display:flex;justify-content:flex-end">
          <div class="seg-toggle">
            <button class="seg-btn ${!state.homeChartCandle ? 'active' : ''}" id="hcLine">Line</button>
            <button class="seg-btn ${state.homeChartCandle ? 'active' : ''}" id="hcCandle">Candle</button>
          </div>
        </div>
        <div class="chart-box">
          <canvas id="homeChartCanvas"></canvas>
          <div id="homeChartTip" class="chart-tip hidden"></div>
        </div>
        <div class="tf-row">
          ${['1D', '1W', '1M', '3M', '6M', '1Y', 'ALL'].map((tf) => `
            <button class="tf-btn ${state.homeChartRange === tf ? 'active' : ''}" data-htf="${tf}">${tf === 'ALL' ? 'All' : tf}</button>`).join('')}
        </div>
      </div>

      <div class="card">
        <div class="card-title-row">
          <span class="card-h">Latest News</span>
          <span style="font-size:13px;font-weight:600;color:var(--blue);cursor:pointer" id="allNewsLink">See all →</span>
        </div>
        <div class="news-strip">
          ${state.news.slice(0, 8).map((n) => `
            <div class="news-card" data-url="${esc(n.launchUrl || '')}">
              <div class="n-title">${esc(n.title)}</div>
              <div class="n-meta">${esc(n.vendor || '')} · ${esc(fmtTimeNPT(n.createdDate))}</div>
            </div>`).join('') || '<div style="font-size:13px;color:var(--gray-text)">No news cached.</div>'}
        </div>
      </div>

      <div class="card">
        <div class="card-title-row"><span class="card-h">Market Movers</span></div>
        <div class="tabs-row">
          ${[
            ['gainers', 'Top Gainers'],
            ['losers', 'Top Losers'],
            ['turnover', 'Turnover'],
            ['traded', 'Volume'],
            ['transactions', 'Transactions'],
          ].map(([k, lbl]) => `<button class="pill-btn ${state.moverTab === k ? 'active' : ''}" data-mv="${k}">${lbl}</button>`).join('')}
        </div>
        ${movers.slice(0, 10).map((m) => {
          const mUp = Number(m.changePercent) >= 0;
          return `
            <div class="stock-row" data-sym="${esc(m.symbol)}">
              <div style="min-width:0;padding-right:10px">
                <div style="font-weight:700;font-size:14.5px">${esc(m.symbol)}</div>
                <div style="font-size:11.5px;color:var(--gray-text);white-space:nowrap;overflow:hidden;text-overflow:ellipsis;max-width:220px">${esc(m.name)}</div>
              </div>
              <div style="text-align:right;flex-shrink:0">
                <div style="font-weight:700;font-size:14px">Rs ${fmtNum(m.ltp)}</div>
                <span class="chip chip-sm ${mUp ? 'bg-green' : 'bg-red'}">${mUp ? '+' : ''}${fmtNum(m.changePercent)}%</span>
              </div>
            </div>`;
        }).join('')}
      </div>
    `;

    document.getElementById('openIndicesBtn').onclick = () => openRoute({ name: 'indices' });
    document.getElementById('homeIdxSwitch').onclick = () => openRoute({ name: 'indices' });
    document.getElementById('allNewsLink').onclick = () => openRoute({ name: 'news' });
    document.getElementById('hcLine').onclick = () => { state.homeChartCandle = false; renderHome(); };
    document.getElementById('hcCandle').onclick = () => { state.homeChartCandle = true; renderHome(); };
    body.querySelectorAll('[data-htf]').forEach((b) => b.onclick = () => { state.homeChartRange = b.dataset.htf; renderHome(); });
    body.querySelectorAll('[data-mv]').forEach((b) => b.onclick = () => { state.moverTab = b.dataset.mv; renderHome(); });
    body.querySelectorAll('[data-sym]').forEach((r) => r.onclick = () => openRoute({ name: 'detail', symbol: r.dataset.sym }));
    body.querySelectorAll('.news-card[data-url]').forEach((c) => c.onclick = () => { if (c.dataset.url) window.open(c.dataset.url, '_blank'); });

    loadChartInto('homeChartCanvas', 'homeChartTip', idx.symbol || 'NEPSE', state.homeChartRange, state.homeChartCandle);
  }

  // ---------- SEARCH ----------
  function renderSearch() {
    renderTopBar('Search Stocks');
    const body = document.getElementById('screenBody');
    body.innerHTML = `
      <div class="card">
        <div class="field"><input id="srchBox" placeholder="Type symbol or company name (e.g. NABIL, SHIVM)..." autofocus /></div>
      </div>
      <div class="card" id="srchResults"></div>`;
    const box = document.getElementById('srchBox');
    const out = document.getElementById('srchResults');
    const paint = (list) => {
      out.innerHTML = list.slice(0, 40).map((s) => {
        const up = Number(s.changePercent) >= 0;
        return `<div class="stock-row" data-sym="${esc(s.symbol)}">
          <div><strong>${esc(s.symbol)}</strong><div style="font-size:11.5px;color:var(--gray-text)">${esc(s.name)}</div></div>
          <div style="text-align:right"><strong>Rs ${fmtNum(s.ltp)}</strong><br><span class="chip chip-sm ${up ? 'bg-green' : 'bg-red'}">${up ? '+' : ''}${fmtNum(s.changePercent)}%</span></div>
        </div>`;
      }).join('') || '<div style="color:var(--gray-text);font-size:13px">No matches</div>';
      out.querySelectorAll('[data-sym]').forEach((r) => r.onclick = () => openRoute({ name: 'detail', symbol: r.dataset.sym }));
    };
    paint(state.stocks);
    box.oninput = () => {
      const q = box.value.trim().toLowerCase();
      if (!q) return paint(state.stocks);
      paint(state.stocks.filter((s) => s.symbol.toLowerCase().includes(q) || (s.name || '').toLowerCase().includes(q)));
    };
  }

  // ---------- MARKET INDICES ----------
  function renderIndices() {
    renderTopBar('Market Indices');
    const all = [...(state.home.indices || []), ...(state.home.subIndices || [])];
    document.getElementById('screenBody').innerHTML = `
      <div class="card">
        ${all.map((ix) => {
          const up = Number(ix.change) >= 0;
          return `<div class="stock-row" data-ix="${esc(ix.symbol)}">
            <div><strong>${esc(ix.name)}</strong><div style="font-size:11px;color:var(--gray-text)">${esc(ix.symbol)}</div></div>
            <div style="text-align:right">
              <strong>${fmtNum(ix.currentValue)}</strong><br>
              <span class="chip chip-sm ${up ? 'bg-green' : 'bg-red'}">${up ? '+' : ''}${fmtNum(ix.change)} (${up ? '+' : ''}${fmtNum(ix.changePercent)}%)</span>
            </div>
          </div>`;
        }).join('')}
      </div>`;
    document.querySelectorAll('[data-ix]').forEach((r) => {
      r.onclick = () => { state.homeIndexSym = r.dataset.ix; state.stack = [{ name: 'home' }]; render(); };
    });
  }

  // ---------- NEWS ----------
  function renderNews() {
    renderTopBar('NEPSE News');
    document.getElementById('screenBody').innerHTML = `
      <div class="card">
        ${state.news.map((n) => `
          <div class="stock-row" style="display:block" data-url="${esc(n.launchUrl || '')}">
            <div style="font-weight:700;font-size:14px">${esc(n.title)}</div>
            <div style="font-size:11.5px;color:var(--gray-text);margin-top:4px">${esc(n.vendor || '')} · ${esc(fmtTimeNPT(n.createdDate))}</div>
          </div>`).join('') || '<div class="loading-box">No news available</div>'}
      </div>`;
    document.querySelectorAll('[data-url]').forEach((r) => r.onclick = () => { if (r.dataset.url) window.open(r.dataset.url, '_blank'); });
  }

  // ---------- STOCK DETAIL (matches StockDetailTabs.kt) ----------
  async function renderDetail(sym) {
    const watch = new Set(getJSON(LS.watchlist, []));
    renderTopBar(sym, {
      rightHtml: `<button class="tb-icon-btn" id="dtWatch" title="Watchlist">${watch.has(sym) ? '★' : '☆'}</button>`,
      onMount: () => {
        document.getElementById('dtWatch').onclick = () => { toggleWatch(sym); renderDetail(sym); };
      },
    });
    const body = document.getElementById('screenBody');
    body.innerHTML = `<div class="loading-box">Loading ${esc(sym)}...</div>`;
    await refreshActiveDetail();
  }

  async function refreshActiveDetail() {
    const r = current();
    if (r.name !== 'detail') return;
    const sym = r.symbol;
    const body = document.getElementById('screenBody');
    try {
      const detail = await api(`/api/v1/stocks/${encodeURIComponent(sym)}`);
      const st = detail.stock || state.bySymbol[sym] || { symbol: sym };
      const up = Number(st.changePercent) >= 0;

      body.innerHTML = `
        <div class="card">
          <div style="font-size:12px;color:var(--gray-text);font-weight:600">${esc(st.name || '')} · ${esc(st.sector || 'NEPSE')}</div>
          <div class="chip-row" style="margin-top:8px">
            <span style="font-size:26px;font-weight:800">Rs ${fmtNum(st.ltp)}</span>
            <span class="chip chip-sm ${up ? 'bg-green' : 'bg-red'}">${up ? '+' : ''}${fmtNum(st.change)} (${up ? '+' : ''}${fmtNum(st.changePercent)}%)</span>
          </div>
          <div style="display:flex;justify-content:flex-end;margin-top:8px">
            <div class="seg-toggle">
              <button class="seg-btn ${!state.detailCandle ? 'active' : ''}" id="dcLine">Line</button>
              <button class="seg-btn ${state.detailCandle ? 'active' : ''}" id="dcCandle">Candle</button>
            </div>
          </div>
          <div class="chart-box"><canvas id="dtChartCanvas"></canvas><div id="dtChartTip" class="chart-tip hidden"></div></div>
          <div class="tf-row">
            ${['1D', '1W', '1M', '3M', '6M', '1Y', 'ALL'].map((tf) => `
              <button class="tf-btn ${state.detailRange === tf ? 'active' : ''}" data-dtf="${tf}">${tf === 'ALL' ? 'All' : tf}</button>`).join('')}
          </div>
        </div>

        <div class="tabs-row">
          ${[
            ['info', 'Information'],
            ['depth', 'Market Depth'],
            ['floorsheet', 'Floorsheet'],
            ['tech', 'Technical'],
          ].map(([k, lbl]) => `<button class="pill-btn ${state.detailTab === k ? 'active' : ''}" data-dtab="${k}">${lbl}</button>`).join('')}
        </div>
        <div id="dtSubBody"></div>
      `;

      document.getElementById('dcLine').onclick = () => { state.detailCandle = false; refreshActiveDetail(); };
      document.getElementById('dcCandle').onclick = () => { state.detailCandle = true; refreshActiveDetail(); };
      body.querySelectorAll('[data-dtf]').forEach((b) => b.onclick = () => { state.detailRange = b.dataset.dtf; refreshActiveDetail(); });
      body.querySelectorAll('[data-dtab]').forEach((b) => b.onclick = () => { state.detailTab = b.dataset.dtab; loadDetailSub(sym, detail); body.querySelectorAll('[data-dtab]').forEach((x) => x.classList.toggle('active', x === b)); });

      loadChartInto('dtChartCanvas', 'dtChartTip', sym, state.detailRange, state.detailCandle);
      loadDetailSub(sym, detail);
    } catch (e) {
      body.innerHTML = `<div class="card"><p class="txt-red">${esc(e.message)}</p></div>`;
    }
  }

  async function loadDetailSub(sym, detail) {
    const box = document.getElementById('dtSubBody');
    const st = detail.stock || {};
    if (state.detailTab === 'info') {
      box.innerHTML = `
        <div class="card">
          <div class="stat-grid">
            <div class="stat-tile"><div class="k">Open</div><div class="v">${fmtNum(st.open)}</div></div>
            <div class="stat-tile"><div class="k">Prev Close</div><div class="v">${fmtNum(st.previousClose)}</div></div>
            <div class="stat-tile"><div class="k">High / Low</div><div class="v">${fmtNum(st.high)} / ${fmtNum(st.low)}</div></div>
            <div class="stat-tile"><div class="k">52W High / Low</div><div class="v">${fmtNum(st.fiftyTwoWeekHigh)} / ${fmtNum(st.fiftyTwoWeekLow)}</div></div>
            <div class="stat-tile"><div class="k">Volume</div><div class="v">${fmtInt(st.volume)}</div></div>
            <div class="stat-tile"><div class="k">Turnover</div><div class="v">${fmtCompact(st.turnover)}</div></div>
            <div class="stat-tile"><div class="k">EPS / P/E</div><div class="v">${fmtNum(st.eps)} / ${fmtNum(st.peRatio)}</div></div>
            <div class="stat-tile"><div class="k">Book Value</div><div class="v">${fmtNum(st.bookValue)}</div></div>
          </div>
        </div>`;
    } else if (state.detailTab === 'depth') {
      box.innerHTML = `<div class="card"><div class="loading-box">Loading depth...</div></div>`;
      const d = await api(`/api/v1/depth/${encodeURIComponent(sym)}`);
      const buy = d.buy || d.buyDepth || [];
      const sell = d.sell || d.sellDepth || [];
      box.innerHTML = `
        <div class="card">
          <div class="card-title-row">
            <span class="card-h" style="font-size:15px">Market Depth</span>
            <span class="chip chip-sm ${d.derived ? 'bg-blue' : 'bg-green'}">${d.derived ? 'DERIVED' : 'LIVE NEPSE'}</span>
          </div>
          <div style="display:grid;grid-template-columns:1fr 1fr;gap:10px">
            <div>
              <div class="txt-green" style="font-weight:700;font-size:12px;margin-bottom:4px">BUY (${fmtInt(d.buyTotalQty)})</div>
              <table class="data-table"><tbody>
                ${buy.slice(0, 10).map((b) => `<tr><td>${esc(b.rate ?? b.price ?? b.brokerId ?? '—')}</td><td class="num">${fmtInt(b.qty ?? b.quantity)}</td></tr>`).join('') || '<tr><td>—</td></tr>'}
              </tbody></table>
            </div>
            <div>
              <div class="txt-red" style="font-weight:700;font-size:12px;margin-bottom:4px">SELL (${fmtInt(d.sellTotalQty)})</div>
              <table class="data-table"><tbody>
                ${sell.slice(0, 10).map((s) => `<tr><td>${esc(s.rate ?? s.price ?? s.brokerId ?? '—')}</td><td class="num">${fmtInt(s.qty ?? s.quantity)}</td></tr>`).join('') || '<tr><td>—</td></tr>'}
              </tbody></table>
            </div>
          </div>
        </div>`;
    } else if (state.detailTab === 'floorsheet') {
      box.innerHTML = `<div class="card"><div class="loading-box">Loading floorsheet...</div></div>`;
      const fs = await api(`/api/v1/floorsheet/${encodeURIComponent(sym)}?page=${state.fsPage}&size=40`);
      const trades = fs.trades || [];
      box.innerHTML = `
        <div class="card">
          <div class="card-title-row">
            <span class="card-h" style="font-size:15px">Floorsheet (${fmtInt(fs.totalTrades || trades.length)})</span>
            <span style="font-size:12px;color:var(--gray-text)">Pg ${fs.page || 1}/${fs.pages || 1}</span>
          </div>
          <div style="display:flex;gap:8px;margin-bottom:8px">
            <button class="pill-btn" id="fsPrev" ${(fs.page || 1) <= 1 ? 'disabled' : ''}>← Prev</button>
            <button class="pill-btn" id="fsNext" ${(fs.page || 1) >= (fs.pages || 1) ? 'disabled' : ''}>Next →</button>
          </div>
          <div class="table-wrap">
            <table class="data-table">
              <thead><tr><th>Buy</th><th>Sell</th><th class="num">Qty</th><th class="num">Rate</th><th class="num">Amt</th></tr></thead>
              <tbody>
                ${trades.map((t) => `<tr><td>#${esc(t.buyerMemberId || t.buyerBrokerId)}</td><td>#${esc(t.sellerMemberId || t.sellerBrokerId)}</td><td class="num">${fmtInt(t.quantity)}</td><td class="num">${fmtNum(t.rate)}</td><td class="num">${fmtInt(t.amount)}</td></tr>`).join('')}
              </tbody>
            </table>
          </div>
        </div>`;
      document.getElementById('fsPrev').onclick = () => { if (state.fsPage > 1) { state.fsPage--; loadDetailSub(sym, detail); } };
      document.getElementById('fsNext').onclick = () => { if (state.fsPage < (fs.pages || 1)) { state.fsPage++; loadDetailSub(sym, detail); } };
    } else {
      const tech = await api(`/api/v1/technical/${encodeURIComponent(sym)}`);
      box.innerHTML = `<div class="card"><pre style="white-space:pre-wrap;font-size:11.5px;margin:0">${esc(JSON.stringify(tech, null, 2))}</pre></div>`;
    }
  }

  // ---------- SERVICES & TOOLS (matches ToolScreens.kt) ----------
  const TOOLS = [
    { id: 'heatmap', zone: 'core', icon: '🗺️', title: 'Heat Map', sub: 'Sectorwise treemap' },
    { id: 'compare', zone: 'core', icon: '⚖️', title: 'Compare Stocks', sub: 'V/S fundamentals & ratios' },
    { id: 'calculator', zone: 'core', icon: '🧮', title: 'Calculator', sub: 'Buy, Sell WACC/CGT, Bonus, SIP' },
    { id: 'backtest', zone: 'premium', icon: '🧪', title: 'Backtesting', sub: 'SMA, RSI, Breakout' },
    { id: 'brokers-analytics', zone: 'premium', icon: '🏦', title: 'Broker Analysis', sub: 'Accumulation / Distribution' },
    { id: 'strong-trends', zone: 'traders', icon: '📈', title: 'Strong Trends', sub: 'Trend leaders' },
    { id: 'stage-2-leaders', zone: 'traders', icon: '🚀', title: 'Stage 2 Leaders', sub: 'Uptrend template' },
    { id: 'buy-the-dip', zone: 'traders', icon: '🎯', title: 'Buy the Dip', sub: 'Pullback setups' },
    { id: 'rsi-scanner', zone: 'traders', icon: '⚡', title: 'RSI Scanner', sub: 'Oversold / Overbought' },
    { id: 'breakout', zone: 'traders', icon: '💥', title: 'Breakout Stocks', sub: 'Resistance breakouts' },
    { id: 'consolidating', zone: 'traders', icon: '🧱', title: 'Consolidating', sub: 'Tight base setups' },
    { id: 'candlestick-patterns', zone: 'traders', icon: '🕯️', title: 'Candlestick Patterns', sub: 'Engulfing, Doji, Hammer' },
    { id: 'volume-shockers', zone: 'traders', icon: '📊', title: 'Volume Shockers', sub: 'Volume spikes' },
    { id: 'unusual-trades', zone: 'traders', icon: '🔎', title: 'Unusual Trades', sub: 'Large prints' },
    { id: 'bulk-transactions', zone: 'premium', icon: '📦', title: 'Bulk Transactions', sub: 'Block trades' },
    { id: 'dividends', zone: 'core', icon: '💰', title: 'Proposed Dividends', sub: 'Bonus & cash' },
    { id: 'ipo', zone: 'core', icon: '🆕', title: 'IPO Pipeline', sub: 'Upcoming & current issues' },
    { id: 'brokers', zone: 'core', icon: '📋', title: 'Broker List', sub: 'All NEPSE brokers' },
  ];

  function renderServices() {
    renderTopBar('Services');
    const items = TOOLS.filter((t) => state.serviceZone === 'all' || t.zone === state.serviceZone);
    document.getElementById('screenBody').innerHTML = `
      <div class="tabs-row">
        ${[['all', 'All Tools'], ['premium', 'Premium Zone'], ['traders', 'Traders Zone'], ['core', 'Market Tools']].map(([k, lbl]) => `
          <button class="pill-btn ${state.serviceZone === k ? 'active' : ''}" data-sz="${k}">${lbl}</button>`).join('')}
      </div>
      <div class="tool-grid">
        ${items.map((t) => `
          <button class="tool-tile ${t.zone === 'premium' ? 'premium' : t.zone === 'traders' ? 'traders' : ''}" data-tid="${t.id}">
            <div style="font-size:20px">${t.icon}</div>
            <div class="tt-title">${esc(t.title)}</div>
            <div class="tt-sub">${esc(t.sub)}</div>
          </button>`).join('')}
      </div>`;
    document.querySelectorAll('[data-sz]').forEach((b) => b.onclick = () => { state.serviceZone = b.dataset.sz; renderServices(); });
    document.querySelectorAll('[data-tid]').forEach((b) => b.onclick = () => {
      if (b.dataset.tid === 'heatmap') openRoute({ name: 'heatmap' });
      else openRoute({ name: 'tool', toolId: b.dataset.tid });
    });
  }

  async function renderTool(toolId) {
    const meta = TOOLS.find((t) => t.id === toolId) || { title: toolId };
    renderTopBar(meta.title);
    const body = document.getElementById('screenBody');

    if (toolId === 'calculator') return renderCalculator(body);
    if (toolId === 'compare') return renderCompare(body);
    if (toolId === 'backtest') return renderBacktest(body);
    if (toolId === 'brokers-analytics') return renderBrokerAnalytics(body);
    if (toolId === 'brokers') {
      body.innerHTML = `<div class="loading-box">Loading brokers...</div>`;
      const res = await api('/api/v1/brokers');
      body.innerHTML = `<div class="card">${(res.brokers || []).map((b) => `
        <div class="stock-row"><div><strong>#${esc(b.code)}</strong> ${esc(b.name)}</div><div style="font-size:12px">${fmtCompact(b.turnover30)}</div></div>`).join('')}</div>`;
      return;
    }

    body.innerHTML = `<div class="loading-box">Loading ${esc(meta.title)}...</div>`;
    try {
      const res = await api(`/api/v1/tools/${encodeURIComponent(toolId)}`);
      const rows = res.stocks || res.items || res.data || res.dividends || (Array.isArray(res) ? res : []);
      body.innerHTML = `<div class="card">
        ${rows.slice(0, 100).map((r) => r.symbol ? `
          <div class="stock-row" data-sym="${esc(r.symbol)}">
            <div><strong>${esc(r.symbol)}</strong><div style="font-size:11px;color:var(--gray-text)">${esc(r.name || r.sector || '')}</div></div>
            <div style="text-align:right"><strong>${r.ltp ? 'Rs ' + fmtNum(r.ltp) : '—'}</strong><br>${r.changePercent !== undefined ? `<span class="chip chip-sm ${Number(r.changePercent) >= 0 ? 'bg-green' : 'bg-red'}">${fmtNum(r.changePercent)}%</span>` : ''}</div>
          </div>` : `<div style="padding:8px 0;border-bottom:1px solid var(--light-gray);font-size:12px">${esc(JSON.stringify(r))}</div>`).join('') || '<div class="loading-box">No items</div>'}
      </div>`;
      body.querySelectorAll('[data-sym]').forEach((r) => r.onclick = () => openRoute({ name: 'detail', symbol: r.dataset.sym }));
    } catch (e) { body.innerHTML = `<div class="card txt-red">${esc(e.message)}</div>`; }
  }

  function renderHeatMap() {
    renderTopBar('Heat Map');
    const items = [...state.stocks].filter((s) => s.ltp > 0).sort((a, b) => b.turnover - a.turnover).slice(0, 50);
    const maxV = Math.max(...items.map((s) => s.turnover || 1), 1);
    const col = (c) => c >= 3 ? '#15803d' : c > 0 ? '#52b765' : c === 0 ? '#64748b' : c > -3 ? '#e56b6a' : '#991b1b';
    document.getElementById('screenBody').innerHTML = `
      <div class="card"><div class="heatmap-grid">
        ${items.map((s) => {
          const w = Math.max(72, Math.round(72 + 120 * Math.sqrt((s.turnover || 0) / maxV)));
          return `<div class="hm-tile" data-sym="${esc(s.symbol)}" style="flex:1 1 ${w}px;background:${col(s.changePercent)}">
            <strong style="font-size:12.5px">${esc(s.symbol)}</strong>
            <span style="font-size:11px">${s.changePercent >= 0 ? '+' : ''}${fmtNum(s.changePercent)}%</span>
          </div>`;
        }).join('')}
      </div></div>`;
    document.querySelectorAll('.hm-tile').forEach((t) => t.onclick = () => openRoute({ name: 'detail', symbol: t.dataset.sym }));
  }

  function renderCalculator(body) {
    body.innerHTML = `<div class="card">
      <div class="form-row">
        <div class="field"><label>Qty</label><input id="cQty" type="number" value="100" /></div>
        <div class="field"><label>Sell Price</label><input id="cSell" type="number" value="500" /></div>
        <div class="field"><label>Buy WACC</label><input id="cBuy" type="number" value="400" /></div>
        <div class="field"><label>CGT</label><select id="cCgt"><option value="0.075">7.5%</option><option value="0.05">5%</option></select></div>
      </div>
      <div id="cOut" class="stat-grid"></div>
    </div>`;
    const calc = () => {
      const q = +document.getElementById('cQty').value || 0, s = +document.getElementById('cSell').value || 0, b = +document.getElementById('cBuy').value || 0, cgtR = +document.getElementById('cCgt').value;
      const gross = q * s;
      const comm = gross <= 50000 ? Math.max(10, gross * 0.0036) : gross <= 500000 ? gross * 0.0033 : gross * 0.0031;
      const net = gross - comm - gross * 0.00015 - 25;
      const cgt = Math.max(0, net - q * b) * cgtR;
      const rec = net - cgt, pnl = rec - q * b;
      document.getElementById('cOut').innerHTML = `
        <div class="stat-tile"><div class="k">Net Receivable</div><div class="v">Rs ${fmtNum(rec)}</div></div>
        <div class="stat-tile"><div class="k">Net Profit/Loss</div><div class="v ${pnl >= 0 ? 'txt-green' : 'txt-red'}">Rs ${fmtNum(pnl)}</div></div>`;
    };
    body.querySelectorAll('input,select').forEach((el) => el.oninput = calc);
    calc();
  }

  function renderCompare(body) {
    body.innerHTML = `<div class="card">
      <div class="form-row"><div class="field"><input id="cmpSyms" value="NABIL,GBIME" /></div><button class="primary-btn" id="cmpGo">Compare</button></div>
      <div id="cmpOut"></div></div>`;
    const run = async () => {
      const res = await api(`/api/v1/compare?symbols=${encodeURIComponent(document.getElementById('cmpSyms').value)}`);
      const items = res.stocks || res.items || [];
      document.getElementById('cmpOut').innerHTML = `<table class="data-table"><thead><tr><th>Metric</th>${items.map((x) => `<th class="num">${esc(x.symbol)}</th>`).join('')}</tr></thead><tbody>
        <tr><td>LTP</td>${items.map((x) => `<td class="num">${fmtNum(x.stock.ltp)}</td>`).join('')}</tr>
        <tr><td>EPS</td>${items.map((x) => `<td class="num">${fmtNum(x.stock.eps)}</td>`).join('')}</tr>
        <tr><td>P/E</td>${items.map((x) => `<td class="num">${fmtNum(x.stock.peRatio)}</td>`).join('')}</tr>
        <tr><td>Book Val</td>${items.map((x) => `<td class="num">${fmtNum(x.stock.bookValue)}</td>`).join('')}</tr>
      </tbody></table>`;
    };
    document.getElementById('cmpGo').onclick = run; run();
  }

  function renderBacktest(body) {
    body.innerHTML = `<div class="card">
      <div class="form-row"><div class="field"><input id="btS" value="NABIL" /></div><div class="field"><select id="btM"><option value="sma_cross">SMA Cross</option><option value="rsi_revert">RSI Revert</option></select></div><button class="primary-btn" id="btGo">Run</button></div>
      <div id="btOut" class="stat-grid"></div></div>`;
    const run = async () => {
      const res = await api(`/api/v1/backtest?symbol=${encodeURIComponent(document.getElementById('btS').value)}&strategy=${document.getElementById('btM').value}`);
      document.getElementById('btOut').innerHTML = Object.entries(res).filter(([, v]) => typeof v !== 'object').map(([k, v]) => `<div class="stat-tile"><div class="k">${esc(k)}</div><div class="v">${esc(v)}</div></div>`).join('');
    };
    document.getElementById('btGo').onclick = run; run();
  }

  async function renderBrokerAnalytics(body) {
    body.innerHTML = `<div class="loading-box">Loading broker flow...</div>`;
    const res = await api('/api/v1/floorsheet-analytics/broker-summary');
    body.innerHTML = `<div class="card">${(res.brokers || []).slice(0, 50).map((b) => `
      <div class="stock-row"><div><strong>#${esc(b.brokerCode)}</strong> ${esc(b.name)}</div><div class="${b.netAmount >= 0 ? 'txt-green' : 'txt-red'}" style="font-weight:700">${fmtCompact(b.netAmount)}</div></div>`).join('')}</div>`;
  }

  // ---------- PORTFOLIO, WATCHLIST, ALERTS, LEARN, PROFILE ----------
  function toggleWatch(sym) {
    const w = getJSON(LS.watchlist, []);
    const i = w.indexOf(sym);
    if (i >= 0) w.splice(i, 1); else w.push(sym);
    setJSON(LS.watchlist, w);
    showToast(i >= 0 ? `Removed ${sym}` : `Added ${sym} to Watchlist`);
  }

  function renderPortfolio() {
    renderTopBar('Portfolio');
    const port = getJSON(LS.portfolio, []);
    let inv = 0, val = 0;
    const rows = port.map((h, i) => {
      const ltp = (state.bySymbol[h.symbol] || {}).ltp || h.buyPrice;
      inv += h.qty * h.buyPrice; val += h.qty * ltp;
      return { ...h, i, ltp, pnl: h.qty * (ltp - h.buyPrice) };
    });
    document.getElementById('screenBody').innerHTML = `
      <div class="card">
        <div style="font-size:12px;color:var(--gray-text)">Portfolio Value</div>
        <div style="font-size:26px;font-weight:800">Rs ${fmtNum(val)}</div>
        <div class="${val - inv >= 0 ? 'txt-green' : 'txt-red'}" style="font-weight:700">P&amp;L: Rs ${fmtNum(val - inv)}</div>
      </div>
      <div class="card">
        <div class="form-row">
          <div class="field"><input id="pS" placeholder="Symbol" /></div>
          <div class="field"><input id="pQ" type="number" placeholder="Qty" /></div>
          <div class="field"><input id="pB" type="number" placeholder="WACC" /></div>
          <button class="primary-btn" id="pAdd">+ Add</button>
        </div>
        ${rows.map((r) => `<div class="stock-row" data-sym="${esc(r.symbol)}">
          <div><strong>${esc(r.symbol)}</strong> (${r.qty} @ ${fmtNum(r.buyPrice)})</div>
          <div style="display:flex;gap:8px;align-items:center"><span class="${r.pnl >= 0 ? 'txt-green' : 'txt-red'}" style="font-weight:700">Rs ${fmtNum(r.pnl)}</span><button class="danger-btn" data-del="${r.i}">✕</button></div>
        </div>`).join('') || '<div style="color:var(--gray-text);font-size:13px">No holdings yet.</div>'}
      </div>`;
    document.getElementById('pAdd').onclick = () => {
      const symbol = document.getElementById('pS').value.trim().toUpperCase(), qty = +document.getElementById('pQ').value, buyPrice = +document.getElementById('pB').value;
      if (!symbol || qty <= 0 || buyPrice <= 0) return;
      port.push({ symbol, qty, buyPrice }); setJSON(LS.portfolio, port); renderPortfolio();
    };
    document.querySelectorAll('[data-del]').forEach((b) => b.onclick = (e) => { e.stopPropagation(); port.splice(+b.dataset.del, 1); setJSON(LS.portfolio, port); renderPortfolio(); });
    document.querySelectorAll('[data-sym]').forEach((r) => r.onclick = () => openRoute({ name: 'detail', symbol: r.dataset.sym }));
  }

  function renderWatchlist() {
    renderTopBar('Watchlist');
    const w = getJSON(LS.watchlist, []);
    document.getElementById('screenBody').innerHTML = `<div class="card">${w.map((sym) => {
      const s = state.bySymbol[sym] || { ltp: 0, changePercent: 0 };
      return `<div class="stock-row" data-sym="${esc(sym)}"><strong>${esc(sym)}</strong><span>Rs ${fmtNum(s.ltp)} (${fmtNum(s.changePercent)}%)</span></div>`;
    }).join('') || '<div class="loading-box">Your watchlist is empty.</div>'}</div>`;
    document.querySelectorAll('[data-sym]').forEach((r) => r.onclick = () => openRoute({ name: 'detail', symbol: r.dataset.sym }));
  }

  function renderAlerts() {
    renderTopBar('Price Alerts');
    const alerts = getJSON(LS.alerts, []);
    document.getElementById('screenBody').innerHTML = `<div class="card">
      <div class="form-row"><div class="field"><input id="aS" placeholder="NICA" /></div><div class="field"><input id="aP" type="number" placeholder="Target" /></div><button class="primary-btn" id="aAdd">+ Alert</button></div>
      ${alerts.map((a, i) => `<div class="stock-row"><span>${esc(a.symbol)} @ Rs ${fmtNum(a.price)}</span><button class="danger-btn" data-da="${i}">✕</button></div>`).join('')}
    </div>`;
    document.getElementById('aAdd').onclick = () => {
      const symbol = document.getElementById('aS').value.trim().toUpperCase(), price = +document.getElementById('aP').value;
      if (!symbol || price <= 0) return;
      alerts.push({ symbol, price }); setJSON(LS.alerts, alerts); renderAlerts();
    };
    document.querySelectorAll('[data-da]').forEach((b) => b.onclick = () => { alerts.splice(+b.dataset.da, 1); setJSON(LS.alerts, alerts); renderAlerts(); });
  }

  function renderLearn() {
    renderTopBar('Learn NEPSE');
    document.getElementById('screenBody').innerHTML = `<div class="card">
      <div class="card-h">NEPSE Guides</div>
      <p style="font-size:13px;color:var(--gray-text)">All Premium &amp; Traders Zone scanners, WACC/CGT calculators, and Floorsheet tools are unlocked.</p>
    </div>`;
  }

  function renderProfile() {
    renderTopBar('Profile & Backend');
    const h = state.health || {};
    const lr = h.lastRefresh || {};
    document.getElementById('screenBody').innerHTML = `
      <div class="card">
        <div class="card-h">Live Backend Status</div>
        <div class="stat-grid" style="margin-top:8px">
          <div class="stat-tile"><div class="k">Stocks</div><div class="v">${fmtInt(h.dbStocks)}</div></div>
          <div class="stat-tile"><div class="k">Trades</div><div class="v">${fmtInt(h.dbTrades)}</div></div>
          <div class="stat-tile"><div class="k">Latest Date</div><div class="v">${esc(h.latestTradeDate || '—')}</div></div>
          <div class="stat-tile"><div class="k">Last Refresh</div><div class="v">${esc(lr.ok ? 'OK' : (lr.error || 'Seed'))}</div></div>
        </div>
      </div>
      <div class="card">
        <div class="card-h">Backend URL (Optional)</div>
        <div class="field" style="margin:8px 0"><input id="apiIn" value="${esc(apiBase())}" placeholder="Leave blank on Cloudflare URL" /></div>
        <button class="primary-btn" id="apiSave">Save &amp; Reconnect</button>
      </div>`;
    document.getElementById('apiSave').onclick = () => {
      localStorage.setItem(LS.apiBase, document.getElementById('apiIn').value.trim());
      loadAll(); connectSSE(); showToast('Saved!');
    };
  }

  // ---------- Canvas Chart Renderer ----------
  async function loadChartInto(canvasId, tipId, sym, range, isCandle) {
    const canvas = document.getElementById(canvasId);
    const tip = document.getElementById(tipId);
    if (!canvas) return;
    try {
      const res = await api(`/api/v1/chart/${encodeURIComponent(sym)}?range=${range}`);
      const candles = res.candles || [];
      const dpr = window.devicePixelRatio || 1;
      const rect = canvas.parentElement.getBoundingClientRect();
      canvas.width = Math.max(260, rect.width * dpr);
      canvas.height = Math.max(180, rect.height * dpr);
      const ctx = canvas.getContext('2d');
      ctx.scale(dpr, dpr);
      const W = rect.width, H = rect.height, pad = { t: 12, r: 10, b: 18, l: 10 };
      const cw = W - pad.l - pad.r, ch = H - pad.t - pad.b;
      if (!candles.length) return;
      let minP = Math.min(...candles.map((c) => c.l || c.c)), maxP = Math.max(...candles.map((c) => c.h || c.c));
      if (maxP === minP) { minP *= 0.99; maxP *= 1.01; }
      const xAt = (i) => pad.l + (candles.length === 1 ? cw / 2 : (i / (candles.length - 1)) * cw);
      const yAt = (p) => pad.t + ch - ((p - minP) / (maxP - minP)) * ch;

      if (isCandle) {
        const bw = Math.max(2, Math.min(8, (cw / candles.length) * 0.68));
        candles.forEach((c, i) => {
          const x = xAt(i), up = c.c >= c.o;
          ctx.strokeStyle = ctx.fillStyle = up ? '#6dbc70' : '#fc5857';
          ctx.beginPath(); ctx.moveTo(x, yAt(c.h)); ctx.lineTo(x, yAt(c.l)); ctx.stroke();
          const top = yAt(Math.max(c.o, c.c)), bot = yAt(Math.min(c.o, c.c));
          ctx.fillRect(x - bw / 2, top, bw, Math.max(1.5, bot - top));
        });
      } else {
        const up = candles[candles.length - 1].c >= candles[0].o;
        ctx.beginPath();
        candles.forEach((c, i) => i === 0 ? ctx.moveTo(xAt(i), yAt(c.c)) : ctx.lineTo(xAt(i), yAt(c.c)));
        ctx.strokeStyle = up ? '#6dbc70' : '#fb5a5a';
        ctx.lineWidth = 2;
        ctx.stroke();
        ctx.lineTo(xAt(candles.length - 1), pad.t + ch);
        ctx.lineTo(xAt(0), pad.t + ch);
        ctx.closePath();
        ctx.fillStyle = up ? 'rgba(109,188,112,0.28)' : 'rgba(254,152,152,0.35)';
        ctx.fill();
      }
      canvas.onmousemove = (ev) => {
        const mx = ev.clientX - canvas.getBoundingClientRect().left;
        const idx = Math.max(0, Math.min(candles.length - 1, Math.round(((mx - pad.l) / cw) * (candles.length - 1))));
        const c = candles[idx];
        tip.textContent = `${fmtTimeNPT(c.t * 1000)} · ${fmtNum(c.c)}`;
        tip.classList.remove('hidden');
      };
      canvas.onmouseleave = () => tip.classList.add('hidden');
    } catch {}
  }

  init();
})();

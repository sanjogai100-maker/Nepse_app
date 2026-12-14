/* Anepse Web PWA — Talks directly to the Go/SQLite backend (/api/v1/*). */
(() => {
  const LS = {
    apiBase: 'anepse_api_base',
    watchlist: 'anepse_watchlist',
    portfolio: 'anepse_portfolio',
    notes: 'anepse_notes',
    alerts: 'anepse_alerts',
  };

  const state = {
    tab: 'home',
    home: null,
    stocks: [],
    bySymbol: {},
    health: null,
    moverTab: 'gainers',
    marketSector: 'ALL',
    marketSort: 'turnover',
    serviceZone: 'all',
    activeTool: null,
    hmMetric: 'turnover',
    hmSector: 'ALL',
    detailSymbol: null,
    detailTab: 'overview',
    chartRange: '1D',
    chartMode: 'line',
    fsPage: 1,
    sse: null,
  };

  // ---------- Storage & API helpers ----------
  const getJSON = (k, def) => {
    try { return JSON.parse(localStorage.getItem(k) || 'null') ?? def; } catch { return def; }
  };
  const setJSON = (k, v) => localStorage.setItem(k, JSON.stringify(v));
  const apiBase = () => (localStorage.getItem(LS.apiBase) || '').replace(/\/+$/, '');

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

  // ---------- Formatters ----------
  const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const fmtNum = (n, d = 2) => {
    const v = Number(n);
    if (!Number.isFinite(v)) return '—';
    return v.toLocaleString('en-US', { minimumFractionDigits: d, maximumFractionDigits: d });
  };
  const fmtInt = (n) => {
    const v = Number(n);
    if (!Number.isFinite(v)) return '—';
    return Math.round(v).toLocaleString('en-US');
  };
  const fmtCr = (n) => {
    const v = Number(n);
    if (!Number.isFinite(v) || v === 0) return '—';
    if (Math.abs(v) >= 1e9) return `Rs ${(v / 1e7).toFixed(2)} Cr`;
    if (Math.abs(v) >= 1e7) return `Rs ${(v / 1e7).toFixed(2)} Cr`;
    if (Math.abs(v) >= 1e5) return `Rs ${(v / 1e5).toFixed(2)} L`;
    return `Rs ${fmtInt(v)}`;
  };
  const chgClass = (v) => (Number(v) > 0 ? 'pos' : Number(v) < 0 ? 'neg' : '');
  const badgeClass = (v) => (Number(v) > 0 ? 'badge-pos' : Number(v) < 0 ? 'badge-neg' : 'badge-neutral');
  const signPct = (v) => `${Number(v) > 0 ? '+' : ''}${fmtNum(v, 2)}%`;
  const signNum = (v) => `${Number(v) > 0 ? '+' : ''}${fmtNum(v, 2)}`;

  // ---------- Boot & SSE ----------
  async function init() {
    bindNav();
    bindSearch();
    bindModals();
    registerSW();

    await loadInitial();
    connectSSE();
  }

  function registerSW() {
    if ('serviceWorker' in navigator && location.protocol.startsWith('http')) {
      navigator.serviceWorker.register('./sw.js').catch(() => {});
    }
  }

  async function loadInitial() {
    try {
      const [health, home, stocksRes] = await Promise.all([
        api('/api/v1/health').catch(() => null),
        api('/api/v1/home'),
        api('/api/v1/stocks').catch(() => null),
      ]);
      state.health = health;
      state.home = home;
      const list = (stocksRes && stocksRes.stocks) || home.stocks || [];
      state.stocks = list;
      state.bySymbol = Object.fromEntries(list.map((s) => [s.symbol, s]));
      updateStatusPill();
      render();
      checkAlerts();
    } catch (err) {
      document.getElementById('mainContent').innerHTML = `
        <div class="card">
          <div class="card-title">Cannot reach Anepse backend</div>
          <p style="color:var(--gray-text);margin:0 0 12px">${esc(err.message)}</p>
          <button class="primary-btn" onclick="window.anepseOpenSettings()">Configure Backend URL</button>
        </div>`;
    }
  }

  function updateStatusPill() {
    const pill = document.getElementById('marketStatusPill');
    const ms = state.home?.marketStatus || state.health?.marketStatus || {};
    const st = ms.status || 'SNAPSHOT';
    const dt = (ms.time || state.health?.latestTradeDate || '').slice(0, 16).replace('T', ' ');
    pill.textContent = `${st}${dt ? ' · ' + dt : ''}`;
  }

  function connectSSE() {
    if (state.sse) { try { state.sse.close(); } catch {} }
    try {
      const es = new EventSource(apiBase() + '/api/v1/stream');
      es.addEventListener('quotes', () => {
        loadInitial();
      });
      state.sse = es;
    } catch {}
  }

  // ---------- Navigation ----------
  function bindNav() {
    document.querySelectorAll('[data-tab]').forEach((btn) => {
      btn.addEventListener('click', () => switchTab(btn.dataset.tab));
    });
    document.getElementById('brandHome').addEventListener('click', () => switchTab('home'));
    document.getElementById('refreshBtn').addEventListener('click', async () => {
      showToast('Refreshing from NEPSE...');
      try {
        const res = await api('/api/v1/admin/refresh');
        showToast(res.note || 'Refreshed live snapshot');
        await loadInitial();
      } catch (e) {
        showToast('Refresh error: ' + e.message);
      }
    });
    document.getElementById('settingsBtn').addEventListener('click', openSettings);
  }

  function switchTab(tab) {
    state.tab = tab;
    if (tab !== 'services') state.activeTool = null;
    document.querySelectorAll('[data-tab]').forEach((b) => b.classList.toggle('active', b.dataset.tab === tab));
    render();
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  // ---------- Global Search ----------
  function bindSearch() {
    const input = document.getElementById('globalSearchInput');
    const dd = document.getElementById('searchDropdown');
    let timer = null;

    input.addEventListener('input', () => {
      clearTimeout(timer);
      const q = input.value.trim();
      if (!q) { dd.classList.add('hidden'); return; }
      timer = setTimeout(async () => {
        try {
          const res = await api(`/api/v1/search?q=${encodeURIComponent(q)}`);
          const items = (res.results || res.stocks || []).slice(0, 12);
          if (!items.length) {
            dd.innerHTML = `<div class="search-row"><span style="color:var(--gray-text)">No matches for "${esc(q)}"</span></div>`;
          } else {
            dd.innerHTML = items.map((s) => `
              <div class="search-row" data-sym="${esc(s.symbol)}">
                <div>
                  <strong>${esc(s.symbol)}</strong>
                  <div style="font-size:11px;color:var(--gray-text)">${esc(s.name)}</div>
                </div>
                <div class="num">
                  <strong>Rs ${fmtNum(s.ltp)}</strong>
                  <div class="${chgClass(s.changePercent)}" style="font-size:11px;font-weight:700">${signPct(s.changePercent)}</div>
                </div>
              </div>`).join('');
            dd.querySelectorAll('[data-sym]').forEach((row) => {
              row.addEventListener('click', () => {
                dd.classList.add('hidden');
                input.value = '';
                openStockDetail(row.dataset.sym);
              });
            });
          }
          dd.classList.remove('hidden');
        } catch {}
      }, 150);
    });

    document.addEventListener('click', (e) => {
      if (!e.target.closest('.topbar-search')) dd.classList.add('hidden');
    });
  }

  // ---------- Main Renderer ----------
  function render() {
    const main = document.getElementById('mainContent');
    if (!state.home) {
      main.innerHTML = `<div class="loading-box">Loading NEPSE snapshot...</div>`;
      return;
    }
    if (state.tab === 'home') renderHome(main);
    else if (state.tab === 'markets') renderMarkets(main);
    else if (state.tab === 'services') renderServices(main);
    else if (state.tab === 'heatmap') renderHeatMap(main);
    else if (state.tab === 'portfolio') renderPortfolio(main);
  }

  // ---------- HOME TAB ----------
  function renderHome(main) {
    const h = state.home;
    const nepse = (h.indices || []).find((i) => i.symbol === 'NEPSE') || (h.indices || [])[0] || {};
    const ss = h.stockSummary || {};
    const totalBreadth = (ss.advanced || 0) + (ss.declined || 0) + (ss.unchanged || 0) || 1;
    const advPct = ((ss.advanced || 0) / totalBreadth) * 100;
    const decPct = ((ss.declined || 0) / totalBreadth) * 100;

    const moversMap = {
      gainers: h.gainers || [],
      losers: h.losers || [],
      turnover: h.turnover || [],
      traded: h.traded || [],
      transactions: h.transactions || [],
    };
    const activeMovers = moversMap[state.moverTab] || [];

    main.innerHTML = `
      <div class="card card-hero">
        <div style="display:flex;justify-content:space-between;align-items:flex-start;gap:12px;flex-wrap:wrap">
          <div>
            <div style="font-size:12px;opacity:0.8;font-weight:600">NEPSE INDEX</div>
            <div style="font-size:32px;font-weight:800;line-height:1.15">${fmtNum(nepse.currentValue)}</div>
            <div style="margin-top:4px;font-weight:700;font-size:14px;color:${Number(nepse.change) >= 0 ? '#8ef093' : '#ff9b9a'}">
              ${signNum(nepse.change)} (${signPct(nepse.changePercent)})
            </div>
          </div>
          <div style="text-align:right">
            <span class="badge" style="background:rgba(255,255,255,0.16);color:#fff">${esc(h.marketStatus?.status || 'CLOSE')}</span>
            <div style="font-size:11px;opacity:0.75;margin-top:6px">${state.stocks.length} listed symbols</div>
          </div>
        </div>
        <div class="grid-3" style="margin-top:14px">
          ${(h.marketSummary || []).slice(0, 6).map((m) => `
            <div class="metric-box">
              <div class="metric-label">${esc(m.name)}</div>
              <div class="metric-val">${m.name.toLowerCase().includes('rs') ? fmtCr(m.value) : fmtInt(m.value)}</div>
            </div>`).join('')}
        </div>
      </div>

      <div class="card">
        <div class="card-title">
          <span>Market Breadth</span>
          <span style="font-size:12px;font-weight:600;color:var(--gray-text)">
            <span class="pos">▲ ${ss.advanced || 0}</span> ·
            <span class="neg">▼ ${ss.declined || 0}</span> ·
            <span>■ ${ss.unchanged || 0}</span>
          </span>
        </div>
        <div class="ad-bar">
          <div class="ad-adv" style="width:${advPct}%"></div>
          <div class="ad-dec" style="width:${decPct}%"></div>
          <div class="ad-unc" style="flex:1"></div>
        </div>
      </div>

      <div class="grid-2">
        <div class="card">
          <div class="card-title">Top Movers</div>
          <div class="tabs-row">
            ${[
              ['gainers', 'Gainers'],
              ['losers', 'Losers'],
              ['turnover', 'Turnover'],
              ['traded', 'Volume'],
              ['transactions', 'Txns'],
            ].map(([k, lbl]) => `<button class="pill-btn ${state.moverTab === k ? 'active' : ''}" data-mover="${k}">${lbl}</button>`).join('')}
          </div>
          <div class="table-wrap">
            <table class="data-table">
              <thead><tr><th>Symbol</th><th class="num">LTP</th><th class="num">Change</th></tr></thead>
              <tbody>
                ${activeMovers.slice(0, 10).map((m) => `
                  <tr class="clickable" data-sym="${esc(m.symbol)}">
                    <td><strong>${esc(m.symbol)}</strong><div style="font-size:11px;color:var(--gray-text)">${esc(m.name)}</div></td>
                    <td class="num"><strong>Rs ${fmtNum(m.ltp)}</strong></td>
                    <td class="num"><span class="badge ${badgeClass(m.changePercent)}">${signPct(m.changePercent)}</span></td>
                  </tr>`).join('')}
              </tbody>
            </table>
          </div>
        </div>

        <div class="card">
          <div class="card-title">Sector Sub-Indices</div>
          <div class="table-wrap">
            <table class="data-table">
              <thead><tr><th>Index</th><th class="num">Value</th><th class="num">Chg %</th></tr></thead>
              <tbody>
                ${(h.subIndices || h.indices || []).slice(0, 13).map((ix) => `
                  <tr>
                    <td><strong>${esc(ix.name)}</strong></td>
                    <td class="num">${fmtNum(ix.currentValue)}</td>
                    <td class="num"><span class="badge ${badgeClass(ix.changePercent)}">${signPct(ix.changePercent)}</span></td>
                  </tr>`).join('')}
              </tbody>
            </table>
          </div>
        </div>
      </div>

      <div class="card" id="homeNewsCard">
        <div class="card-title">Latest NEPSE News</div>
        <div id="homeNewsList" style="color:var(--gray-text);font-size:13px">Loading news...</div>
      </div>
    `;

    main.querySelectorAll('[data-mover]').forEach((b) => {
      b.addEventListener('click', () => { state.moverTab = b.dataset.mover; renderHome(main); });
    });
    main.querySelectorAll('[data-sym]').forEach((r) => {
      r.addEventListener('click', () => openStockDetail(r.dataset.sym));
    });

    api('/api/v1/news?limit=8').then((res) => {
      const list = res.news || res.items || [];
      const el = document.getElementById('homeNewsList');
      if (!el) return;
      if (!list.length) { el.textContent = 'No recent news cached.'; return; }
      el.innerHTML = list.map((n) => `
        <div style="padding:10px 0;border-bottom:1px solid var(--light-gray)">
          <div style="font-weight:700;color:var(--dark-text)">${esc(n.title)}</div>
          <div style="font-size:11px;color:var(--gray-text);margin-top:3px">
            ${esc(n.vendor || '')} · ${esc((n.createdDate || '').slice(0, 16).replace('T', ' '))}
            ${n.launchUrl ? ` · <a href="${esc(n.launchUrl)}" target="_blank" rel="noopener">Read</a>` : ''}
          </div>
        </div>`).join('');
    }).catch(() => {});
  }

  // ---------- MARKETS TAB ----------
  function renderMarkets(main) {
    const sectors = ['ALL', ...Array.from(new Set(state.stocks.map((s) => s.sector).filter(Boolean))).sort()];
    let list = state.stocks.filter((s) => state.marketSector === 'ALL' || s.sector === state.marketSector);

    const sorters = {
      turnover: (a, b) => b.turnover - a.turnover,
      gainers: (a, b) => b.changePercent - a.changePercent,
      losers: (a, b) => a.changePercent - b.changePercent,
      volume: (a, b) => b.volume - a.volume,
      symbol: (a, b) => a.symbol.localeCompare(b.symbol),
    };
    list = [...list].sort(sorters[state.marketSort] || sorters.turnover);
    const watch = new Set(getJSON(LS.watchlist, []));

    main.innerHTML = `
      <div class="card">
        <div class="card-title">
          <span>All Listed Securities (${list.length})</span>
        </div>
        <div class="form-row">
          <div class="field">
            <label>Sector</label>
            <select id="mktSectorSel">
              ${sectors.map((sec) => `<option value="${esc(sec)}" ${state.marketSector === sec ? 'selected' : ''}>${esc(sec)}</option>`).join('')}
            </select>
          </div>
          <div class="field">
            <label>Sort By</label>
            <select id="mktSortSel">
              <option value="turnover" ${state.marketSort === 'turnover' ? 'selected' : ''}>Top Turnover</option>
              <option value="gainers" ${state.marketSort === 'gainers' ? 'selected' : ''}>Top Gainers</option>
              <option value="losers" ${state.marketSort === 'losers' ? 'selected' : ''}>Top Losers</option>
              <option value="volume" ${state.marketSort === 'volume' ? 'selected' : ''}>Top Volume</option>
              <option value="symbol" ${state.marketSort === 'symbol' ? 'selected' : ''}>Symbol A–Z</option>
            </select>
          </div>
        </div>
        <div class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th></th><th>Symbol</th><th>Sector</th><th class="num">LTP</th>
                <th class="num">Chg %</th><th class="num">Volume</th><th class="num">Turnover</th>
              </tr>
            </thead>
            <tbody>
              ${list.slice(0, 150).map((s) => `
                <tr class="clickable" data-sym="${esc(s.symbol)}">
                  <td><button class="pill-btn" data-watch="${esc(s.symbol)}" style="padding:3px 7px">${watch.has(s.symbol) ? '★' : '☆'}</button></td>
                  <td><strong>${esc(s.symbol)}</strong><div style="font-size:11px;color:var(--gray-text)">${esc(s.name)}</div></td>
                  <td style="font-size:11px;color:var(--gray-text)">${esc(s.sector || '—')}</td>
                  <td class="num"><strong>Rs ${fmtNum(s.ltp)}</strong></td>
                  <td class="num"><span class="badge ${badgeClass(s.changePercent)}">${signPct(s.changePercent)}</span></td>
                  <td class="num">${fmtInt(s.volume)}</td>
                  <td class="num">${fmtCr(s.turnover)}</td>
                </tr>`).join('')}
            </tbody>
          </table>
        </div>
      </div>
    `;

    document.getElementById('mktSectorSel').addEventListener('change', (e) => { state.marketSector = e.target.value; renderMarkets(main); });
    document.getElementById('mktSortSel').addEventListener('change', (e) => { state.marketSort = e.target.value; renderMarkets(main); });
    main.querySelectorAll('[data-watch]').forEach((b) => {
      b.addEventListener('click', (e) => {
        e.stopPropagation();
        toggleWatch(b.dataset.watch);
        renderMarkets(main);
      });
    });
    main.querySelectorAll('tr[data-sym]').forEach((r) => {
      r.addEventListener('click', () => openStockDetail(r.dataset.sym));
    });
  }

  // ---------- SERVICES & TOOLS TAB ----------
  const TOOL_CATALOG = [
    // Core & Market
    { id: 'compare', zone: 'core', icon: '⚖️', title: 'Compare Stocks', sub: '2–4 stocks side-by-side' },
    { id: 'calculator', zone: 'core', icon: '🧮', title: 'NEPSE Calculator', sub: 'Buy/Sell WACC, CGT, SIP, Bonus' },
    { id: 'backtest', zone: 'premium', icon: '🧪', title: 'Strategy Backtester', sub: 'SMA Cross, RSI Revert, Breakout' },
    { id: 'brokers-analytics', zone: 'premium', icon: '🏦', title: 'Broker Flow Analytics', sub: 'Accumulation & Distribution' },
    { id: 'economy', zone: 'core', icon: '🌐', title: 'Economy & NRB', sub: 'Forex, Gold/Silver, Fuel, Inflation' },
    { id: 'brokers', zone: 'core', icon: '📋', title: 'Broker Directory', sub: 'All NEPSE member brokers' },
    // Scans & Traders Zone
    { id: 'strong-trends', zone: 'traders', icon: '📈', title: 'Strong Trends', sub: 'ADX + EMA trend leaders' },
    { id: 'stage-2-leaders', zone: 'traders', icon: '🚀', title: 'Stage 2 Leaders', sub: 'Minervini uptrend template' },
    { id: 'buy-the-dip', zone: 'traders', icon: '🎯', title: 'Buy the Dip', sub: 'Pullbacks in uptrends' },
    { id: 'rsi-scanner', zone: 'traders', icon: '⚡', title: 'RSI Scanner', sub: 'Overbought / oversold RSI' },
    { id: 'momentum-confirmation', zone: 'traders', icon: '🔥', title: 'Momentum Confirm', sub: 'Volume + price confirmation' },
    { id: 'steady-compounders', zone: 'premium', icon: '💎', title: 'Steady Compounders', sub: 'Consistent trend & fundamentals' },
    { id: 'turnarounds-warnings', zone: 'traders', icon: '⚠️', title: 'Turnarounds & Warnings', sub: 'Reversals & breakdown alerts' },
    { id: 'breakout', zone: 'traders', icon: '💥', title: 'Breakout Stocks', sub: 'Range & resistance breakouts' },
    { id: 'consolidating', zone: 'traders', icon: '🧱', title: 'Consolidating', sub: 'Tight base formations' },
    { id: 'candlestick-patterns', zone: 'traders', icon: '🕯️', title: 'Candlestick Patterns', sub: 'Engulfing, Doji, Hammer' },
    { id: 'support-resistance', zone: 'premium', icon: '📏', title: 'Support & Resistance', sub: 'Key price pivot levels' },
    { id: 'volume-shockers', zone: 'traders', icon: '📊', title: 'Volume Shockers', sub: 'Unusual volume spikes' },
    { id: 'unusual-trades', zone: 'traders', icon: '🔎', title: 'Unusual Trades', sub: 'Large floorsheet prints' },
    { id: 'bulk-transactions', zone: 'premium', icon: '📦', title: 'Bulk Transactions', sub: 'Block floorsheet trades' },
    { id: 'fresh-signals', zone: 'traders', icon: '✨', title: 'Fresh Signals', sub: 'New technical crossovers' },
    { id: 'divergence', zone: 'traders', icon: '🔀', title: 'Divergence Signals', sub: 'RSI / price divergences' },
    { id: 'contribution', zone: 'core', icon: '🏛️', title: 'Index Contribution', sub: 'Points added/dragged on NEPSE' },
    { id: 'dividends', zone: 'core', icon: '💰', title: 'Proposed Dividends', sub: 'Bonus & cash announcements' },
    { id: 'ipo', zone: 'core', icon: '🆕', title: 'IPO & Issues', sub: 'Current & upcoming offerings' },
    { id: 'mergers', zone: 'core', icon: '🤝', title: 'Mergers & Acquisitions', sub: 'Corporate merger tracker' },
  ];

  function renderServices(main) {
    if (state.activeTool) {
      renderActiveTool(main, state.activeTool);
      return;
    }
    const items = TOOL_CATALOG.filter((t) => state.serviceZone === 'all' || t.zone === state.serviceZone);
    main.innerHTML = `
      <div class="card">
        <div class="card-title">Services, Premium Zone &amp; Traders Zone</div>
        <div class="tabs-row">
          ${[
            ['all', 'All Tools'],
            ['premium', 'Premium Zone'],
            ['traders', 'Traders Zone'],
            ['core', 'Market & Info'],
          ].map(([k, lbl]) => `<button class="pill-btn ${state.serviceZone === k ? 'active' : ''}" data-zone="${k}">${lbl}</button>`).join('')}
        </div>
        <div class="tool-grid">
          ${items.map((t) => `
            <button class="tool-card ${t.zone === 'premium' ? 'premium' : t.zone === 'traders' ? 'traders' : ''}" data-tool="${t.id}">
              <div style="display:flex;justify-content:space-between;align-items:center">
                <span style="font-size:20px">${t.icon}</span>
                ${t.zone !== 'core' ? `<span class="badge ${t.zone === 'premium' ? 'badge-premium' : 'badge-traders'}">${t.zone.toUpperCase()}</span>` : ''}
              </div>
              <div class="t-title">${esc(t.title)}</div>
              <div class="t-sub">${esc(t.sub)}</div>
            </button>`).join('')}
        </div>
      </div>
    `;
    main.querySelectorAll('[data-zone]').forEach((b) => {
      b.addEventListener('click', () => { state.serviceZone = b.dataset.zone; renderServices(main); });
    });
    main.querySelectorAll('[data-tool]').forEach((b) => {
      b.addEventListener('click', () => { state.activeTool = b.dataset.tool; renderServices(main); });
    });
  }

  async function renderActiveTool(main, toolId) {
    const meta = TOOL_CATALOG.find((t) => t.id === toolId) || { title: toolId };
    const backHeader = `
      <div style="display:flex;align-items:center;gap:10px;margin-bottom:12px">
        <button class="pill-btn" id="toolBackBtn">← All Tools</button>
        <strong style="font-size:18px">${esc(meta.title)}</strong>
      </div>`;

    if (toolId === 'calculator') return renderCalculator(main, backHeader);
    if (toolId === 'compare') return renderCompare(main, backHeader);
    if (toolId === 'backtest') return renderBacktest(main, backHeader);
    if (toolId === 'brokers-analytics') return renderBrokerAnalytics(main, backHeader);
    if (toolId === 'economy') return renderEconomy(main, backHeader);
    if (toolId === 'brokers') return renderBrokersList(main, backHeader);

    main.innerHTML = `${backHeader}<div class="card"><div class="loading-box">Loading ${esc(meta.title)}...</div></div>`;
    document.getElementById('toolBackBtn').onclick = () => { state.activeTool = null; renderServices(main); };

    try {
      const res = await api(`/api/v1/tools/${encodeURIComponent(toolId)}`);
      const rows = res.stocks || res.items || res.data || res.dividends || res.brokers || (Array.isArray(res) ? res : []);
      const card = main.querySelector('.card');
      const derivedBadge = res.derived ? `<span class="badge badge-derived">DERIVED</span>` : '';
      const note = res.note ? `<p style="font-size:12px;color:var(--gray-text);margin:0 0 10px">${esc(res.note)}</p>` : '';

      if (!rows.length) {
        card.innerHTML = `<div class="card-title">${esc(meta.title)} ${derivedBadge}</div>${note}<p style="color:var(--gray-text)">No items returned for this scan.</p>`;
        return;
      }

      // Generic smart table rendering for scan/tool results
      const hasSym = rows[0] && ('symbol' in rows[0]);
      if (hasSym) {
        card.innerHTML = `
          <div class="card-title">${esc(res.title || meta.title)} (${rows.length}) ${derivedBadge}</div>
          ${note}
          <div class="table-wrap">
            <table class="data-table">
              <thead><tr><th>Symbol</th><th class="num">LTP</th><th class="num">Chg %</th><th>Signal / Details</th></tr></thead>
              <tbody>
                ${rows.slice(0, 120).map((r) => {
                  const extra = r.extra || r;
                  const detailParts = [];
                  for (const k of ['signal', 'pattern', 'rsi', 'score', 'reason', 'contribution', 'fiscalYear', 'bonus', 'cash', 'total']) {
                    if (extra[k] !== undefined && extra[k] !== null && extra[k] !== '') detailParts.push(`${k}: ${extra[k]}`);
                  }
                  return `
                    <tr class="clickable" data-sym="${esc(r.symbol)}">
                      <td><strong>${esc(r.symbol)}</strong><div style="font-size:11px;color:var(--gray-text)">${esc(r.name || '')}</div></td>
                      <td class="num">${r.ltp ? 'Rs ' + fmtNum(r.ltp) : '—'}</td>
                      <td class="num">${r.changePercent !== undefined ? `<span class="badge ${badgeClass(r.changePercent)}">${signPct(r.changePercent)}</span>` : '—'}</td>
                      <td style="font-size:12px;color:var(--gray-text)">${esc(detailParts.join(' · ') || r.sector || '—')}</td>
                    </tr>`;
                }).join('')}
              </tbody>
            </table>
          </div>`;
        card.querySelectorAll('tr[data-sym]').forEach((tr) => {
          tr.addEventListener('click', () => openStockDetail(tr.dataset.sym));
        });
      } else {
        const keys = Object.keys(rows[0]).slice(0, 6);
        card.innerHTML = `
          <div class="card-title">${esc(meta.title)} (${rows.length}) ${derivedBadge}</div>
          ${note}
          <div class="table-wrap">
            <table class="data-table">
              <thead><tr>${keys.map((k) => `<th>${esc(k)}</th>`).join('')}</tr></thead>
              <tbody>
                ${rows.slice(0, 100).map((r) => `<tr>${keys.map((k) => `<td>${esc(typeof r[k] === 'object' ? JSON.stringify(r[k]) : r[k])}</td>`).join('')}</tr>`).join('')}
              </tbody>
            </table>
          </div>`;
      }
    } catch (e) {
      main.querySelector('.card').innerHTML = `<p class="neg">Error: ${esc(e.message)}</p>`;
    }
  }

  // ---------- CALCULATOR ----------
  function renderCalculator(main, backHeader) {
    main.innerHTML = `${backHeader}
      <div class="card">
        <div class="card-title">NEPSE Share Calculator</div>
        <div class="tabs-row">
          <button class="pill-btn active" data-calc="sell">Sell (WACC &amp; CGT)</button>
          <button class="pill-btn" data-calc="buy">Buy Cost</button>
          <button class="pill-btn" data-calc="adjust">Bonus / Right Adj.</button>
          <button class="pill-btn" data-calc="sip">SIP</button>
        </div>
        <div id="calcBody"></div>
      </div>`;
    document.getElementById('toolBackBtn').onclick = () => { state.activeTool = null; renderServices(main); };

    const commRate = (amt) => {
      if (amt <= 50000) return Math.max(10, amt * 0.0036);
      if (amt <= 500000) return amt * 0.0033;
      if (amt <= 2000000) return amt * 0.0031;
      if (amt <= 10000000) return amt * 0.0027;
      return amt * 0.0024;
    };

    const showCalc = (mode) => {
      main.querySelectorAll('[data-calc]').forEach((b) => b.classList.toggle('active', b.dataset.calc === mode));
      const box = document.getElementById('calcBody');
      if (mode === 'sell' || mode === 'buy') {
        box.innerHTML = `
          <div class="form-row">
            <div class="field"><label>Quantity</label><input id="cQty" type="number" value="100" /></div>
            <div class="field"><label>${mode === 'sell' ? 'Sell Price (Rs)' : 'Buy Price (Rs)'}</label><input id="cPrice" type="number" value="500" /></div>
            ${mode === 'sell' ? `
              <div class="field"><label>WACC / Buy Price (Rs)</label><input id="cWacc" type="number" value="400" /></div>
              <div class="field"><label>CGT Rate</label>
                <select id="cCgt"><option value="0.075">7.5% (Short-term)</option><option value="0.05">5% (Long-term &gt;1 yr)</option><option value="0.10">10% (Institutional)</option></select>
              </div>` : ''}
          </div>
          <div id="calcOut" class="grid-3"></div>`;
        const update = () => {
          const qty = +document.getElementById('cQty').value || 0;
          const price = +document.getElementById('cPrice').value || 0;
          const gross = qty * price;
          const comm = commRate(gross);
          const sebon = gross * 0.00015;
          const dp = 25;
          if (mode === 'buy') {
            const total = gross + comm + sebon + dp;
            const wacc = qty > 0 ? total / qty : 0;
            document.getElementById('calcOut').innerHTML = `
              <div class="stat-tile"><div class="k">Share Amount</div><div class="v">Rs ${fmtNum(gross)}</div></div>
              <div class="stat-tile"><div class="k">Broker + SEBON + DP</div><div class="v">Rs ${fmtNum(comm + sebon + dp)}</div></div>
              <div class="stat-tile"><div class="k">Total Payable (WACC: ${fmtNum(wacc)})</div><div class="v">Rs ${fmtNum(total)}</div></div>`;
          } else {
            const wacc = +document.getElementById('cWacc').value || 0;
            const cgtRate = +document.getElementById('cCgt').value || 0.075;
            const netBeforeTax = gross - comm - sebon - dp;
            const costBasis = qty * wacc;
            const gain = Math.max(0, netBeforeTax - costBasis);
            const cgt = gain * cgtRate;
            const receivable = netBeforeTax - cgt;
            const profit = receivable - costBasis;
            document.getElementById('calcOut').innerHTML = `
              <div class="stat-tile"><div class="k">Gross Amount</div><div class="v">Rs ${fmtNum(gross)}</div></div>
              <div class="stat-tile"><div class="k">Broker + SEBON + DP</div><div class="v">Rs ${fmtNum(comm + sebon + dp)}</div></div>
              <div class="stat-tile"><div class="k">CGT (${(cgtRate * 100).toFixed(1)}%)</div><div class="v">Rs ${fmtNum(cgt)}</div></div>
              <div class="stat-tile"><div class="k">Net Receivable</div><div class="v">Rs ${fmtNum(receivable)}</div></div>
              <div class="stat-tile"><div class="k">Net Profit / Loss</div><div class="v ${chgClass(profit)}">Rs ${fmtNum(profit)}</div></div>`;
          }
        };
        box.querySelectorAll('input,select').forEach((el) => el.addEventListener('input', update));
        update();
      } else if (mode === 'adjust') {
        box.innerHTML = `
          <div class="form-row">
            <div class="field"><label>Market Price (Rs)</label><input id="aPrice" type="number" value="600" /></div>
            <div class="field"><label>Bonus %</label><input id="aBonus" type="number" value="15" /></div>
            <div class="field"><label>Right %</label><input id="aRight" type="number" value="0" /></div>
            <div class="field"><label>Right Par (Rs)</label><input id="aPar" type="number" value="100" /></div>
          </div>
          <div id="calcOut" class="grid-2"></div>`;
        const update = () => {
          const p = +document.getElementById('aPrice').value || 0;
          const b = (+document.getElementById('aBonus').value || 0) / 100;
          const r = (+document.getElementById('aRight').value || 0) / 100;
          const par = +document.getElementById('aPar').value || 100;
          const adj = (p + r * par) / (1 + b + r);
          document.getElementById('calcOut').innerHTML = `
            <div class="stat-tile"><div class="k">Adjusted Price</div><div class="v">Rs ${fmtNum(adj)}</div></div>
            <div class="stat-tile"><div class="k">Adjustment Factor</div><div class="v">${fmtNum(1 + b + r, 4)}x</div></div>`;
        };
        box.querySelectorAll('input').forEach((el) => el.addEventListener('input', update));
        update();
      } else {
        box.innerHTML = `
          <div class="form-row">
            <div class="field"><label>Monthly SIP (Rs)</label><input id="sAmt" type="number" value="5000" /></div>
            <div class="field"><label>Expected Return (% p.a.)</label><input id="sRate" type="number" value="12" /></div>
            <div class="field"><label>Years</label><input id="sYrs" type="number" value="10" /></div>
          </div>
          <div id="calcOut" class="grid-3"></div>`;
        const update = () => {
          const p = +document.getElementById('sAmt').value || 0;
          const r = (+document.getElementById('sRate').value || 0) / 100 / 12;
          const n = (+document.getElementById('sYrs').value || 0) * 12;
          const invested = p * n;
          const fv = r > 0 ? p * ((Math.pow(1 + r, n) - 1) / r) * (1 + r) : invested;
          document.getElementById('calcOut').innerHTML = `
            <div class="stat-tile"><div class="k">Total Invested</div><div class="v">${fmtCr(invested)}</div></div>
            <div class="stat-tile"><div class="k">Estimated Value</div><div class="v pos">${fmtCr(fv)}</div></div>
            <div class="stat-tile"><div class="k">Wealth Gain</div><div class="v pos">${fmtCr(fv - invested)}</div></div>`;
        };
        box.querySelectorAll('input').forEach((el) => el.addEventListener('input', update));
        update();
      }
    };

    main.querySelectorAll('[data-calc]').forEach((b) => b.addEventListener('click', () => showCalc(b.dataset.calc)));
    showCalc('sell');
  }

  // ---------- COMPARE STOCKS ----------
  function renderCompare(main, backHeader) {
    main.innerHTML = `${backHeader}
      <div class="card">
        <div class="card-title">Compare Stocks (2–4 Symbols)</div>
        <div class="form-row">
          <div class="field"><label>Symbols (comma-separated)</label><input id="cmpInput" value="NABIL,GBIME,NICA" /></div>
          <button class="primary-btn" id="cmpBtn">Compare</button>
        </div>
        <div id="cmpResult"></div>
      </div>`;
    document.getElementById('toolBackBtn').onclick = () => { state.activeTool = null; renderServices(main); };

    const run = async () => {
      const syms = document.getElementById('cmpInput').value.trim();
      const out = document.getElementById('cmpResult');
      out.innerHTML = `<div class="loading-box">Comparing...</div>`;
      try {
        const res = await api(`/api/v1/compare?symbols=${encodeURIComponent(syms)}`);
        const items = res.stocks || res.items || res.comparison || [];
        if (!items.length) { out.innerHTML = 'No comparison data.'; return; }
        const rows = [
          ['LTP', (x) => `Rs ${fmtNum(x.stock.ltp)}`],
          ['Change %', (x) => signPct(x.stock.changePercent)],
          ['Sector', (x) => x.stock.sector || '—'],
          ['EPS', (x) => fmtNum(x.stock.eps)],
          ['P/E Ratio', (x) => fmtNum(x.stock.peRatio)],
          ['Book Value', (x) => fmtNum(x.stock.bookValue)],
          ['52W High / Low', (x) => `${fmtNum(x.stock.fiftyTwoWeekHigh)} / ${fmtNum(x.stock.fiftyTwoWeekLow)}`],
          ['Market Cap', (x) => fmtCr(x.stock.marketCap)],
          ['Turnover', (x) => fmtCr(x.stock.turnover)],
          ['Listed Shares', (x) => fmtInt(x.stock.listedShares)],
        ];
        out.innerHTML = `
          <div class="table-wrap">
            <table class="data-table">
              <thead><tr><th>Metric</th>${items.map((x) => `<th class="num">${esc(x.symbol)}</th>`).join('')}</tr></thead>
              <tbody>
                ${rows.map(([lbl, fn]) => `<tr><td><strong>${lbl}</strong></td>${items.map((x) => `<td class="num">${esc(fn(x))}</td>`).join('')}</tr>`).join('')}
              </tbody>
            </table>
          </div>`;
      } catch (e) {
        out.innerHTML = `<p class="neg">${esc(e.message)}</p>`;
      }
    };
    document.getElementById('cmpBtn').onclick = run;
    run();
  }

  // ---------- BACKTESTER ----------
  function renderBacktest(main, backHeader) {
    main.innerHTML = `${backHeader}
      <div class="card">
        <div class="card-title">Strategy Backtester <span class="badge badge-derived">LOCAL CANDLES</span></div>
        <div class="form-row">
          <div class="field"><label>Symbol</label><input id="btSym" value="NABIL" /></div>
          <div class="field"><label>Strategy</label>
            <select id="btStrat">
              <option value="sma_cross">SMA Crossover</option>
              <option value="rsi_revert">RSI Mean Reversion</option>
              <option value="breakout">Channel Breakout</option>
            </select>
          </div>
          <div class="field"><label>Fast</label><input id="btFast" type="number" value="10" /></div>
          <div class="field"><label>Slow</label><input id="btSlow" type="number" value="30" /></div>
          <div class="field"><label>Fee (bps)</label><input id="btFee" type="number" value="40" /></div>
          <button class="primary-btn" id="btRunBtn">Run Backtest</button>
        </div>
        <div id="btOut"></div>
      </div>`;
    document.getElementById('toolBackBtn').onclick = () => { state.activeTool = null; renderServices(main); };

    const run = async () => {
      const sym = document.getElementById('btSym').value.trim().toUpperCase();
      const strat = document.getElementById('btStrat').value;
      const fast = document.getElementById('btFast').value;
      const slow = document.getElementById('btSlow').value;
      const fee = document.getElementById('btFee').value;
      const out = document.getElementById('btOut');
      out.innerHTML = `<div class="loading-box">Running backtest...</div>`;
      try {
        const res = await api(`/api/v1/backtest?symbol=${encodeURIComponent(sym)}&strategy=${strat}&fast=${fast}&slow=${slow}&feeBps=${fee}`);
        const keys = Object.keys(res).filter((k) => typeof res[k] !== 'object');
        out.innerHTML = `
          <div class="grid-4">
            ${keys.map((k) => `<div class="stat-tile"><div class="k">${esc(k)}</div><div class="v">${esc(typeof res[k] === 'number' ? fmtNum(res[k], 2) : res[k])}</div></div>`).join('')}
          </div>`;
      } catch (e) {
        out.innerHTML = `<p class="neg">${esc(e.message)}</p>`;
      }
    };
    document.getElementById('btRunBtn').onclick = run;
    run();
  }

  // ---------- BROKER FLOW ANALYTICS ----------
  function renderBrokerAnalytics(main, backHeader) {
    main.innerHTML = `${backHeader}
      <div class="card">
        <div class="card-title">Floorsheet Broker Analytics <span class="badge badge-derived">DERIVED</span></div>
        <div class="tabs-row">
          ${[
            ['broker-summary', 'Broker Summary'],
            ['accumulation', 'Top Accumulation'],
            ['distribution', 'Top Distribution'],
            ['aggressive-holdings', 'Aggressive Holdings'],
          ].map(([k, lbl], idx) => `<button class="pill-btn ${idx === 0 ? 'active' : ''}" data-fa="${k}">${lbl}</button>`).join('')}
        </div>
        <div id="faOut"></div>
      </div>`;
    document.getElementById('toolBackBtn').onclick = () => { state.activeTool = null; renderServices(main); };

    const load = async (kind) => {
      main.querySelectorAll('[data-fa]').forEach((b) => b.classList.toggle('active', b.dataset.fa === kind));
      const out = document.getElementById('faOut');
      out.innerHTML = `<div class="loading-box">Computing ${esc(kind)}...</div>`;
      try {
        const res = await api(`/api/v1/floorsheet-analytics/${kind}`);
        const list = res.brokers || [];
        out.innerHTML = `
          <div class="table-wrap">
            <table class="data-table">
              <thead><tr><th>Broker</th><th class="num">Buy Amt</th><th class="num">Sell Amt</th><th class="num">Net Amt</th><th class="num">Trades</th></tr></thead>
              <tbody>
                ${list.slice(0, 60).map((b) => `
                  <tr>
                    <td><strong>#${esc(b.brokerCode)}</strong> ${esc(b.name)}</td>
                    <td class="num">${fmtCr(b.buyAmount)}</td>
                    <td class="num">${fmtCr(b.sellAmount)}</td>
                    <td class="num"><span class="badge ${badgeClass(b.netAmount)}">${fmtCr(b.netAmount)}</span></td>
                    <td class="num">${fmtInt(b.trades)}</td>
                  </tr>`).join('')}
              </tbody>
            </table>
          </div>`;
      } catch (e) {
        out.innerHTML = `<p class="neg">${esc(e.message)}</p>`;
      }
    };
    main.querySelectorAll('[data-fa]').forEach((b) => b.addEventListener('click', () => load(b.dataset.fa)));
    load('broker-summary');
  }

  // ---------- ECONOMY & BROKERS LIST ----------
  function renderEconomy(main, backHeader) {
    main.innerHTML = `${backHeader}
      <div class="card">
        <div class="card-title">Economy &amp; NRB Indicators</div>
        <div class="tabs-row">
          ${['forex', 'gold-silver', 'fuel', 'inflation', 'global-markets', 'events'].map((k, i) => `<button class="pill-btn ${i === 0 ? 'active' : ''}" data-eco="${k}">${k}</button>`).join('')}
        </div>
        <pre id="ecoOut" style="white-space:pre-wrap;font-size:12px;background:#f8f9fa;padding:12px;border-radius:10px;overflow:auto;max-height:480px"></pre>
      </div>`;
    document.getElementById('toolBackBtn').onclick = () => { state.activeTool = null; renderServices(main); };
    const load = async (k) => {
      main.querySelectorAll('[data-eco]').forEach((b) => b.classList.toggle('active', b.dataset.eco === k));
      const out = document.getElementById('ecoOut');
      out.textContent = 'Loading...';
      try {
        const res = await api(`/api/v1/economy/${k}`);
        out.textContent = JSON.stringify(res, null, 2);
      } catch (e) {
        out.textContent = e.message;
      }
    };
    main.querySelectorAll('[data-eco]').forEach((b) => b.addEventListener('click', () => load(b.dataset.eco)));
    load('forex');
  }

  async function renderBrokersList(main, backHeader) {
    main.innerHTML = `${backHeader}<div class="card"><div class="loading-box">Loading brokers...</div></div>`;
    document.getElementById('toolBackBtn').onclick = () => { state.activeTool = null; renderServices(main); };
    try {
      const res = await api('/api/v1/brokers');
      const list = res.brokers || [];
      main.querySelector('.card').innerHTML = `
        <div class="card-title">NEPSE Broker Directory (${list.length})</div>
        <div class="table-wrap">
          <table class="data-table">
            <thead><tr><th>Code</th><th>Name</th><th class="num">30D Turnover</th><th class="num">Branches</th></tr></thead>
            <tbody>
              ${list.map((b) => `<tr><td><strong>${esc(b.code)}</strong></td><td>${esc(b.name)}</td><td class="num">${fmtCr(b.turnover30)}</td><td class="num">${b.branches || '—'}</td></tr>`).join('')}
            </tbody>
          </table>
        </div>`;
    } catch (e) {
      main.querySelector('.card').innerHTML = `<p class="neg">${esc(e.message)}</p>`;
    }
  }

  // ---------- HEAT MAP TAB ----------
  function renderHeatMap(main) {
    const sectors = ['ALL', ...Array.from(new Set(state.stocks.map((s) => s.sector).filter(Boolean))).sort()];
    let items = state.stocks.filter((s) => (state.hmSector === 'ALL' || s.sector === state.hmSector) && s.ltp > 0);
    const metric = state.hmMetric;
    items = [...items].sort((a, b) => (b[metric] || 0) - (a[metric] || 0)).slice(0, 60);
    const maxVal = Math.max(...items.map((s) => s[metric] || 1), 1);

    const tileColor = (chg) => {
      if (chg >= 4) return '#15803d';
      if (chg >= 1.5) return '#22a053';
      if (chg > 0) return '#52b765';
      if (chg === 0) return '#64748b';
      if (chg > -1.5) return '#e56b6a';
      if (chg > -4) return '#dc3f3e';
      return '#991b1b';
    };

    main.innerHTML = `
      <div class="card">
        <div class="card-title">Market Heat Map (Top 60)</div>
        <div class="form-row">
          <div class="field">
            <label>Sector</label>
            <select id="hmSectorSel">${sectors.map((s) => `<option value="${esc(s)}" ${state.hmSector === s ? 'selected' : ''}>${esc(s)}</option>`).join('')}</select>
          </div>
          <div class="field">
            <label>Size By</label>
            <select id="hmMetricSel">
              <option value="turnover" ${metric === 'turnover' ? 'selected' : ''}>Turnover</option>
              <option value="volume" ${metric === 'volume' ? 'selected' : ''}>Volume</option>
              <option value="marketCap" ${metric === 'marketCap' ? 'selected' : ''}>Market Cap</option>
              <option value="transactions" ${metric === 'transactions' ? 'selected' : ''}>Transactions</option>
            </select>
          </div>
        </div>
        <div class="heatmap-grid">
          ${items.map((s) => {
            const w = Math.max(76, Math.min(220, Math.round(76 + 144 * Math.sqrt((s[metric] || 0) / maxVal))));
            return `
              <div class="hm-tile" data-sym="${esc(s.symbol)}" style="flex:1 1 ${w}px;background:${tileColor(s.changePercent)}">
                <div class="hm-sym">${esc(s.symbol)}</div>
                <div class="hm-chg">${signPct(s.changePercent)} · Rs ${fmtNum(s.ltp, 0)}</div>
              </div>`;
          }).join('')}
        </div>
      </div>`;

    document.getElementById('hmSectorSel').onchange = (e) => { state.hmSector = e.target.value; renderHeatMap(main); };
    document.getElementById('hmMetricSel').onchange = (e) => { state.hmMetric = e.target.value; renderHeatMap(main); };
    main.querySelectorAll('.hm-tile').forEach((t) => t.addEventListener('click', () => openStockDetail(t.dataset.sym)));
  }

  // ---------- PORTFOLIO, WATCHLIST, NOTES & ALERTS ----------
  function toggleWatch(symbol) {
    const list = getJSON(LS.watchlist, []);
    const idx = list.indexOf(symbol);
    if (idx >= 0) list.splice(idx, 1); else list.push(symbol);
    setJSON(LS.watchlist, list);
    showToast(idx >= 0 ? `Removed ${symbol} from Watchlist` : `Added ${symbol} to Watchlist`);
  }

  function checkAlerts() {
    const alerts = getJSON(LS.alerts, []);
    alerts.forEach((a) => {
      const st = state.bySymbol[a.symbol];
      if (!st) return;
      if ((a.dir === 'above' && st.ltp >= a.price) || (a.dir === 'below' && st.ltp <= a.price)) {
        showToast(`Alert: ${a.symbol} is Rs ${fmtNum(st.ltp)} (${a.dir} ${a.price})`);
      }
    });
  }

  function renderPortfolio(main) {
    const port = getJSON(LS.portfolio, []);
    const watch = getJSON(LS.watchlist, []);
    const notes = getJSON(LS.notes, []);
    const alerts = getJSON(LS.alerts, []);

    let totalInv = 0, totalVal = 0;
    const rows = port.map((h, i) => {
      const st = state.bySymbol[h.symbol] || {};
      const ltp = st.ltp || h.buyPrice;
      const inv = h.qty * h.buyPrice;
      const val = h.qty * ltp;
      const pnl = val - inv;
      totalInv += inv;
      totalVal += val;
      return { ...h, i, ltp, inv, val, pnl, pct: inv > 0 ? (pnl / inv) * 100 : 0 };
    });
    const totalPnl = totalVal - totalInv;

    main.innerHTML = `
      <div class="card card-hero">
        <div style="font-size:12px;opacity:0.8">LOCAL PORTFOLIO VALUE (BROWSER STORAGE)</div>
        <div style="font-size:30px;font-weight:800;margin-top:4px">Rs ${fmtNum(totalVal)}</div>
        <div style="margin-top:4px;font-weight:700;color:${totalPnl >= 0 ? '#8ef093' : '#ff9b9a'}">
          P&amp;L: Rs ${fmtNum(totalPnl)} (${totalInv > 0 ? signPct((totalPnl / totalInv) * 100) : '0.00%'}) · Invested: Rs ${fmtNum(totalInv)}
        </div>
      </div>

      <div class="card">
        <div class="card-title">Add Holding</div>
        <div class="form-row">
          <div class="field"><label>Symbol</label><input id="pSym" placeholder="e.g. NABIL" /></div>
          <div class="field"><label>Units</label><input id="pQty" type="number" placeholder="100" /></div>
          <div class="field"><label>Buy Price (WACC)</label><input id="pBuy" type="number" placeholder="520" /></div>
          <button class="primary-btn" id="pAddBtn">+ Add</button>
        </div>
        <div class="table-wrap">
          <table class="data-table">
            <thead><tr><th>Symbol</th><th class="num">Qty</th><th class="num">WACC</th><th class="num">LTP</th><th class="num">P&amp;L</th><th></th></tr></thead>
            <tbody>
              ${rows.length ? rows.map((r) => `
                <tr class="clickable" data-sym="${esc(r.symbol)}">
                  <td><strong>${esc(r.symbol)}</strong></td>
                  <td class="num">${fmtInt(r.qty)}</td>
                  <td class="num">${fmtNum(r.buyPrice)}</td>
                  <td class="num">${fmtNum(r.ltp)}</td>
                  <td class="num"><span class="badge ${badgeClass(r.pnl)}">${fmtNum(r.pnl)} (${signPct(r.pct)})</span></td>
                  <td class="num"><button class="danger-btn" data-delp="${r.i}">✕</button></td>
                </tr>`).join('') : `<tr><td colspan="6" style="color:var(--gray-text)">No holdings yet.</td></tr>`}
            </tbody>
          </table>
        </div>
      </div>

      <div class="grid-2">
        <div class="card">
          <div class="card-title">Watchlist (${watch.length})</div>
          <div class="table-wrap">
            <table class="data-table">
              <tbody>
                ${watch.length ? watch.map((sym) => {
                  const st = state.bySymbol[sym] || { ltp: 0, changePercent: 0 };
                  return `<tr class="clickable" data-sym="${esc(sym)}">
                    <td><strong>${esc(sym)}</strong></td>
                    <td class="num">Rs ${fmtNum(st.ltp)}</td>
                    <td class="num"><span class="badge ${badgeClass(st.changePercent)}">${signPct(st.changePercent)}</span></td>
                    <td class="num"><button class="danger-btn" data-delw="${esc(sym)}">✕</button></td>
                  </tr>`;
                }).join('') : `<tr><td style="color:var(--gray-text)">Tap ☆ on any stock to watch it.</td></tr>`}
              </tbody>
            </table>
          </div>
        </div>

        <div class="card">
          <div class="card-title">Price Alerts &amp; Notes</div>
          <div class="form-row">
            <div class="field"><label>Symbol</label><input id="aSym" placeholder="NICA" /></div>
            <div class="field"><label>Condition</label><select id="aDir"><option value="above">Above</option><option value="below">Below</option></select></div>
            <div class="field"><label>Price</label><input id="aPrice" type="number" placeholder="450" /></div>
            <button class="primary-btn" id="aAddBtn">+ Alert</button>
          </div>
          ${alerts.map((a, i) => `<div style="display:flex;justify-content:space-between;padding:6px 0;border-bottom:1px solid var(--light-gray);font-size:13px">
            <span><strong>${esc(a.symbol)}</strong> ${esc(a.dir)} Rs ${fmtNum(a.price)}</span>
            <button class="danger-btn" data-dela="${i}">✕</button>
          </div>`).join('')}
          <div class="form-row" style="margin-top:12px">
            <div class="field"><label>Quick Note</label><input id="nTxt" placeholder="Write a trade note..." /></div>
            <button class="primary-btn" id="nAddBtn">+ Note</button>
          </div>
          ${notes.map((n, i) => `<div style="display:flex;justify-content:space-between;padding:6px 0;border-bottom:1px solid var(--light-gray);font-size:13px">
            <span>${esc(n)}</span>
            <button class="danger-btn" data-deln="${i}">✕</button>
          </div>`).join('')}
        </div>
      </div>
    `;

    document.getElementById('pAddBtn').onclick = () => {
      const symbol = document.getElementById('pSym').value.trim().toUpperCase();
      const qty = +document.getElementById('pQty').value;
      const buyPrice = +document.getElementById('pBuy').value;
      if (!symbol || qty <= 0 || buyPrice <= 0) return showToast('Enter valid symbol, units, and buy price');
      port.push({ symbol, qty, buyPrice });
      setJSON(LS.portfolio, port);
      renderPortfolio(main);
    };
    document.getElementById('aAddBtn').onclick = () => {
      const symbol = document.getElementById('aSym').value.trim().toUpperCase();
      const dir = document.getElementById('aDir').value;
      const price = +document.getElementById('aPrice').value;
      if (!symbol || price <= 0) return showToast('Enter valid alert');
      alerts.push({ symbol, dir, price });
      setJSON(LS.alerts, alerts);
      renderPortfolio(main);
    };
    document.getElementById('nAddBtn').onclick = () => {
      const txt = document.getElementById('nTxt').value.trim();
      if (!txt) return;
      notes.unshift(txt);
      setJSON(LS.notes, notes);
      renderPortfolio(main);
    };
    main.querySelectorAll('[data-delp]').forEach((b) => b.onclick = (e) => { e.stopPropagation(); port.splice(+b.dataset.delp, 1); setJSON(LS.portfolio, port); renderPortfolio(main); });
    main.querySelectorAll('[data-delw]').forEach((b) => b.onclick = (e) => { e.stopPropagation(); toggleWatch(b.dataset.delw); renderPortfolio(main); });
    main.querySelectorAll('[data-dela]').forEach((b) => b.onclick = () => { alerts.splice(+b.dataset.dela, 1); setJSON(LS.alerts, alerts); renderPortfolio(main); });
    main.querySelectorAll('[data-deln]').forEach((b) => b.onclick = () => { notes.splice(+b.dataset.deln, 1); setJSON(LS.notes, notes); renderPortfolio(main); });
    main.querySelectorAll('tr[data-sym]').forEach((r) => r.onclick = () => openStockDetail(r.dataset.sym));
  }

  // ---------- STOCK DETAIL MODAL ----------
  function bindModals() {
    document.getElementById('detailBackdrop').onclick = closeStockDetail;
    document.getElementById('detailCloseBtn').onclick = closeStockDetail;
    document.getElementById('settingsBackdrop').onclick = closeSettings;
    document.getElementById('settingsCloseBtn').onclick = closeSettings;
    document.getElementById('detailWatchBtn').onclick = () => {
      if (!state.detailSymbol) return;
      toggleWatch(state.detailSymbol);
      updateDetailWatchBtn();
    };
  }

  function updateDetailWatchBtn() {
    const watch = new Set(getJSON(LS.watchlist, []));
    const btn = document.getElementById('detailWatchBtn');
    btn.textContent = watch.has(state.detailSymbol) ? '★ Watching' : '☆ Watch';
  }

  function closeStockDetail() {
    document.getElementById('detailModal').classList.add('hidden');
    state.detailSymbol = null;
  }

  async function openStockDetail(symbol) {
    state.detailSymbol = symbol;
    state.detailTab = 'overview';
    state.fsPage = 1;
    updateDetailWatchBtn();
    document.getElementById('detailHeaderTitle').textContent = symbol;
    document.getElementById('detailModal').classList.remove('hidden');
    renderStockDetail();
  }

  async function renderStockDetail() {
    const sym = state.detailSymbol;
    const body = document.getElementById('detailBody');
    body.innerHTML = `<div class="loading-box">Loading ${esc(sym)}...</div>`;

    try {
      const detail = await api(`/api/v1/stocks/${encodeURIComponent(sym)}`);
      const st = detail.stock || state.bySymbol[sym] || { symbol: sym };
      document.getElementById('detailHeaderTitle').innerHTML = `${esc(st.symbol)} <span style="font-size:13px;font-weight:500;color:var(--gray-text)">${esc(st.name || '')}</span>`;

      body.innerHTML = `
        <div class="card">
          <div style="display:flex;justify-content:space-between;align-items:baseline;flex-wrap:wrap;gap:8px">
            <div>
              <span style="font-size:26px;font-weight:800">Rs ${fmtNum(st.ltp)}</span>
              <span class="badge ${badgeClass(st.changePercent)}" style="margin-left:8px">${signNum(st.change)} (${signPct(st.changePercent)})</span>
            </div>
            <span class="badge badge-neutral">${esc(st.sector || 'NEPSE')}</span>
          </div>

          <div style="display:flex;justify-content:space-between;align-items:center;margin:12px 0 8px;flex-wrap:wrap;gap:6px">
            <div class="tabs-row" style="margin:0;padding:0">
              ${['1D', '1W', '1M', '3M', '6M', '1Y', 'ALL'].map((r) => `<button class="pill-btn ${state.chartRange === r ? 'active' : ''}" data-range="${r}">${r}</button>`).join('')}
            </div>
            <div class="tabs-row" style="margin:0;padding:0">
              <button class="pill-btn ${state.chartMode === 'line' ? 'active' : ''}" data-cmode="line">Line</button>
              <button class="pill-btn ${state.chartMode === 'candle' ? 'active' : ''}" data-cmode="candle">Candle</button>
            </div>
          </div>

          <div class="chart-wrap">
            <canvas id="stockChartCanvas"></canvas>
            <div id="chartTooltip" class="chart-tooltip hidden"></div>
          </div>
        </div>

        <div class="tabs-row">
          ${[
            ['overview', 'Overview'],
            ['depth', 'Market Depth'],
            ['floorsheet', 'Floorsheet'],
            ['technical', 'Technical'],
          ].map(([k, lbl]) => `<button class="pill-btn ${state.detailTab === k ? 'active' : ''}" data-dtab="${k}">${lbl}</button>`).join('')}
        </div>
        <div id="detailTabBody"></div>
      `;

      body.querySelectorAll('[data-range]').forEach((b) => b.onclick = () => { state.chartRange = b.dataset.range; loadAndDrawChart(sym); body.querySelectorAll('[data-range]').forEach((x) => x.classList.toggle('active', x === b)); });
      body.querySelectorAll('[data-cmode]').forEach((b) => b.onclick = () => { state.chartMode = b.dataset.cmode; loadAndDrawChart(sym); body.querySelectorAll('[data-cmode]').forEach((x) => x.classList.toggle('active', x === b)); });
      body.querySelectorAll('[data-dtab]').forEach((b) => b.onclick = () => { state.detailTab = b.dataset.dtab; body.querySelectorAll('[data-dtab]').forEach((x) => x.classList.toggle('active', x === b)); renderDetailSubTab(sym, detail); });

      loadAndDrawChart(sym);
      renderDetailSubTab(sym, detail);
    } catch (e) {
      body.innerHTML = `<div class="card"><p class="neg">${esc(e.message)}</p></div>`;
    }
  }

  async function loadAndDrawChart(sym) {
    const canvas = document.getElementById('stockChartCanvas');
    const tip = document.getElementById('chartTooltip');
    if (!canvas) return;
    try {
      const res = await api(`/api/v1/chart/${encodeURIComponent(sym)}?range=${state.chartRange}`);
      const candles = res.candles || [];
      drawChart(canvas, tip, candles, state.chartMode);
    } catch {
      const ctx = canvas.getContext('2d');
      ctx.clearRect(0, 0, canvas.width, canvas.height);
    }
  }

  function drawChart(canvas, tip, candles, mode) {
    const dpr = window.devicePixelRatio || 1;
    const rect = canvas.parentElement.getBoundingClientRect();
    canvas.width = Math.max(300, rect.width * dpr);
    canvas.height = Math.max(200, rect.height * dpr);
    const ctx = canvas.getContext('2d');
    ctx.scale(dpr, dpr);
    const W = rect.width, H = rect.height;
    ctx.clearRect(0, 0, W, H);

    if (!candles.length) {
      ctx.fillStyle = '#6b7280';
      ctx.font = '13px Outfit, sans-serif';
      ctx.fillText('No chart data available', 16, 30);
      return;
    }

    const pad = { t: 16, r: 14, b: 24, l: 12 };
    const cw = W - pad.l - pad.r;
    const ch = H - pad.t - pad.b;
    const lows = candles.map((c) => c.l || c.c);
    const highs = candles.map((c) => c.h || c.c);
    let minP = Math.min(...lows), maxP = Math.max(...highs);
    if (maxP === minP) { minP *= 0.99; maxP *= 1.01; }

    const xAt = (i) => pad.l + (candles.length === 1 ? cw / 2 : (i / (candles.length - 1)) * cw);
    const yAt = (p) => pad.t + ch - ((p - minP) / (maxP - minP)) * ch;

    // Grid lines
    ctx.strokeStyle = '#e5e7eb';
    ctx.lineWidth = 1;
    for (let g = 0; g <= 3; g++) {
      const y = pad.t + (ch * g) / 3;
      ctx.beginPath(); ctx.moveTo(pad.l, y); ctx.lineTo(W - pad.r, y); ctx.stroke();
      const val = maxP - ((maxP - minP) * g) / 3;
      ctx.fillStyle = '#6b7280';
      ctx.font = '10px Outfit, sans-serif';
      ctx.fillText(val.toFixed(1), pad.l + 4, y - 3);
    }

    if (mode === 'candle') {
      const bw = Math.max(2, Math.min(10, (cw / candles.length) * 0.68));
      candles.forEach((c, i) => {
        const x = xAt(i);
        const up = c.c >= c.o;
        ctx.strokeStyle = up ? '#389e4b' : '#fc5857';
        ctx.fillStyle = up ? '#6dbc70' : '#fc5857';
        ctx.beginPath(); ctx.moveTo(x, yAt(c.h)); ctx.lineTo(x, yAt(c.l)); ctx.stroke();
        const top = yAt(Math.max(c.o, c.c)), bot = yAt(Math.min(c.o, c.c));
        ctx.fillRect(x - bw / 2, top, bw, Math.max(1.5, bot - top));
      });
    } else {
      const up = candles[candles.length - 1].c >= candles[0].o;
      const stroke = up ? '#389e4b' : '#fc5857';
      ctx.beginPath();
      candles.forEach((c, i) => {
        const x = xAt(i), y = yAt(c.c);
        if (i === 0) ctx.moveTo(x, y); else ctx.lineTo(x, y);
      });
      ctx.strokeStyle = stroke;
      ctx.lineWidth = 2;
      ctx.stroke();

      ctx.lineTo(xAt(candles.length - 1), pad.t + ch);
      ctx.lineTo(xAt(0), pad.t + ch);
      ctx.closePath();
      ctx.fillStyle = up ? 'rgba(109, 188, 112, 0.16)' : 'rgba(252, 88, 87, 0.16)';
      ctx.fill();
    }

    canvas.onmousemove = (ev) => {
      const r = canvas.getBoundingClientRect();
      const mx = ev.clientX - r.left;
      const idx = Math.max(0, Math.min(candles.length - 1, Math.round(((mx - pad.l) / cw) * (candles.length - 1))));
      const c = candles[idx];
      const dt = new Date(c.t * 1000).toLocaleString('en-US', { timeZone: 'Asia/Kathmandu', month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' });
      tip.textContent = `${dt} · O:${fmtNum(c.o)} H:${fmtNum(c.h)} L:${fmtNum(c.l)} C:${fmtNum(c.c)}`;
      tip.classList.remove('hidden');
    };
    canvas.onmouseleave = () => tip.classList.add('hidden');
  }

  async function renderDetailSubTab(sym, detail) {
    const box = document.getElementById('detailTabBody');
    const st = detail.stock || state.bySymbol[sym] || {};
    const gen = detail.general || {};

    if (state.detailTab === 'overview') {
      box.innerHTML = `
        <div class="card">
          <div class="grid-4">
            <div class="stat-tile"><div class="k">Open</div><div class="v">${fmtNum(st.open)}</div></div>
            <div class="stat-tile"><div class="k">High / Low</div><div class="v">${fmtNum(st.high)} / ${fmtNum(st.low)}</div></div>
            <div class="stat-tile"><div class="k">Prev Close</div><div class="v">${fmtNum(st.previousClose)}</div></div>
            <div class="stat-tile"><div class="k">Volume</div><div class="v">${fmtInt(st.volume)}</div></div>
            <div class="stat-tile"><div class="k">Turnover</div><div class="v">${fmtCr(st.turnover)}</div></div>
            <div class="stat-tile"><div class="k">52W High / Low</div><div class="v">${fmtNum(st.fiftyTwoWeekHigh)} / ${fmtNum(st.fiftyTwoWeekLow)}</div></div>
            <div class="stat-tile"><div class="k">EPS / P/E</div><div class="v">${fmtNum(st.eps)} / ${fmtNum(st.peRatio)}</div></div>
            <div class="stat-tile"><div class="k">Book Value</div><div class="v">${fmtNum(st.bookValue)}</div></div>
            <div class="stat-tile"><div class="k">Market Cap</div><div class="v">${fmtCr(st.marketCap || gen.marketCap)}</div></div>
            <div class="stat-tile"><div class="k">Listed Shares</div><div class="v">${fmtInt(st.listedShares || gen.listedShares)}</div></div>
            <div class="stat-tile"><div class="k">1Y Yield</div><div class="v">${fmtNum(st.oneYearYield)}%</div></div>
            <div class="stat-tile"><div class="k">Transactions</div><div class="v">${fmtInt(st.transactions)}</div></div>
          </div>
        </div>`;
    } else if (state.detailTab === 'depth') {
      box.innerHTML = `<div class="card"><div class="loading-box">Loading depth...</div></div>`;
      const d = await api(`/api/v1/depth/${encodeURIComponent(sym)}`);
      const buy = d.buy || d.buyDepth || [];
      const sell = d.sell || d.sellDepth || [];
      box.innerHTML = `
        <div class="card">
          <div class="card-title">
            <span>Market Depth</span>
            <span class="badge ${d.derived ? 'badge-derived' : 'badge-pos'}">${d.derived ? 'DERIVED FROM FLOORSHEET' : 'OFFICIAL NEPSE'}</span>
          </div>
          <div class="grid-2">
            <div>
              <strong class="pos">Buy Side (Qty: ${fmtInt(d.buyTotalQty)})</strong>
              <table class="data-table"><thead><tr><th>Price / Broker</th><th class="num">Qty</th></tr></thead><tbody>
                ${buy.slice(0, 10).map((b) => `<tr><td>${esc(b.rate ?? b.price ?? b.brokerName ?? b.brokerId ?? '—')}</td><td class="num">${fmtInt(b.qty ?? b.quantity)}</td></tr>`).join('') || '<tr><td colspan="2">No data</td></tr>'}
              </tbody></table>
            </div>
            <div>
              <strong class="neg">Sell Side (Qty: ${fmtInt(d.sellTotalQty)})</strong>
              <table class="data-table"><thead><tr><th>Price / Broker</th><th class="num">Qty</th></tr></thead><tbody>
                ${sell.slice(0, 10).map((s) => `<tr><td>${esc(s.rate ?? s.price ?? s.brokerName ?? s.brokerId ?? '—')}</td><td class="num">${fmtInt(s.qty ?? s.quantity)}</td></tr>`).join('') || '<tr><td colspan="2">No data</td></tr>'}
              </tbody></table>
            </div>
          </div>
        </div>`;
    } else if (state.detailTab === 'floorsheet') {
      box.innerHTML = `<div class="card"><div class="loading-box">Loading floorsheet...</div></div>`;
      const fs = await api(`/api/v1/floorsheet/${encodeURIComponent(sym)}?page=${state.fsPage}&size=50`);
      const trades = fs.trades || [];
      box.innerHTML = `
        <div class="card">
          <div class="card-title">
            <span>Floorsheet (${fmtInt(fs.totalTrades || trades.length)} trades)</span>
            <span style="font-size:12px;color:var(--gray-text)">Page ${fs.page || 1} / ${fs.pages || 1}</span>
          </div>
          <div style="display:flex;gap:8px;margin-bottom:10px">
            <button class="pill-btn" id="fsPrev" ${(fs.page || 1) <= 1 ? 'disabled' : ''}>← Prev</button>
            <button class="pill-btn" id="fsNext" ${(fs.page || 1) >= (fs.pages || 1) ? 'disabled' : ''}>Next →</button>
          </div>
          <div class="table-wrap">
            <table class="data-table">
              <thead><tr><th>Contract</th><th>Buyer</th><th>Seller</th><th class="num">Qty</th><th class="num">Rate</th><th class="num">Amount</th></tr></thead>
              <tbody>
                ${trades.map((t) => `<tr>
                  <td style="font-size:11px">${esc(t.contractId)}</td>
                  <td>#${esc(t.buyerMemberId || t.buyerBrokerId)}</td>
                  <td>#${esc(t.sellerMemberId || t.sellerBrokerId)}</td>
                  <td class="num">${fmtInt(t.quantity)}</td>
                  <td class="num">${fmtNum(t.rate)}</td>
                  <td class="num">${fmtNum(t.amount, 0)}</td>
                </tr>`).join('')}
              </tbody>
            </table>
          </div>
        </div>`;
      document.getElementById('fsPrev').onclick = () => { if (state.fsPage > 1) { state.fsPage--; renderDetailSubTab(sym, detail); } };
      document.getElementById('fsNext').onclick = () => { if (state.fsPage < (fs.pages || 1)) { state.fsPage++; renderDetailSubTab(sym, detail); } };
    } else {
      box.innerHTML = `<div class="card"><div class="loading-box">Loading technicals...</div></div>`;
      const tech = await api(`/api/v1/technical/${encodeURIComponent(sym)}`);
      box.innerHTML = `<div class="card"><div class="card-title">Technical Ratings</div><pre style="white-space:pre-wrap;font-size:12px;background:#f8f9fa;padding:12px;border-radius:10px;overflow:auto">${esc(JSON.stringify(tech, null, 2))}</pre></div>`;
    }
  }

  // ---------- SETTINGS MODAL ----------
  function openSettings() {
    document.getElementById('settingsModal').classList.remove('hidden');
    const h = state.health || {};
    document.getElementById('settingsBody').innerHTML = `
      <div class="card" style="margin-bottom:12px">
        <div class="card-title">Backend Connection</div>
        <div class="field" style="margin-bottom:10px">
          <label>API Base URL (leave blank when served by Go backend, or enter your Cloudflare Tunnel URL)</label>
          <input id="apiBaseInput" value="${esc(apiBase())}" placeholder="https://your-tunnel.trycloudflare.com" />
        </div>
        <button class="primary-btn" id="saveApiBtn">Save &amp; Reconnect</button>
      </div>
      <div class="card">
        <div class="card-title">SQLite Store Status</div>
        <div class="grid-2">
          <div class="stat-tile"><div class="k">Stocks</div><div class="v">${fmtInt(h.dbStocks || state.stocks.length)}</div></div>
          <div class="stat-tile"><div class="k">Trades</div><div class="v">${fmtInt(h.dbTrades || 0)}</div></div>
          <div class="stat-tile"><div class="k">Brokers</div><div class="v">${fmtInt(h.dbBrokers || 0)}</div></div>
          <div class="stat-tile"><div class="k">Latest Trade Date</div><div class="v">${esc(h.latestTradeDate || 'Seed 2026-12-11')}</div></div>
        </div>
      </div>`;
    document.getElementById('saveApiBtn').onclick = () => {
      localStorage.setItem(LS.apiBase, document.getElementById('apiBaseInput').value.trim());
      closeSettings();
      loadInitial();
      connectSSE();
    };
  }
  window.anepseOpenSettings = openSettings;

  function closeSettings() {
    document.getElementById('settingsModal').classList.add('hidden');
  }

  init();
})();

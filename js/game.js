// Game controller: save data, hangar, R&D, records, flight loop and HUD.
(function () {
  'use strict';
  const { PARTS, UPGRADES, MILESTONES, DEFAULT_DESIGN } = window;
  const S = window.Sim, R = window.Render, Sfx = window.Sfx;
  const { PLANET, MOON } = S;
  const KEY = 'apogee.save.v1';
  const WARPS = [1, 2, 4, 10, 50, 100, 500, 1000];
  const $ = id => document.getElementById(id);
  const esc = s => String(s).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const money = n => '$' + Math.round(n).toLocaleString();
  const clone = o => JSON.parse(JSON.stringify(o));
  const dist = R.fmtDist;

  // ---------- save ----------
  let save;
  function freshSave() {
    return { cash: 0, unlocked: [], upg: {}, milestones: {}, records: { maxAlt: 0, maxSpeed: 0, flights: 0 }, design: clone(DEFAULT_DESIGN), muted: false };
  }
  function load(hot) {
    let s = null;
    try { s = JSON.parse(localStorage.getItem(KEY)); } catch (e) { s = null; }
    if (!s && hot && hot.save) s = hot.save;
    const base = freshSave();
    save = Object.assign(base, s || {});
    save.records = Object.assign(freshSave().records, save.records || {});
    validateDesign();
  }
  function persist() { try { localStorage.setItem(KEY, JSON.stringify(save)); } catch (e) { /* storage unavailable */ } }

  const owned = (cat, id) => {
    const P = cat === 'chute' ? PARTS.chute : PARTS[cat][id];
    return !!P && (P.cost === 0 || save.unlocked.includes(cat + '.' + id));
  };
  const upgLevel = id => save.upg[id] || 0;
  const upgVal = id => S.upgradeValue(save, id);

  function validateDesign() {
    const d = save.design;
    if (!d || !Array.isArray(d.stages) || !d.stages.length) { save.design = clone(DEFAULT_DESIGN); return; }
    if (!owned('noses', d.nose)) d.nose = 'none';
    if (!owned('fins', d.fins)) d.fins = 'basic';
    if (d.chute && !owned('chute', 'chute')) d.chute = false;
    d.stages = d.stages.slice(0, upgVal('stages'));
    for (const s of d.stages) {
      if (!owned('engines', s.engine)) s.engine = 'popper';
      s.tanks = (s.tanks || []).filter(t => owned('tanks', t)).slice(0, upgVal('slots'));
    }
  }

  // ---------- tabs ----------
  let tab = 'hangar';
  function showTab(name) {
    tab = name;
    for (const b of document.querySelectorAll('#tabs button')) b.classList.toggle('on', b.dataset.tab === name);
    for (const id of ['hangar', 'rnd', 'records', 'flight']) $(id).classList.toggle('on', id === name);
    document.body.classList.toggle('flying', name === 'flight');
    if (name === 'hangar') renderHangar();
    if (name === 'rnd') renderRnd();
    if (name === 'records') renderRecords();
    updateCash();
  }
  function updateCash() { $('cash').textContent = money(save.cash); }

  // ---------- hangar ----------
  function nextGoal() { return MILESTONES.find(m => !save.milestones[m.id]); }

  function renderHangar() {
    validateDesign();
    const d = save.design, st = S.designStats(d, save);
    const maxStages = upgVal('stages'), slots = upgVal('slots');
    const n = d.stages.length;
    const chips = (cat, cur, act, extra) => Object.entries(PARTS[cat]).filter(([id]) => owned(cat, id))
      .map(([id, p]) => `<button class="chip ${id === cur ? 'on' : ''}" data-a="${act}" data-id="${id}" ${extra || ''}>${esc(p.name)}</button>`).join('');
    let html = `<h2>Build your rocket</h2>
      <div class="totals">
        <div><b>${st.mass.toFixed(2)} t</b>Mass</div>
        <div><b>${Math.round(st.dvVac).toLocaleString()} m/s</b>Total Δv (vacuum)</div>
        <div><b class="${st.stages[0].twr < 1 ? 'bad' : ''}">${st.stages[0].twr.toFixed(2)}</b>Liftoff TWR</div>
      </div>
      <button class="launch" data-a="launch">Launch</button>
      ${st.stages[0].twr < 1 ? '<p class="hint" style="color:var(--bad)">Too heavy to leave the pad: thrust must beat weight (TWR above 1).</p>' : ''}
      <div class="card"><h3>Command pod</h3>
        <div class="row"><span class="lab">Nose</span>${chips('noses', d.nose, 'nose')}</div>
        <div class="row"><span class="lab">Chute</span>${owned('chute', 'chute')
          ? `<button class="chip ${d.chute ? 'on' : ''}" data-a="chute">${d.chute ? 'Parachute fitted' : 'No parachute'}</button>`
          : '<span class="hint">Unlock parachutes in R&amp;D to bring the pod home.</span>'}</div>
      </div>`;
    for (let i = n - 1; i >= 0; i--) {
      const s = d.stages[i], ss = st.stages[i];
      const tanks = s.tanks.map((t, j) => `<span class="tank">${esc(PARTS.tanks[t].name)}<button data-a="rmTank" data-i="${i}" data-j="${j}" aria-label="Remove tank">×</button></span>`).join('');
      const full = s.tanks.length >= slots;
      const add = Object.entries(PARTS.tanks).filter(([id]) => owned('tanks', id))
        .map(([id, p]) => `<button class="chip" data-a="addTank" data-i="${i}" data-id="${id}" ${full ? 'disabled' : ''}>+ ${esc(p.name)}</button>`).join('');
      html += `<div class="card"><h3>Stage ${i + 1}<span class="hint">${i === 0 ? 'fires first' : 'fires after stage ' + i}</span>
          ${n > 1 ? `<button class="mini danger x" data-a="rmStage" data-i="${i}">Remove</button>` : ''}</h3>
        <div class="row"><span class="lab">Engine</span>${chips('engines', s.engine, 'engine', `data-i="${i}"`)}</div>
        <div class="row"><span class="lab">Tanks</span>${tanks || '<span class="hint">No fuel!</span>'}</div>
        <div class="row"><span class="lab">${s.tanks.length}/${slots}</span>${add}</div>
        ${i === 0 ? `<div class="row"><span class="lab">Fins</span>${chips('fins', d.fins, 'fins')}</div>` : ''}
        <div class="stat"><span>Δv <b>${Math.round(ss.dvVac)} m/s</b></span><span>TWR <b class="${i === 0 && ss.twr < 1 ? 'bad' : ''}">${ss.twr.toFixed(2)}</b></span>
          <span>Burn <b>${Math.round(ss.burn)} s</b></span><span>Mass <b>${ss.m0.toFixed(2)} t</b></span></div>
      </div>`;
    }
    html += n < maxStages
      ? `<button class="chip" data-a="addStage" style="width:100%">+ Add a stage on top</button>`
      : `<p class="hint">${maxStages === 1 ? 'Single stage only. Buy Decouplers in R&D to stack stages.' : 'Stage limit reached. More decouplers in R&D.'}</p>`;
    html += `<p class="hint">More engines, tanks and upgrades in <button class="linkish" data-a="goRnd">R&amp;D</button>. <button class="linkish" data-a="reset">Reset to starter rocket</button></p>`;
    $('editor').innerHTML = html;

    const g = nextGoal();
    $('pvinfo').innerHTML = `<div class="big">${save.records.maxAlt > 0 ? 'Best ' + esc(dist(save.records.maxAlt)) : 'First launch'}</div>
      ${g ? `<div class="sub">Next goal: ${esc(g.name)}: ${esc(g.desc)} (+${money(g.reward)})</div>` : '<div class="sub">Every milestone done. Legend.</div>'}`;
    drawPreview();
  }

  function editorClick(e) {
    const b = e.target.closest('[data-a]'); if (!b) return;
    const d = save.design, a = b.dataset.a, i = +b.dataset.i, id = b.dataset.id;
    switch (a) {
      case 'launch': startFlight(); return;
      case 'goRnd': showTab('rnd'); return;
      case 'reset': save.design = clone(DEFAULT_DESIGN); break;
      case 'nose': d.nose = id; break;
      case 'fins': d.fins = id; break;
      case 'chute': d.chute = !d.chute; break;
      case 'engine': d.stages[i].engine = id; break;
      case 'addTank': if (d.stages[i].tanks.length < upgVal('slots')) d.stages[i].tanks.push(id); break;
      case 'rmTank': d.stages[i].tanks.splice(+b.dataset.j, 1); break;
      case 'addStage': if (d.stages.length < upgVal('stages')) d.stages.push({ engine: 'popper', tanks: ['can'] }); break;
      case 'rmStage': if (d.stages.length > 1) d.stages.splice(i, 1); break;
    }
    persist(); renderHangar();
  }

  function sizeCanvas(cv) {
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    const w = cv.clientWidth, h = cv.clientHeight;
    if (cv.width !== Math.round(w * dpr) || cv.height !== Math.round(h * dpr)) { cv.width = Math.round(w * dpr); cv.height = Math.round(h * dpr); }
    return { w, h, dpr };
  }

  function drawPreview() {
    const cv = $('pv'); const { w, h, dpr } = sizeCanvas(cv);
    if (!w || !h) return;
    const ctx = cv.getContext('2d');
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    const sky = ctx.createLinearGradient(0, 0, 0, h);
    sky.addColorStop(0, '#2f7fd4'); sky.addColorStop(1, '#cbe9ff');
    ctx.fillStyle = sky; ctx.fillRect(0, 0, w, h);
    const d = save.design;
    const L = R.layout(d.stages.map((s, i) => ({ engine: s.engine, tanks: s.tanks, fins: i === 0 ? d.fins : 'none' })), { nose: d.nose, chute: d.chute });
    const groundY = h * 0.86;
    const sc = Math.min((groundY - h * 0.2) / Math.max(L.h, 10), w * 0.12 / L.w * 2, 22);
    // hills
    ctx.fillStyle = '#6aa86a';
    ctx.beginPath(); ctx.moveTo(0, groundY); ctx.quadraticCurveTo(w * 0.2, groundY - h * 0.12, w * 0.45, groundY); ctx.quadraticCurveTo(w * 0.75, groundY - h * 0.18, w, groundY - h * 0.04); ctx.lineTo(w, h); ctx.lineTo(0, h); ctx.fill();
    ctx.fillStyle = R.C.grass; ctx.fillRect(0, groundY, w, h - groundY);
    ctx.fillStyle = '#8f969b'; ctx.fillRect(w / 2 - 14 * sc, groundY - 1.2 * sc, 28 * sc, 1.2 * sc + 2);
    // tower
    const tx = w / 2 - (L.w / 2 + 5) * sc, th = Math.max(L.h + 4, 20) * sc;
    ctx.strokeStyle = '#c0392b'; ctx.lineWidth = Math.max(2, sc * 0.4);
    ctx.beginPath(); ctx.moveTo(tx, groundY); ctx.lineTo(tx, groundY - th); ctx.moveTo(tx - 3 * sc, groundY); ctx.lineTo(tx - 3 * sc, groundY - th);
    for (let y = 0; y < th - 3 * sc; y += 3 * sc) { ctx.moveTo(tx, groundY - y); ctx.lineTo(tx - 3 * sc, groundY - y - 3 * sc); }
    ctx.stroke();
    ctx.save(); ctx.translate(w / 2, groundY - 1.2 * sc); ctx.scale(sc, -sc);
    R.drawRocket(ctx, L, {});
    ctx.restore();
    // stage labels
    ctx.font = '700 13px Barlow, sans-serif'; ctx.textBaseline = 'middle';
    d.stages.forEach((s, i) => {
      const parts = L.parts.filter(p => p.stage === i);
      const y0 = Math.min(...parts.map(p => p.y)), y1 = Math.max(...parts.map(p => p.y + p.h));
      const ym = groundY - 1.2 * sc - ((y0 + y1) / 2) * sc, x = w / 2 + (L.w / 2 + 2.5) * sc + 8;
      ctx.fillStyle = 'rgba(11,24,32,.8)'; ctx.fillRect(x - 4, ym - 11, 64, 22);
      ctx.fillStyle = '#fff'; ctx.fillText('Stage ' + (i + 1), x + 2, ym);
      ctx.strokeStyle = 'rgba(11,24,32,.5)'; ctx.lineWidth = 1; ctx.beginPath(); ctx.moveTo(x - 4, groundY - 1.2 * sc - y0 * sc); ctx.lineTo(x - 4, groundY - 1.2 * sc - y1 * sc); ctx.stroke();
    });
  }

  // ---------- R&D ----------
  function renderRnd() {
    const upCards = UPGRADES.map(u => {
      const lvl = upgLevel(u.id), max = u.values.length - 1, cost = u.costs[lvl];
      const pips = u.values.map((_, k) => `<i class="${k <= lvl ? 'on' : ''}"></i>`).join('');
      return `<div class="shop"><div class="name">${esc(u.name)}</div><div class="pips">${pips}</div>
        <div class="blurb">${esc(u.blurb)}</div>
        <div class="specs"><span>Now: ${esc(u.fmt(u.values[lvl]))}</span>${lvl < max ? `<span>Next: ${esc(u.fmt(u.values[lvl + 1]))}</span>` : ''}</div>
        ${lvl < max ? `<button class="buy" data-buy="upg:${u.id}" ${save.cash < cost ? 'disabled' : ''}>Buy ${money(cost)}</button>` : '<div class="owned">Maxed out</div>'}</div>`;
    }).join('');
    const partCard = (cat, id, p, specs) => {
      const have = owned(cat, id);
      return `<div class="shop"><div class="name">${esc(p.name)}</div>${p.blurb ? `<div class="blurb">${esc(p.blurb)}</div>` : '<div class="blurb"></div>'}
        <div class="specs">${specs.map(s => `<span>${esc(s)}</span>`).join('')}</div>
        ${have ? '<div class="owned">Owned</div>' : `<button class="buy" data-buy="part:${cat}.${id}" ${save.cash < p.cost ? 'disabled' : ''}>Unlock ${money(p.cost)}</button>`}</div>`;
    };
    const engines = Object.entries(PARTS.engines).map(([id, e]) => partCard('engines', id, e,
      [e.thrust + ' kN', 'Isp ' + e.ispAtm + ' / ' + e.ispVac + ' s', e.mass + ' t'])).join('');
    const tanks = Object.entries(PARTS.tanks).map(([id, t]) => partCard('tanks', id, t,
      [t.fuel + ' t fuel', t.dry + ' t empty'])).join('');
    const aero = Object.entries(PARTS.noses).filter(([id]) => id !== 'none').map(([id, n]) => partCard('noses', id, Object.assign({ blurb: 'Cuts drag to ' + Math.round(n.cd * 100) + '%.' }, n), [n.mass + ' t']))
      .concat(Object.entries(PARTS.fins).filter(([id]) => id !== 'none').map(([id, f]) => partCard('fins', id, Object.assign({ blurb: 'Keeps the nose pointed into the wind and helps steering in air.' }, f), ['Stability ' + f.stab, 'Steering ' + f.ctrl])))
      .concat([partCard('chute', 'chute', Object.assign({ blurb: 'Lands the pod gently. Opens below about 8 kPa of air pressure. Safe landings pay ×1.25.' }, PARTS.chute), [PARTS.chute.mass + ' t'])]).join('');
    $('rndBody').innerHTML = `<h2>Research &amp; development</h2><p class="hint">Funds: <b style="color:var(--gold)">${money(save.cash)}</b>. Every flight pays for altitude and speed; first-time milestones pay big.</p>
      <h3>Upgrades</h3><div class="grid">${upCards}</div>
      <h3>Engines</h3><div class="grid">${engines}</div>
      <h3>Fuel tanks</h3><div class="grid">${tanks}</div>
      <h3>Aerodynamics &amp; recovery</h3><div class="grid">${aero}</div>`;
  }

  function buy(code) {
    const [kind, what] = code.split(':');
    if (kind === 'upg') {
      const u = UPGRADES.find(u => u.id === what), lvl = upgLevel(what), cost = u.costs[lvl];
      if (cost == null || save.cash < cost) return;
      save.cash -= cost; save.upg[what] = lvl + 1;
    } else {
      const [cat, id] = what.split('.');
      const p = cat === 'chute' ? PARTS.chute : PARTS[cat][id];
      if (owned(cat, id) || save.cash < p.cost) return;
      save.cash -= p.cost; save.unlocked.push(what);
    }
    Sfx.init(); Sfx.blip(880);
    persist(); renderRnd(); updateCash();
  }

  // ---------- records ----------
  let resetArmed = false;
  function renderRecords() {
    const done = MILESTONES.filter(m => save.milestones[m.id]).length;
    const steps = [['Space', 70e3], ['Orbit', 150e3], ['High orbit', 1e6], ['Luna', MOON.orbit - MOON.R]];
    $('recBody').innerHTML = `<h2>Flight records</h2>
      <div class="bigstats"><div><b>${save.records.flights}</b>Flights</div><div><b>${esc(dist(save.records.maxAlt))}</b>Best altitude</div>
        <div><b>${Math.round(save.records.maxSpeed).toLocaleString()} m/s</b>Top speed</div><div><b>${done}/${MILESTONES.length}</b>Milestones</div></div>
      <div class="bars">${steps.map(([n, a]) => `<div class="bar"><span>${esc(n)}</span><div class="track"><div class="fill" style="width:${Math.min(100, Math.log10(1 + save.records.maxAlt) / Math.log10(1 + a) * 100).toFixed(1)}%"></div></div><span>${esc(dist(a))}</span></div>`).join('')}</div>
      <h3>Milestones</h3>
      ${MILESTONES.map(m => `<div class="ms ${save.milestones[m.id] ? 'done' : ''}"><div class="ck">${save.milestones[m.id] ? '✓' : ''}</div>
        <div><div class="t">${esc(m.name)}</div><div class="d">${esc(m.desc)}</div></div><div class="r">${money(m.reward)}</div></div>`).join('')}
      <h3>Save</h3><button class="mini danger" id="bReset">${resetArmed ? 'Click again to erase everything' : 'Erase progress'}</button>`;
    $('bReset').onclick = () => {
      if (!resetArmed) { resetArmed = true; renderRecords(); return; }
      resetArmed = false; save = freshSave(); persist(); updateCash(); renderRecords();
    };
  }

  // ---------- flight ----------
  let F = null;
  const keys = {};

  function rocketLayout(f) {
    return R.layout(f.stages.map(s => ({ engine: s.engine, tanks: s.tanks, fins: s.fins })), { nose: f.design.nose, chute: f.chute.has });
  }

  function startFlight() {
    validateDesign();
    if (S.designStats(save.design, save).stages[0].twr < 1) { toastHangar(); return; }
    Sfx.init(); Sfx.setMuted(save.muted);
    const f = S.createFlight(save.design, save);
    const L = rocketLayout(f);
    F = { f, L, baseH: Math.max(L.h, 8), cam: R.makeCam(1, 1), zoom: 1, map: false, mapZoom: 1, mapPan: { x: 0, y: 0 }, warp: 0,
          particles: [], newMs: [], pred: null, predAt: 0, last: performance.now(), lastHud: 0, over: false, overT: 0,
          summary: false, paused: false, lifted: false, touch: 0, warnQ: 0 };
    F.cam.rot = 0;
    showTab('flight');
    $('toasts').innerHTML = '';
    sizeFlight();
    cancelAnimationFrame(rafId); rafId = requestAnimationFrame(loop);
  }
  let rafId = 0;

  function toastHangar() {
    const b = document.querySelector('.launch'); if (!b) return;
    b.textContent = 'Too heavy! Add thrust'; setTimeout(() => { b.textContent = 'Launch'; }, 1500);
  }

  function sizeFlight() {
    const cv = $('view'); const { w, h } = sizeCanvas(cv);
    F.cam.W = w; F.cam.H = h;
  }

  function toast(text, cls) {
    const el = document.createElement('div');
    el.className = 'toast ' + (cls || ''); el.textContent = text;
    const box = $('toasts'); box.appendChild(el);
    while (box.children.length > 4) box.firstChild.remove();
    setTimeout(() => el.remove(), 3200);
  }

  function act(name) {
    if (!F || F.over) return;
    const f = F.f;
    switch (name) {
      case 'stage': S.stage(f); break;
      case 'chute':
        if (!f.chute.has) toast('No parachute fitted', 'bad');
        else if (S.deployChute(f)) toast('Parachute armed');
        break;
      case 'thrUp': f.throttle = Math.min(1, Math.round(f.throttle * 10 + 1) / 10); break;
      case 'thrDown': f.throttle = Math.max(0, Math.round(f.throttle * 10 - 1) / 10); break;
      case 'full': f.throttle = 1; break;
      case 'cut': f.throttle = 0; break;
      case 'warpUp': F.warp = Math.min(WARPS.length - 1, F.warp + 1); break;
      case 'warpDown': F.warp = Math.max(0, F.warp - 1); break;
      case 'map': F.map = !F.map; F.mapZoom = 1; F.mapPan = { x: 0, y: 0 }; break;
      case 'pro': case 'retro':
        if (!f.autopilot) { toast('Buy the Flight Computer in R&D', 'bad'); break; }
        f.hold = f.hold === name ? null : name; break;
      case 'free': f.hold = null; break;
      case 'pause': F.paused = !F.paused; break;
    }
  }

  function maxWarpIndex(f) {
    const alt = Math.hypot(f.x, f.y) - PLANET.R;
    if (f.landedOn === 'planet' && !f.stats.airborne) return 0;
    if (f.thrusting || alt < PLANET.atm) return 2;
    return WARPS.length - 1;
  }

  function simulate(dt) {
    const f = F.f;
    // controls
    let input = F.touch;
    if (keys.KeyA || keys.ArrowLeft) input += 1;
    if (keys.KeyD || keys.ArrowRight) input -= 1;
    input = Math.max(-1, Math.min(1, input));
    if (input !== 0 && f.hold) f.hold = null;
    f.input = input;
    if (keys.KeyW || keys.ArrowUp || keys.ShiftLeft || keys.ShiftRight) f.throttle = Math.min(1, f.throttle + dt * 0.8);
    if (keys.KeyS || keys.ArrowDown || keys.ControlLeft || keys.ControlRight) f.throttle = Math.max(0, f.throttle - dt * 0.8);

    // warp limits
    const mw = maxWarpIndex(f);
    if (F.warp > mw) F.warp = mw;
    const dom = S.dominant(f);
    const altD = dom.d - dom.body.R;
    const vr = ((f.x - dom.cx) * (f.vx - dom.cvx) + (f.y - dom.cy) * (f.vy - dom.cvy)) / dom.d;
    if (vr < 0 && !f.landedOn) { while (F.warp > 0 && altD / -vr < WARPS[F.warp] * 4) F.warp--; }

    let rem = dt * WARPS[F.warp], n = 0;
    while (rem > 1e-6 && n < 4000 && !f.dead && !f.ended) {
      let h = 0.02;
      const r = Math.hypot(f.x, f.y);
      const burning = f.ignited && f.throttle > 0 && f.stages[0] && f.stages[0].fuel > 0;
      if (!burning && !f.landedOn && r - PLANET.R > PLANET.atm) {
        const mp = S.moonPos(f.t), dm = Math.hypot(f.x - mp.x, f.y - mp.y);
        h = Math.max(0.02, Math.min(5, 0.003 * Math.min(Math.sqrt(r ** 3 / PLANET.GM), Math.sqrt(dm ** 3 / MOON.GM))));
      }
      h = Math.min(h, rem);
      S.step(f, h);
      for (const d of f.debris) S.stepDebris(f, d, h);
      rem -= h; n++;
    }
    f.debris = f.debris.filter(d => { if (d.gone && d.crashed) explode(d.x, d.y, 0.5); return !d.gone; });

    // events
    for (const e of f.events) {
      switch (e.type) {
        case 'ignite': toast('Ignition!'); Sfx.blip(440); break;
        case 'liftoff':
          if (e.body === 'moon') toast('Liftoff from Luna!');
          else if (!F.lifted) { F.lifted = true; toast('Liftoff!'); }
          break;
        case 'flameout': toast(f.stages.length > 1 ? 'Burnout: press Stage to drop it' : 'Out of fuel'); break;
        case 'stage':
          F.L = rocketLayout(f);
          toast(e.left ? 'Stage separated' : 'Pod free'); Sfx.blip(660);
          break;
        case 'chuteRip': toast('Parachute shredded: too fast!', 'bad'); Sfx.blip(200); break;
        case 'landed':
          if (e.body === 'moon') { toast('Touchdown on Luna!', 'ms'); Sfx.blip(990); }
          else toast('Touchdown at ' + e.speed.toFixed(1) + ' m/s');
          break;
        case 'crash': F.crashSpeed = e.speed; F.crashBody = e.body; explode(f.x, f.y, 1); endFlight('crash'); break;
        case 'qfail': F.failQ = f.q; explode(f.x, f.y, 1); endFlight('qfail'); break;
        case 'lost': endFlight('lost'); break;
      }
    }
    f.events.length = 0;
    if (f.ended && !F.over) endFlight(f.ended);
    checkMilestones();

    // exhaust smoke
    const rho = S.density(Math.hypot(f.x, f.y) - PLANET.R);
    if (f.thrusting && F.warp < 3) {
      const count = rho > 0.01 ? 2 : 1;
      for (let k = 0; k < count; k++) {
        const dir = f.angle + Math.PI + (Math.random() - 0.5) * 0.5, sp = 15 + Math.random() * 15;
        const big = rho > 0.01;
        F.particles.push({ x: f.x, y: f.y, vx: Math.cos(dir) * sp + (big ? 0 : f.vx), vy: Math.sin(dir) * sp + (big ? 0 : f.vy),
          r: big ? 1.6 : 0.6, grow: big ? 3.5 : 1, age: 0, life: big ? 5 : 0.6, a: big ? 0.5 : 0.8, c: big ? '#e9eef0' : '#ffb35a' });
      }
    }
    if (F.particles.length > 500) F.particles.splice(0, F.particles.length - 500);
  }

  function explode(x, y, size) {
    Sfx.boom(size);
    const sp = 20 * size + 10;
    for (let k = 0; k < 70 * size + 10; k++) {
      const a = Math.random() * Math.PI * 2, v = Math.random() * sp;
      F.particles.push({ x, y, vx: Math.cos(a) * v, vy: Math.sin(a) * v, r: 1 + Math.random() * 3 * size, grow: 4 * size, age: 0,
        life: 1 + Math.random() * 2.5, a: 0.9, c: ['#ffd34a', '#ff8a3a', '#ff5a36', '#5d6670'][k % 4] });
    }
  }

  function updateParticles(dt) {
    for (const p of F.particles) { p.age += dt; p.x += p.vx * dt; p.y += p.vy * dt; p.vx *= 0.985; p.vy *= 0.985; p.r += p.grow * dt; }
    F.particles = F.particles.filter(p => p.age < p.life);
  }

  function checkMilestones() {
    const st = F.f.stats;
    for (const m of MILESTONES) {
      if (save.milestones[m.id] || F.newMs.includes(m.id)) continue;
      if (m.check(st)) { F.newMs.push(m.id); toast(m.name + '  +' + money(m.reward), 'ms'); Sfx.blip(990); }
    }
  }

  function endFlight(kind) {
    if (F.over) return;
    checkMilestones();
    F.over = true; F.overKind = kind; F.overT = 0; F.warp = 0;
    Sfx.engine(0, 0);
  }

  function loop(now) {
    if (!F) return;
    const dt = Math.min(0.05, (now - F.last) / 1000); F.last = now;
    if (!F.paused && !F.over) simulate(dt);
    updateParticles(dt);
    draw(dt);
    if (now - F.lastHud > 100) { hud(); F.lastHud = now; }
    if (F.over && !F.summary) { F.overT += dt; if (F.overT > (F.overKind === 'crash' || F.overKind === 'qfail' ? 2.2 : 0.8)) showSummary(); }
    rafId = requestAnimationFrame(loop);
  }

  function draw(dt) {
    const cv = $('view'), ctx = cv.getContext('2d'), dpr = cv.width / Math.max(1, cv.clientWidth);
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    const f = F.f, cam = F.cam;
    if (F.map) {
      if (!F.pred || performance.now() - F.predAt > 150) { F.pred = S.predict(f); F.predAt = performance.now(); }
      const mp = S.moonPos(f.t), inMoon = Math.hypot(f.x - mp.x, f.y - mp.y) < MOON.soi;
      const cx = inMoon ? mp.x : 0, cy = inMoon ? mp.y : 0;
      let ext = inMoon ? MOON.R * 3 : PLANET.R * 2.2;
      const r = Math.hypot(f.x - cx, f.y - cy);
      ext = Math.max(ext, r * 1.25);
      const el = S.elements(f.x - cx, f.y - cy, f.vx, f.vy, inMoon ? MOON.GM : PLANET.GM);
      if (!inMoon && el.e < 1 && isFinite(el.apo)) ext = Math.max(ext, Math.min(el.apo * 1.15, MOON.orbit * 1.3));
      const scale = Math.min(cam.W, cam.H) / 2 / ext * F.mapZoom;
      R.drawMap(ctx, cam.W, cam.H, f, F.pred, { x: cx + F.mapPan.x, y: cy + F.mapPan.y, scale });
      F.mapScale = scale;
      return;
    }
    // camera follows the rocket; "up" is away from the dominant body
    const d = S.dominant(f);
    const up = Math.atan2(f.y - d.cy, f.x - d.cx);
    const rotT = up - Math.PI / 2;
    const diff = S.wrap(rotT - cam.rot);
    cam.rot = Math.abs(diff) > 0.5 && dt ? cam.rot + diff * Math.min(1, dt * 2) : rotT;
    let target = (cam.H * 0.16 / F.baseH) * F.zoom;
    const altD = d.d - d.body.R;
    const vrD = ((f.x - d.cx) * (f.vx - d.cvx) + (f.y - d.cy) * (f.vy - d.cvy)) / d.d;
    if (!f.landedOn && vrD < -1 && altD < 3000) target = Math.min(target, cam.H * 0.35 / (altD + F.L.h));
    if (!F.camScale) F.camScale = target;
    F.camScale = Math.exp(Math.log(F.camScale) + (Math.log(target) - Math.log(F.camScale)) * Math.min(1, (dt || 0) * 3));
    cam.scale = F.camScale;
    const mid = F.L.h * 0.4;
    cam.x = f.x + Math.cos(f.angle) * mid; cam.y = f.y + Math.sin(f.angle) * mid;

    R.drawSky(ctx, cam, f);
    const mp = S.moonPos(f.t);
    R.drawBody(ctx, cam, MOON, mp.x, mp.y, 'moon');
    R.drawBody(ctx, cam, PLANET, 0, 0, 'planet');
    R.drawPad(ctx, cam);
    R.drawParticles(ctx, cam, F.particles);
    for (const db of f.debris) {
      if (!db.L) db.L = R.layout([{ engine: db.stage.engine, tanks: db.stage.tanks, fins: db.stage.fins }], null);
      R.placeRocket(ctx, cam, db.x, db.y, db.angle, db.L, 6);
      R.drawRocket(ctx, db.L, {});
      ctx.restore();
    }
    if (!f.dead) {
      const alt = Math.hypot(f.x, f.y) - PLANET.R, rho = S.density(alt);
      const pl = R.placeRocket(ctx, cam, f.x, f.y, f.angle, F.L, 26);
      R.drawRocket(ctx, F.L, { flame: f.thrusting ? f.throttle : 0, rho: rho / PLANET.rho0,
        chuteOut: f.chute.deployed && !f.chute.broken ? f.chute.open : 0 });
      ctx.restore();
      const sp = Math.hypot(f.vx, f.vy);
      if (rho > 0 && sp > 900 && f.q > 2000) {
        const a = Math.min(0.8, f.q / 30000) * Math.min(1, (sp - 900) / 800);
        const rr = Math.max(F.L.h * pl.sc * 0.7, 20);
        const g = ctx.createRadialGradient(pl.sx, pl.sy, rr * 0.2, pl.sx, pl.sy, rr);
        g.addColorStop(0, `rgba(255,170,90,${a})`); g.addColorStop(1, 'rgba(255,90,54,0)');
        ctx.fillStyle = g; ctx.beginPath(); ctx.arc(pl.sx, pl.sy, rr, 0, Math.PI * 2); ctx.fill();
      }
      if (pl.icon) {
        ctx.strokeStyle = 'rgba(255,255,255,.35)'; ctx.lineWidth = 1;
        const c = R.toScreen(cam, cam.x, cam.y);
        ctx.beginPath(); ctx.arc(c[0], c[1], 22, 0, Math.PI * 2); ctx.stroke();
      }
    }
    R.drawClouds(ctx, cam);
  }

  function fmtTime(t) {
    t = Math.floor(t);
    const dd = Math.floor(t / 86400), hh = Math.floor(t / 3600) % 24, mm = Math.floor(t / 60) % 60, ss = t % 60;
    const p = v => String(v).padStart(2, '0');
    return 'T+ ' + (dd ? dd + 'd ' : '') + (hh || dd ? p(hh) + ':' : '') + p(mm) + ':' + p(ss);
  }

  function hud() {
    const f = F.f;
    const d = S.dominant(f);
    const alt = d.d - d.body.R;
    const rvx = f.vx - d.cvx, rvy = f.vy - d.cvy, sp = Math.hypot(rvx, rvy);
    const vr = ((f.x - d.cx) * rvx + (f.y - d.cy) * rvy) / d.d;
    const el = S.elements(f.x - d.cx, f.y - d.cy, rvx, rvy, d.body.GM);
    const m = S.mass(f), s = f.stages[0];
    const gl = d.body.GM / (d.d * d.d);
    const twr = s && s.fuel > 0 ? s.thrust * f.throttle / (m * gl) : 0;
    let dvStage = 0, dvTot = 0, mm = m;
    f.stages.forEach((st, i) => {
      const dv = st.ispVac * f.ispMult * S.G0 * Math.log(mm / (mm - st.fuel));
      if (i === 0) dvStage = dv;
      dvTot += dv; mm -= st.dry + st.fuel;
    });
    const qf = Math.min(1, f.qFrac || 0);
    const qc = qf < 0.6 ? 'var(--good)' : qf < 0.85 ? 'var(--gold)' : 'var(--bad)';
    const landed = !!f.landedOn;
    $('hud-tl').innerHTML = `
      <div class="r alt"><span>Altitude${d.body === MOON ? ' (Luna)' : ''}</span></div><div class="r alt"><b>${esc(dist(alt))}</b></div>
      <div class="r"><span>Speed</span><b>${Math.round(sp).toLocaleString()} m/s</b></div>
      <div class="r"><span>Vertical</span><b>${vr >= 0 ? '+' : ''}${Math.round(vr).toLocaleString()} m/s</b></div>
      <div class="r"><span>Apoapsis</span><b>${landed ? '—' : esc(el.energy < 0 ? dist(el.apo - d.body.R) : 'escape')}</b></div>
      <div class="r"><span>Periapsis</span><b>${landed ? '—' : el.peri < d.body.R ? 'Suborbital' : esc(dist(el.peri - d.body.R))}</b></div>
      <div class="r"><span>Δv stage / total</span><b>${Math.round(dvStage)} / ${Math.round(dvTot)}</b></div>
      <div class="r"><span>TWR</span><b>${twr.toFixed(2)}</b></div>
      <div class="r"><span>Air pressure (Q)</span><b>${(f.q / 1000).toFixed(1)} / ${f.qLimit} kPa</b></div>
      <div class="qbar"><i style="width:${(qf * 100).toFixed(0)}%;background:${qc}"></i></div>`;

    const rows = [];
    for (let i = f.stages.length - 1; i >= 0; i--) {
      const st = f.stages[i], pct = st.fuelMax ? st.fuel / st.fuelMax : 0;
      rows.push(`<div class="stg ${i === 0 && f.ignited ? 'cur' : ''}"><div class="h"><b>Stage ${f.dropped + i + 1}</b><span>${esc(PARTS.engines[st.engine].name)} · ${Math.round(pct * 100)}%</span></div>
        <div class="fuel"><i style="width:${(pct * 100).toFixed(1)}%"></i></div></div>`);
    }
    const ch = !f.chute.has ? 'none' : f.chute.broken ? 'torn' : f.chute.deployed ? (f.chute.open > 0 ? 'open' : 'armed') : 'ready';
    rows.push(`<div class="stg"><div class="h"><b>Pod</b><span>Chute: ${ch}</span></div></div>`);
    $('hud-bl').innerHTML = rows.join('');

    $('thrFill').style.height = (f.throttle * 100) + '%';
    $('thrVal').textContent = Math.round(f.throttle * 100) + '%';
    $('clock').textContent = fmtTime(f.t);
    const mw = maxWarpIndex(f);
    $('warp').textContent = F.paused ? 'Paused' : WARPS[F.warp] > 1 ? 'Time ×' + WARPS[F.warp] : (mw < WARPS.length - 1 && mw > 0 ? 'Warp up to ×' + WARPS[mw] + ' here' : '');

    let status = '';
    const rocketAlt = Math.hypot(f.x, f.y) - PLANET.R;
    if (!f.ignited) status = 'Press Stage (Space) to ignite';
    else if (f.landedOn === 'moon') status = 'Landed on Luna. Throttle up to lift off.';
    else if (qf > 0.85 && !landed) status = 'Max Q! Throttle down (S)';
    else if (f.chute.has && !f.chute.deployed && vr < 0 && rocketAlt < 25000 && d.body === PLANET && f.stats.maxAlt > 1000) status = 'Falling: deploy the chute (P)';
    else if (s && s.fuel <= 0 && f.stages.length > 1) status = 'Stage empty: press Stage';
    else if (!f.thrusting && !landed && f.stats.reachedSpace && !f.stats.orbitFlight && d.body === PLANET && el.peri < PLANET.R + PLANET.atm && vr > 0 && rocketAlt > PLANET.atm) status = 'Burn sideways near apoapsis to raise periapsis';
    else if (f.landedOn === 'planet' && f.ignited && !F.lifted && twr < 1) status = 'Not enough thrust to lift off';
    $('status').textContent = status;

    const est = S.flightEarnings(f).total + F.newMs.reduce((a, id) => a + MILESTONES.find(m => m.id === id).reward, 0);
    $('earn').textContent = money(est);
    $('bMap').classList.toggle('on', F.map);
    $('bMute').textContent = save.muted ? 'Muted' : 'Sound';
    for (const b of document.querySelectorAll('#touch .ap')) { b.hidden = !f.autopilot; b.classList.toggle('on', f.hold === b.dataset.act); }

    const air = Math.min(1, S.density(rocketAlt) / PLANET.rho0);
    Sfx.engine(f.thrusting && !F.paused ? f.throttle : 0, air);
    R.drawDial($('dial').getContext('2d'), 120, f);
  }

  function showSummary() {
    F.summary = true;
    const f = F.f, kind = F.overKind;
    const er = S.flightEarnings(f);
    const ms = F.newMs.map(id => MILESTONES.find(m => m.id === id));
    const msTotal = ms.reduce((a, m) => a + m.reward, 0);
    const total = er.total + msTotal;
    save.cash += total;
    for (const m of ms) save.milestones[m.id] = true;
    save.records.flights++;
    save.records.maxAlt = Math.max(save.records.maxAlt, f.stats.maxAlt);
    save.records.maxSpeed = Math.max(save.records.maxSpeed, f.stats.maxSpeed);
    persist();

    const titles = {
      crash: F.crashBody === 'moon' ? ['New crater on Luna', 'bad', `Hit the surface at ${Math.round(F.crashSpeed)} m/s. Landings need under ${S.CRASH_SPEED} m/s.`]
                                    : ['Lithobraked', 'bad', `Hit Terra at ${Math.round(F.crashSpeed)} m/s. A parachute brings the pod down at about 5 m/s.`],
      qfail: ['Torn apart', 'bad', `Air pressure hit ${(F.failQ / 1000).toFixed(0)} kPa; the frame holds ${f.qLimit} kPa. Throttle down low in the atmosphere, or reinforce the frame in R&D.`],
      recovered: ['Recovered', 'good', 'Gentle touchdown. Recovery bonus ×1.25 on flight pay.'],
      ended: ['Flight complete', 'good', 'Telemetry filed. Paid for everything you achieved.'],
      lost: ['Gone interstellar', 'good', 'Escaped the Terra system entirely.']
    };
    const [title, cls, why] = titles[kind] || titles.ended;
    const affordable = UPGRADES.filter(u => u.costs[upgLevel(u.id)] != null && u.costs[upgLevel(u.id)] <= save.cash).length
      + ['engines', 'tanks', 'noses', 'fins'].reduce((a, c) => a + Object.entries(PARTS[c]).filter(([id, p]) => !owned(c, id) && p.cost <= save.cash).length, 0)
      + (!owned('chute', 'chute') && PARTS.chute.cost <= save.cash ? 1 : 0);
    const line = (a, b, c) => `<span class="${c || ''}">${esc(a)}</span><span class="${c || ''}">${esc(b)}</span>`;
    $('modal').innerHTML = `<div class="dlg" role="dialog" aria-modal="true"><h2 class="${cls}">${esc(title)}</h2><p class="why">${esc(why)}</p>
      <div class="bigstats"><div><b>${esc(dist(f.stats.maxAlt))}</b>Max altitude</div><div><b>${Math.round(f.stats.maxSpeed).toLocaleString()}</b>Top speed m/s</div><div><b>${esc(fmtTime(f.t).slice(3))}</b>Flight time</div></div>
      <div class="ledger">
        ${line('Altitude pay', money(er.alt))}${line('Speed pay', money(er.speed))}
        ${er.bonus ? line('Mission bonuses', money(er.bonus)) : ''}
        ${er.recovered ? line('Recovery ×1.25', '+' + money(er.total - Math.round(er.total / 1.25))) : ''}
        ${ms.map(m => line('★ ' + m.name, money(m.reward), 'gold')).join('')}
        <span class="totl">Earned</span><span class="tot">${money(total)}</span>
      </div>
      ${affordable ? `<p class="hint">You can afford ${affordable} thing${affordable > 1 ? 's' : ''} in R&amp;D.</p>` : ''}
      <div class="acts"><button class="primary" data-m="again">Launch again</button><button data-m="${affordable ? 'rnd' : 'hangar'}">${affordable ? 'Go to R&amp;D' : 'Back to hangar'}</button>${affordable ? '<button data-m="hangar">Hangar</button>' : ''}</div></div>`;
    $('modal').hidden = false;
    const btn = $('modal').querySelector('.primary'); if (btn) btn.focus();
  }

  function closeFlight(to) {
    $('modal').hidden = true;
    cancelAnimationFrame(rafId);
    Sfx.engine(0, 0);
    F = null;
    showTab(to);
  }

  // ---------- input ----------
  function onKey(e, down) {
    if (tab !== 'flight' || !F) return;
    if (!$('modal').hidden) return;
    keys[e.code] = down;
    if (['Space', 'ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight'].includes(e.code)) e.preventDefault();
    if (!down || e.repeat) return;
    const map = { Space: 'stage', KeyP: 'chute', KeyZ: 'full', KeyX: 'cut', KeyM: 'map', Period: 'warpUp', Comma: 'warpDown',
                  KeyR: 'pro', KeyF: 'retro', KeyT: 'free', Escape: 'pause' };
    if (map[e.code]) act(map[e.code]);
    if (e.code === 'Equal' || e.code === 'NumpadAdd') zoomBy(1.25);
    if (e.code === 'Minus' || e.code === 'NumpadSubtract') zoomBy(0.8);
  }

  function zoomBy(k) {
    if (!F) return;
    if (F.map) F.mapZoom = Math.max(0.05, Math.min(5000, F.mapZoom * k));
    else F.zoom = Math.max(2e-6, Math.min(6, F.zoom * k));
  }

  function bindFlightInput() {
    const view = $('view');
    view.addEventListener('wheel', e => { e.preventDefault(); zoomBy(Math.exp(-e.deltaY * 0.0015)); }, { passive: false });
    const ptrs = new Map(); let pinch = 0, drag = null;
    view.addEventListener('pointerdown', e => { view.setPointerCapture(e.pointerId); ptrs.set(e.pointerId, { x: e.clientX, y: e.clientY }); drag = { x: e.clientX, y: e.clientY }; pinch = 0; });
    view.addEventListener('pointermove', e => {
      if (!ptrs.has(e.pointerId)) return;
      ptrs.set(e.pointerId, { x: e.clientX, y: e.clientY });
      if (ptrs.size === 2) {
        const [a, b] = [...ptrs.values()], dd = Math.hypot(a.x - b.x, a.y - b.y);
        if (pinch) zoomBy(dd / pinch);
        pinch = dd;
      } else if (F && F.map && drag && F.mapScale) {
        F.mapPan.x -= (e.clientX - drag.x) / F.mapScale; F.mapPan.y += (e.clientY - drag.y) / F.mapScale;
        drag = { x: e.clientX, y: e.clientY };
      }
    });
    const up = e => { ptrs.delete(e.pointerId); pinch = 0; if (!ptrs.size) drag = null; };
    view.addEventListener('pointerup', up); view.addEventListener('pointercancel', up);
    view.addEventListener('dblclick', () => { if (F) { F.mapPan = { x: 0, y: 0 }; F.mapZoom = 1; F.zoom = 1; } });

    for (const b of document.querySelectorAll('#touch [data-hold]')) {
      const v = b.dataset.hold === 'left' ? 1 : -1;
      b.addEventListener('pointerdown', e => { e.preventDefault(); b.setPointerCapture(e.pointerId); if (F) F.touch = v; });
      const stop = () => { if (F) F.touch = 0; };
      b.addEventListener('pointerup', stop); b.addEventListener('pointercancel', stop); b.addEventListener('lostpointercapture', stop);
    }
    $('touch').addEventListener('click', e => { const b = e.target.closest('[data-act]'); if (b) act(b.dataset.act); });
    $('bMap').onclick = () => act('map');
    $('bMute').onclick = () => { save.muted = !save.muted; Sfx.setMuted(save.muted); persist(); };
    $('bEnd').onclick = () => { if (F && !F.over) { F.f.ended = F.f.ended || 'ended'; endFlight(F.f.ended); } };
    const bar = $('thrBar');
    const setThr = e => { if (!F) return; const r = bar.getBoundingClientRect(); F.f.throttle = Math.max(0, Math.min(1, 1 - (e.clientY - r.top) / r.height)); };
    bar.addEventListener('pointerdown', e => { bar.setPointerCapture(e.pointerId); setThr(e); });
    bar.addEventListener('pointermove', e => { if (bar.hasPointerCapture(e.pointerId)) setThr(e); });
    $('modal').addEventListener('click', e => {
      const b = e.target.closest('[data-m]'); if (!b) return;
      if (b.dataset.m === 'again') { $('modal').hidden = true; startFlight(); }
      else closeFlight(b.dataset.m);
    });
  }

  // ---------- boot ----------
  function start(hotData) {
    load(hotData);
    window.claude?.hot?.snapshot?.(() => ({ save }));
    $('tabs').addEventListener('click', e => { const b = e.target.closest('[data-tab]'); if (b) showTab(b.dataset.tab); });
    $('editor').addEventListener('click', editorClick);
    $('rndBody').addEventListener('click', e => { const b = e.target.closest('[data-buy]'); if (b && !b.disabled) buy(b.dataset.buy); });
    addEventListener('keydown', e => onKey(e, true));
    addEventListener('keyup', e => onKey(e, false));
    addEventListener('blur', () => { for (const k in keys) keys[k] = false; });
    addEventListener('resize', () => { if (tab === 'hangar') drawPreview(); if (F) sizeFlight(); });
    bindFlightInput();
    showTab('hangar');
    // expose for debugging / automated checks
    window.Apogee = { get save() { return save; }, get flight() { return F; }, startFlight, act, showTab };
  }
  const hot = window.claude && window.claude.hot;
  if (hot && hot.ready) hot.ready(start); else start((hot && hot.data) || {});
})();

// Drawing: rockets, planet, moon, sky, particles, map view, attitude dial.
(function (root) {
  'use strict';
  const { PARTS } = root;
  const S = root.Sim;
  const { PLANET, MOON } = S;

  const C = {
    accent: '#ff5a36', sky: '#7cc4ff', ink: '#e8f1f2', dim: '#7f97a3',
    grass: '#4f9a4c', grassDark: '#3b7a3b', dirt: '#6b5a44', ocean: '#2f6fb3', oceanDeep: '#1f4f88',
    moon: '#b9b4ab', moonDark: '#8d887f', space: '#05070d'
  };
  const LAND = [[0.95, 2.45], [3.1, 3.7], [4.3, 5.5]];
  const isLand = phi => { phi = ((phi % (2 * Math.PI)) + 2 * Math.PI) % (2 * Math.PI); return LAND.some(([a, b]) => phi >= a && phi <= b); };

  // ---------- rocket geometry ----------
  // stages: [{engine, tanks, fins}] bottom first. Returns parts with y (metres from nozzle) and total height.
  function layout(stages, top) {
    const parts = [];
    let y = 0;
    stages.forEach((s, i) => {
      const e = PARTS.engines[s.engine];
      const w = Math.max(e.w, ...s.tanks.map(t => PARTS.tanks[t].w), 2.5);
      parts.push({ kind: 'engine', id: s.engine, y, h: e.bell, w: e.w, stage: i });
      const engineTop = y + e.bell;
      y += e.bell;
      s.tanks.forEach((t, j) => { const T = PARTS.tanks[t]; parts.push({ kind: 'tank', id: t, y, h: T.h, w: T.w, stage: i, j }); y += T.h; });
      if (!s.tanks.length) { parts.push({ kind: 'mount', y, h: 0.4, w, stage: i }); y += 0.4; }
      if (s.fins && s.fins !== 'none') parts.push({ kind: 'fins', id: s.fins, y: engineTop - 0.4, h: 2.4, w, stage: i });
      if (i < stages.length - 1 || top) { parts.push({ kind: 'dec', y, h: 0.3, w: w + 0.2, stage: i }); y += 0.3; }
    });
    if (top) {
      parts.push({ kind: 'pod', y, h: 2.0, w: 2.5 }); y += 2.0;
      if (top.chute) { parts.push({ kind: 'chute', y, h: 0.45, w: 1.1 }); y += 0.45; }
      if (top.nose && top.nose !== 'none') { const N = PARTS.noses[top.nose]; parts.push({ kind: 'nose', id: top.nose, y, h: N.h, w: top.chute ? 1.1 : 1.2 }); y += N.h; }
    }
    return { parts, h: y, w: Math.max(2.5, ...parts.map(p => p.w)) };
  }

  function tankFill(ctx, x, y, w, h) {
    const g = ctx.createLinearGradient(x, 0, x + w, 0);
    g.addColorStop(0, '#9aa6ae'); g.addColorStop(0.35, '#f4f7f8'); g.addColorStop(0.7, '#dfe5e8'); g.addColorStop(1, '#8c979f');
    return g;
  }

  function drawRocket(ctx, L, o) {
    o = o || {};
    // flame first (behind)
    if (o.flame > 0) drawFlame(ctx, L.parts.find(p => p.kind === 'engine'), o);
    for (const p of L.parts) {
      const x = -p.w / 2;
      switch (p.kind) {
        case 'engine': {
          const e = PARTS.engines[p.id], tw = p.w * 0.42, bw = p.w * (e.ispVac > 330 ? 0.9 : 0.72);
          ctx.fillStyle = '#2b3138';
          ctx.fillRect(-tw / 2 - 0.15, p.y + p.h * 0.72, tw + 0.3, p.h * 0.28);
          ctx.beginPath(); ctx.moveTo(-tw / 2, p.y + p.h * 0.75); ctx.lineTo(tw / 2, p.y + p.h * 0.75);
          ctx.lineTo(bw / 2, p.y); ctx.lineTo(-bw / 2, p.y); ctx.closePath();
          const g = ctx.createLinearGradient(-bw / 2, 0, bw / 2, 0);
          g.addColorStop(0, '#30363d'); g.addColorStop(0.4, '#77818a'); g.addColorStop(1, '#262b31');
          ctx.fillStyle = g; ctx.fill();
          ctx.fillStyle = '#c45a2c'; ctx.fillRect(-bw / 2, p.y, bw, Math.max(0.08, p.h * 0.05));
          break;
        }
        case 'tank': {
          ctx.fillStyle = tankFill(ctx, x, p.y, p.w, p.h);
          ctx.fillRect(x, p.y, p.w, p.h);
          ctx.fillStyle = 'rgba(0,0,0,.18)'; ctx.fillRect(x, p.y, p.w, 0.06);
          if (p.id === 'tower' || p.id === 'silo') {
            ctx.fillStyle = '#1d2329';
            const n = p.id === 'tower' ? 4 : 2, sh = p.h / (n * 2);
            for (let k = 0; k < n * 2; k++) ctx.fillRect(x + (k % 2 ? p.w / 2 : 0), p.y + k * sh, p.w / 2, sh);
          } else {
            ctx.fillStyle = C.accent; ctx.fillRect(x, p.y + p.h * 0.62, p.w, Math.min(0.35, p.h * 0.18));
          }
          break;
        }
        case 'mount': ctx.fillStyle = '#4a535c'; ctx.fillRect(x, p.y, p.w, p.h); break;
        case 'dec':
          ctx.fillStyle = '#2b3138'; ctx.fillRect(x, p.y, p.w, p.h);
          ctx.fillStyle = '#e7c34a'; for (let k = 0; k < 4; k++) ctx.fillRect(x + k * p.w / 4 + 0.1, p.y + 0.08, p.w / 8, p.h - 0.16);
          break;
        case 'fins': {
          const F = PARTS.fins[p.id], span = p.id === 'delta' ? 2.0 : 1.3, hw = p.w / 2;
          ctx.fillStyle = C.accent;
          for (const sgn of [-1, 1]) {
            ctx.beginPath(); ctx.moveTo(sgn * hw, p.y + p.h); ctx.lineTo(sgn * (hw + span), p.y - 0.3);
            ctx.lineTo(sgn * (hw + span), p.y - 0.9 * (F.stab > 1 ? 1 : 0.6)); ctx.lineTo(sgn * hw, p.y);
            ctx.closePath(); ctx.fill();
          }
          break;
        }
        case 'pod': {
          ctx.beginPath(); ctx.moveTo(-1.25, p.y); ctx.lineTo(1.25, p.y); ctx.lineTo(0.6, p.y + p.h); ctx.lineTo(-0.6, p.y + p.h); ctx.closePath();
          const g = ctx.createLinearGradient(-1.25, 0, 1.25, 0);
          g.addColorStop(0, '#7b868e'); g.addColorStop(0.4, '#e3e8eb'); g.addColorStop(1, '#6d7880');
          ctx.fillStyle = g; ctx.fill();
          ctx.fillStyle = '#5b3a2c'; ctx.fillRect(-1.25, p.y, 2.5, 0.2);
          ctx.beginPath(); ctx.arc(0, p.y + p.h * 0.55, 0.34, 0, Math.PI * 2); ctx.fillStyle = '#20303f'; ctx.fill();
          ctx.beginPath(); ctx.arc(-0.1, p.y + p.h * 0.6, 0.12, 0, Math.PI * 2); ctx.fillStyle = 'rgba(124,196,255,.7)'; ctx.fill();
          break;
        }
        case 'chute':
          if (!o.chuteOut) { ctx.fillStyle = '#f28a1e'; ctx.fillRect(-0.55, p.y, 1.1, p.h); ctx.fillStyle = '#c96a10'; ctx.fillRect(-0.55, p.y + p.h - 0.1, 1.1, 0.1); }
          break;
        case 'nose': {
          ctx.beginPath(); ctx.moveTo(-p.w / 2, p.y);
          if (p.id === 'ogive') ctx.quadraticCurveTo(-p.w / 2, p.y + p.h * 0.7, 0, p.y + p.h);
          else ctx.lineTo(0, p.y + p.h);
          if (p.id === 'ogive') ctx.quadraticCurveTo(p.w / 2, p.y + p.h * 0.7, p.w / 2, p.y);
          else ctx.lineTo(p.w / 2, p.y);
          ctx.closePath(); ctx.fillStyle = C.accent; ctx.fill();
          break;
        }
      }
    }
    if (o.chuteOut > 0) drawCanopy(ctx, L, o.chuteOut);
  }

  function drawCanopy(ctx, L, open) {
    const topY = L.h, s = 0.3 + 0.7 * open, r = 5 * s, cy = topY + 10 * s;
    ctx.strokeStyle = 'rgba(240,240,240,.7)'; ctx.lineWidth = 0.06;
    ctx.beginPath();
    for (const k of [-1, -0.5, 0.5, 1]) { ctx.moveTo(0, topY); ctx.lineTo(k * r, cy); }
    ctx.stroke();
    ctx.beginPath(); ctx.moveTo(-r, cy); ctx.quadraticCurveTo(-r, cy + r * 1.1, 0, cy + r * 1.1); ctx.quadraticCurveTo(r, cy + r * 1.1, r, cy);
    ctx.quadraticCurveTo(0, cy + r * 0.35, -r, cy); ctx.fillStyle = '#f28a1e'; ctx.fill();
    ctx.beginPath(); ctx.moveTo(-r * 0.35, cy + r * 0.2); ctx.quadraticCurveTo(-r * 0.3, cy + r * 1.05, 0, cy + r * 1.1);
    ctx.quadraticCurveTo(r * 0.3, cy + r * 1.05, r * 0.35, cy + r * 0.2); ctx.fillStyle = '#fff3e0'; ctx.fill();
  }

  function drawFlame(ctx, eng, o) {
    if (!eng) return;
    const vac = 1 - (o.rho || 0);
    const base = eng.w * 0.7;
    const len = (3 + 9 * o.flame) * (eng.h / 1.6) * (0.9 + Math.random() * 0.2);
    const wid = base * (1 + vac * 1.4);
    const g = ctx.createLinearGradient(0, 0, 0, -len);
    g.addColorStop(0, 'rgba(255,255,235,1)'); g.addColorStop(0.18, 'rgba(255,214,120,.95)');
    g.addColorStop(0.55, 'rgba(255,110,40,.6)'); g.addColorStop(1, 'rgba(255,60,20,0)');
    ctx.fillStyle = g;
    ctx.beginPath(); ctx.moveTo(-base / 2, 0.05);
    ctx.quadraticCurveTo(-wid / 2, -len * 0.35, 0, -len);
    ctx.quadraticCurveTo(wid / 2, -len * 0.35, base / 2, 0.05);
    ctx.closePath(); ctx.fill();
  }

  // ---------- world view ----------
  const stars = Array.from({ length: 260 }, () => ({ a: Math.random() * Math.PI * 2, r: Math.sqrt(Math.random()), s: Math.random() }));
  const clouds = (() => {
    const out = []; let seed = 7;
    const rnd = () => (seed = (seed * 16807) % 2147483647) / 2147483647;
    for (let i = 0; i < 900; i++) out.push({ phi: Math.PI / 2 + (rnd() - 0.5) * 1.2 + (i > 500 ? rnd() * 6.28 : 0), alt: 1200 + rnd() * 8500, w: 150 + rnd() * 700, k: rnd() });
    return out;
  })();
  const craters = [[0.3, 0.2, 0.18], [-0.4, -0.3, 0.12], [0.1, -0.55, 0.09], [-0.25, 0.5, 0.14], [0.55, -0.15, 0.08], [-0.6, 0.05, 0.07]];

  function makeCam(W, H) { return { x: 0, y: 0, rot: 0, scale: 1, W, H }; }
  function toScreen(cam, wx, wy) {
    const dx = wx - cam.x, dy = wy - cam.y, c = Math.cos(cam.rot), s = Math.sin(cam.rot);
    const rx = dx * c + dy * s, ry = -dx * s + dy * c;
    return [cam.W / 2 + rx * cam.scale, cam.H / 2 - ry * cam.scale];
  }

  function mix(a, b, t) {
    const pa = a.match(/\w\w/g).map(h => parseInt(h, 16)), pb = b.match(/\w\w/g).map(h => parseInt(h, 16));
    return 'rgb(' + pa.map((v, i) => Math.round(v + (pb[i] - v) * t)).join(',') + ')';
  }

  function drawBody(ctx, cam, body, cx, cy, kind) {
    const [sx, sy] = toScreen(cam, cx, cy);
    const rpx = body.R * cam.scale;
    const diag = Math.hypot(cam.W, cam.H);
    if (Math.hypot(sx - cam.W / 2, sy - cam.H / 2) - rpx > diag) return;
    if (kind === 'planet' && rpx < 4e4) {
      // atmosphere halo
      const ar = (body.R + body.atm) * cam.scale;
      const g = ctx.createRadialGradient(sx, sy, rpx * 0.98, sx, sy, ar);
      g.addColorStop(0, 'rgba(124,196,255,.55)'); g.addColorStop(1, 'rgba(124,196,255,0)');
      ctx.fillStyle = g; ctx.beginPath(); ctx.arc(sx, sy, ar, 0, Math.PI * 2); ctx.fill();
    }
    if (rpx < 4e4) {
      ctx.save();
      ctx.beginPath(); ctx.arc(sx, sy, rpx, 0, Math.PI * 2);
      const g = ctx.createRadialGradient(sx - rpx * 0.3, sy - rpx * 0.3, rpx * 0.1, sx, sy, rpx);
      if (kind === 'planet') { g.addColorStop(0, '#4f8fd6'); g.addColorStop(1, C.oceanDeep); }
      else { g.addColorStop(0, '#d6d1c8'); g.addColorStop(1, C.moonDark); }
      ctx.fillStyle = g; ctx.fill();
      ctx.clip();
      if (kind === 'planet') {
        ctx.lineWidth = Math.max(2, rpx * 0.05); ctx.strokeStyle = C.grass;
        for (const [a, b] of LAND) {
          ctx.beginPath();
          // screen angles: world angle phi maps to screen angle -(phi - rot)
          ctx.arc(sx, sy, rpx - ctx.lineWidth / 2, -(b - cam.rot), -(a - cam.rot));
          ctx.stroke();
        }
      } else {
        ctx.fillStyle = 'rgba(80,76,70,.35)';
        for (const [u, v, r] of craters) {
          const c = Math.cos(cam.rot), s = Math.sin(cam.rot);
          const ux = u * c + v * s, vy = -u * s + v * c;
          ctx.beginPath(); ctx.arc(sx + ux * rpx, sy - vy * rpx, r * rpx, 0, Math.PI * 2); ctx.fill();
        }
      }
      ctx.restore();
      return;
    }
    // Close up: draw local surface as a polygon.
    const phi0 = Math.atan2(cam.y - cy, cam.x - cx);
    const span = Math.min(Math.PI, (diag / cam.scale) / body.R * 1.5 + 1e-4);
    const N = 96, depth = Math.max(diag / cam.scale * 3, 10);
    const ring = (rad) => { const pts = []; for (let i = 0; i <= N; i++) { const p = phi0 - span + (2 * span * i) / N; pts.push(toScreen(cam, cx + rad * Math.cos(p), cy + rad * Math.sin(p))); } return pts; };
    const top = ring(body.R), bottom = ring(Math.max(body.R - depth, 1));
    const poly = (a, b, fill) => { ctx.beginPath(); a.forEach(([x, y], i) => i ? ctx.lineTo(x, y) : ctx.moveTo(x, y)); for (let i = b.length - 1; i >= 0; i--) ctx.lineTo(b[i][0], b[i][1]); ctx.closePath(); ctx.fillStyle = fill; ctx.fill(); };
    if (kind === 'planet') {
      const land = isLand(phi0);
      poly(top, bottom, land ? C.dirt : C.oceanDeep);
      const band = ring(body.R - Math.min(depth, 40 / cam.scale + 2));
      poly(top, band, land ? C.grass : C.ocean);
    } else {
      poly(top, bottom, C.moonDark);
      const band = ring(body.R - Math.min(depth, 30 / cam.scale + 1));
      poly(top, band, C.moon);
    }
  }

  function drawPad(ctx, cam) {
    if (cam.scale < 0.05) return;
    const R = PLANET.R;
    const local = (u, v) => toScreen(cam, u, R + v); // pad sits at (0, R): tangent is x, up is y
    ctx.save();
    const [sx, sy] = local(0, 0);
    ctx.translate(sx, sy); ctx.rotate(cam.rot); ctx.scale(cam.scale, -cam.scale);
    // concrete pad
    ctx.fillStyle = '#8f969b'; ctx.fillRect(-14, -1.2, 28, 1.2);
    ctx.fillStyle = '#6f777d'; ctx.fillRect(-14, -1.2, 28, 0.25);
    // tower
    ctx.fillStyle = '#c0392b';
    ctx.fillRect(-9.5, 0, 1.2, 34); ctx.fillRect(-6.7, 0, 1.2, 34);
    ctx.strokeStyle = '#c0392b'; ctx.lineWidth = 0.35; ctx.beginPath();
    for (let y = 0; y < 34; y += 3) { ctx.moveTo(-9.5, y); ctx.lineTo(-5.5, y + 3); ctx.moveTo(-5.5, y); ctx.lineTo(-9.5, y + 3); }
    ctx.stroke();
    ctx.fillRect(-10.5, 33, 5, 1.2);
    // hills and trees
    ctx.fillStyle = C.grassDark;
    for (const [u, w, hh] of [[-260, 220, 40], [-120, 90, 14], [180, 260, 55], [420, 160, 24], [-520, 300, 70]]) {
      ctx.beginPath(); ctx.moveTo(u - w, -1); ctx.quadraticCurveTo(u, hh * 2, u + w, -1); ctx.fill();
    }
    ctx.fillStyle = '#2f6a35';
    for (let k = 0; k < 26; k++) {
      const u = (k % 2 ? 1 : -1) * (40 + ((k * 73) % 300)), th = 6 + (k * 37) % 7;
      ctx.beginPath(); ctx.moveTo(u - 2.2, 0); ctx.lineTo(u, th); ctx.lineTo(u + 2.2, 0); ctx.fill();
    }
    // control building
    ctx.fillStyle = '#d9dee1'; ctx.fillRect(60, 0, 26, 9); ctx.fillStyle = '#20303f'; for (let k = 0; k < 5; k++) ctx.fillRect(62 + k * 5, 4, 3, 2.5);
    ctx.restore();
  }

  function drawClouds(ctx, cam) {
    if (cam.scale < 0.004) return;
    const viewR = Math.hypot(cam.W, cam.H) / cam.scale;
    const camPhi = Math.atan2(cam.y, cam.x), camR = Math.hypot(cam.x, cam.y);
    if (camR - PLANET.R > 20000 + viewR) return;
    for (const c of clouds) {
      const dphi = S.wrap(c.phi - camPhi);
      if (Math.abs(dphi) * PLANET.R > viewR + c.w) continue;
      const r = PLANET.R + c.alt;
      const wx = r * Math.cos(c.phi), wy = r * Math.sin(c.phi);
      if (Math.hypot(wx - cam.x, wy - cam.y) > viewR + c.w) continue;
      const [sx, sy] = toScreen(cam, wx, wy);
      const w = c.w * cam.scale, hgt = w * 0.22;
      ctx.save(); ctx.translate(sx, sy); ctx.rotate(cam.rot - c.phi + Math.PI / 2);
      ctx.fillStyle = `rgba(255,255,255,${0.55 + c.k * 0.3})`;
      ctx.beginPath();
      ctx.ellipse(0, 0, w / 2, hgt, 0, 0, Math.PI * 2);
      ctx.ellipse(-w * 0.2, -hgt * 0.6, w * 0.25, hgt * 0.9, 0, 0, Math.PI * 2);
      ctx.ellipse(w * 0.15, -hgt * 0.5, w * 0.3, hgt, 0, 0, Math.PI * 2);
      ctx.fill(); ctx.restore();
    }
  }

  function drawSky(ctx, cam, f) {
    const alt = Math.hypot(f.x, f.y) - PLANET.R;
    const b = Math.pow(Math.min(1, S.density(alt) / PLANET.rho0), 0.32);
    const g = ctx.createLinearGradient(0, 0, 0, cam.H);
    g.addColorStop(0, mix('05070d', '3d8fe0', b)); g.addColorStop(1, mix('0a0f1c', 'bfe3ff', b));
    ctx.fillStyle = g; ctx.fillRect(0, 0, cam.W, cam.H);
    const sa = Math.max(0, 1 - b * 2.2);
    if (sa > 0) {
      const R = Math.hypot(cam.W, cam.H) / 2;
      for (const s of stars) {
        const a = s.a - cam.rot * 0.15;
        ctx.globalAlpha = sa * (0.35 + s.s * 0.65);
        ctx.fillStyle = s.s > 0.92 ? '#ffd9c7' : '#ffffff';
        const sz = s.s > 0.85 ? 2 : 1;
        ctx.fillRect(cam.W / 2 + Math.cos(a) * s.r * R, cam.H / 2 + Math.sin(a) * s.r * R, sz, sz);
      }
      ctx.globalAlpha = 1;
    }
    return b;
  }

  function drawParticles(ctx, cam, parts) {
    for (const p of parts) {
      const [sx, sy] = toScreen(cam, p.x, p.y);
      const r = Math.max(1, p.r * cam.scale);
      if (sx < -r || sy < -r || sx > cam.W + r || sy > cam.H + r) continue;
      const t = p.age / p.life;
      ctx.globalAlpha = Math.max(0, p.a * (1 - t));
      ctx.fillStyle = p.c;
      ctx.beginPath(); ctx.arc(sx, sy, r, 0, Math.PI * 2); ctx.fill();
    }
    ctx.globalAlpha = 1;
  }

  function placeRocket(ctx, cam, wx, wy, angle, L, minPx) {
    const [sx, sy] = toScreen(cam, wx, wy);
    let sc = cam.scale, icon = false;
    if (L.h * sc < minPx) { sc = minPx / L.h; icon = true; }
    ctx.save();
    ctx.translate(sx, sy); ctx.scale(1, -1); ctx.rotate(angle - cam.rot - Math.PI / 2);
    if (icon) ctx.translate(0, -L.h * sc * 0.5 + 0); // pivot around middle when drawn as an icon
    ctx.scale(sc, sc);
    return { sx, sy, icon, sc };
  }

  // ---------- map view ----------
  function drawMap(ctx, W, H, f, pred, mapCam) {
    ctx.fillStyle = '#060b12'; ctx.fillRect(0, 0, W, H);
    const cx = W / 2, cy = H / 2, s = mapCam.scale;
    const P2S = (x, y) => [cx + (x - mapCam.x) * s, cy - (y - mapCam.y) * s];
    // grid
    ctx.strokeStyle = 'rgba(124,196,255,.06)'; ctx.lineWidth = 1;
    const step = Math.pow(10, Math.floor(Math.log10(200 / s)));
    const x0 = mapCam.x - cx / s, y0 = mapCam.y - cy / s;
    ctx.beginPath();
    for (let gx = Math.floor(x0 / step) * step; gx < x0 + W / s; gx += step) { const [px] = P2S(gx, 0); ctx.moveTo(px, 0); ctx.lineTo(px, H); }
    for (let gy = Math.floor(y0 / step) * step; gy < y0 + H / s; gy += step) { const [, py] = P2S(0, gy); ctx.moveTo(0, py); ctx.lineTo(W, py); }
    ctx.stroke();
    // moon orbit
    const [px, py] = P2S(0, 0);
    ctx.setLineDash([4, 6]); ctx.strokeStyle = 'rgba(185,180,171,.35)';
    ctx.beginPath(); ctx.arc(px, py, MOON.orbit * s, 0, Math.PI * 2); ctx.stroke(); ctx.setLineDash([]);
    // planet
    ctx.fillStyle = 'rgba(124,196,255,.18)'; ctx.beginPath(); ctx.arc(px, py, Math.max(3, (PLANET.R + PLANET.atm) * s), 0, Math.PI * 2); ctx.fill();
    ctx.fillStyle = C.ocean; ctx.beginPath(); ctx.arc(px, py, Math.max(2.5, PLANET.R * s), 0, Math.PI * 2); ctx.fill();
    ctx.lineWidth = Math.max(1.5, PLANET.R * s * 0.06); ctx.strokeStyle = C.grass;
    for (const [a, b] of LAND) { ctx.beginPath(); ctx.arc(px, py, Math.max(1, PLANET.R * s - ctx.lineWidth / 2), -b, -a); ctx.stroke(); }
    // moon
    const mp = S.moonPos(f.t);
    const [mx, my] = P2S(mp.x, mp.y);
    ctx.strokeStyle = 'rgba(185,180,171,.25)'; ctx.lineWidth = 1;
    ctx.beginPath(); ctx.arc(mx, my, MOON.soi * s, 0, Math.PI * 2); ctx.stroke();
    ctx.fillStyle = C.moon; ctx.beginPath(); ctx.arc(mx, my, Math.max(2.5, MOON.R * s), 0, Math.PI * 2); ctx.fill();
    label(ctx, 'Luna', mx + Math.max(6, MOON.R * s) + 4, my - 4, '#b9b4ab');
    label(ctx, 'Terra', px + Math.max(6, PLANET.R * s) + 4, py - 4, '#7cc4ff');

    // trajectory
    const inMoon = Math.hypot(f.x - mp.x, f.y - mp.y) < MOON.soi;
    if (pred && pred.pts.length) {
      ctx.strokeStyle = C.accent; ctx.lineWidth = 2; ctx.beginPath();
      const p = pred.pts;
      for (let i = 0; i < p.length; i += 4) {
        const X = inMoon ? p[i + 2] + mp.x : p[i], Y = inMoon ? p[i + 3] + mp.y : p[i + 1];
        const [qx, qy] = P2S(X, Y);
        if (i === 0) { const [rx, ry] = P2S(f.x, f.y); ctx.moveTo(rx, ry); }
        ctx.lineTo(qx, qy);
      }
      ctx.stroke();
      if (pred.impact) {
        const X = inMoon ? p[p.length - 2] + mp.x : pred.impact.x, Y = inMoon ? p[p.length - 1] + mp.y : pred.impact.y;
        const [ix, iy] = P2S(X, Y);
        ctx.strokeStyle = '#ff2d2d'; ctx.lineWidth = 2; ctx.beginPath();
        ctx.moveTo(ix - 5, iy - 5); ctx.lineTo(ix + 5, iy + 5); ctx.moveTo(ix + 5, iy - 5); ctx.lineTo(ix - 5, iy + 5); ctx.stroke();
        label(ctx, 'Impact', ix + 8, iy + 4, '#ff6b6b');
      }
      if (!inMoon && pred.closest && pred.closest.d < MOON.soi * 1.5) {
        const c = pred.closest;
        const [gx, gy] = P2S(c.mx, c.my);
        ctx.strokeStyle = 'rgba(185,180,171,.7)'; ctx.setLineDash([2, 3]);
        ctx.beginPath(); ctx.arc(gx, gy, Math.max(2.5, MOON.R * s), 0, Math.PI * 2); ctx.stroke(); ctx.setLineDash([]);
        const [qx, qy] = P2S(c.x, c.y);
        ctx.fillStyle = '#ffd34a'; ctx.beginPath(); ctx.arc(qx, qy, 4, 0, Math.PI * 2); ctx.fill();
        label(ctx, 'Encounter ' + fmtDist(c.d - MOON.R), qx + 8, qy + 4, '#ffd34a');
      }
    }
    // apsides
    const d = S.dominant(f);
    const el = S.elements(f.x - d.cx, f.y - d.cy, f.vx - d.cvx, f.vy - d.cvy, d.body.GM);
    if (!f.landedOn && el.e < 0.98) {
      for (const [r, ang, name] of [[el.apo, el.argp + Math.PI, 'Ap'], [el.peri, el.argp, 'Pe']]) {
        const X = d.cx + r * Math.cos(ang), Y = d.cy + r * Math.sin(ang);
        const [ax, ay] = P2S(X, Y);
        ctx.fillStyle = '#7cc4ff'; ctx.beginPath(); ctx.arc(ax, ay, 3.5, 0, Math.PI * 2); ctx.fill();
        label(ctx, name + ' ' + fmtDist(r - d.body.R), ax + 7, ay - 6, '#7cc4ff');
      }
    }
    // rocket marker
    const [rx, ry] = P2S(f.x, f.y);
    ctx.save(); ctx.translate(rx, ry); ctx.rotate(-f.angle);
    ctx.fillStyle = '#fff'; ctx.beginPath(); ctx.moveTo(9, 0); ctx.lineTo(-6, 5); ctx.lineTo(-3, 0); ctx.lineTo(-6, -5); ctx.closePath(); ctx.fill();
    ctx.restore();
  }

  function label(ctx, text, x, y, color) {
    ctx.font = '600 12px "Barlow", system-ui, sans-serif';
    ctx.fillStyle = 'rgba(6,11,18,.75)';
    const w = ctx.measureText(text).width;
    ctx.fillRect(x - 3, y - 11, w + 6, 15);
    ctx.fillStyle = color; ctx.fillText(text, x, y);
  }

  function fmtDist(m) {
    if (!isFinite(m)) return '∞';
    const a = Math.abs(m);
    if (a < 1000) return Math.round(m) + ' m';
    if (a < 1e5) return (m / 1000).toFixed(1) + ' km';
    if (a < 1e7) return Math.round(m / 1000).toLocaleString() + ' km';
    return (m / 1e6).toFixed(1) + ' Mm';
  }

  // Attitude dial: up = away from the dominant body.
  function drawDial(ctx, size, f) {
    ctx.clearRect(0, 0, size, size);
    const c = size / 2, r = size / 2 - 3;
    const d = S.dominant(f);
    const up = Math.atan2(f.y - d.cy, f.x - d.cx);
    const g = ctx.createLinearGradient(0, 0, 0, size);
    ctx.save(); ctx.beginPath(); ctx.arc(c, c, r, 0, Math.PI * 2); ctx.clip();
    // horizon split: sky above, ground below, rotated so local horizon is horizontal
    g.addColorStop(0, '#2d6fb3'); g.addColorStop(0.5, '#5aa2e6'); g.addColorStop(0.5, '#6b5a44'); g.addColorStop(1, '#3d3225');
    ctx.fillStyle = g; ctx.fillRect(0, 0, size, size);
    ctx.strokeStyle = 'rgba(255,255,255,.25)'; ctx.lineWidth = 1;
    for (let k = -2; k <= 2; k++) { if (!k) continue; ctx.beginPath(); ctx.moveTo(c - r * 0.3, c - k * r * 0.33); ctx.lineTo(c + r * 0.3, c - k * r * 0.33); ctx.stroke(); }
    ctx.restore();
    ctx.strokeStyle = '#e8f1f2'; ctx.lineWidth = 2; ctx.beginPath(); ctx.arc(c, c, r, 0, Math.PI * 2); ctx.stroke();
    const toDial = a => { const rel = a - up + Math.PI / 2; return [c + Math.cos(rel) * r * 0.72, c - Math.sin(rel) * r * 0.72]; };
    const vx = f.vx - d.cvx, vy = f.vy - d.cvy;
    if (Math.hypot(vx, vy) > 1 && !f.landedOn) {
      const pro = Math.atan2(vy, vx);
      const [px, py] = toDial(pro);
      ctx.strokeStyle = '#ffd34a'; ctx.lineWidth = 2; ctx.beginPath(); ctx.arc(px, py, 6, 0, Math.PI * 2);
      ctx.moveTo(px - 12, py); ctx.lineTo(px - 6, py); ctx.moveTo(px + 6, py); ctx.lineTo(px + 12, py); ctx.moveTo(px, py - 6); ctx.lineTo(px, py - 11); ctx.stroke();
      const [qx, qy] = toDial(pro + Math.PI);
      ctx.beginPath(); ctx.arc(qx, qy, 6, 0, Math.PI * 2); ctx.moveTo(qx - 4, qy - 4); ctx.lineTo(qx + 4, qy + 4); ctx.moveTo(qx + 4, qy - 4); ctx.lineTo(qx - 4, qy + 4); ctx.stroke();
    }
    // heading needle
    const rel = f.angle - up + Math.PI / 2;
    ctx.strokeStyle = C.accent; ctx.lineWidth = 3; ctx.lineCap = 'round';
    ctx.beginPath(); ctx.moveTo(c - Math.cos(rel) * r * 0.25, c + Math.sin(rel) * r * 0.25); ctx.lineTo(c + Math.cos(rel) * r * 0.82, c - Math.sin(rel) * r * 0.82); ctx.stroke();
    ctx.fillStyle = C.accent; ctx.beginPath(); ctx.arc(c, c, 4, 0, Math.PI * 2); ctx.fill();
  }

  root.Render = { C, layout, drawRocket, drawFlame, makeCam, toScreen, drawBody, drawPad, drawClouds, drawSky, drawParticles,
    placeRocket, drawMap, drawDial, fmtDist, isLand };
})(this);

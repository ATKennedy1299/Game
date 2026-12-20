// Flight physics: 2D, planet fixed at origin, moon on a circular orbit.
// Units: metres, seconds, tonnes, kN (kN / t = m/s²).
(function (root) {
  'use strict';
  const P = (typeof module !== 'undefined' && module.exports) ? require('./parts.js') : root;
  const { PARTS, UPGRADES } = P;

  const G0 = 9.81;
  const PLANET = { id: 'planet', name: 'Terra', R: 600000, GM: 9.81 * 6e5 * 6e5, atm: 70000, H: 5600, rho0: 1.225 };
  const MOON = { id: 'moon', name: 'Luna', R: 150000, GM: 1.62 * 1.5e5 * 1.5e5, orbit: 9e6, phase0: 2 };
  MOON.w = Math.sqrt(PLANET.GM / MOON.orbit ** 3);
  MOON.soi = MOON.orbit * Math.pow(MOON.GM / PLANET.GM, 0.4);
  const CRASH_SPEED = 10;
  const CHUTE_CDA = 500, CHUTE_RIP_Q = 8000;

  const wrap = a => { a = (a + Math.PI) % (2 * Math.PI); if (a < 0) a += 2 * Math.PI; return a - Math.PI; };
  const clamp = (v, a, b) => v < a ? a : v > b ? b : v;

  function moonPos(t) { const a = MOON.phase0 + MOON.w * t; return { x: MOON.orbit * Math.cos(a), y: MOON.orbit * Math.sin(a) }; }
  function moonVel(t) { const a = MOON.phase0 + MOON.w * t, s = MOON.orbit * MOON.w; return { x: -s * Math.sin(a), y: s * Math.cos(a) }; }
  function density(alt) { return alt >= PLANET.atm ? 0 : PLANET.rho0 * Math.exp(-Math.max(alt, 0) / PLANET.H); }

  // Acceleration in the planet frame (includes the indirect term for the moon pulling the planet).
  function gravity(x, y, t, out) {
    const r2 = x * x + y * y, r = Math.sqrt(r2), k = -PLANET.GM / (r2 * r);
    let ax = k * x, ay = k * y;
    const m = moonPos(t), dx = m.x - x, dy = m.y - y, d2 = dx * dx + dy * dy, d = Math.sqrt(d2), km = MOON.GM / (d2 * d);
    const ki = MOON.GM / MOON.orbit ** 3;
    ax += km * dx - ki * m.x; ay += km * dy - ki * m.y;
    out.x = ax; out.y = ay; return out;
  }

  function elements(x, y, vx, vy, GM) {
    const r = Math.hypot(x, y), v2 = vx * vx + vy * vy;
    const energy = v2 / 2 - GM / r, h = x * vy - y * vx;
    const ex = (vy * h) / GM - x / r, ey = (-vx * h) / GM - y / r;
    const e = Math.hypot(ex, ey), a = -GM / (2 * energy);
    const peri = e < 1 ? a * (1 - e) : (h * h / GM) / (1 + e);
    const apo = energy < 0 ? a * (1 + Math.min(e, 1)) : Infinity;
    return { energy, h, e, a, peri, apo, argp: Math.atan2(ey, ex) };
  }

  function upgradeValue(save, id) {
    const u = UPGRADES.find(u => u.id === id);
    return u.values[Math.min((save.upg && save.upg[id]) || 0, u.values.length - 1)];
  }

  // Turn a design into stage stats (used by both the hangar and the flight).
  function buildStages(design, save) {
    const alloys = upgradeValue(save, 'alloys');
    return design.stages.map((s, i) => {
      const e = PARTS.engines[s.engine];
      const tanks = s.tanks.map(t => PARTS.tanks[t]);
      const fuel = tanks.reduce((a, t) => a + t.fuel, 0);
      let dry = e.mass + tanks.reduce((a, t) => a + t.dry * alloys, 0) + (i > 0 ? PARTS.decoupler.mass : 0);
      const fins = i === 0 ? design.fins : 'none';
      dry += PARTS.fins[fins].mass;
      const w = Math.max(e.w, ...tanks.map(t => t.w), 2.5);
      return { engine: s.engine, tanks: s.tanks.slice(), fins, fuel, fuelMax: fuel, dry,
               thrust: e.thrust, ispAtm: e.ispAtm, ispVac: e.ispVac, w };
    });
  }

  function topMass(design) {
    return PARTS.pod.mass + PARTS.noses[design.nose].mass + (design.chute ? PARTS.chute.mass : 0);
  }

  function designStats(design, save) {
    const stages = buildStages(design, save);
    const top = topMass(design), isp = upgradeValue(save, 'tuning');
    const out = [];
    let above = top;
    for (let i = stages.length - 1; i >= 0; i--) {
      const s = stages[i];
      const m0 = above + s.dry + s.fuel, m1 = m0 - s.fuel;
      const ispV = s.ispVac * isp, ispA = s.ispAtm * isp;
      out[i] = {
        m0, m1, fuel: s.fuel,
        dvVac: ispV * G0 * Math.log(m0 / m1), dvAtm: ispA * G0 * Math.log(m0 / m1),
        twr: s.thrust / (m0 * G0), burn: s.fuel / (s.thrust / (ispA * G0)), thrust: s.thrust
      };
      above = m0;
    }
    return { stages: out, mass: above, dvVac: out.reduce((a, s) => a + s.dvVac, 0) };
  }

  function createFlight(design, save, moonPhase) {
    MOON.phase0 = moonPhase == null ? Math.random() * Math.PI * 2 : moonPhase;
    const stages = buildStages(design, save);
    const area = Math.PI * (Math.max(...stages.map(s => s.w), 2.5) / 2) ** 2;
    return {
      t: 0, x: 0, y: PLANET.R, vx: 0, vy: 0, angle: Math.PI / 2, omega: 0,
      throttle: 1, ignited: false, input: 0, hold: null,
      stages, design: JSON.parse(JSON.stringify(design)),
      top: topMass(design), noseCd: PARTS.noses[design.nose].cd, area,
      chute: { has: !!design.chute, deployed: false, broken: false, open: 0 },
      qLimit: upgradeValue(save, 'frame'), wheel: upgradeValue(save, 'wheel'), ispMult: upgradeValue(save, 'tuning'),
      autopilot: upgradeValue(save, 'autopilot') > 0,
      landedOn: 'planet', landN: { x: 0, y: 1 }, overQ: 0, q: 0, thrusting: false, dead: false, ended: null,
      events: [], debris: [], dropped: 0,
      stats: { maxAlt: 0, maxSpeed: 0, reachedSpace: false, landedHome: false, orbited: false, highOrbit: false,
               minMoonAlt: Infinity, moonOrbited: false, landedMoon: false, escaped: false, airborne: false, orbitFlight: false }
    };
  }

  function mass(f) {
    let m = f.top;
    for (const s of f.stages) m += s.dry + s.fuel;
    return m;
  }

  // Which body dominates the rocket right now.
  function dominant(f) {
    const m = moonPos(f.t);
    const d = Math.hypot(f.x - m.x, f.y - m.y);
    if (d < MOON.soi) {
      const mv = moonVel(f.t);
      return { body: MOON, cx: m.x, cy: m.y, cvx: mv.x, cvy: mv.y, d };
    }
    return { body: PLANET, cx: 0, cy: 0, cvx: 0, cvy: 0, d: Math.hypot(f.x, f.y) };
  }

  const tmp = { x: 0, y: 0 };

  function step(f, h) {
    if (f.dead || f.ended) return;
    const t = f.t, m = mass(f);
    const r = Math.hypot(f.x, f.y), alt = r - PLANET.R, rho = density(alt);
    const s = f.stages[0];
    let ax = 0, ay = 0;
    f.thrusting = false;

    if (f.ignited && s && s.fuel > 0 && f.throttle > 0) {
      const p = Math.min(rho / PLANET.rho0, 1);
      const isp = (s.ispVac + (s.ispAtm - s.ispVac) * p) * f.ispMult;
      const F = s.thrust * f.throttle;
      let burn = F / (isp * G0) * h, frac = 1;
      if (burn >= s.fuel) { frac = s.fuel / burn; burn = s.fuel; }
      s.fuel -= burn;
      const acc = F / m * frac;
      ax += Math.cos(f.angle) * acc; ay += Math.sin(f.angle) * acc;
      f.thrusting = true;
      if (s.fuel <= 1e-9) { s.fuel = 0; f.events.push({ type: 'flameout' }); }
    }

    // Aerodynamics
    const v = Math.hypot(f.vx, f.vy);
    f.q = 0.5 * rho * v * v;
    const va = Math.atan2(f.vy, f.vx);
    const aoa = v > 1 ? wrap(f.angle - va) : 0;
    let CdA = 0;
    if (rho > 0) {
      CdA = 0.2 * f.noseCd * (1 + 2 * Math.sin(aoa) ** 2) * f.area;
      if (f.chute.deployed && !f.chute.broken) {
        f.chute.open = Math.min(1, f.chute.open + h / 2);
        CdA += CHUTE_CDA * f.chute.open * f.chute.open;
        if (f.q > CHUTE_RIP_Q) { f.chute.broken = true; f.events.push({ type: 'chuteRip' }); }
      }
    }
    const lim = f.qLimit * 1000 * (f.stages.length ? 1 : 3);
    if (f.q > lim) {
      f.overQ += h;
      if (f.overQ > 0.25) { f.dead = true; f.events.push({ type: 'qfail' }); return; }
    } else f.overQ = 0;
    f.qFrac = f.q / lim;

    // Rotation
    if (!f.landedOn) {
      const fins = s ? PARTS.fins[s.fins] : PARTS.fins.none;
      const qn = Math.min(f.q / 6000, 2.5), sm = Math.sqrt(Math.max(m, 0.4));
      const auth = (f.wheel * 0.9 + fins.ctrl * qn * 0.7) / sm;
      let input = f.input;
      if (f.hold && f.autopilot) {
        const d = dominant(f);
        const rvx = f.vx - d.cvx, rvy = f.vy - d.cvy;
        if (Math.hypot(rvx, rvy) > 0.5) {
          let target = Math.atan2(rvy, rvx);
          if (f.hold === 'retro') target += Math.PI;
          const err = wrap(target - f.angle);
          input = clamp(err * 4 - f.omega * 2.2, -1, 1);
        }
      }
      let alpha = input !== 0 ? input * auth : clamp(-f.omega * 6, -auth, auth);
      if (v > 5 && rho > 0) {
        alpha += -fins.stab * qn * 1.2 * Math.sin(aoa) / sm;
        if (f.chute.deployed && !f.chute.broken) alpha += -4 * f.chute.open * Math.sin(wrap(f.angle - va - Math.PI)) - f.omega * 2;
      }
      f.omega = clamp(f.omega + alpha * h, -1.5, 1.5);
      f.angle = wrap(f.angle + f.omega * h);
    }

    // Resting on a surface
    if (f.landedOn) {
      const onMoon = f.landedOn === 'moon';
      const body = onMoon ? MOON : PLANET;
      const c = onMoon ? moonPos(t) : { x: 0, y: 0 }, cv = onMoon ? moonVel(t) : { x: 0, y: 0 };
      const n = f.landN, g = body.GM / body.R ** 2;
      if (ax * n.x + ay * n.y > g * 1.01) {
        f.landedOn = null;
        f.events.push({ type: 'liftoff', body: body.id });
      } else {
        // Place the craft where the body will be at the end of this step.
        const c1 = onMoon ? moonPos(t + h) : c, cv1 = onMoon ? moonVel(t + h) : cv;
        f.x = c1.x + n.x * body.R; f.y = c1.y + n.y * body.R;
        f.vx = cv1.x; f.vy = cv1.y; f.omega = 0; f.angle = Math.atan2(n.y, n.x);
        f.t += h;
        return;
      }
    }

    // Integrate (kick-drift-kick)
    gravity(f.x, f.y, t, tmp);
    f.vx += (tmp.x + ax) * h / 2; f.vy += (tmp.y + ay) * h / 2;
    f.x += f.vx * h; f.y += f.vy * h;
    gravity(f.x, f.y, t + h, tmp);
    f.vx += (tmp.x + ax) * h / 2; f.vy += (tmp.y + ay) * h / 2;
    if (CdA > 0) {
      const k = 0.5 * rho * CdA / (m * 1000), sp = Math.hypot(f.vx, f.vy);
      const fac = 1 / (1 + k * sp * h);
      f.vx *= fac; f.vy *= fac;
    }
    f.t = t + h;

    contact(f, PLANET, 0, 0, 0, 0);
    if (!f.dead) {
      const mp = moonPos(f.t), mv = moonVel(f.t);
      contact(f, MOON, mp.x, mp.y, mv.x, mv.y);
    }
    if (!f.dead) track(f);
  }

  function contact(f, body, cx, cy, cvx, cvy) {
    const dx = f.x - cx, dy = f.y - cy, d = Math.hypot(dx, dy);
    if (d >= body.R) return;
    const n = { x: dx / d, y: dy / d };
    const sp = Math.hypot(f.vx - cvx, f.vy - cvy);
    f.x = cx + n.x * body.R; f.y = cy + n.y * body.R;
    if (sp < CRASH_SPEED) {
      f.landedOn = body.id; f.landN = n; f.vx = cvx; f.vy = cvy; f.omega = 0;
      f.events.push({ type: 'landed', body: body.id, speed: sp });
      if (body === MOON) f.stats.landedMoon = true;
      else if (f.stats.airborne) { f.stats.landedHome = true; f.ended = 'recovered'; }
    } else {
      f.dead = true;
      f.events.push({ type: 'crash', body: body.id, speed: sp });
    }
  }

  function track(f) {
    const st = f.stats;
    const r = Math.hypot(f.x, f.y), alt = r - PLANET.R;
    if (alt > 50) st.airborne = true;
    if (alt > st.maxAlt) st.maxAlt = alt;
    const sp = Math.hypot(f.vx, f.vy);
    if (sp > st.maxSpeed) st.maxSpeed = sp;
    if (alt > PLANET.atm) st.reachedSpace = true;
    const mp = moonPos(f.t), dm = Math.hypot(f.x - mp.x, f.y - mp.y);
    if (dm - MOON.R < st.minMoonAlt) st.minMoonAlt = dm - MOON.R;
    if (dm < MOON.soi) {
      const mv = moonVel(f.t);
      const el = elements(f.x - mp.x, f.y - mp.y, f.vx - mv.x, f.vy - mv.y, MOON.GM);
      if (el.e < 1 && el.peri > MOON.R + 3000 && el.apo < MOON.soi) st.moonOrbited = true;
    } else {
      const el = elements(f.x, f.y, f.vx, f.vy, PLANET.GM);
      if (alt > PLANET.atm && el.e < 1 && el.peri > PLANET.R + PLANET.atm) {
        st.orbited = true; st.orbitFlight = true;
        if (el.apo > PLANET.R + 1e6) st.highOrbit = true;
      }
      if (el.energy > 0 && r > MOON.orbit * 1.3) st.escaped = true;
    }
    if (r > MOON.orbit * 4) { f.ended = 'lost'; f.events.push({ type: 'lost' }); }
  }

  function stage(f) {
    if (!f.ignited) { f.ignited = true; f.events.push({ type: 'ignite' }); return true; }
    if (!f.stages.length) return false;
    const s = f.stages.shift();
    f.dropped++;
    // Debris gets a small push backwards.
    const bx = -Math.cos(f.angle) * 3, by = -Math.sin(f.angle) * 3;
    f.debris.push({ x: f.x, y: f.y, vx: f.vx + bx, vy: f.vy + by, angle: f.angle, omega: (Math.random() - 0.5) * 0.6,
                    stage: s, m: s.dry + s.fuel, life: 0, gone: false });
    f.events.push({ type: 'stage', left: f.stages.length });
    return true;
  }

  function deployChute(f) {
    if (!f.chute.has || f.chute.deployed) return false;
    f.chute.deployed = true;
    return true;
  }

  function stepDebris(f, d, h) {
    d.life += h;
    gravity(d.x, d.y, f.t, tmp);
    d.vx += tmp.x * h; d.vy += tmp.y * h;
    const r = Math.hypot(d.x, d.y), rho = density(r - PLANET.R);
    if (rho > 0) {
      const sp = Math.hypot(d.vx, d.vy), k = 0.5 * rho * 4 / (Math.max(d.m, 0.2) * 1000);
      const fac = 1 / (1 + k * sp * h); d.vx *= fac; d.vy *= fac;
    }
    d.x += d.vx * h; d.y += d.vy * h;
    d.angle += d.omega * h;
    if (r < PLANET.R) { d.gone = true; d.crashed = true; }
    if (d.life > 400) d.gone = true;
  }

  // Coast prediction (gravity only). Returns points in planet frame plus moon-relative copies.
  function predict(f, maxSteps) {
    maxSteps = maxSteps || 2500;
    const out = { pts: [], impact: null, closest: null };
    if (f.landedOn) return out;
    let x = f.x, y = f.y, vx = f.vx, vy = f.vy, t = f.t;
    const g = { x: 0, y: 0 };
    let swept = 0, prev = Math.atan2(y, x), best = Infinity;
    for (let i = 0; i < maxSteps; i++) {
      const r = Math.hypot(x, y), mp = moonPos(t), dm = Math.hypot(x - mp.x, y - mp.y);
      const hp = 0.012 * Math.sqrt(r ** 3 / PLANET.GM), hm = 0.012 * Math.sqrt(dm ** 3 / MOON.GM);
      const h = clamp(Math.min(hp, hm), 0.5, 900);
      gravity(x, y, t, g); vx += g.x * h / 2; vy += g.y * h / 2;
      x += vx * h; y += vy * h; t += h;
      gravity(x, y, t, g); vx += g.x * h / 2; vy += g.y * h / 2;
      const m2 = moonPos(t);
      out.pts.push(x, y, x - m2.x, y - m2.y);
      const d2 = Math.hypot(x - m2.x, y - m2.y);
      if (d2 < best) { best = d2; out.closest = { d: d2, t, x, y, mx: m2.x, my: m2.y }; }
      if (Math.hypot(x, y) < PLANET.R) { out.impact = { body: 'planet', x, y, t }; break; }
      if (d2 < MOON.R) { out.impact = { body: 'moon', x, y, t }; break; }
      const a = Math.atan2(y, x); swept += wrap(a - prev); prev = a;
      if (Math.abs(swept) > Math.PI * 2.02 && d2 > MOON.soi) break;
      if (Math.hypot(x, y) > MOON.orbit * 3) break;
    }
    return out;
  }

  // Money for a flight: altitude + speed + per-flight bonuses. Milestones are added separately.
  function flightEarnings(f) {
    const st = f.stats;
    const a = st.maxAlt;
    let alt = Math.min(a, 1e5) / 30 + Math.max(0, Math.min(a, 2e6) - 1e5) / 300;
    const speed = st.maxSpeed / 2;
    let bonus = 0;
    if (st.orbitFlight) bonus += 2500;
    if (st.minMoonAlt < 1e6) bonus += 5000;
    if (st.landedMoon) bonus += 20000;
    let total = alt + speed + bonus;
    const recovered = f.ended === 'recovered';
    if (recovered) total *= 1.25;
    return { alt: Math.round(alt), speed: Math.round(speed), bonus, recovered, total: Math.round(total) };
  }

  const api = { G0, PLANET, MOON, CRASH_SPEED, wrap, clamp, moonPos, moonVel, density, gravity, elements,
    upgradeValue, buildStages, designStats, createFlight, mass, dominant, step, stage, deployChute, stepDebris,
    predict, flightEarnings };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  else root.Sim = api;
})(this);

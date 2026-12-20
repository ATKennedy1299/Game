// Part catalogue, upgrades and milestones. Masses in tonnes, thrust in kN.
(function (root) {
  'use strict';

  const PARTS = {
    engines: {
      popper:  { name: 'Popper',  mass: 0.4, thrust: 30,   ispAtm: 200, ispVac: 230, w: 2.5,  bell: 1.4, cost: 0,
                 blurb: 'Tiny, cheap, honest. Everyone starts here.' },
      thumper: { name: 'Thumper', mass: 1.0, thrust: 100,  ispAtm: 250, ispVac: 280, w: 2.5,  bell: 1.8, cost: 1200,
                 blurb: 'A proper kick off the pad. Watch your max Q.' },
      whisper: { name: 'Whisper', mass: 0.35, thrust: 40,  ispAtm: 110, ispVac: 345, w: 2.5,  bell: 2.0, cost: 4000,
                 blurb: 'Vacuum engine. Wheezes in air, sings in space.' },
      titan:   { name: 'Titan',   mass: 2.6, thrust: 480,  ispAtm: 270, ispVac: 300, w: 3.75, bell: 2.6, cost: 9000,
                 blurb: 'Heavy lifter for big first stages.' },
      phoenix: { name: 'Phoenix', mass: 1.4, thrust: 180,  ispAtm: 160, ispVac: 370, w: 2.5,  bell: 2.6, cost: 20000,
                 blurb: 'Efficient upper-stage workhorse.' },
      nova:    { name: 'Nova',    mass: 6.0, thrust: 1400, ispAtm: 285, ispVac: 315, w: 3.75, bell: 3.2, cost: 36000,
                 blurb: 'Shakes windows in the next county.' }
    },
    tanks: {
      can:    { name: 'Fuel Can', dry: 0.1,  fuel: 0.4, h: 1.6, w: 2.5,  cost: 0 },
      barrel: { name: 'Barrel',   dry: 0.18, fuel: 1.0, h: 3.2, w: 2.5,  cost: 800 },
      silo:   { name: 'Silo',     dry: 0.45, fuel: 3.6, h: 4.2, w: 3.75, cost: 4000 },
      tower:  { name: 'Tower',    dry: 1.1,  fuel: 9.0, h: 9.0, w: 3.75, cost: 15000 }
    },
    noses: {
      none:  { name: 'Bare pod',      mass: 0,    cd: 1.0,  h: 0,   cost: 0 },
      cone:  { name: 'Nose Cone',     mass: 0.05, cd: 0.65, h: 1.4, cost: 200 },
      ogive: { name: 'Ogive Fairing', mass: 0.08, cd: 0.45, h: 2.4, cost: 2500 }
    },
    fins: {
      none:  { name: 'No fins',     mass: 0,   stab: 0,   ctrl: 0,   cost: 0 },
      basic: { name: 'Basic Fins',  mass: 0.1, stab: 1.0, ctrl: 1.0, cost: 0 },
      delta: { name: 'Delta Wings', mass: 0.2, stab: 1.6, ctrl: 2.2, cost: 3000 }
    },
    chute: { name: 'Parachute', mass: 0.1, cost: 1500 },
    pod: { name: 'Command Pod', mass: 0.25 },
    decoupler: { mass: 0.05 }
  };

  const UPGRADES = [
    { id: 'stages', name: 'Decouplers', values: [1, 2, 3, 4], costs: [2500, 10000, 35000],
      fmt: v => v + (v === 1 ? ' stage' : ' stages'), blurb: 'Stack stages and drop empty ones.' },
    { id: 'slots', name: 'Taller Stacks', values: [2, 3, 4, 6, 8], costs: [600, 2500, 8000, 20000],
      fmt: v => v + ' tanks per stage', blurb: 'More tanks on each stage.' },
    { id: 'frame', name: 'Reinforced Frame', values: [30, 45, 70, 110, 180], costs: [1000, 4000, 12000, 30000],
      fmt: v => 'Max Q ' + v + ' kPa', blurb: 'Survive more air pressure at speed.' },
    { id: 'wheel', name: 'Reaction Wheels', values: [1, 1.7, 2.8, 4.5], costs: [800, 3500, 10000],
      fmt: v => v.toFixed(1) + '× turning', blurb: 'Steer harder, even in vacuum.' },
    { id: 'alloys', name: 'Lightweight Alloys', values: [1, 0.85, 0.72, 0.6], costs: [3000, 11000, 26000],
      fmt: v => Math.round(v * 100) + '% tank weight', blurb: 'Lighter empty tanks, more Δv.' },
    { id: 'tuning', name: 'Engine Tuning', values: [1, 1.04, 1.08, 1.12], costs: [2000, 8000, 24000],
      fmt: v => '+' + Math.round((v - 1) * 100) + '% efficiency', blurb: 'Squeeze more out of every kilo.' },
    { id: 'autopilot', name: 'Flight Computer', values: [0, 1], costs: [5000],
      fmt: v => v ? 'Hold prograde / retrograde' : 'Manual only', blurb: 'R / F keys lock your heading.' }
  ];

  const KM = 1000;
  const MILESTONES = [
    { id: 'alt1k',  name: 'Off the pad',        desc: 'Reach 1 km',                 reward: 200,    check: s => s.maxAlt >= 1 * KM },
    { id: 'alt5k',  name: 'Bird strike',        desc: 'Reach 5 km',                 reward: 300,    check: s => s.maxAlt >= 5 * KM },
    { id: 'alt10k', name: 'Above the clouds',   desc: 'Reach 10 km',                reward: 600,    check: s => s.maxAlt >= 10 * KM },
    { id: 'alt25k', name: 'Thin air',           desc: 'Reach 25 km',                reward: 1000,   check: s => s.maxAlt >= 25 * KM },
    { id: 'alt45k', name: 'Edge of the sky',    desc: 'Reach 45 km',                reward: 1500,   check: s => s.maxAlt >= 45 * KM },
    { id: 'space',  name: 'Space!',             desc: 'Cross the 70 km line',       reward: 4000,   check: s => s.maxAlt >= 70 * KM },
    { id: 'alt150k',name: 'Deep black',         desc: 'Reach 150 km',               reward: 3000,   check: s => s.maxAlt >= 150 * KM },
    { id: 'return', name: 'Back in one piece',  desc: 'Land safely after visiting space', reward: 6000, check: s => s.reachedSpace && s.landedHome },
    { id: 'orbit',  name: 'Orbit',              desc: 'Periapsis above 70 km',      reward: 15000,  check: s => s.orbited },
    { id: 'high',   name: 'High orbit',         desc: 'Orbit with apoapsis over 1,000 km', reward: 8000, check: s => s.highOrbit },
    { id: 'flyby',  name: 'Lunar flyby',        desc: 'Pass within 1,000 km of Luna', reward: 15000, check: s => s.minMoonAlt <= 1000 * KM },
    { id: 'skim',   name: 'Skim the Moon',      desc: 'Pass within 50 km of Luna',  reward: 15000,  check: s => s.minMoonAlt <= 50 * KM },
    { id: 'lorbit', name: 'Lunar orbit',        desc: 'Get captured by Luna',       reward: 30000,  check: s => s.moonOrbited },
    { id: 'mland',  name: 'Moon landing',       desc: 'Touch down on Luna gently',  reward: 80000,  check: s => s.landedMoon },
    { id: 'mhome',  name: 'Home from the Moon', desc: 'Land on Terra after landing on Luna', reward: 120000, check: s => s.landedMoon && s.landedHome },
    { id: 'escape', name: 'Escape velocity',    desc: 'Break free of Terra',        reward: 25000,  check: s => s.escaped }
  ];

  const DEFAULT_DESIGN = { nose: 'none', fins: 'basic', chute: false, stages: [{ engine: 'popper', tanks: ['can', 'can'] }] };

  const api = { PARTS, UPGRADES, MILESTONES, DEFAULT_DESIGN };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  else Object.assign(root, api);
})(this);

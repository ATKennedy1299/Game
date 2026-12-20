// Tiny procedural audio: engine rumble and explosions from filtered noise.
(function (root) {
  'use strict';
  let ctx = null, engGain = null, engFilter = null, master = null, muted = false;

  function noiseBuffer(c, secs) {
    const b = c.createBuffer(1, c.sampleRate * secs, c.sampleRate), d = b.getChannelData(0);
    let last = 0;
    for (let i = 0; i < d.length; i++) { const w = Math.random() * 2 - 1; last = (last + 0.02 * w) / 1.02; d[i] = last * 3.5; }
    return b;
  }

  function init() {
    if (ctx) { if (ctx.state === 'suspended') ctx.resume().catch(() => {}); return; }
    try {
      ctx = new (window.AudioContext || window.webkitAudioContext)();
      master = ctx.createGain(); master.gain.value = muted ? 0 : 0.8; master.connect(ctx.destination);
      const src = ctx.createBufferSource(); src.buffer = noiseBuffer(ctx, 2); src.loop = true;
      engFilter = ctx.createBiquadFilter(); engFilter.type = 'lowpass'; engFilter.frequency.value = 400;
      engGain = ctx.createGain(); engGain.gain.value = 0;
      src.connect(engFilter); engFilter.connect(engGain); engGain.connect(master); src.start();
    } catch (e) { ctx = null; }
  }

  function engine(level, air) {
    if (!ctx) return;
    const t = ctx.currentTime;
    engGain.gain.setTargetAtTime(level * (0.25 + 0.75 * air) * 0.6, t, 0.08);
    engFilter.frequency.setTargetAtTime(250 + 900 * level * (0.3 + 0.7 * air), t, 0.1);
  }

  function boom(size) {
    if (!ctx) return;
    const t = ctx.currentTime, src = ctx.createBufferSource(), g = ctx.createGain(), f = ctx.createBiquadFilter();
    src.buffer = noiseBuffer(ctx, 2.5); f.type = 'lowpass'; f.frequency.value = 900;
    f.frequency.exponentialRampToValueAtTime(80, t + 2);
    g.gain.setValueAtTime(size || 1, t); g.gain.exponentialRampToValueAtTime(0.001, t + 2.3);
    src.connect(f); f.connect(g); g.connect(master); src.start(t); src.stop(t + 2.5);
  }

  function blip(freq) {
    if (!ctx) return;
    const t = ctx.currentTime, o = ctx.createOscillator(), g = ctx.createGain();
    o.type = 'triangle'; o.frequency.value = freq || 880;
    g.gain.setValueAtTime(0.15, t); g.gain.exponentialRampToValueAtTime(0.001, t + 0.35);
    o.connect(g); g.connect(master); o.start(t); o.stop(t + 0.4);
  }

  function setMuted(m) { muted = m; if (master) master.gain.value = m ? 0 : 0.8; }

  root.Sfx = { init, engine, boom, blip, setMuted };
})(this);

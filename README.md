# Apogee

A browser rocket game: build a rocket in the hangar, launch it, and see how far you can get.

Open `index.html` in a browser (or serve the folder, e.g. `python3 -m http.server`). No build step.

## Loop
1. **Build**: stack stages (engine + fuel tanks), pick a nose cone, fins and a parachute.
2. **Fly**: real-ish 2D orbital physics (gravity falls off with distance, air thins with altitude, drag, a
   dynamic-pressure limit that tears rockets apart, staging, a Moon on a moving orbit and a map view showing your predicted path).
3. **Earn**: every flight pays for altitude and speed. One-time milestones (space, orbit, lunar flyby, Moon landing,
   home from the Moon, escape) pay much more.
4. **Progress**: spend cash in R&D on engines, tanks, aero parts and upgrades (more stages, taller stacks, stronger
   frame, reaction wheels, lighter alloys, engine tuning, flight computer).

## Controls
A/D steer · W/S throttle · Z full · X cut · Space stage/ignite · P parachute · M map · `,` `.` time warp ·
R/F hold prograde/retrograde (needs the Flight Computer) · T release hold · +/- or mouse wheel zoom · Esc pause.
On touch screens, use the on-screen buttons; pinch to zoom.

## Code
- `js/parts.js`: part catalogue, upgrades, milestones
- `js/sim.js`: flight physics (runs in Node too, handy for balancing)
- `js/render.js`: canvas drawing
- `js/game.js`: hangar, R&D, records, flight loop, HUD
- `js/audio.js`: procedural engine and explosion sounds

Progress is saved in the browser's localStorage.

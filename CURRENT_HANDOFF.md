# MCA Towns — current handoff

Branch dev only; keep main unchanged. Fabric 1.20.1 / Java 17 compile, Java 21 reduced production fixture. Founding retains one Numismatics Crown and ten scraps.

## Verified checkpoint
- 562027d: Linux 46210833186 and DevHub 46210833187 passed all 21 world tests, split-level one/three stair steps and open stair rejection, connected owner/visitor and remote restart. Prior 18 tests verified ladder-connected floors, disconnected stacked rooms and actual vertical bounds. Rect/L/U/furnished connected rooms, overhangs, footprint persistence and farm recovery verified.
- Compact footprint 16386 -> 6155 bytes (62.4% reduction at 2048 cells), actual compact negotiation/cache parity. 1024-town scheduler peak 52; single-town cycle 0.3833–1.3551 ms after initial 10.5135 ms. Trade index ~6.6x on sparse 1024-town test. Not full-pack TPS/FPS.
- 13 crops/6 soils, weeds excluded; Crown founding, ownership, duplicate prevention, remote restart and no force-load verified. MCA bell candidate bound mca_0; native house lookup not-detected/mature village unproved. External Create GameTests unresolved; split fixture verified.
- Read shared DEVHUB_RUNNER_STANDARD.md and Cozy handoff (installed Unloaded Activity 0.6.3); original pack untouched.

## Active batch
- Include actual installed Unloaded Activity in both runtime closures; fail discovery if absent. Production test calls real TimeMachine on loaded fixture chunk, requires Towns callback exactly once and bounded environmental attempts, stops on IW reflection failure. Test-only counters/log, no additional catch-up timer. Actual natural unload/reload and coexistence with Cozy still unverified.
- Staffed farm weed maintenance samples exact saved soil tiles and their crop positions; UA suppression checks exact 3D soil positions, not bounding box. Legacy saves retain bounded fallback until inspection. Clear deleted town cache immediately. New world regressions for actual UA hook and irregular/stepped farm footprint. 23 required tests; pending verification.
- Outstanding: native MCA house recognition/mature village, actual unload/reload and Cozy interaction, curved stairs/slabs/mezzanine layouts, full ADADV integration and representative performance.

## Stages
1. Essential regression infrastructure, real MCA/player founding, authority and gameplay.
2. Farm and building detection/map correctness and existing systems verification.
3. Profile town ticks, scans, saved state, network and unloaded activity.
4. UI consolidation, military/bandits, trade, specialists per docs/IMPLEMENTATION_PLAN.md.
5. Disposable ADADV-2.0 integration (exclude AutoModpack itself).
Queued runs are progress, not verified completion.

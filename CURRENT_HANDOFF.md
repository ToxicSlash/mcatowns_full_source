# MCA Towns — current handoff

Branch dev only; keep main unchanged. Fabric 1.20.1 / Java 17 compile, Java 21 reduced production fixture. Founding retains one Numismatics Crown and ten scraps.

## Verified checkpoint
- 6d9a1ea: Linux 46139820478 and DevHub 46139820487 both passed. 15 production world tests; 1024-town schedule peak 52, exact once-only coverage. Actual single-town profile first cycle 10.5135 ms, subsequent 0.3833–1.3551 ms total per cycle. Owner/visitor gameplay, duplicate residence and remote restart passed. Not full pack or multi-town MSPT measurement.
- de23adc: 1024-town trade index 61.0236 ms reference vs 9.2939 ms indexed build+query (~6.6x), same results. Change-only setters and world-specific caches verified. 13 crop/6 soil types, weeds excluded, rect/L/U and furnished connected rooms, overhangs, footprint persistence, anchor recovery, native MCA bell candidate bound mca_0. Native house lookup not-detected/mature village unproved. External Create GameTests remain unresolved; split fixture verified.
- Shared DEVHUB_RUNNER_STANDARD.md read; original pack untouched.

## Active batch
- New negotiated compact blueprint channel; legacy packet format preserved as fallback in both directions. Bounded exact 3D footprint codec uses signed relative bytes, shorts or absolute position fallback. Preserve coordinate order, geometry and hit selection. Actual client must negotiate compact channel; logs packet size under test profiling. Client caches projected cells and boundary edges by immutable entry identity, clears per new view, bounded 256 entries; no per-frame reconstruction. New 2048-cell production regression verifies size reduction, exact parity, empty/wide/extreme coords, cached boundary/hit and invalid count rejection. 16 required world tests. Pending verification, no FPS or whole-packet improvement claimed yet.
- Outstanding: native MCA house recognition, multi-level/stepped outlines, representative full-pack profiling and integration, actual Unloaded Activity integration verification. Core Stage 1/2 verified except native/vertical gaps.

## Stages
1. Essential regression infrastructure, real MCA/player founding, authority and gameplay.
2. Farm and building detection/map correctness and existing systems verification.
3. Profile town ticks, scans, saved state, network and unloaded activity.
4. UI consolidation, military/bandits, trade, specialists per docs/IMPLEMENTATION_PLAN.md.
5. Disposable ADADV-2.0 integration (exclude AutoModpack itself).
Queued runs are progress, not verified completion.

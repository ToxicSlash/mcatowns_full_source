# MCA Towns — current handoff

Branch dev only; keep main unchanged. Fabric 1.20.1 / Java 17 compile, Java 21 reduced production fixture. Founding retains one Numismatics Crown and ten scraps.

## Verified checkpoint
- 2f1eef5: Linux 46200059744 and DevHub 46200059718 passed all 18 world tests and connected owner/visitor, compact maps, remote restart. Ladder-connected floors produce identical 3D geometry from either floor; stacked disconnected rooms distinct, overhang excluded, bounds and duplicate overlap verified.
- 6b2ee20: 16 tests passed, compact footprint 16386 -> 6155 bytes (62.4% reduction at 2048 cells), exact roundtrip, actual negotiation/cache geometry parity. Client FPS not benchmarked. 6d9a1ea: 1024-town schedule peak 52, actual single-town profile first cycle 10.5135 ms, subsequent 0.3833–1.3551 ms total per cycle. Trade index ~6.6x on sparse 1024-town stress test; not full-pack TPS. 67 change-only setters/world-specific caches verified.
- 13 crops/6 soil types, weeds excluded; rect/L/U/furnished connected rooms, overhangs, footprint persistence, farm anchor recovery, remote restart/no force-load, Crown founding and multiplayer ownership verified. MCA bell candidate bound mca_0; native house lookup not-detected/mature village unproved. External Create GameTests unresolved; split fixture verified.
- Shared DEVHUB_RUNNER_STANDARD.md read; original pack untouched.

## Active batch
- Add bounded stair-aware fallback for continuous straight bottom-half stairs, supported floor cells and head clearance, with closed two-block wall boundary. Track actual foot positions at each elevation and reject open exterior. Existing horizontal/ladder tracing preserved. Add real split-level, three-step and open-stair regressions; exact 3D footprint from both landings, bounds, projected perimeter and duplicate detection. 21 tests required. Pending verification. Does not yet support all curved stair/slab/mezzanine layouts; do not claim complete.
- Outstanding: native MCA house recognition, mature village, actual Unloaded Activity integration verification, representative full-pack profiling and integration, remaining complex vertical geometries.

## Stages
1. Essential regression infrastructure, real MCA/player founding, authority and gameplay.
2. Farm and building detection/map correctness and existing systems verification.
3. Profile town ticks, scans, saved state, network and unloaded activity.
4. UI consolidation, military/bandits, trade, specialists per docs/IMPLEMENTATION_PLAN.md.
5. Disposable ADADV-2.0 integration (exclude AutoModpack itself).
Queued runs are progress, not verified completion.

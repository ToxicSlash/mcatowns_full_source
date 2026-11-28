# MCA Towns — current handoff

Branch dev only; keep main unchanged. Fabric 1.20.1 / Java 17 compile, Java 21 reduced production fixture. Founding retains one Numismatics Crown and ten scraps.

## Verified checkpoint
- 6b2ee20: Linux 46197755721 and DevHub 46197755714 passed all 16 world tests, actual compact channel negotiation, owner/visitor maps and restart. 2048-cell geometry payload 16386 -> 6155 bytes (62.4% reduction), exact roundtrip and cache geometry parity. Client FPS not benchmarked.
- 6d9a1ea: 15 world tests, 1024-town schedule peak 52, actual single-town profile first cycle 10.5135 ms and subsequent 0.3833–1.3551 ms total per cycle. de23adc: 1024-town trade index 61.0236 -> 9.2939 ms, same results. 67 change-only setters and world-specific caches verified. Not full-pack MSPT.
- 13 crops/6 soil types, weeds excluded; rect/L/U/furnished connected rooms, overhangs, footprint persistence, farm anchor recovery, remote restart/no force-load, Crown founding and multiplayer ownership all verified. MCA bell candidate bound mca_0; native house lookup not-detected/mature village unproved. External Create GameTests remain unresolved; split fixture verified.
- Shared DEVHUB_RUNNER_STANDARD.md read; original pack untouched.

## Active batch
- Conservative multi-floor detection joins independently enclosed horizontal floor plans via continuous vanilla ladder shafts and real adjacent supported landings; limit vertical extent/attempts/cells, preserve actual 3D cells and use min/max Y in bounds. Upper and lower registration share the same footprint, stacked rooms without a ladder remain distinct. Two real world regressions for differently sized floors, roof overhangs, vertical bounds and duplicate overlap from each level. 18 required tests; pending verification. Ordinary stairs, slab steps and other connectors are not yet supported.
- Outstanding: stair/stepped outlines, native MCA house recognition, mature village, actual Unloaded Activity integration verification, representative full-pack profiling and integration.

## Stages
1. Essential regression infrastructure, real MCA/player founding, authority and gameplay.
2. Farm and building detection/map correctness and existing systems verification.
3. Profile town ticks, scans, saved state, network and unloaded activity.
4. UI consolidation, military/bandits, trade, specialists per docs/IMPLEMENTATION_PLAN.md.
5. Disposable ADADV-2.0 integration (exclude AutoModpack itself).
Queued runs are progress, not verified completion.

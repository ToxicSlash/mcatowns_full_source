# MCA Towns — current handoff

Branch dev only; keep main unchanged. Fabric 1.20.1 / Java 17 compile, Java 21 reduced production fixture. Founding retains one Numismatics Crown and ten scraps. User requested completing all feasible standalone/reduced fixture work before full-pack testing; do not launch the full pack until ADADV Edits baseline is verified.

## Verified checkpoint
- bc2d846: Linux 46212255758 and DevHub 46212255771 passed all 23 production world tests; installed Unloaded Activity actual TimeMachine call produced exactly one callback/162 bounded attempts. Irregular 3D staffed farm membership, owner/visitor, restart and no forced load verified. Actual natural reload with Cozy remains unverified.
- 562027d: 21 tests verified straight/split-level stairs, open rejection, ladder-connected floors, disconnected stacked rooms, exact perimeter/bounds, duplicate rejection. Rect/L/U/furnished connected rooms, overhangs, persistent footprint and farm anchor recovery passed. Compact footprint 16386 -> 6155 bytes; sparse 1024-town trade index ~6.6x; scheduler peak 52; single-town steady cycle 0.3833–1.3551 ms. Not full-pack TPS/FPS.
- 13 crops/6 soils, weeds excluded; Crown founding, authority, MCA bell candidate binding mca_0 verified. Native house previously not-detected; mature village unverified. External Create GameTests unresolved; split fixture verified.
- Shared DEVHUB_RUNNER_STANDARD.md read; source pack untouched.

## Active batch
- MCA 1.20.1 upstream source confirms getBlocks stores only POIs, getBuildingAt uses containsPos(Vec3i), non-grouped native buildings expose real getPos0/getPos1 bounds and grouped types use proximity margins. Read-only local lookup now uses actual membership for enclosed native buildings, exact POI for grouped, no broad fallback/bootstrap or repeated per-block nearby scan. Source reference: Luke100000/minecraft-comes-alive branch 1.20.1; actual installed API still needs test verification.
- Local enclosure remains mandatory for residence, with bed inside connected actual footprint; native registration via verified interior seed, no repeated registration if already known. Reject stale native empty outline. Native mayor lookup fails closed on reflection errors when required; allow authorized native mayors to inspect/register (UI already advertised), not other player towns. Loaded/border guards in MCA crop/bell scan and addon enclosure checks. New 24th production test verifies bed separated by wall vs connected door; real client must now prove native house recognition from air, bounds and outside rejection. Pending tests.
- 533925d native MCA batch is in verification (Linux 46247804709 / DevHub 46247804661), not verified yet. Independent Stage 4 backend hardening queued after it: one reverse-indexed guard affiliation per UUID; deterministic duplicate NBT repair, guard death uses affiliation instead of nearest town, no unrelated player-town villager penalties, no home scan if unloaded. Actual installed Guard Villagers required in reduced fixture, production test spawns native guard and verifies nonstacking armour bonus/removal plus roster roundtrip. Bandit reservations cannot spawn twice or clear before spawning; camp completion only awards once for matching spawned camp; consume death tag once and do not recreate deleted-town activity. Regression checks member counts/persistence. Total 26 required tests. Pending verification. Physical encounters and escort mechanics are not implemented yet.
- Next: mature MCA village recognition fixture, natural UA chunk unload/reload, guard hiring/payment/restart and unloaded resident display, specialist integration, remaining vertical layouts, Stage 4 UI/bandits/trade/specialist work per implementation plan. Hold full pack testing until ADADV Edits stable. Do not invent unapproved balance formulas. Full-pack tests deferred explicitly.

## Stages
1. Essential regression infrastructure, real MCA/player founding, authority and gameplay.
2. Farm and building detection/map correctness and existing systems verification.
3. Profile town ticks, scans, saved state, network and unloaded activity.
4. UI consolidation, military/bandits, trade, specialists per docs/IMPLEMENTATION_PLAN.md.
5. Disposable ADADV-2.0 integration after ADADV Edits baseline verified.
Queued runs are progress, not verified completion.

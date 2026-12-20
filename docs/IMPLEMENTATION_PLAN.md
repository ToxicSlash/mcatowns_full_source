# MCA Towns Implementation Plan

This document tracks the currently approved direction for MCA Towns and separates implemented behaviour from planned work. It is intentionally conservative: unresolved balance/formula questions remain TODO rather than being guessed in code.

## Core Principle

MCA Towns is a lightweight settlement-management layer for the larger modpack. It should enrich building, exploration, combat, farming, trading and villager interaction without becoming a spreadsheet-heavy city builder or requiring constant babysitting.

Implementation should remain server-authoritative, event-driven or periodic where possible, avoid forced chunk loading and large repeated world scans, keep network payloads bounded, and preserve save compatibility.

## Current Alignment

### Existing foundations to keep

- Prosperity, Prosperity Base, Town Tokens, ranks and rank checklists.
- Registered building footprints, tiers, Output, workers and infrastructure.
- Building Output derived from staffing, tier, furniture and nearby synergies.
- One active Town Request at a time.
- Residents and Specialists views in the town UI.
- Direct specialist interaction as the entry point for specialist services/research.
- Trading-post town discovery/link checks.
- Guard Villagers optional integration and periodic guard stat updates.
- Dedicated-server, headless-client and unit-test CI checks.

### Existing behaviour to revise

- The old global 30-hostile-kill "bounty" counter is not a bounty system and should be retired from player-facing gameplay. Bounties should come only from a Bountiful Bounty Board.
- Town-related bounty generation should later use an Architect-provided Bounty Decree or equivalent Bountiful integration. Exact decree behaviour remains TODO.
- The current random Merchant/Supply/Military/Immigrant `TownCaravanSystem` is conceptually a Wandering Caravan system, not simulated town-to-town trade.
- Architect-only research code should become a generic specialist service/research framework before new specialist trees are added.
- Town management currently has overlapping old/new screens. The Blueprint town screen should become the canonical compact town-management UI.

## Delivery milestones and feature history

The active handoff is [CURRENT_HANDOFF.md](../CURRENT_HANDOFF.md). Use the [shared development/runner standard](https://github.com/ToxicSlash/adadv-cozy-addons/blob/main/docs/DEVHUB_RUNNER_STANDARD.md) and [performance standard](https://github.com/ToxicSlash/adadv-cozy-addons/blob/main/docs/ADADV_PERFORMANCE_STANDARD.md). Retain case-level evidence; a fresh commit does not invalidate unchanged tests.

| Milestone (ordered) | State and remaining gap |
| --- | --- |
| 1 — Founding and earned Hamlet | Accepted reduced foundation: real founding, buildings, residence, earned rank, civic requests and connected UI. [Connected regression](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/48477879028) and [earlier detailed handoff](https://github.com/ToxicSlash/mcatowns_full_source/blob/14d4360920d0c06b80653d64d8b07b84f41c5a76/CURRENT_HANDOFF.md). |
| 2 — Basic civilian services | Retain working food and worker services and existing farm integration. Reduced repair, scholar study, farm registration, guard, Bountiful and UA/Cozy evidence remains valid where the provider paths match. |
| 3 — Basic specialist release | Activate the pinned native catalogue and prove a normal player can invite, recruit, employ and use a specialist after resource reload. Only vanilla villagers that spawned as adults outside villages, including qualifying prison spawns, are eligible. Keep same-dimension admission, owner protections and durable state. Reuse accepted travel, registration, claims, expiry and restart where they cover the same path. See [lifecycle record](VILLAGER_SOCIAL_ROADMAP.md). |
| 4 — Optimisation and pre-pack | Profile busy Hamlet ticks and player-visible UI on a matched pinned fixture. Prefer bounded loaded-only scans, change-driven cached building state, validated reload indexes, scoped sync, and on-demand client assets where safe. Keep recruitment work and any existing tickets bounded. Qualify actual MCA and Cozy/UA ownership on the authorised disposable pack after the shared release gates. |
| 4B — Optional gameplay polish | Interruptible independent patches; never gates installed-pack qualification. See below. |
| 5 — Post-release depth | Specialist presentation, expanded social and research content, military/provisions, festivals, advanced trade and higher ranks. Existing implemented features retain their save and gameplay contracts. |

### Stage 4B — Interruptible gameplay polish (approved)

Optional independent patches while the shared pack gate is blocked; not a prerequisite for pack qualification. These are investigation targets, not confirmed defects.

| Patch | Scope |
| --- | --- |
| 4B.1 | Blueprint UI spacing, navigation, tooltips and consistency. |
| 4B.2 | Building detection accuracy and actionable unmet-requirement feedback. |
| 4B.3 | Resident home/workplace assignment, statuses and unavailable-worker feedback. |
| 4B.4 | Existing specialist dialogue, recruitment feedback and service presentation. |
| 4B.5 | Camp-to-Hamlet objectives, pacing and reward clarity; defer balance changes requiring pack evidence or approval. |
| 4B.6 | Existing civic request variety and relevance to actual town needs; preserve request authority and consequences. |
| 4B.7 | Farmer behaviour, weed maintenance and staffing feedback; preserve Cozy/UA ownership. |
| 4B.8 | Food, Output, consumption and building bonus explanations. |
| 4B.9 | Missing NPCs, invalid buildings and interrupted transaction recovery; preserve payment and save safety. |
| 4B.10 | Larger/multiple-town profiling only if useful; optimise measured bottlenecks, not speculative scans. |

**Execution contract:** Check the shared gate before selecting each patch and at every coherent checkpoint. If ready, stop optional polish immediately at a safe boundary and prioritise the installed-pack checklist; do not wait for Stage 4B completion. Keep each patch independently reviewable, revertible and compatible with the accepted save/gameplay contracts. Preserve the frozen reduced candidate as fallback; unfinished or unverified work must not enter the pack candidate. Record exact commit, focused verification, pending work and resume point in the handoff. Batch related edits within each patch; reuse accepted evidence and avoid redundant builds. Select only verified completed patches for the pack candidate, recording its exact identity and affected regression coverage. If a patch is interrupted, park it separately rather than blocking qualification. No Stage 5 expansion, new economy formulas, live instance edits or speculative performance redesign. Final balance and provider-dependent refinement await pack evidence.

### Specialist origin, assignment and claimant (Stage 3, Batch A)

- **Owner:** `SpecialistOrigin`, `SpecialistCandidate`, `QuestIntegration`, MCA conversion/structure-spawn and Mebahel assignment/claim mixins; `dev`. [Approved introduction contract](SPECIALIST_INTRODUCTIONS.md). Only original adult vanilla villagers from outside village generation qualify; exclude bred/juvenile/unknown sources forever. Non-village structures need no rescue mechanic. Native MCA entities without qualifying source remain excluded; no separate family-birth integration. No change to MCA conversion/spawn settings.
- **Implemented and accepted:** at [29b1458](https://github.com/ToxicSlash/mcatowns_full_source/commit/29b1458279acebb336b018a591cb09a4686365c7), [DevHub](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/48477879028) confirmed three native claims (one per role), supply consumption/replay protection, original provenance, negative roll and four negative origin controls including converted juvenile, and a real server restart of the three claimed NPCs and one vanilla child. Nine definitions parsed, native random pool isolated. Default reduced MCA settings only; actual pack conversion/spawn rates remain to inspect read-only.
- **Generated origin:** [125a1e6](https://github.com/ToxicSlash/mcatowns_full_source/commit/125a1e609b5997206d32a034fac92abc3e112f2f) [Linux pass](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/48480900979); [DevHub](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/48480901095) visual passed, background generated snowy village contained eight adult MCA villagers, all excluded. Igloo test exhausted six searches with zero samples. Reject interpreting that as a production failure or success. Correct fixture: skip top-only igloos, query full height inside structure footprint (terrain placement may shift nominal Y), report piece count and bounds, retain bounded search/tickets. New verification pending.
- **Accepted generated origin:** `602883e` [DevHub](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/48485487753) and [Linux](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/48485487849) passed. Eight generated village exclusions and one real adult igloo prisoner with WILD source and eligible deterministic roll; provider absent created no candidate. Sampling repair resolved the fixture failure without production changes.
- **Remaining:** actual shared-mode two-player quest claim is a targeted multiplayer authority risk, to batch with recruitment. No unconverted vanilla quest support asserted. Installed-config and full-pack verification deferred. Avoid repeating accepted origin checks manually.

### Specialist invitation, relocation and registration (Stage 3, Batch B)

- **Owner:** `SpecialistInvitations` dimension-local persistent queue, `SpecialistInvitationService` claim admission; `dev`. New invitation state records exact candidate UUID, claimant, owner town, fixed choice and recruitment position. No bed/rank/workplace, payment or population change before employment; provisional four pending per town, independent of rank. Same-dimension admission slice; relocation, cross-dimension recovery, cancellation/town deletion, trading block, registration and expiry remain unimplemented. Not exposed to live packets/UI or catalogue activation.
- **Invitation accepted:** `3a24ded` [Linux](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/48488096749) and [DevHub](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/48488096772) passed; actual claimed architect invited before any buildings, visitor/replay denied, queue persisted through real restart. Shared-mode claim remains separate.
- **Loaded transport foundation (hosted build accepted):** `SpecialistTravelPolicy`, `SpecialistInvitations`, `SpecialistRelocationService`. Exact 50-block owner departure, persistent transfer intent, same live entity/UUID only, bounded loaded safe landing, confirmation before single arrival clock, 72,000 elapsed ticks and expired tombstone. Old invitation NBT migrates to INVITED, with fallback position. Pure Java policy passed 16 local Java 17-targeted assertions; [Hosted CI 48673281802](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/48673281802) at `60f81ea` passed compile, unit and isolated world checks for lifecycle transitions, replay, NBT migration and timing. Runtime adapter not yet connected; see next entry.
- **Readiness and cleanup (hosted checks accepted):** `SpecialistLifecycle` dormant scheduler processes at most 16 saved invitations/world/second, updates last observed source on unload, uses no synchronous chunk requests, two temporary leases server-wide with 100-tick limit, one attempt per owner session; tickets can asynchronously generate neighboring terrain through vanilla. Release on timeout, arrival, dimension change, disconnect or world unload. Cancel if town/owner no longer valid, employed resident wins over stale queue, expired exact receipt NPC removed only when loaded and not any town resident. Expired tombstones retained for partial-save safety; see recovery work below. [Hosted CI 48682882252](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/48682882252) at `d920ef8` passed build, unit and isolated world tests. Actual lease/expiry behavior still unverified; DevHub offline, no manual dispatch.
- **Registration transaction (hosted checks accepted):** `SpecialistRegistrationService` and `TownSavedData.registerArrivedSpecialist`. Only actual claimant's arrived, unexpired, live NPC in same dimension can register, within normal interaction range. Validate rank/role/population cap, loaded usable matching workplace with free worker slot, registered residence and exact free native bed; check existing configured specialist fee at registration only (no added friendship requirement). Native home reservation precedes town membership and staffing; failed reservation produces no town mutation or charge. Town record writes role, resident, home and worker together; reject replay/occupied bed/role. Pending queue remains until scheduler sees committed resident. [Hosted CI 48691494880](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/48691494880) at `df7cdaf` passed focused NBT and atomicity coverage, compile and isolated world checks. Cross-file crash reconciliation and actual installed provider registration remain pending.
- **UI and trade authority staged:** `SpecialistLifecycleActivation` enables the scheduler and candidate UI only with the isolated JVM test property `town.test.specialistLifecycle=true`; default production remains inactive and live quest catalogue still inactive. Extend villager view append-only with owner-visible phase, registration requirement and bounded time-left snapshot. Dedicated explicit invite/register packet (no replay-to-registration), existing ordinary recruitment untouched. Redirect server interaction, block new merchant customer assignment, cancel stale merchant slot clicks before mutation and reject stale pinned-provider dialogue dispatch (all actions for pending/employed NPCs, preserving ordinary/wild NPCs). Legacy specialist recognition uses existing town membership only on requests. Hosted compilation accepted in the subsequent 98a74a0 batch; real MCA/Mebahel mixin application, native trade routing, client UI, crash recovery and complete journey remain pending. No release declaration or manual DevHub dispatch.
- **Recovery safeguards staged:** expired records removed from active round-robin and per-town capacity index, durable tombstones retained for independent entity/queue saves. Matching expired NPCs queued on entity load, discarded after tick only if no town membership; unload clears queued cleanup and no forced expiry loads. Native bed adoption restricted to exact existing HOME memory, MCA residency and occupied HOME POI, avoiding a second ticket or releasing its own ticket; ordinary recruitment unchanged. Added NBT/capacity/index tests. [Hosted CI 48692865550](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/48692865550) at `98a74a0` passed. Tombstone storage grows with historical expiry, and cross-file arrival/registration/fee crash consistency still requires targeted design and runtime proof. No live activation.
- **Partial-save recovery staged:** `SpecialistArrival` entity NBT receipt paired with queue's exact owner, quest, departure and landing; if entity save is newer, recover original arrival timestamp (never extend it); if queue is newer, restore only at exact landing or original source chunk with safe loaded landing. Unknown positions/absent queue fail closed; no recreated entity. Registration requires matching arrival witness and retains COMMITTED terminal record, which does not consume scheduler capacity or expire. If queue saved but town record lost, deny repeat employment/fee instead of silently recreating benefits. Cross-file fee/player inventory and town-data consistency cannot be guaranteed atomic; orphaned committed record requires repair. Retained historical records grow with specialist count. Unit coverage added for NBT, timestamp ordering, stale handles, destination mismatch and terminal reopens. [Hosted CI 48694700489](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/48694700489) and [DevHub 48694700455](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/48694700455) at `dad27cf` passed baseline; lifecycle activation was off. No production activation.
- **Connected journey staged:** existing visual suite enables isolated lifecycle property on connected server and restart only. Reuse actual native architect/blacksmith claims; exact 49/50 relocation and replay, free invitation, no pre-arrival employment, missing workplace and fee denial, registered real bed and worker slot, exact payment, native customer and stale provider Trade denial, visitor claim denial, actual pending and employed UUID/receipt/home restart. Smith workplace and supply metadata seeded for focused registration, existing earned Hamlet and residence retained. New proof markers mandatory. The visual test is not proof of shared-mode claim or unloaded readiness/expiry cleanup, which remain targeted risks. [Linux 49438605334](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49438605334) and background passed at `67f23f7`. [Visual 49438605341](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49438605341) emitted `TOWN_SPECIALIST_TRAVEL_49_50_OK`, `TOWN_SPECIALIST_REGISTER_AND_TRADE_OK`, `TOWN_SPECIALIST_INVITATION_VISITOR_OK`: loaded travel, native registration/fee/duplicate rejection and stale trade witnessed. Later visitor map timed out because its old exact-three count did not include two retained smith buildings. Fix test-only: server writes expected final building IDs; visitor compares exact IDs and no management permissions, with bounded mismatch diagnostic. [DevHub 49441230540](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49441230540) at `33faa50` passed all jobs; visual markers `TOWN_CONNECTED_VISITOR_MAP_OK`, `TOWN_SPECIALIST_REGISTERED_RESTART_OK` and `TOWN_SPECIALIST_INVITATION_RESTART_OK` confirm pending and employed original entities, native bed, worker and deadline persisted. Reuse accepted evidence.
- **Remaining scheduler witness staged:** actual native scholar is invited, fixture moves original NPC to a remote prepared chunk while owner remains within 50 blocks. Remove temporary fixture force-load; require actual source entity and chunk unload, then owner departs and normal bounded scheduler must load and relocate the exact UUID. Reuse existing restart fixture, then advance elapsed game clock only in disposable JVM to the two pending deadlines and observe real expiry cleanup preserving employed smith and born child. Mandatory markers for unload, arrival, expiry. [DevHub 49458538943](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49458538943) and [Linux 49458538956](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49458538956) at `5bf9d9a` passed; actual `TOWN_SPECIALIST_SOURCE_UNLOADED_OK`, `TOWN_SPECIALIST_UNLOADED_TRAVEL_OK`, `TOWN_SPECIALIST_EXPIRY_CLEANUP_OK` plus registration/restart markers accepted. Unloaded expiry cleanup on natural reload remains unverified.
- **Shared ownership witness staged:** inspected pinned provider JAR from runner artifact 16841781314, SHA-256 73613ca79e5790b844ca8b84bf152aeb87d2d9dd1ba5e8e71ee851313e3f849d. Actual `QuestConfig.shareQuestsBetweenPlayers` switches native QuestPlayer getters/acceptance to `QuestSharedState`. Existing scholar uses actual shared native delivery/claim, asserts owner reads claimed global progress; second real connected player must observe the same claimed progress, fail Towns entitlement, and retain supplies/first claimant after direct native claim replay (bypassing outer trade guard only in fixture to isolate native behavior). Restore provider config after each check. Require both markers; no fabricated shared progress, no live config changes. [DevHub 49649416362](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49649416362) and [Linux 49649416228](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49649416228) at `7e3938a` passed. Visual markers `TOWN_SPECIALIST_SHARED_OWNER_CLAIM_OK` and `TOWN_SPECIALIST_SHARED_VISITOR_DENIED_OK` confirm actual shared claim, second player same native progress, no inherited receipt/payment. Production remains inactive.
- **Cancellation and unloaded expiry staged:** terminal CANCELLED records retire active invitations on real villager death, entity dimension transition, owner town deletion/refoundation or invalid ownership. No NPC removal for cancellation, no new trade restriction for cancelled records; no re-invitation of the same receipt. Remove active capacity/tickets without recurring tombstone scans. Registry removal cancels synchronously before position-derived ID can be reused; unit coverage includes old states, NBT and unrelated town. Extend existing restart fixture to move one unregistered scholar into a remote disposable chunk, unload it, accelerate elapsed clock, require expiry without loading the chunk, then deliberately reload and observe exact entity cleanup. Existing active expiry and employed/unrelated protection preserved. Hosted/runtime pending; catalogue activation remains next.

- **Latest Stage 3 evidence.** On `8cf097c`, [hosted 49653245527](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49653245527) and [DevHub 49653245518](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49653245518) passed. Visual `TOWN_SPECIALIST_UNLOADED_EXPIRY_OK`, `TOWN_SPECIALIST_EXPIRED_RELOAD_OK` and `TOWN_SPECIALIST_EXPIRY_CLEANUP_OK` accepted. Cancellation state/NBT unit checks accepted; actual death/dimension/removal event cancellation not separately witnessed. No repeat required for unchanged logic.
- **Activation staged:** `QuestIntegration.registerCatalogue` registers existing bundled pack ALWAYS_ENABLED only for pinned provider; lifecycle default on even if provider absent (existing pending saves remain managed). Provider assignment remains fail-closed if any definition is missing. Connected fixture removes registry injection, explicitly reloads real resources, requires all nine native definitions and uses actual original claims. Smith journey now opens normal server-fed villager screen and clicks actual invite/register buttons over normal packets, then uses real repair service. Retain already accepted payment/role/visitor/restart evidence; require new markers. Test fixture seeds workplace metadata and moves player/NPC to isolate travel; UI entry opened by server fixture, not physical sneak interaction. No live pack changes. [Hosted 49681707101](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49681707101) and background passed at `00f5ea4`; [visual 49681706972](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49681706972) observed `TOWN_SPECIALIST_LIVE_CATALOGUE_OK count=9`, shared owner claim and actual architect travel, then failed on `NoSuchMethodError: VillagerTownScreen.children()` in isolated client fixture. Fix fixture-only: call vanilla Screen.children and Element.mouseClicked through their declared vanilla owners, matching the already working Blueprint click helper; avoid unmapped mod-subclass inherited call sites in the remapped probe. No production change or invalidation of accepted lifecycle results. Require real invite/register client clicks and newly employed smith service; then busy-Hamlet performance audit and reduced qualification. Full pack deferred until shared pack gate.

- **Real client registration accepted; repair fixture corrected:** [DevHub 49691398661](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49691398661) at `5666e37` background passed; visual emitted `TOWN_SPECIALIST_LIVE_CATALOGUE_OK count=9`, `TOWN_SPECIALIST_INVITE_UI_OK`, and `TOWN_SPECIALIST_REGISTER_UI_OK` (real packet clicks, exact owner, paid registration, native bed and workplace, committed receipt). Next assertion failed at repair quote, before repair execution: the fixture cleared inventory and consumed its entire employment fee, while the quote requires enough currency for eligibility. Existing standalone RepairFixture had already passed funded repair. In SmithRegistration, require priced but ineligible unfunded quote, supply exact quoted coins, requote and require eligible unchanged price before executing repair. No production changes. Pending runtime proof of newly employed smith paid service and subsequent connected checks; retain accepted case evidence.

- **Stage 3 accepted:** [hosted 49724901315](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49724901315) and [DevHub 49724901319](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49724901319) at `5a2224c` passed all jobs. Visual log emitted `TOWN_SPECIALIST_EMPLOYED_SERVICE_OK`, `TOWN_SPECIALIST_REGISTER_AND_TRADE_OK`, registered/invitation restart and unloaded expiry witnesses. Basic native employment release milestone accepted; physical sneak entry and installed-pack qualification remain separate.

### Essential optimisation (Stage 4, pre-pack)

- **Saturated Hamlet accepted:** [hosted 49783392333](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49783392333) and [DevHub 49783392506](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49783392506) at `8dbdc8d` passed. Actual founded Hamlet, 16 registered buildings (six extra farms), 12 resident IDs (10 extra AI-disabled MCA actors), 820 normal elapsed ticks. Four cycle totals 0.7534/1.4336/0.3989/0.5118 ms; peaks 0.6888/1.3644/0.3545/0.4655 ms. Owner compact Blueprint response 5,277 bytes, one client tick, 16/12 IDs and permissions; fixture cleanup witnessed. Synthetic building metadata and disabled NPC AI limit this to Towns processing, not full-pack MSPT. No material secondary scan/index redesign justified by this reduced workload. Farm regression remains accepted.

- **Direct NPC interaction witness staged:** extend the existing smith journey rather than adding a new runner: close prior screen, apply client sneak input, interact using the normal vanilla client entity interaction, open the server-fed offer and arrived views, click both buttons. After employment fund exact repair, reopen by ordinary non-sneak interaction (blocked native trade path), click the actual quoted repair button, verify repaired sword and exact charge server-side; retain visitor, restart and expiry evidence. Production untouched; test-only actor placement and workplace metadata retained. [Hosted 49906190235](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49906190235) and DevHub background passed at `8e87162`; [visual 49906190233](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49906190233) failed before sending any entity interaction: synthetic sneak key did not reach player. Correct fixture by injecting the input and entity sneak flag only during the synchronous vanilla client interaction; restore state afterward. Retain callback, normal entity packet and button/transaction assertions. No physical keyboard claim or production change. [Hosted 49977065814](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49977065814) and [DevHub 49977065812](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49977065812) passed at `f40f38d`. Actual vanilla interaction (sneak offer/arrived and ordinary employed), server UI invite/register, exact paid Repair button and restart/expiry witnessed. No physical keyboard claim. Shared installed pack remains gated.

- **Cross-dimension receipt hardening staged:** authority previously checked only the current dimension's queue: a moved villager without an arrival receipt could replay admission after origin cancellation. On actual admission, reject any existing record for exact villager UUID in another server world (including cancelled). On merchant access for a claimed candidate, also deny if a non-cancelled remote record exists; cancelled records still restore ordinary trading. At most one UUID map lookup per other dimension, on interaction only; no chunk load, periodic scan or schema change. Connected regression seeds only a remote record in the real Nether persistent store using the actual claimed architect; verify pending, cancelled and committed rejection, trade guard and cleanup before the real invitation. This is an authority test, not actual portal travel. [Hosted 49995964833](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49995964833) and [DevHub 49995964841](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49995964841) passed at `1ffab83`; `TOWN_SPECIALIST_DIMENSION_RECEIPT_OK`, real Repair UI, busy-Hamlet sync and registered restart witnesses accepted. Reduced candidate frozen at this exact gameplay commit. No further speculative optimisation or isolated regression reruns unless a concrete defect appears.

- **Farm revision accepted:** [hosted 49747999695](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49747999695) and [DevHub 49747999741](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49747999741) passed at 0698a50. Same 512-call unchanged totals 0.386/0.103/0.098 ms (0.38 µs mean vs 17.69 µs baseline, ~97.8% lower); changed 9.141/9.073/7.513 ms; 1,536 query totals 0.940/0.957/0.860 ms. Scope, cleanup, native UA and Cozy passed. Opportunistic matched-workload CI, not a reserved-host whole-server benchmark. Keep linear chunk lookup.
- **Saturated Hamlet live profiling staged:** BusyHamletProfileFixture temporarily fills the actual earned Hamlet to 16 registered buildings and 12 residents using synthetic building metadata and live additional MCA actors with AI disabled. Existing specialist remains employed. Observe 820 normal game ticks, require four cycle profile lines, compact packet, owner client exact building/resident IDs and cleanup. Discard only added fixtures. This isolates actual Towns bookkeeping and UI sync, not native AI, genuine building inspection or full pack FPS. No production changes. CI pending; use measured cycle/packet results to decide whether secondary optimisations are warranted.

- **Farm baseline accepted:** [hosted 49738842489](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49738842489) and [DevHub 49738842476](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49738842476) passed at `60b2419`. Three 512-call unchanged refresh totals 8.715/10.522/7.943 ms; changed 9.893/19.509/10.936 ms; 1,536 lookup totals 0.923/0.978/0.418 ms. Native UA callback and Cozy history, exact farm scope and cleanup passed. Prioritise removing unchanged rebuild allocations; defer spatial indexing (lookup cost <1 µs average at this load).
- **Revision-based farm cache staged:** runtime-only `TownSavedData.farmCacheRevision` covers farm registration, removal, status/worker/geometry changes, footprint writes, resident membership, specialist transaction and founded reset. `FarmWeedMaintenanceService` compares data identity and revision, preserves duplicate worker last-refresh precedence, clears stamps on removal/unload, retains exact scope and existing UA query. Output-only edits do not invalidate. Fixture adds output-only identity reuse, duplicate precedence and orphan worker re-admission checks after unchanged timing workload. No save schema or ownership changes. Compare same benchmark on matched runner; CI pending; no whole-server speedup asserted.

- **Farm baseline fixture staged:** `FarmCacheProfileFixture` in existing connected disposable probe: eight synthetic Hamlet records, 32 farms (24 staffed), 64 exact soil cells each, no terrain loads; warmed three trials of 512 unchanged refreshes, 1,536 chunk lookups (hits/misses) and 512 changed-status refreshes per trial. Separate measured costs, exact scope, understaffed/blocked/changed footprint, replacement saved-data instance, and town cleanup assertions. Existing native UA and Cozy history witnesses remain required. This is cache-only diagnostic timing, not live MSPT or a comparative speedup; compare the same fixture on a reserved matched host before choosing a cache/index change. Production unchanged; runtime pending.

- **Baseline scope:** `00f5ea4` [visual 49681706972](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49681706972) logged ordinary single-town cycle peaks of 0.34–0.49 ms after initial setup, one 11.93 ms setup peak, and compact Blueprint packets 3,086–3,745 bytes. These are opportunistic observations from a changing workload, not comparative measurements or busy-Hamlet qualification. Preserve existing sliced town cycles, daily snapshot reuse, rate-limited packets, conditional Blueprint detection, spatial trade links and furniture invalidation.
- **First candidate:** `FarmWeedMaintenanceService.refreshTown` unconditionally removes/rebuilds worker scopes and copies farm footprints each 200-tick town refresh, including unchanged/unloaded towns and physical Cozy ownership. `staffedFarmsForChunk` walks every known town/farm for each UA chunk catch-up. Profile these separately on representative staffed/un-staffed farms, unchanged cycles and real assignment/footprint changes. If material, publish immutable per-town farm snapshots only on relevant revision changes; index actual intersecting chunks with a bounded fallback for malformed/large legacy rectangles. Keep exact soil membership, ACTIVE/UNDERSTAFFED worker-scope semantics, UA ownership and no terrain loading. Invalidation audit: `TownSavedData` direct specialist transaction, resident add/remove, register/replace/unregister building, footprint writes, founded reset and NBT load. Cache identity must include actual saved-data instance; clear on removal/world unload and preserve deterministic worker scope precedence. Do not replace a cheap query with an unbounded index.
- **Secondary candidates:** `TownManager.getTickContexts` repeatedly linearly resolves MCA aliases via PlayerTownRegistry; `TownStatsRefresher` separately traverses loaded chunk block-entity positions for treasury and barracks. These occur only on periodic/day paths. Measure before changing; if meaningful use a cycle-local alias set and combined loaded-only count preserving exact distance and structure validation. Do not change scan radius, discovery timing or town authority. Specialist scheduler already has bounded active queue/tickets and terminal records excluded; measure idle overhead before any redesign.
- **Qualification:** use existing profile hooks `TOWN_TICK_PROFILE`, `TOWN_BLUEPRINT_PACKET` plus scoped farm/lookup counters, warmed fixed busy-Hamlet fixture on matched JARs, configs, seed and work count. Reserve host for before/after comparison. Require correct changed staffing, blocked/removed farms, exact UA/Cozy scope, cache clear/reopen and stable packet size. Record costs and any inconclusive result rather than claiming speedup from source inspection. Keep shared pack gate and visual-only acceptance separate; no duplicate manual jobs while required integration CI is active. Optional polish/higher ranks remain post-release.

## UI Direction

Canonical main navigation:

- Overview / Map
- Town
- Buildings
- Residents
- Requests / Events
- Trade
- Rules / Management

Do not add a central Research tab.

### Overview / Map

Keep the existing black map and registered building bounding boxes. Normal outlines are off-white and the selected building outline is brighter white. Clicking a building selects it. The right side shows a compact summary and an Info button that opens the Buildings page with that exact building selected.

### Town

Show rank, expanded core town stats, Prosperity and Prosperity Base, and the next-rank checklist. Keep hidden formulas hidden.

### Buildings

Use a scrollable building list. The selected building shows type/name, tier, state, Output, actual assigned worker names where practical, bonuses, infrastructure contribution/use, and upgrade information when upgrades are implemented.

The old standalone Catalog top-level page should eventually be folded into this area rather than remaining a competing main navigation page.

### Residents

Use Residents / Specialists sub-tabs.

Residents should eventually include permanent MCA villagers and Guard Villagers. Resident detail should support Name, Happiness, Occupation, Home, Workplace and current status (Working, On Patrol, Caravan Escort, Idle, etc.).

Specialist list should show Name, Tier, Occupation and assigned building. Major specialist interaction remains through the NPC itself.

### Requests / Events

This becomes the single lightweight town activity board. It should list:

- Town Requests
- Festivals
- Disaster / town problem events

Only one normal disaster/problem event should be active at a time. Bandit Activity / Bandit Pressure is exempt from that single-disaster rule and may occur independently.

Normal Town Requests are community needs/resolutions and should not strongly punish the player when ignored. Bounties are not shown here unless the Bountiful board itself exposes them; they remain Bounty Board tasks.

### Trade

Eventually show one active town-to-town trade at a time, nearby/discovered towns, travel progress/cooldown, route risk/success estimate, Trade Capacity and a Trade button. Do not expose hidden formulas.

## Bounties

Approved direction:

- Bounties come only from the Bountiful Bounty Board.
- They remain optional small-scale tasks.
- Ignoring a bounty has no town penalty.
- Town-themed bounties should later be enabled/generated through a town Bounty Decree or similar Architect progression item.
- Exact Bountiful decree hooks, bounty categories and completion-to-town rewards remain TODO.

The old MCA Towns `bountyKills` counter should only remain as legacy save data until it can be safely removed from the save schema.

## Town Requests

Town Requests represent community/town needs rather than personal errands.

Existing material-delivery requests are a valid simple foundation. Future request types may include civic upgrades, food/storage capacity, security infrastructure, shortages and recreation/community services.

Rewards should generally be larger than ordinary bounties and can include Prosperity and Town Tokens. Normal ignored requests should have little or no penalty. Urgent problems belong to Threat/Disaster events instead.

## Prosperity

Prosperity is current town wellbeing/momentum.

Prosperity Base is permanent civic resilience. Passive Prosperity decay cannot reduce Prosperity below the Base.

Future threat events may temporarily suppress the effective Base without permanently destroying the stored civic Base. Example: Base 40 with Bandit Activity -10 gives effective Base 30 while the event lasts.

Exact thresholds and any small happiness/trade/service/Output modifiers remain TODO.

## Town Threat / Disaster Events

Threat events are temporary town problems such as Bandit Activity, Monster Pressure, Food Shortage or Trade Disruption.

The Requests / Events tab is the player-facing home for these events plus festivals and normal requests.

Rules:

- only one normal disaster/problem event at a time;
- Bandit Activity can coexist independently;
- pressure should be gradual rather than large instant Prosperity losses;
- ignored threats may escalate into world gameplay rather than repeatedly applying numeric punishment.

Existing flavour/random events should be migrated toward this presentation model. Positive events/festivals can remain lightweight and do not need to become threats.

## Bandit Pressure and Persistent Sites

Planned, not yet fully implemented.

Each town may later have hidden Bandit Pressure influenced by nearby persistent bandit sites, unresolved activity, town wealth/development where appropriate, and Security infrastructure.

Player-facing risk should use labels such as Safe, Low Risk, Risky, Dangerous or an estimated success percentage rather than exposing the raw hidden value.

Persistent bandit sites should be latent saved locations with no immediate structure generation:

Dormant Candidate -> Active Saved Site -> Player Approaches -> Revalidate -> Generate If Valid -> Progress If Ignored -> Cleared -> Long Cooldown

Potential progression: Camp -> Outpost -> Tower -> Fortified Stronghold.

No force-loading or constant scans. Revalidate before generation to avoid overwriting player builds or towns.

### Scouting

Bandit sites should not be automatically revealed. Scouting can progress from vague direction to approximate area to exact location through military/adventure infrastructure.

A small camp-detection/scouting feature may be added before the full Adventurer's Guild. The full Guild remains a later system.

## Trade Systems

Keep three distinct systems.

### 1. Harbour Shipments

Player-directed export/request contracts. Future system; exact implementation remains TODO.

### 2. Town Caravans

Simulated town-to-town trade. One active trade at a time initially. Future state should be lightweight and saved rather than represented by always-physical NPCs.

### 3. Wandering Caravans

Revise the existing random caravan system into themed Wandering Trader-style encounters.

Approved direction:

- retain normal Wandering Trader-style interaction/functionality;
- caravan theme/type determines custom trade pool;
- physical caravan is temporary and should despawn after a few Minecraft days;
- it is separate from town-to-town trade simulation.

Exact themed trade pools remain TODO until item/economy balance is reviewed.

## Town Trade Resources and Capacity

Future Town Caravan exports should be generated from broad cached/simple town resource pools rather than scanning every building at trade time.

Candidate pools remain TODO pending final selection, e.g. Agriculture, Food/Livestock, Minerals, Manufactured Goods, Luxury Goods and Specialist Goods.

Trade Capacity will determine the number of export/reward rolls. Exact capacity values and formulas remain TODO.

Bandit Pressure should affect route reliability rather than permanently reducing infrastructure.

## Caravan Interruptions and Escorts

Future Town Caravan feature.

An uncommon failed/interrupted route may create a rescue event with chat notification and coordinates, a short rescue window, a temporary generic caravan encounter, escort guards and a small bandit fight. Success allows the trade to continue; ignored/failed interception loses the trade.

Up to two Guard Villagers may eventually be assigned as simple escorts. They cannot be double-assigned and are unavailable while escorting. A simple success bonus per guard is preferred.

Exact formulas, timers and interruption frequency remain TODO.

## Residents and Guards

Residents should eventually mean all permanent town-affiliated NPCs, including MCA villagers and Guard Villagers.

Guard Villagers are the standard guard NPC type, may live in residences, use the Barracks as their workplace, appear in Residents, and later support statuses such as On Patrol, Working, Caravan Escort and Idle.

Avoid complicated per-guard simulation or repeated entity scans. Keep saved assignment/status state lightweight and resolve live entity details only when needed.

## Specialists

Current concepts:

- Architect
- Blacksmith
- Jeweler
- Scholar

Approved planned additions:

- Carpenter
- Stonemason

Do not add future specialists without an approved role/building.

Duplicate specialist behaviour remains TODO; current duplicate prevention may remain until a replacement design is approved.

## Specialist Research / Services

No central Town Research tab.

Each specialist owns a direct interaction/service UI. The existing Architect research screen is the foundation but should be generalized before additional specialist trees are implemented.

Approved service direction: every specialist has Store + Speciality tabs. Carpenter and Stonemason are construction-resource specialists; Blacksmith retains repair, rarity reforge and gem socketing. See specialist stores specification below.

Exact costs/progression remain modular/TODO.

Scholar's core role is approved: research/knowledge unlocks further specialist progression and services. Exact artifacts, quests, thresholds and costs remain TODO; see approved cross-mod specification below.

## Adventurer's Guild

Later building/system for larger hunting/adventure contracts, bandit scouting and discovery/intelligence. It must remain distinct from normal Bounty Board tasks and should not become a second full quest framework.

A small bandit camp detection system may precede the full Guild.

## Barracks

Existing building/integration is a foundation. Future functions may include Guard Villager hiring/management, assignments, caravan escorts, loadouts and military upgrades.

Barracks food/morale buffs remain brainstorm-only TODO.

## Deferred / Explicit TODOs

- exact Prosperity thresholds/modifiers;
- exact effective Prosperity Base suppression values;
- exact Bandit Pressure formula;
- bandit site activation/progression timing;
- exact scouting progression/building requirements;
- exact Trade Capacity values;
- final trade resource pool categories;
- export/import loot tables;
- town caravan travel time;
- caravan success formula;
- escort success bonuses;
- interruption frequency and rescue timing;
- Town Request generation rules/content expansion;
- Bountiful Bounty Decree integration;
- Scholar research tree, quest and cost details;
- duplicate specialist rules;
- final Adventurer's Guild progression;
- final Barracks loadout/upgrade system;
- Barracks food/morale idea;
- Harbour/shipping details;
- Create: Numismatics currency replacement;
- final vanilla/MCA/specialist trade balance;
- exact Prosperity effects on happiness/trades/services/Output;
- military NPC hierarchy beyond standard Guard Villagers;
- exact Wandering Caravan themed trade pools.

## Approved cross-mod specialist progression — CMobs/SmitherZ
User confirms ordinary wild villager specialists recruited via introductory quests, not custom specialist entity types or an independent CMobs NPC system. Preserve MCA Towns as sole authority for town recruitment/employment, specialist levels, homes/workplaces, quests, research, payment and service UI. The old unemployed-villager registry and generic introduction quest are superseded for new specialist candidates by the Stage 3 origin and native quest contract above. Preserve existing employed specialists; the legacy direct specialist-hire path stays disabled. Successful native home assignment for the new lifecycle still needs verification. Do not assume vanilla-only villagers can use MCA quest/home APIs: confirm actual ordinary villager/MCA compatibility and provide suitable adapter if needed. General population MCA; no central Research tab, no duplicate specialist types by default.
- Architect: existing first-specialist building research/registration; unlock and upgrade individual specialist homes and workplaces, validate actual registered structures, usable accommodation and building tier. Do not silently conflate specialist level, home tier, workplace tier or town rank.
- Blacksmith: owns socket installation/extraction, additional socket unlocks, repairs/reforging; services use CMobs/embedded SmitherZ equipment logic. Most eligible weapons start 1–2, selected legendary 3, usual max 5 incl. Tinkers (hard progression), explicit legendary support exceptions max 6. Keep existing socket NBT/items; no free upgrades, no automatic rarity-based bypass.
- Jeweler: owns gem refinement/upgrading T1–5; preserve gem family and consume correct inputs atomically. No automatic tier upgrades via blacksmith or unrelated crafting bypass. Exact costs, quests, materials and provider compatibility TODO.
- Scholar: approved role is research/knowledge to enable upgrading specialists and unlocking further service techniques; specialist-specific quests plus research gate advancement. Scholar does not directly install sockets/refine gems; Architect handles required home/workplace upgrades. Permanent town knowledge/blueprint unlocks distinct from individual specialist level; Prosperity non-spendable eligibility, Town Tokens/currency/materials can be costs; exact progression thresholds/quests/prices not yet chosen.
- Direct NPC service GUI, simple enchantment-table-style list of available/locked services with input item(s), current/result preview, cost, required research/quest/specialist/building level, confirm; no new global Research tab. Reuse/generalize existing VillagerTownView / Architect research UI and existing server packet ownership, living adult proximity, workplace/role, cost validation. Ordinary villagers, not new entity types. Resident/specialist UI shows status but direct NPC interaction owns services.
- Integration boundary: Towns service checks authoritative ownership, role, level, home/workplace, quest/research unlocks and costs before calling optional CMobs/SmitherZ service adapter; CMobs validates item and capacity/tier and returns transaction result. No hard dependency either direction; hide unavailable services cleanly. Atomic input/payment/result, prevent stale packets, repeat purchases, dupes and remote/visitor exploits. Unit and reduced connected fixture coverage before full pack. Coordinate repos on dev only. Military still paused; no full pack until ADADV Edits ready.

## Approved specialist stores and speciality screens
Every recruited specialist should retain ordinary minor villager-style trading via a shared Store tab and a distinct Speciality tab for their role's services, upgrades or research. Direct NPC interaction remains the entry point, not a central town shop. User confirms Carpenter and Stonemason as planned specialists so developed towns can supply construction blocks for currency. Add them through existing candidate, introductory quest, recruitment, home/workplace and specialist progression framework when civilian specialist implementation reaches that stage; no new entity types.
- Role-specific stores use the town's configured currency and simple material offers, not powerful unique service rewards. Example inventories (not final prices or offer lists): Architect scaffolding/basic building supplies; Blacksmith common metals/tools; Jeweler basic crystals/quartz; Scholar paper/books/ink; Carpenter logs/planks/fences/doors and compatible wooden building blocks; Stonemason stone/bricks/decorative masonry. Advanced building materials and bulk quantities may unlock with specialist progression, research and workplace upgrades. Data-driven item/tag offers with optional-mod handling; do not assume every modded decorative block should be sold.
- Shared compact GUI with Store / Speciality tabs. Store shows item, quantity, currency price and available stock; Speciality retains enchantment-table-style service rows, requirements and item input/output previews. Carpenter/Stonemason speciality could provide advanced construction orders or expanded material catalogue; exact service content TBD. No mandatory separate speciality mechanic invented for a store-oriented role.
- Proposed lightweight economy: bounded stock and restocking based on elapsed time/recorded town state, rather than simulating individual trades or ticking all specialists. Buy-only baseline; avoid currency/item conversion exploits, infinite stock and bypasses of crafting/quest progression. Exact stock, restock cadence, prices, prosperity relationships, visitor access and any sell-back offers remain TBD. Reuse server-side role, town ownership/access, NPC proximity, workplace and payment validation; transaction revalidates current price/stock and inventory capacity atomically, no client-trusted costs. Save state, test stale/repeated purchase, visitor/remote access, insufficient funds, full inventory and restart.
- This is a design checkpoint, no gameplay changes. Continue existing civilian specialist implementation; military/full-pack gates unchanged.

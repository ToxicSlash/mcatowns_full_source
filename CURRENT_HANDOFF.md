# MCA Towns · dev · Stage 4 pre-pack

**Stage.** Reduced optimisation and direct gameplay input accepted. Finish cross-dimension receipt hardening; full pack gated.

**Accepted.** [0698a50](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49747999741): farm scope, native UA/Cozy, unchanged refresh 17.69 → 0.38 µs. [8dbdc8d](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49783392506): saturated Hamlet 16 buildings/12 residents, 820 normal ticks, peaks 1.3644 ms, 5,277 byte Blueprint in one client tick, cleanup. Synthetic metadata and AI-disabled extra actors: reduced Towns diagnosis only. [f40f38d](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49977065812) and [hosted](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49977065814) passed direct vanilla entity interaction, invite/register, actual paid Repair button, restart and expiry. Input state injected for unattended runner, not physical keyboard.

**Next and done when.** Cross-dimension UUID receipt authority staged: reject re-invitation if any other dimension owns a receipt, even cancelled; claimed non-cancelled remote records block native merchant interaction. Require `TOWN_SPECIALIST_DIMENSION_RECEIPT_OK` with real claimant and seeded remote queue, plus existing connected witnesses. No portal transfer assertion or schema change. Then freeze reduced candidate and qualify authorised disposable pack only after ADADV Edits progression/dependency gate clears. No live instance edits.

**Scope.** No duplicate manual jobs. Military/post-release depth deferred. [Goals](README.md) · [Milestones](docs/IMPLEMENTATION_PLAN.md#delivery-milestones-and-feature-history)

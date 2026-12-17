# MCA Towns · dev · reduced release frozen

**Stage.** Stages 1–3 and reduced Stage 4 accepted; installed-pack qualification blocked by shared ADADV Edits gate.

**Frozen gameplay candidate:** [1ffab834f59ee11db3bdd62f80abfad15c170b47](https://github.com/ToxicSlash/mcatowns_full_source/commit/1ffab834f59ee11db3bdd62f80abfad15c170b47). [Hosted](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49995964833) and [DevHub](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49995964841) passed all jobs; exact remote receipt replay, actual client invite/register/Repair, busy-Hamlet and restart witnesses. [0698a50](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49747999741): unchanged farm refresh 17.69 → 0.38 µs. [8dbdc8d](https://github.com/ToxicSlash/mcatowns_full_source/actions/runs/49783392506): 16 buildings/12 residents, four live profiles peak 1.3644 ms, 5,277 byte Blueprint in one client tick. Reduced Towns diagnostics, not full-pack MSPT.

**Next and done when.** Wait for shared progression and dependency gate. Then use [pack qualification checklist](docs/PACK_QUALIFICATION.md) on the authorised disposable copy, not live instance. No duplicate CI or speculative code changes while awaiting gate. Stage 5 content remains deferred unless the owner explicitly reprioritises it.

**Limitations.** Busy fixture includes synthetic metadata and AI-disabled extra actors; remote receipt test seeds another dimension's saved state rather than portal travel; ordinary restarts are not proof of atomic writes across independent save files. Preserve these distinctions.

[Goals](README.md) · [Milestones](docs/IMPLEMENTATION_PLAN.md#delivery-milestones-and-feature-history)

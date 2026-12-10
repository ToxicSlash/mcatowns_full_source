# Specialist introduction quests — content and integration contract

User revision 2026-12-09. Supersedes generic recruits selecting a role at town. This is the proposed content catalogue, not the provider's verified executable JSON. The exact installed `mebahelrpgrquest` 2.0.5-fabric-1.20.1 (SHA-256 73613ca79e5790b844ca8b84bf152aeb87d2d9dd1ba5e8e71ee851313e3f849d) must be inspected before activating definitions. Existing `data/mcatowns/quests/specialist_introductions.json` and adapter are legacy and unverified in a native quest runtime. Do not copy modern-version schemas blindly.

## Discovery, selection and quest content

One persistent eligibility roll (existing configurable 3%, provisional), then choose one release role and one matching quest uniformly within that role, independently of vanilla profession and trading. Only original vanilla villagers spawned as adults outside village generation are eligible. This includes vanilla villagers generated inside any non-village structure (e.g. an outpost, camp or prison); no rescue trigger or special prisoner category is required. Exclude village-origin villagers, juveniles at original spawn, vanilla bred villagers and unknown origin permanently. Native MCA-born villagers never originate from a vanilla source and need no birth-specific integration. Preserve candidate UUID, role, quest ID, source provenance and selection across MCA conversion and reload. Don't overwrite a player's existing active unrelated quest; audit provider native assignment order to reserve specialist quest before its normal random roll. Exclude these quest IDs from the global random quest pool. No dedicated spawned companion or special villager type.

All quests below start with the discovered villager and finish by returning to that same NPC. Dialogue and objectives are original, provisional; no need to generate another distant retired master NPC. Native provider must verify delivery/completion and consume intended supplies exactly once. No Town/Research Token reward or auto employment. Reward is an invitation eligibility flag only, with ordinary native quest XP if desired (not yet balanced). Keep item quantities configurable/data-driven. Never substitute a missing item or objective with free completion.

| Role | Quest ID (namespace mcatowns) | Title | Objective draft |
| --- | --- | --- | --- |
| Architect | specialist_architect_new_foundations | New Foundations | Deliver 12 oak planks, 8 stone bricks, 3 paper |
| Architect | specialist_architect_lost_plans | Lost Plans | Deliver 8 paper, 1 book, 1 ink sac |
| Architect | specialist_architect_shelter | A Roof for the Road | Deliver 12 spruce planks, 8 bread, 4 wool (use verified wool tag or white wool fallback defined in quest) |
| Blacksmith | specialist_blacksmith_last_contract | The Last Contract | Deliver 6 iron ingots, 8 coal, 6 bread |
| Blacksmith | specialist_blacksmith_cold_forge | A Cold Forge | Deliver 4 iron ingots, 1 furnace, 8 charcoal |
| Blacksmith | specialist_blacksmith_broken_tools | Tools of the Trade | Deliver 2 iron ingots, 1 iron pickaxe, 4 bread |
| Scholar | specialist_scholar_scattered_notes | Scattered Notes | Deliver 12 paper, 2 books, 2 ink sacs |
| Scholar | specialist_scholar_field_research | Field Research | Deliver 1 compass, 4 paper, 4 bread |
| Scholar | specialist_scholar_forgotten_history | Forgotten History | Deliver 1 ancient manuscript and 1 book (enable after exploration loot verified; until then use other scholar quests) |

### Dialogue drafts

**New Foundations:** "I used to draw plans for entire settlements. I'm looking for somewhere to start again, but I need a few samples and materials for my portfolio. Could you help?" / "These will do nicely. If you're building a town, I would be glad to help design it."

**Lost Plans:** "My old plans were ruined on the road. Before I look for new work, I'd like to redraw the best of them." / "I can finally put those designs to paper again. I'd be happy to bring my experience to your town."

**A Roof for the Road:** "I've spent too long travelling. I promised to finish one last shelter before I move on. Would you help me gather the materials?" / "That's the last of my work here. Perhaps your town could use an architect."

**The Last Contract:** "I was a master smith once. I retired to travel, but I still owe someone a final order and need provisions for the journey. Help me settle it, and I'd consider taking up the hammer in your town." / "At last, my obligations are settled. If you have room for a smith, I'll gladly work with you."

**A Cold Forge:** "My old forge was abandoned. I need enough material to get the equipment in working order before I can take another position." / "You've given me a fresh start. I can put these skills to good use in your town."

**Tools of the Trade:** "I've been travelling with worn-out tools. It's hard to look for work when I can't even keep my own equipment in order." / "I'm ready to travel again. Let me know if your town needs a blacksmith."

**Scattered Notes:** "I'm looking for a quiet place to work. My notes have become a mess on the road; I need some supplies to put them in order first." / "Finally, I can continue my studies. I'd gladly share what I've learned with your town."

**Field Research:** "I've been documenting the countryside, but I'm running short of supplies. One last survey, then I'd like to settle somewhere." / "That should finish my survey. Do you have somewhere I could continue my research?"

**Forgotten History:** "I've been searching for a manuscript that might explain some of these old discoveries. Bring me a real find and I'll see what I can make of it." / "There is so much more to learn. A library in your town would be a fine place to continue."

## Lifecycle and acceptance

- Wild candidate: native trading and interactions intact. Provider quest dialogue and exact objective completion. Quest availability cannot leak to ordinary villagers. Role and matching quest selected once, even if profession changes.
- Quest claimed: only the completing player can invite; server revalidates exact candidate UUID/quest/owner town. Invitation does not reserve employment slot/bed or count as town worker. Keep an independently bounded pending queue; no new benefits, no choosing role later.
- Invited: preserve actual NPC, no native trading from here on. Relocate after owner travels >=50 blocks from recruitment location. Use bounded ticket/readiness and persistence, including source unloaded/destination unloaded, no repeated teleports or duplicate entity serialization. Resolve dimension/death/disconnect/deletion safely.
- Arrived awaiting registration: show destined role, rank/slot, suitable specialist residence and workplace requirements; show remaining time. Owner can register when requirements satisfied, no additional quest. Deadline proposed at arrival + 72,000 elapsed server ticks (3 normal Minecraft days); sleep/time-of-day commands do not accelerate it. Saved deadline remains valid while unloaded/restart; no loading just to expire. If expired, remove pending state and safely despawn that specific unregistered NPC on load/when active; do not expire a hired or unrelated villager. Exact threshold tests, full registration at last valid tick, race with expiry, role/bed occupied, unauthorized player, restart, multiple recruits.
- Employed: fixed role, real bed and slot claimed atomically, existing Speciality/Store services; no normal trading, no waiting expiry. Preserve legacy hires.
- Test native provider actual quest load and assignment, wrong quest/wrong player and repeat claim, optional absence fail closed, actual delivery and native UI, duplicate assignment protection, village/birth exclusion and ordinary trade. Verify installed version and actual Mixin conversion ordering; current integration is not proof. No broader add-on port or new structure generation required.

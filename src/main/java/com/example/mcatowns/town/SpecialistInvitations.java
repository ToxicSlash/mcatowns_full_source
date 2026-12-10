package com.example.mcatowns.town;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Dimension-local authority for outstanding invitations. No resident membership,
 * home reservations, tick scans or entity copies. All mutations on server thread.
 * A separate arrival transaction will own relocation and the waiting deadline.
 */
public final class SpecialistInvitations extends PersistentState {
    // Provisional independent queue cap; not a rank, bed or employment limit.
    static final int MAX_PER_TOWN=4;
    private final Map<UUID,Invitation> pending=new HashMap<>();

    public record Invitation(UUID villager, UUID owner, String townId,
                             SpecialistIntroductionCatalog.Choice choice, BlockPos recruitmentPosition) {
        public Invitation {
            recruitmentPosition=recruitmentPosition.toImmutable();
        }
    }

    public static SpecialistInvitations get(ServerWorld world){
        return world.getPersistentStateManager().getOrCreate(SpecialistInvitations::fromNbt,
                SpecialistInvitations::new,"mcatowns_specialist_invitations");
    }

    public Invitation find(UUID villager){return pending.get(villager);}

    boolean canAdd(UUID villager,String townId){
        if(villager==null||townId==null||townId.isBlank()||pending.containsKey(villager))return false;
        return pending.values().stream().filter(entry->entry.townId().equals(townId)).limit(MAX_PER_TOWN).count()<MAX_PER_TOWN;
    }

    boolean add(Invitation invitation){
        if(invitation==null||invitation.owner()==null||invitation.choice()==null
                ||!SpecialistIntroductionCatalog.choices().contains(invitation.choice())
                ||!canAdd(invitation.villager(),invitation.townId()))return false;
        pending.put(invitation.villager(),invitation);
        markDirty();
        return true;
    }

    public static SpecialistInvitations fromNbt(NbtCompound nbt){
        var state=new SpecialistInvitations();
        var entries=nbt.getList("Invitations",NbtElement.COMPOUND_TYPE);
        for(int i=0;i<entries.size();i++){
            var tag=entries.getCompound(i);
            if(!tag.containsUuid("Villager")||!tag.containsUuid("Owner")
                    ||!tag.contains("RecruitmentPosition",NbtElement.LONG_TYPE))continue;
            String town=tag.getString("Town");
            if(town.isBlank())continue;
            var role=SpecialistType.fromId(tag.getString("Role"));
            String quest=tag.getString("Quest");
            var choice=SpecialistIntroductionCatalog.choices().stream()
                    .filter(c->c.role()==role&&c.questId().equals(quest)).findFirst().orElse(null);
            if(choice==null)continue;
            UUID id=tag.getUuid("Villager");
            // Keep saved invitations even if a future version lowers the cap.
            state.pending.putIfAbsent(id,new Invitation(id,tag.getUuid("Owner"),town,choice,
                    BlockPos.fromLong(tag.getLong("RecruitmentPosition"))));
        }
        return state;
    }

    @Override public NbtCompound writeNbt(NbtCompound nbt){
        var entries=new NbtList();
        for(var invitation:pending.values()){
            var tag=new NbtCompound();
            tag.putUuid("Villager",invitation.villager());
            tag.putUuid("Owner",invitation.owner());
            tag.putString("Town",invitation.townId());
            tag.putString("Role",invitation.choice().role().id());
            tag.putString("Quest",invitation.choice().questId());
            tag.putLong("RecruitmentPosition",invitation.recruitmentPosition().asLong());
            entries.add(tag);
        }
        nbt.put("Invitations",entries);
        return nbt;
    }
}

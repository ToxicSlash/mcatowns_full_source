package com.example.mcatowns.mixin.compat;

import com.example.mcatowns.integration.SpecialistQuestPool;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import java.util.List;

/** Exact 2.0.5 sole List.add in native ordinary candidate construction.
 * Explicit lookup remains intact; new resources remain inactive.
 */
@Pseudo
@Mixin(targets="net.mebahelrpgrquest.quest.QuestManager",remap=false)
abstract class MebahelQuestPoolMixin {
    @Redirect(method="getRandomQuest",at=@At(value="INVOKE",target="Ljava/util/List;add(Ljava/lang/Object;)Z"),
            require=0,remap=false)
    private boolean mcatowns$excludeIntroductions(List<Object> candidates,Object definition){
        return !SpecialistQuestPool.reserved(definition)&&candidates.add(definition);
    }
}

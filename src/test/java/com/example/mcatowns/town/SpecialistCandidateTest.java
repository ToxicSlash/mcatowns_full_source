package com.example.mcatowns.town;

import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class SpecialistCandidateTest {
    private final SpecialistOrigin.Evidence wild=new SpecialistOrigin.Evidence(SpecialistIntroductionCatalog.Origin.WILD,new UUID(1,2),"");
    @Test void roundTripAndFailClosed(){
        var choice=SpecialistIntroductionCatalog.choices().get(0);
        var value=new SpecialistCandidate.Decision(choice,new UUID(3,4));
        var nbt=new NbtCompound();
        SpecialistCandidate.write(nbt,value);
        assertEquals(value,SpecialistCandidate.read(nbt,wild));
        assertNull(SpecialistCandidate.read(nbt,null));
        for(var origin:SpecialistIntroductionCatalog.Origin.values())
            if(origin!=SpecialistIntroductionCatalog.Origin.WILD)
                assertNull(SpecialistCandidate.read(nbt,new SpecialistOrigin.Evidence(origin,new UUID(1,2),"")));
        nbt.getCompound("McatownsCandidateV1").putString("Role","scholar");
        assertEquals(new SpecialistCandidate.Decision(null,null),SpecialistCandidate.read(nbt,wild));
        SpecialistCandidate.write(nbt,new SpecialistCandidate.Decision(null,null));
        assertEquals(new SpecialistCandidate.Decision(null,null),SpecialistCandidate.read(nbt,wild));
        SpecialistCandidate.write(nbt,null);
        assertNull(SpecialistCandidate.read(nbt,wild));
    }
}

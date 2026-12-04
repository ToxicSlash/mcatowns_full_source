package com.example.mcatowns.town;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class FurnitureRulesTest {
    @Test void replacementAndCapsAreDeterministic() {
        var options=List.of(new FurnitureRules.Option("bed","home","bed",1,1,1),
                new FurnitureRules.Option("fancy","home","bed",2,2,1),
                new FurnitureRules.Option("chair","home","seat",1,1,2),
                new FurnitureRules.Option("grind","tools","grind",1,1,1));
        var score=FurnitureRules.score(options,Map.of("bed",20,"fancy",2,"chair",20,"grind",20),Map.of("home",3,"tools",1));
        assertEquals(4,score.total());
        assertEquals(0,score.options().get("bed").points());
        assertEquals("Replaced",score.options().get("bed").state());
        assertEquals(2,score.options().get("fancy").points());
        assertEquals(1,score.options().get("chair").points());
        assertEquals(1,score.options().get("grind").points());
        assertEquals("Maximum reached",score.options().get("grind").state());
        assertEquals(0,FurnitureRules.score(options,Map.of(),Map.of("home",3)).total());
    }
}

package com.example.mcatowns.town;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class SpecialistIntroductionCatalogTest {
    @Test void originAndStableSelection(){
        var all=new HashSet<SpecialistIntroductionCatalog.Choice>();
        for(int i=0;i<1000;i++){
            var id=new UUID(42,i);
            for(var origin:SpecialistIntroductionCatalog.Origin.values()){
                var result=SpecialistIntroductionCatalog.choose(origin,id,100);
                assertEquals(origin==SpecialistIntroductionCatalog.Origin.WILD,result.isPresent());
                assertEquals(result,SpecialistIntroductionCatalog.choose(origin,id,100));
                result.ifPresent(all::add);
            }
            assertTrue(SpecialistIntroductionCatalog.choose(SpecialistIntroductionCatalog.Origin.WILD,id,0).isEmpty());
        }
        assertEquals(new HashSet<>(SpecialistIntroductionCatalog.choices()),all);
    }
    @Test void definitionsExistOnlyInInactivePack() throws Exception {
        var ids=new HashSet<String>();
        for(var choice:SpecialistIntroductionCatalog.choices()){
            assertTrue(ids.add(choice.questId()));
            String filename=choice.questId().substring("mcatowns:".length())+".json";
            assertNull(getClass().getClassLoader().getResource("data/mcatowns/quests/"+filename));
            try(var stream=getClass().getClassLoader().getResourceAsStream(SpecialistIntroductionCatalog.RESOURCE_ROOT+filename)){
                assertNotNull(stream,filename);
                var json=JsonParser.parseReader(new InputStreamReader(stream,StandardCharsets.UTF_8)).getAsJsonObject();
                assertTrue(json.get("title").isJsonPrimitive() && json.get("title").getAsJsonPrimitive().isString());
                assertTrue(json.get("summary").isJsonPrimitive() && json.get("summary").getAsJsonPrimitive().isString());
                for(var line:json.getAsJsonObject("dialogue").entrySet())
                    assertTrue(line.getValue().isJsonPrimitive() && line.getValue().getAsJsonPrimitive().isString());
                for(var goal:json.getAsJsonArray("goals"))
                    assertTrue(goal.getAsJsonObject().get("mandatory").getAsBoolean());
                assertTrue(json.has("rewards"));
                assertTrue(json.getAsJsonArray("goals").size()>=3);
                assertEquals(0,json.getAsJsonObject("rewards").get("xp").getAsInt());
            }
        }
        assertEquals(9,ids.size());
    }
}

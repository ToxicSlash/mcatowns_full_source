package com.example.mcatowns.integration;

import com.example.mcatowns.town.SpecialistIntroductionCatalog;
import net.fabricmc.loader.api.FabricLoader;
import java.lang.reflect.Method;

/** Native pool filter for the audited Mebahel 2.0.5 contract. */
public final class SpecialistQuestPool {
    private SpecialistQuestPool(){}
    private static final boolean SUPPORTED=FabricLoader.getInstance().getModContainer("mebahelrpgrquest")
            .map(mod -> mod.getMetadata().getVersion().getFriendlyString().equals("2.0.5-fabric-1.20.1"))
            .orElse(false);
    private static final ClassValue<Method> ID_GETTER=new ClassValue<>(){
        @Override protected Method computeValue(Class<?> type){
            try{return type.getMethod("id");}
            catch(NoSuchMethodException e){throw new IllegalStateException("Pinned quest definition id missing",e);}
        }
    };
    public static boolean supported(){return SUPPORTED;}
    public static boolean reserved(Object definition){
        if(!SUPPORTED||definition==null)return false;
        try{
            String id=String.valueOf(ID_GETTER.get(definition.getClass()).invoke(definition));
            return SpecialistIntroductionCatalog.contains(id)||id.equals("mcatowns:specialist_introductions");
        }catch(ReflectiveOperationException e){
            throw new IllegalStateException("Pinned quest definition id unavailable",e);
        }
    }
}

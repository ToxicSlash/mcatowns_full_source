package com.example.mcatowns.mixin;

import com.example.mcatowns.town.SpecialistOrigin;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructureStart;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(StructureStart.class)
abstract class StructureOriginMixin {
    @Redirect(method="place",at=@At(value="INVOKE",target="Lnet/minecraft/structure/StructurePiece;generate(Lnet/minecraft/world/StructureWorldAccess;Lnet/minecraft/world/gen/StructureAccessor;Lnet/minecraft/world/gen/chunk/ChunkGenerator;Lnet/minecraft/util/math/random/Random;Lnet/minecraft/util/math/BlockBox;Lnet/minecraft/util/math/ChunkPos;Lnet/minecraft/util/math/BlockPos;)V"))
    private void mcatowns$piece(StructurePiece piece,StructureWorldAccess world,StructureAccessor accessor,
            ChunkGenerator generator,Random random,BlockBox box,ChunkPos chunk,BlockPos pivot){
        var context=SpecialistOrigin.context((StructureStart)(Object)this,accessor);
        var previous=SpecialistOrigin.enter(context);
        try{piece.generate(world,accessor,generator,random,box,chunk,pivot);}
        finally{SpecialistOrigin.leave(previous);}
    }
}

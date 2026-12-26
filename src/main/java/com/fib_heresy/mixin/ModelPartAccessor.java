package com.fib_heresy.mixin;

import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;
import java.util.Map;

@Mixin(ModelPart.class)
public interface ModelPartAccessor {
    @Accessor("cubes")
    List<ModelPart.Cube> fibHeresy$getCubes();

    @Accessor("cubes")
    @Mutable
    void fibHeresy$setCubes(List<ModelPart.Cube> cubes);

    @Accessor("children")
    Map<String, ModelPart> fibHeresy$getChildren();

    @Accessor("children")
    @Mutable
    void fibHeresy$setChildren(Map<String, ModelPart> children);
}

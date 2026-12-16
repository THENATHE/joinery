package com.thenathe.joinery.shapes.mixin;

import com.thenathe.joinery.shapes.ShapeData;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagLoader;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(TagLoader.class)
abstract class TagLoaderMixin {
    @Shadow @Final private String directory;

    @Inject(method = "load", at = @At("RETURN"))
    private void joinery$inheritTags(ResourceManager resources,
            CallbackInfoReturnable<Map<Identifier, List<TagLoader.EntryWithSource>>> callback) {
        // The generated items share their blocks' ids, so both directories take the same additions.
        if (directory.equals("tags/block") || directory.equals("tags/item")) {
            ShapeData.inheritTags(callback.getReturnValue());
        }
    }
}

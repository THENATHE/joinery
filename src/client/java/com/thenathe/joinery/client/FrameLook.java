package com.thenathe.joinery.client;

import com.thenathe.joinery.shapes.Shapes;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.resources.model.sprite.SpriteId;

/** How the game's shulker box renderer tells a building frame from the boxes, and what it draws it with. */
public final class FrameLook {
    public static final RenderStateDataKey<Boolean> IS_FRAME = RenderStateDataKey.create(() -> "joinery building frame");
    public static final SpriteId TEXTURE = Sheets.SHULKER_MAPPER.apply(Shapes.id("building_frame"));

    private FrameLook() {}
}

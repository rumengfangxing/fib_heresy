package com.fib_heresy.client;

import com.Harbinger.Spore.Sentities.BaseEntities.HohlMultipart;
import com.fib_heresy.entity.CinderfresserEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;

/**
 * Shared client-side helper to identify {@link HohlMultipart} body segments and tail
 * belonging to a {@link CinderfresserEntity}.
 */
public final class CinderfresserRenderHelper {

    private CinderfresserRenderHelper() {
    }

    public static boolean isCinderSegment(@Nullable HohlMultipart seg) {
        if (seg == null) {
            return false;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return false;
        }
        Entity cursor = seg;
        for (int hops = 0; hops < 16 && cursor instanceof HohlMultipart hm; hops++) {
            int parentId = hm.getParentIntId();
            if (parentId == -1) {
                return false;
            }
            Entity parent = level.getEntity(parentId);
            if (parent instanceof CinderfresserEntity) {
                return true;
            }
            cursor = parent;
        }
        return false;
    }
}

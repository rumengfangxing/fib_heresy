package com.fib_heresy.item;

import com.Harbinger.Spore.Sitems.SpawnEggType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.ForgeSpawnEggItem;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

/**
 * Spore-aligned spawn egg item:
 * <ul>
 *   <li>Uses {@code -1} (untinted white) for the bottle highlight layer just like {@code SporeSpawnEgg},
 *       preventing dark/muddy icons on {@code spore:item/summon_ev} and {@code spore:item/hyper_spawn}.</li>
 *   <li>Appends Spore's exact colored tier subtitle ({@link SpawnEggType#getName()}) to the tooltip
 *       without polluting Spore's own creative tab registry list.</li>
 * </ul>
 */
public class HeresySpawnEggItem extends ForgeSpawnEggItem {
    private final SpawnEggType eggType;

    public HeresySpawnEggItem(Supplier<? extends EntityType<? extends Mob>> type, int backgroundColor, SpawnEggType eggType) {
        super(type, backgroundColor, -1, new Item.Properties());
        this.eggType = eggType;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        if (this.eggType != null) {
            tooltip.add(this.eggType.getName());
        }
    }
}

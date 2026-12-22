/*
 * Copyright (c) 2026 Enaium
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package cn.enaium.allinstats.mixin;

import cn.enaium.allinstats.AllInStats;
import cn.enaium.allinstats.Environment;
import cn.enaium.allinstats.model.StatSource;
import cn.enaium.allinstats.model.StatType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Items that are picked up from the ground.
 *
 * @author Enaium
 */
@Mixin(ItemEntity.class)
public class ItemEntityMixin {
    @Unique
    private int allinstats$beforePickup = -1;
    @Unique
    private String allinstats$pickupItem;
    @Unique
    private boolean allinstats$removedBefore;

    @Inject(method = "playerTouch(Lnet/minecraft/world/entity/player/Player;)V", at = @At("HEAD"))
    private void allinstats$beforePickup(Player player, CallbackInfo ci) {
        allinstats$beforePickup = -1;
        allinstats$pickupItem = null;
        allinstats$removedBefore = false;
        if (!(player instanceof ServerPlayer)) {
            return;
        }
        final ItemEntity self = (ItemEntity) (Object) this;
        final ItemStack stack = self.getItem();
        if (stack.isEmpty()) {
            return;
        }
        allinstats$beforePickup = stack.getCount();
        allinstats$pickupItem = Environment.INSTANCE.itemId(stack);
        allinstats$removedBefore = self.isRemoved();
    }

    @Inject(method = "playerTouch(Lnet/minecraft/world/entity/player/Player;)V", at = @At("RETURN"))
    private void allinstats$afterPickup(Player player, CallbackInfo ci) {
        final int before = allinstats$beforePickup;
        final String item = allinstats$pickupItem;
        final boolean removedBefore = allinstats$removedBefore;
        allinstats$beforePickup = -1;
        allinstats$pickupItem = null;
        if (before < 0 || item == null) {
            return;
        }
        final ItemEntity self = (ItemEntity) (Object) this;
        final ItemStack stack = self.getItem();
        final int remaining = !removedBefore && self.isRemoved() ? 0 : (stack.isEmpty() ? 0 : stack.getCount());
        final int taken = before - remaining;
        if (taken > 0) {
            AllInStats.record(
                    StatType.ITEM_ACQUIRED,
                    item,
                    StatSource.PICKUP,
                    (long) taken,
                    Environment.INSTANCE.playerUuid(player)
            );
        }
    }
}

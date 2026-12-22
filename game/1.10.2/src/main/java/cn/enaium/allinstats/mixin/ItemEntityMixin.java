/*
 * Copyright 2026 Enaium
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package cn.enaium.allinstats.mixin;

import cn.enaium.allinstats.AllInStats;
import cn.enaium.allinstats.Environment;
import cn.enaium.allinstats.model.StatSource;
import cn.enaium.allinstats.model.StatType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Items that are picked up from the ground. The stack of this version is empty when it holds no
 * item.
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

    @Inject(method = "onPlayerCollision(Lnet/minecraft/entity/player/PlayerEntity;)V", at = @At("HEAD"))
    private void allinstats$beforePickup(PlayerEntity player, CallbackInfo ci) {
        allinstats$beforePickup = -1;
        allinstats$pickupItem = null;
        allinstats$removedBefore = false;
        if (!(player instanceof ServerPlayerEntity)) {
            return;
        }
        final ItemEntity self = (ItemEntity) (Object) this;
        final ItemStack stack = self.getItemStack();
        if (stack == null || stack.count <= 0) {
            return;
        }
        allinstats$beforePickup = stack.count;
        allinstats$pickupItem = Environment.INSTANCE.itemId(stack);
        allinstats$removedBefore = self.removed;
    }

    @Inject(method = "onPlayerCollision(Lnet/minecraft/entity/player/PlayerEntity;)V", at = @At("RETURN"))
    private void allinstats$afterPickup(PlayerEntity player, CallbackInfo ci) {
        final int before = allinstats$beforePickup;
        final String item = allinstats$pickupItem;
        final boolean removedBefore = allinstats$removedBefore;
        allinstats$beforePickup = -1;
        allinstats$pickupItem = null;
        if (before < 0 || item == null) {
            return;
        }
        final ItemEntity self = (ItemEntity) (Object) this;
        final ItemStack stack = self.getItemStack();
        final int remaining;
        if (!removedBefore && self.removed) {
            remaining = 0;
        } else if (stack == null || stack.count <= 0) {
            remaining = 0;
        } else {
            remaining = stack.count;
        }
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

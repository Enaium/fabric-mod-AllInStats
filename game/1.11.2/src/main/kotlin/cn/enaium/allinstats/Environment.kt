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

package cn.enaium.allinstats

import cn.enaium.allinstats.model.StatSource
import cn.enaium.allinstats.model.StatType
import net.minecraft.block.Block
import net.minecraft.block.BlockState
import net.minecraft.entity.Entity
import net.minecraft.entity.EntityType
import net.minecraft.entity.LightningBoltEntity
import net.minecraft.entity.LivingEntity
import net.minecraft.entity.damage.DamageSource
import net.minecraft.entity.player.PlayerEntity
import net.minecraft.entity.player.ServerPlayerEntity
import net.minecraft.item.Item
import net.minecraft.item.ItemStack
import net.minecraft.server.MinecraftServer
import java.nio.file.Path

/**
 * The Minecraft 1.11.2 side of the statistics: the identifiers that are stored in the database and
 * the identity of the world and the players. The registries of this version are plain maps, an id is
 * the name an entry was registered with.
 *
 * @author Enaium
 */
object Environment {
    /**
     * The world that was already handed to the statistics, a server registers its world only once.
     */
    @Volatile
    private var registeredWorld: String? = null

    fun itemId(stack: ItemStack): String = Item.REGISTRY.getIdentifier(stack.item).toString()

    fun blockId(state: BlockState): String = Block.REGISTRY.getIdentifier(state.block).toString()

    /**
     * An entity that is not registered (a modded one) has no identifier, it falls back to the plain
     * name the game uses for the player and the lightning bolt, or to its class.
     */
    fun entityId(entity: Entity): String = EntityType.getId(entity)?.toString()
        ?: when (entity) {
            is PlayerEntity -> "Player"
            is LightningBoltEntity -> "LightningBolt"
            else -> entity.javaClass.simpleName
        }

    /**
     * The save of the running server, every world is tracked on its own. A server of this version
     * reads the name of its save while it starts, before that it has none.
     */
    fun worldId(server: MinecraftServer): String? = server.levelName

    /**
     * Registers the world of the running server, called once per tick. The world can only be
     * registered when the server knows its save, which is after it has started.
     */
    fun registerWorld(server: MinecraftServer) {
        val id = worldId(server) ?: return
        if (registeredWorld == id) {
            return
        }
        registeredWorld = id
        AllInStats.world(id, id)
    }

    fun gameDir(server: MinecraftServer): Path = server.runDirectory.toPath()

    fun playerUuid(player: PlayerEntity): String = player.uuid.toString()

    fun playerName(player: PlayerEntity): String = player.gameProfile.name

    /**
     * Registers every player that is online, called once per tick.
     */
    fun registerPlayers(server: MinecraftServer) {
        server.playerManager.players.forEach { player ->
            AllInStats.player(playerUuid(player), playerName(player))
        }
    }

    /**
     * Counts what a player killed and what killed a player. The death of a player is not chained to
     * the death of a living entity in this version, the player is reported by its own class.
     */
    fun killed(victim: LivingEntity, source: DamageSource) {
        if (victim.getWorld().isClient) {
            return
        }
        val attacker = source.getAttacker()
        if (attacker is ServerPlayerEntity) {
            AllInStats.record(
                StatType.ENTITY_KILLED,
                entityId(victim),
                StatSource.NONE,
                1L,
                playerUuid(attacker)
            )
        }
        if (victim is ServerPlayerEntity && attacker != null && attacker !is PlayerEntity) {
            AllInStats.record(
                StatType.ENTITY_KILLED_BY,
                entityId(attacker),
                StatSource.NONE,
                1L,
                playerUuid(victim)
            )
        }
    }
}

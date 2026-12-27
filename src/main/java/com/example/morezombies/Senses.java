package com.example.morezombies;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.Map;
import java.util.UUID;
import java.util.HashMap;

public class Senses {
    private final Map<UUID, Float> lostHealth = new HashMap<>();

    @SubscribeEvent
    public void onJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof Zombie zombie) {
            zombie.goalSelector.addGoal(5, new InvestigateGoal(zombie));

            // Zombie thường: lớn 30 máu, con 15 máu. Chỉ đổi khi giá trị khác
            var health = zombie.getAttribute(Attributes.MAX_HEALTH);
            double wanted = zombie.isBaby() ? 15 : 30;
            if (zombie.getType() == EntityType.ZOMBIE && health != null && health.getBaseValue() != wanted) {
                health.setBaseValue(wanted);
                zombie.setHealth(zombie.getMaxHealth());
            }
        }
    }

    // Mùi máu: mỗi khi mất đủ 1 tim (2 máu) thì để lại 1 vũng
    @SubscribeEvent
    public void onDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || !(player.level instanceof ServerLevel level)) return;
        float total = lostHealth.getOrDefault(player.getUUID(), 0F) + event.getAmount();
        lostHealth.put(player.getUUID(), total % 2F);
        if (total < 2F) return;

        BlockPos pos = player.blockPosition();
        for (int i = 0; i < 6; i++, pos = pos.below()) {
            VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
            if (shape.isEmpty()) continue;
            BloodPuddle puddle = MoreZombies.BLOOD.get().create(level);
            if (puddle == null) return;
            puddle.setPos(player.getX(), pos.getY() + shape.max(net.minecraft.core.Direction.Axis.Y), player.getZ());
            level.addFreshEntity(puddle);
            return;
        }
    }

    // Ưu tiên người chơi hơn dân làng
    @SubscribeEvent
    public void preferPlayer(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Zombie zombie) || zombie.level.isClientSide) return;
        if (zombie.tickCount % 10 != 0) return;
        if (!(zombie.getTarget() instanceof AbstractVillager)) return;

        double range = zombie.getAttributeValue(Attributes.FOLLOW_RANGE);
        Player best = null;
        double bestDist = range * range;
        for (Player player : zombie.level.players()) {
            double dist = zombie.distanceToSqr(player);
            if (dist < bestDist && zombie.canAttack(player) && zombie.getSensing().hasLineOfSight(player)) {
                best = player;
                bestDist = dist;
            }
        }
        if (best != null) zombie.setTarget(best);
    }

    // Âm thanh
    private static void noise(Object world, BlockPos pos, int radius) {
        if (!(world instanceof ServerLevel level)) return;
        for (Zombie zombie : level.getEntitiesOfClass(Zombie.class, new AABB(pos).inflate(radius))) {
            zombie.goalSelector.getAvailableGoals().forEach(wrapped -> {
                if (wrapped.getGoal() instanceof InvestigateGoal goal) goal.hear(pos);
            });
        }
    }

    @SubscribeEvent
    public void onBreak(BlockEvent.BreakEvent event) {
        noise(event.getLevel(), event.getPos(), 16);
    }

    @SubscribeEvent
    public void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getEntity() instanceof Player) noise(event.getLevel(), event.getPos(), 12);
    }

    @SubscribeEvent
    public void onDoor(PlayerInteractEvent.RightClickBlock event) {
        BlockState state = event.getLevel().getBlockState(event.getPos());
        Block block = state.getBlock();
        if (block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof FenceGateBlock) {
            noise(event.getLevel(), event.getPos(), 12);
        }
    }

    @SubscribeEvent
    public void onEat(LivingEntityUseItemEvent.Finish event) {
        UseAnim anim = event.getItem().getUseAnimation();
        if (event.getEntity() instanceof Player player && (anim == UseAnim.EAT || anim == UseAnim.DRINK)) {
            noise(player.level, player.blockPosition(), 8);
        }
    }

    @SubscribeEvent
    public void onExplosion(ExplosionEvent.Detonate event) {
        noise(event.getLevel(), new BlockPos(event.getExplosion().getPosition()), 48);
    }
}

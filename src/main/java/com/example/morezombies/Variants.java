package com.example.morezombies;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.ArrayList;
import java.util.List;

/** Zombie chạy nhanh, cưỡi thú, chồng lên nhau */
public class Variants {
    // ===== CHỈNH TỈ LỆ Ở ĐÂY (0.10F = 10%) =====
    private static final float FAST_CHANCE = 0.10F;
    private static final float ANIMAL_CHANCE = 0.05F;
    private static final float STACK_CHANCE = 0.04F;
    private static final double FAST_MULTIPLIER = 1.45;

    private static final String ROLLED = "mz_rolled"; // mỗi con chỉ quay tỉ lệ 1 lần
    private final List<Zombie> pending = new ArrayList<>();

    @SubscribeEvent
    public void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk()) return;
        if (event.getEntity() instanceof Zombie zombie && zombie.getType() == EntityType.ZOMBIE
                && !zombie.getTags().contains(ROLLED)) {
            zombie.addTag(ROLLED);
            pending.add(zombie); // xử lý ở tick sau cho an toàn
        }
    }

    @SubscribeEvent
    public void onTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        if (pending.isEmpty()) return;
        List<Zombie> ready = pending.stream().filter(z -> z.level == level).toList();
        pending.removeAll(ready);
        for (Zombie zombie : ready) {
            if (zombie.isAlive() && !zombie.isPassenger() && !zombie.isVehicle()) roll(level, zombie);
        }
    }

    private void roll(ServerLevel level, Zombie zombie) {
        RandomSource random = level.getRandom();
        float r = random.nextFloat();
        if (r < STACK_CHANCE) {
            stack(level, zombie, 1 + random.nextInt(2)); // tổng 2 hoặc 3 con
        } else if (r < STACK_CHANCE + ANIMAL_CHANCE) {
            ride(level, zombie);
        } else if (r < STACK_CHANCE + ANIMAL_CHANCE + FAST_CHANCE) {
            var speed = zombie.getAttribute(Attributes.MOVEMENT_SPEED);
            if (speed != null) speed.setBaseValue(speed.getBaseValue() * FAST_MULTIPLIER);
        }
    }

    private void ride(ServerLevel level, Zombie zombie) {
        EntityType<? extends Mob> type = switch (level.getRandom().nextInt(4)) {
            case 0 -> EntityType.CHICKEN;
            case 1 -> EntityType.COW;
            case 2 -> EntityType.SHEEP;
            default -> EntityType.SPIDER;
        };
        Mob mount = type.create(level);
        if (mount == null) return;
        mount.moveTo(zombie.getX(), zombie.getY(), zombie.getZ(), zombie.getYRot(), 0F);
        if (!level.noCollision(mount)) return;
        mount.finalizeSpawn(level, level.getCurrentDifficultyAt(zombie.blockPosition()),
                MobSpawnType.JOCKEY, null, null);
        level.addFreshEntity(mount);
        zombie.startRiding(mount, true);
    }

    private void stack(ServerLevel level, Zombie bottom, int extra) {
        Zombie below = bottom;
        for (int i = 1; i <= extra; i++) {
            // Đủ chỗ phía trên mới chồng, tránh bị kẹt trong hang
            if (!level.noCollision(bottom.getBoundingBox().move(0, i * 1.6, 0))) return;
            Zombie top = EntityType.ZOMBIE.create(level);
            if (top == null) return;
            top.moveTo(bottom.getX(), bottom.getY() + i * 1.6, bottom.getZ(), bottom.getYRot(), 0F);
            SpawnGroupData adult = new Zombie.ZombieGroupData(false, false);
            top.finalizeSpawn(level, level.getCurrentDifficultyAt(bottom.blockPosition()),
                    MobSpawnType.JOCKEY, adult, null);
            top.addTag(ROLLED);
            level.addFreshEntity(top);
            top.startRiding(below, true);
            below = top;
        }
    }
}

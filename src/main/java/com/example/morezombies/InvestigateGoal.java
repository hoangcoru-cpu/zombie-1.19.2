package com.example.morezombies;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;

/** Ưu tiên: mục tiêu đang đánh > mùi máu > âm thanh > ánh sáng > đi theo đàn */
public class InvestigateGoal extends Goal {
    private final Zombie zombie;
    private BlockPos target;
    private BlockPos heard;
    private long heardUntil;
    private int cooldown;
    private int time;

    public InvestigateGoal(Zombie zombie) {
        this.zombie = zombie;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    public void hear(BlockPos pos) {
        heard = pos;
        heardUntil = zombie.level.getGameTime() + 200;
        cooldown = 0;
    }

    @Override
    public boolean canUse() {
        if (zombie.getTarget() != null) return false;
        if (cooldown-- > 0) return false;
        cooldown = 10 + zombie.getRandom().nextInt(10);
        target = choose();
        return target != null;
    }

    @Override
    public void start() {
        time = 0;
        move();
    }

    @Override
    public boolean canContinueToUse() {
        return zombie.getTarget() == null && time < 200
                && !target.closerThan(zombie.blockPosition(), 2.0);
    }

    @Override
    public void tick() {
        if (++time % 20 != 0) return;
        // Có tin mới (máu, tiếng động) thì đổi hướng
        BlockPos urgent = blood();
        if (urgent == null && heard != null && zombie.level.getGameTime() < heardUntil) urgent = heard;
        if (urgent != null) target = urgent;
        move();
    }

    @Override
    public void stop() {
        if (target != null && target.equals(heard)) heard = null;
        zombie.getNavigation().stop();
    }

    private void move() {
        zombie.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
    }

    private BlockPos choose() {
        BlockPos pos = blood();
        if (pos != null) return pos;
        if (heard != null && zombie.level.getGameTime() < heardUntil) return heard;
        pos = light();
        if (pos != null) return pos;
        return horde();
    }

    private BlockPos blood() {
        List<BloodPuddle> list = zombie.level.getEntitiesOfClass(BloodPuddle.class,
                zombie.getBoundingBox().inflate(32, 8, 32));
        return list.stream()
                .filter(b -> !b.blockPosition().closerThan(zombie.blockPosition(), 2.0))
                .min(Comparator.comparingInt((BloodPuddle b) -> b.tickCount)) // máu mới nhất
                .map(b -> b.blockPosition()).orElse(null);
    }

    private BlockPos light() {
        if (zombie.getRandom().nextInt(4) != 0) return null;
        // Người chơi cầm đuốc / đèn
        for (Player p : zombie.level.players()) {
            if (p.isCreative() || p.isSpectator() || p.distanceToSqr(zombie) > 24 * 24) continue;
            if (glows(p.getMainHandItem()) || glows(p.getOffhandItem())) return p.blockPosition();
        }
        // Nguồn sáng đặt trong thế giới: dò ngẫu nhiên vài ô xung quanh
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 80; i++) {
            pos.set(zombie.getX() + zombie.getRandom().nextInt(33) - 16,
                    zombie.getY() + zombie.getRandom().nextInt(7) - 2,
                    zombie.getZ() + zombie.getRandom().nextInt(33) - 16);
            if (!zombie.level.hasChunkAt(pos) || pos.closerThan(zombie.blockPosition(), 3.0)) continue;
            BlockState state = zombie.level.getBlockState(pos);
            if (state.getLightEmission(zombie.level, pos) >= 10 && state.getFluidState().isEmpty()
                    && !(state.getBlock() instanceof BaseFireBlock)) {
                return pos.immutable();
            }
        }
        return null;
    }

    private static boolean glows(ItemStack stack) {
        return stack.getItem() instanceof BlockItem item
                && item.getBlock().defaultBlockState().getLightEmission() >= 10;
    }

    // Đàn: con có ID nhỏ nhất trong vùng làm đầu đàn, các con khác đi theo
    private BlockPos horde() {
        List<Zombie> group = zombie.level.getEntitiesOfClass(Zombie.class,
                zombie.getBoundingBox().inflate(24, 8, 24), Zombie::isAlive);
        if (group.size() < 3) return null;
        Zombie leader = group.stream().min(Comparator.comparingInt(Zombie::getId)).orElse(zombie);
        if (leader != zombie) {
            return leader.distanceToSqr(zombie) > 25 ? leader.blockPosition() : null;
        }
        if (zombie.getRandom().nextInt(8) != 0) return null;
        return zombie.blockPosition().offset(
                zombie.getRandom().nextInt(41) - 20, 0, zombie.getRandom().nextInt(41) - 20);
    }
}

package com.example.morezombies;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod("morezombies")
public class MoreZombies {
    // ===== CHỈNH Ở ĐÂY =====
    private static final int INTERVAL = 100;      // 20 tick = 1 giây
    private static final int GROUP_SIZE = 6;      // số zombie mỗi đợt, mỗi người chơi
    private static final int MAX_NEARBY = 60;     // tối đa zombie quanh 1 người chơi
    private static final int MIN_DIST = 24;
    private static final int MAX_DIST = 48;
    private static final float SUN_CHANCE = 0.05F; // 5% mỗi lượt có thêm 1 con ngoài nắng
    private static final int MAX_SUN_NEARBY = 8;   // tối đa zombie ngoài trời để còn sinh thêm ngoài nắng

    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, "morezombies");
    public static final RegistryObject<EntityType<BloodPuddle>> BLOOD = ENTITIES.register("blood_puddle",
            () -> EntityType.Builder.<BloodPuddle>of(BloodPuddle::new, MobCategory.MISC)
                    .sized(0.9F, 0.05F).clientTrackingRange(4).noSave().build("blood_puddle"));

    public MoreZombies() {
        ENTITIES.register(FMLJavaModLoadingContext.get().getModEventBus());
        MinecraftForge.EVENT_BUS.register(this);
        MinecraftForge.EVENT_BUS.register(new Senses());
        MinecraftForge.EVENT_BUS.register(new Variants());
    }

    // Chống nắng: tắt lửa khi zombie thường đứng ngoài nắng
    @SubscribeEvent
    public void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Zombie zombie)) return;
        if (zombie.getType() != EntityType.ZOMBIE) return;
        Level level = zombie.level;
        if (level.isClientSide || !level.isDay() || zombie.isInLava()) return;
        if (level.canSeeSky(new BlockPos(zombie.getX(), zombie.getEyeY(), zombie.getZ()))) {
            zombie.clearFire();
        }
    }

    // Sinh thêm zombie theo đợt quanh người chơi
    @SubscribeEvent
    public void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!(event.level instanceof ServerLevel level)) return;
        if (level.dimension() != Level.OVERWORLD) return;
        if (level.getGameTime() % INTERVAL != 0) return;
        if (!level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) return;

        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) continue;
            int nearby = level.getEntitiesOfClass(Zombie.class,
                    player.getBoundingBox().inflate(MAX_DIST)).size();
            spawnGroup(level, player, Math.min(GROUP_SIZE, MAX_NEARBY - nearby));

            if (!level.isDay()) continue;
            var around = level.getEntitiesOfClass(Zombie.class,
                    player.getBoundingBox().inflate(MAX_DIST));
            int outside = (int) around.stream()
                    .filter(z -> level.canSeeSky(z.blockPosition())).count();
            int room = Math.min(MAX_SUN_NEARBY - outside, MAX_NEARBY - around.size());
            for (int i = 0; i < GROUP_SIZE && room > 0; i++) {
                if (level.getRandom().nextFloat() < SUN_CHANCE) {
                    room -= spawnSunZombie(level, player);
                }
            }
        }
    }

    private void spawnGroup(ServerLevel level, ServerPlayer player, int amount) {
        RandomSource random = level.getRandom();
        int spawned = 0;
        for (int attempt = 0; attempt < 60 && spawned < amount; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2;
            int dist = MIN_DIST + random.nextInt(MAX_DIST - MIN_DIST);
            int x = player.getBlockX() + (int) (Math.cos(angle) * dist);
            int z = player.getBlockZ() + (int) (Math.sin(angle) * dist);
            BlockPos column = new BlockPos(x, player.getBlockY(), z);
            if (!level.hasChunkAt(column)) continue;

            // Một nửa thử trên mặt đất, một nửa thử ngang độ cao người chơi (hang động)
            BlockPos pos = random.nextBoolean()
                    ? level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column)
                    : column.above(random.nextInt(17) - 8);

            // Luật sinh quái gốc: cần đủ tối, không phải Peaceful, có nền đứng
            if (!level.getBlockState(pos.below()).isValidSpawn(level, pos.below(), EntityType.ZOMBIE)) continue;
            if (!SpawnPlacements.checkSpawnRules(EntityType.ZOMBIE, level, MobSpawnType.NATURAL, pos, random)) continue;

            int result = place(level, pos, random);
            if (result < 0) return;
            spawned += result;
        }
    }

    // Sinh 1 zombie ngoài nắng: bỏ luật bóng tối, nhưng tránh chỗ có đèn/đuốc
    private int spawnSunZombie(ServerLevel level, ServerPlayer player) {
        if (level.getDifficulty() == Difficulty.PEACEFUL) return 0;
        RandomSource random = level.getRandom();
        for (int attempt = 0; attempt < 20; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2;
            int dist = MIN_DIST + random.nextInt(MAX_DIST - MIN_DIST);
            int x = player.getBlockX() + (int) (Math.cos(angle) * dist);
            int z = player.getBlockZ() + (int) (Math.sin(angle) * dist);
            BlockPos column = new BlockPos(x, player.getBlockY(), z);
            if (!level.hasChunkAt(column)) continue;
            BlockPos pos = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
            if (!level.canSeeSky(pos)) continue;
            if (level.getBrightness(LightLayer.BLOCK, pos) > 0) continue;
            if (!level.getBlockState(pos.below()).isValidSpawn(level, pos.below(), EntityType.ZOMBIE)) continue;
            if (place(level, pos, random) == 1) return 1;
        }
        return 0;
    }

    // Đặt zombie vào vị trí: 1 = thành công, 0 = chỗ bị vướng, -1 = không tạo được
    private int place(ServerLevel level, BlockPos pos, RandomSource random) {
        Zombie zombie = EntityType.ZOMBIE.create(level);
        if (zombie == null) return -1;
        zombie.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, random.nextFloat() * 360F, 0F);
        if (!level.noCollision(zombie) || level.containsAnyLiquid(zombie.getBoundingBox())) return 0;
        zombie.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), MobSpawnType.NATURAL, null, null);
        level.addFreshEntityWithPassengers(zombie);
        return 1;
    }
}

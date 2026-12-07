package com.example.rpgpower;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(RpgPowerMod.MODID)
public class RpgPowerMod {
    public static final String MODID = "rpgpower";
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MODID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    public static final RegistryObject<Item> PILL = ITEMS.register("pill", () -> new PillItem(new Item.Properties()));
    public static final RegistryObject<Item> PISTOL = ITEMS.register("pistol", () -> new GunItem(new Item.Properties()));
    public static final RegistryObject<Item> ARENA = ITEMS.register("arena", () -> new ArenaItem(new Item.Properties()));

    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("tab", () -> CreativeModeTab.builder()
            .title(Component.literal("战力 RPG"))
            .icon(() -> new ItemStack(PILL.get()))
            .displayItems((params, output) -> {
                output.accept(PILL.get());
                output.accept(PISTOL.get());
                output.accept(ARENA.get());
            }).build());

    public RpgPowerMod() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        ITEMS.register(bus);
        TABS.register(bus);
        MinecraftForge.EVENT_BUS.register(this); // 注册事件
    }

    // 丹药：右键加战力
    public static class PillItem extends Item {
        public PillItem(Properties p) { super(p); }
        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            if (!level.isClientSide) {
                int pow = player.getPersistentData().getInt("Power") + 1000;
                player.getPersistentData().putInt("Power", pow);
                player.displayClientMessage(Component.literal("§a战力 +1000!"), true);
                if (!player.getAbilities().instabuild) player.getItemInHand(hand).shrink(1);
            }
            return InteractionResultHolder.success(player.getItemInHand(hand));
        }
    }

    // 手枪：发射雪球，伤害随战力
    public static class GunItem extends Item {
    public GunItem(Properties p) { super(p); }
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (!level.isClientSide) {
            // 改用箭矢作为子弹，因为箭可以设置伤害
            net.minecraft.world.entity.projectile.Arrow bullet = new net.minecraft.world.entity.projectile.Arrow(level, player);
            bullet.setPos(player.getX(), player.getEyeY(), player.getZ());
            bullet.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0F, 3.0F, 1.0F);
            
            // 根据战力设置伤害，战力越高伤害越高
            bullet.setBaseDamage(5.0D + (player.getPersistentData().getInt("Power") / 100.0D));
            
            level.addFreshEntity(bullet);
            level.playSound(null, player.getX(), player.getY(), player.getZ(), net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE, net.minecraft.sounds.SoundSource.PLAYERS, 0.5F, 2.0F);
        }
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }
}

    // 副本生成器：一键盖沙袋刷怪
    public static class ArenaItem extends Item {
        public ArenaItem(Properties p) { super(p); }
        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            if (!level.isClientSide && level instanceof ServerLevel serverLevel) {
                BlockPos center = player.blockPosition();
                for (int x = -5; x <= 5; x++) {
                    for (int z = -5; z <= 5; z++) {
                        if (Math.abs(x) == 5 || Math.abs(z) == 5) {
                            if (z == 5 && Math.abs(x) <= 1) continue;
                            serverLevel.setBlockAndUpdate(center.offset(x, 0, z), Blocks.HAY_BLOCK.defaultBlockState());
                            serverLevel.setBlockAndUpdate(center.offset(x, 1, z), Blocks.HAY_BLOCK.defaultBlockState());
                        }
                    }
                }
                for (int i = 1; i <= 10; i++) {
                    Zombie z = EntityType.ZOMBIE.create(serverLevel);
                    if (z != null) {
                        z.moveTo(center.getX(), center.getY(), center.getZ() + 2);
                        z.setCustomName(Component.literal("§c" + i + " 阶怪"));
                        z.setCustomNameVisible(true);
                        z.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20.0D * i);
                        z.setHealth(20.0F * i);
                        serverLevel.addFreshEntity(z);
                    }
                }
                if (!player.getAbilities().instabuild) player.getItemInHand(hand).shrink(1);
            }
            return InteractionResultHolder.success(player.getItemInHand(hand));
        }
    }

    // 事件：每秒显示战力，泡水加战力
    @SubscribeEvent
    public void onTick(TickEvent.PlayerTickEvent e) {
        if (e.phase == TickEvent.Phase.END && !e.player.level().isClientSide) {
            if (e.player.tickCount % 20 == 0) {
                int pow = e.player.getPersistentData().getInt("Power");
                if (e.player.isInWater()) {
                    pow += 10;
                    e.player.getPersistentData().putInt("Power", pow);
                }
                // 每秒在物品栏上方显示战力
                e.player.displayClientMessage(Component.literal("§6⚡ 战力: " + pow), true);
            }
        }
    }

    // 事件：杀怪加战力
    @SubscribeEvent
    public void onKill(LivingDeathEvent e) {
        if (!e.getEntity().level().isClientSide() && e.getSource().getEntity() instanceof ServerPlayer p) {
            if (e.getEntity() instanceof Monster) {
                int pow = p.getPersistentData().getInt("Power") + 50;
                p.getPersistentData().putInt("Power", pow);
            }
        }
    }

    // 事件：新手出生发装备
    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            if (!p.getPersistentData().getBoolean("FirstJoin")) {
                p.addItem(new ItemStack(PILL.get(), 10));
                p.addItem(new ItemStack(PISTOL.get()));
                p.addItem(new ItemStack(ARENA.get()));
                p.getPersistentData().putBoolean("FirstJoin", true);
            }
        }
    }
}

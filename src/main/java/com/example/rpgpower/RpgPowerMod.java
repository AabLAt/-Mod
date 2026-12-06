package com.example.rpgpower;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.eventbus.api.IEventBus;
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

    public static final RegistryObject<Item> PISTOL = ITEMS.register("pistol", () -> new GunItem(new Item.Properties()));
    public static final RegistryObject<Item> ARENA = ITEMS.register("arena", () -> new ArenaItem(new Item.Properties()));

    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("tab", () -> CreativeModeTab.builder()
            .title(Component.literal("战力 RPG"))
            .icon(() -> new ItemStack(PISTOL.get()))
            .displayItems((params, output) -> {
                output.accept(PISTOL.get());
                output.accept(ARENA.get());
            }).build());

    public RpgPowerMod() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        ITEMS.register(bus);
        TABS.register(bus);
    }

    public static class GunItem extends Item {
        public GunItem(Properties p) { super(p); }
        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            if (!level.isClientSide) {
                Snowball bullet = new Snowball(level, player);
                bullet.setPos(player.getX(), player.getEyeY(), player.getZ());
                bullet.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0F, 3.0F, 1.0F);
                level.addFreshEntity(bullet);
            }
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
        }
    }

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
            }
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
        }
    }
}

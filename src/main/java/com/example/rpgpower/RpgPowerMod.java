package com.example.rpgpower;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import java.util.function.Supplier;

@Mod(RpgPowerMod.MODID)
public class RpgPowerMod {
    public static final String MODID = "rpgpower";
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MODID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    public static final RegistryObject<Item> SCROLL = ITEMS.register("scroll", () -> new ScrollItem(new Item.Properties().stacksTo(1)));
    public static final RegistryObject<Item> PISTOL = ITEMS.register("pistol", () -> new GunItem(new Item.Properties().durability(1000)));
    public static final RegistryObject<Item> ARENA = ITEMS.register("arena", () -> new ArenaItem(new Item.Properties()));

    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("tab", () -> CreativeModeTab.builder()
            .title(Component.literal("战力 RPG"))
            .icon(() -> new ItemStack(PISTOL.get()))
            .displayItems((params, output) -> { output.accept(SCROLL.get()); output.accept(PISTOL.get()); output.accept(ARENA.get()); }).build());

    public RpgPowerMod() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        ITEMS.register(bus); TABS.register(bus);
        MinecraftForge.EVENT_BUS.register(this);
        ModNetwork.register();
    }

    public static class ScrollItem extends Item {
        public ScrollItem(Properties p) { super(p); }
        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            if (!level.isClientSide) {
                int p = player.getPersistentData().getInt("RpgPower");
                player.sendSystemMessage(Component.literal("§e总战力: §c" + p + " (倍率: x" + Math.max(1, player.getPersistentData().getInt("RpgMulti")) + ")"));
            }
            return InteractionResultHolder.success(player.getItemInHand(hand));
        }
    }

    public static class GunItem extends Item {
        public GunItem(Properties p) { super(p); }
        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            if (!level.isClientSide) {
                Snowball bullet = new Snowball(level, player);
                bullet.setPos(player.getX(), player.getEyeY() - 0.1, player.getZ());
                bullet.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0F, 3.0F, 1.0F);
                bullet.setBaseDamage(5.0F + (player.getPersistentData().getInt("RpgPower") / 100.0F));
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
                        z.moveTo(center.getX() + (i % 3) - 1, center.getY(), center.getZ() - (i % 5) + 2);
                        z.setCustomName(Component.literal("§c" + i + " 阶怪"));
                        z.setCustomNameVisible(true);
                        z.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20.0D * i);
                        z.setHealth(20.0F * i);
                        serverLevel.addFreshEntity(z);
                    }
                }
                if (!player.getAbilities().instabuild) player.getItemInHand(hand).shrink(1);
            }
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
        }
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            if (!p.getPersistentData().getBoolean("FirstJoin")) {
                p.addItem(new ItemStack(SCROLL.get()));
                p.addItem(new ItemStack(PISTOL.get()));
                p.addItem(new ItemStack(ARENA.get()));
                p.getPersistentData().putBoolean("FirstJoin", true);
            }
        }
    }

    @SubscribeEvent
    public void onTick(TickEvent.PlayerTickEvent e) {
        if (e.phase == TickEvent.Phase.END && !e.player.level().isClientSide && e.player.isInWater() && e.player.tickCount % 20 == 0) {
            e.player.getPersistentData().putInt("RpgPower", e.player.getPersistentData().getInt("RpgPower") + 10);
        }
    }

    @SubscribeEvent
    public void onCommands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("power").then(Commands.literal("add").requires(s -> s.hasPermission(2)).then(Commands.argument("amt", IntegerArgumentType.integer()).executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            p.getPersistentData().putInt("RpgPower", p.getPersistentData().getInt("RpgPower") + IntegerArgumentType.getInteger(c, "amt"));
            return 1;
        }))));
    }

    public static class ModNetwork {
        private static final SimpleChannel CH = NetworkRegistry.newSimpleChannel(new ResourceLocation(MODID, "main"), () -> "1", "1"::equals, "1"::equals);
        public static void register() { CH.registerMessage(0, SyncPacket.class, SyncPacket::encode, SyncPacket::decode, SyncPacket::handle); }
    }
    public static class SyncPacket {
        private final int p;
        public SyncPacket(int p) { this.p = p; }
        public static void encode(SyncPacket m, FriendlyByteBuf b) { b.writeVarInt(m.p); }
        public static SyncPacket decode(FriendlyByteBuf b) { return new SyncPacket(b.readVarInt()); }
        public static void handle(SyncPacket m, Supplier<NetworkEvent.Context> c) {
            c.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHud.p = m.p));
            c.get().setPacketHandled(true);
        }
    }

    @Mod.EventBusSubscriber(modid = MODID, value = Dist.CLIENT)
    public static class ClientHud {
        public static int p = 0;
        @SubscribeEvent
        public static void onRender(RenderGuiEvent.Post e) {
            var mc = net.minecraft.client.Minecraft.getInstance();
            if (mc.player != null && !mc.options.hideGui) {
                e.getGuiGraphics().drawString(mc.font, "§6⚡ " + p, e.getWindow().getGuiScaledWidth() - 60, 6, 0xFFFFFF, true);
            }
        }
    }
}

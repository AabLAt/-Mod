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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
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
import java.util.UUID;
import java.util.function.Supplier;

@Mod(RpgPowerMod.MODID)
public class RpgPowerMod {
    public static final String MODID = "rpgpower";
    public static final String NBT_POWER = "RpgPower";
    public static final String NBT_MULTI = "RpgMultiplier";
    
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MODID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    public static final RegistryObject<Item> JUQI = ITEMS.register("juqi", () -> new PowerPillItem(10));
    public static final RegistryObject<Item> POJING = ITEMS.register("pojing", () -> new PowerPillItem(50));
    public static final RegistryObject<Item> XIAN = ITEMS.register("xian", () -> new PowerPillItem(1000));
    
    public static final RegistryObject<Item> SCROLL = ITEMS.register("scroll", () -> new ScrollItem(new Item.Properties().stacksTo(1)));
    public static final RegistryObject<Item> PISTOL = ITEMS.register("pistol", () -> new GunItem(new Item.Properties().durability(1000)));
    public static final RegistryObject<Item> ARENA = ITEMS.register("arena", () -> new ArenaItem(new Item.Properties()));

    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("tab", () -> CreativeModeTab.builder()
            .title(Component.literal("战力 RPG"))
            .icon(() -> new ItemStack(XIAN.get()))
            .displayItems((params, output) -> {
                output.accept(JUQI.get()); output.accept(POJING.get()); output.accept(XIAN.get());
                output.accept(SCROLL.get()); output.accept(PISTOL.get()); output.accept(ARENA.get());
            }).build());

    public RpgPowerMod() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        ITEMS.register(bus);
        TABS.register(bus);
        MinecraftForge.EVENT_BUS.register(this);
        ModNetwork.register();
    }

    public static class PowerPillItem extends Item {
        private final int powerAmount;
        public PowerPillItem(int powerAmount) {
            super(new Item.Properties().stacksTo(64));
            this.powerAmount = powerAmount;
        }
        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack stack = player.getItemInHand(hand);
            if (!level.isClientSide) {
                PowerSystem.addPower(player, powerAmount);
                player.displayClientMessage(Component.literal("§a战力 +" + powerAmount + " (当前: " + PowerSystem.formatPower(PowerSystem.getPower(player)) + ")"), true);
                level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6F, 1.4F);
                if (!player.getAbilities().instabuild) stack.shrink(1);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
    }

    public static class ScrollItem extends Item {
        public ScrollItem(Properties p) { super(p); }
        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            if (!level.isClientSide) {
                player.sendSystemMessage(Component.literal("§e=== 战力探查卷轴 ==="));
                player.sendSystemMessage(Component.literal("§6总战力: §c" + PowerSystem.formatPower(PowerSystem.getPower(player))));
                player.sendSystemMessage(Component.literal("§b当前倍率: §dx" + PowerSystem.getMultiplier(player)));
                player.sendSystemMessage(Component.literal("§b当前境界: §d" + PowerSystem.getRealmName(PowerSystem.getPower(player))));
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
                int power = PowerSystem.getPower(player);
                float damage = 5.0F + (power / 100.0F);
                bullet.setBaseDamage(damage); 
                level.addFreshEntity(bullet);
                level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.5F, 2.0F);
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
                    Zombie zombie = EntityType.ZOMBIE.create(serverLevel);
                    if (zombie != null) {
                        zombie.moveTo(center.getX() + (i % 3) - 1, center.getY(), center.getZ() - (i % 5) + 2);
                        zombie.setCustomName(Component.literal("§c" + i + " 阶怪"));
                        zombie.setCustomNameVisible(true);
                        zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20.0D * i);
                        zombie.setHealth(20.0F * i);
                        zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(2.0D * i);
                        serverLevel.addFreshEntity(zombie);
                    }
                }
                player.sendSystemMessage(Component.literal("§d【副本已生成】准备战斗！"));
                level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.PLAYERS, 1.0F, 1.0F);
                if (!player.getAbilities().instabuild) player.getItemInHand(hand).shrink(1);
            }
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
        }
    }

    public static class PowerSystem {
        private static final UUID ATK = UUID.fromString("8f0f1a10-0000-4000-8000-000000000001");
        public static int getPower(Player p) { return p.getPersistentData().getInt(NBT_POWER); }
        public static int getMultiplier(Player p) { return Math.max(1, p.getPersistentData().getInt(NBT_MULTI)); }

        public static String formatPower(int power) {
            if (power < 10000) return power + "";
            String[] units = {"万", "亿", "兆", "京", "垓", "秭", "穰", "沟", "涧", "正", "载", "恒河沙", "无敌", "御天"};
            double val = power;
            int unitIndex = -1;
            while (val >= 10000 && unitIndex < units.length - 1) {
                val /= 10000.0;
                unitIndex++;
            }
            return String.format("%.2f %s", val, units[unitIndex]);
        }

        public static void setPower(Player p, int val) {
            int old = getPower(p);
            int valMax = Math.max(0, val);
            p.getPersistentData().putInt(NBT_POWER, valMax);
            applyModifiers(p);
            if (p instanceof ServerPlayer sp) {
                ModNetwork.syncPower(sp);
                if (getRealmIndex(valMax) > getRealmIndex(old)) {
                    sp.displayClientMessage(Component.literal("§d✦ 境界突破！当前境界：" + getRealmName(valMax) + " ✦"), false);
                    sp.level().playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1.0F, 0.7F);
                }
            }
        }

        public static void addPower(Player p, int amt) { setPower(p, getPower(p) + (amt * getMultiplier(p))); }
        public static void applyModifiers(Player p) {
            int pow = getPower(p);
            AttributeInstance atk = p.getAttribute(Attributes.ATTACK_DAMAGE);
            if (atk != null) {
                atk.removeModifier(ATK);
                atk.addTransientModifier(new AttributeModifier(ATK, "rpg_atk", (pow / 100.0), AttributeModifier.Operation.ADDITION));
            }
        }
        public static int getRealmIndex(int p) {
            int[] t = {0, 10000, 100000, 1000000, 10000000, 100000000};
            int idx = 0;
            for (int i = 0; i < t.length; i++) if (p >= t[i]) idx = i;
            return idx;
        }
        public static String getRealmName(int p) {
            String[] names = {"凡人", "练气期", "筑基期", "金丹期", "元婴期", "大乘期"};
            return names[getRealmIndex(p)];
        }
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            PowerSystem.applyModifiers(p);
            ModNetwork.syncPower(p);
            if (!p.getPersistentData().getBoolean("RpgFirstJoin")) {
                p.addItem(new ItemStack(SCROLL.get()));
                p.addItem(new ItemStack(PISTOL.get()));
                p.addItem(new ItemStack(ARENA.get()));
                p.getPersistentData().putBoolean("RpgFirstJoin", true);
            }
        }
    }

    @SubscribeEvent
    public void onClone(PlayerEvent.Clone e) {
        int pow = e.getOriginal().getPersistentData().getInt(NBT_POWER);
        int mul = e.getOriginal().getPersistentData().getInt(NBT_MULTI);
        e.getEntity().getPersistentData().putInt(NBT_POWER, pow);
        e.getEntity().getPersistentData().putInt(NBT_MULTI, mul);
        PowerSystem.applyModifiers(e.getEntity());
    }

    @SubscribeEvent
    public void onTick(TickEvent.PlayerTickEvent e) {
        if (e.phase == TickEvent.Phase.END && !e.player.level().isClientSide) {
            Player p = e.player;
            if (p.isInWater() && p.tickCount % 20 == 0) {
                PowerSystem.addPower(p, 10);
                p.displayClientMessage(Component.literal("§b挂机池中...战力增加！"), true);
            }
        }
    }

    @SubscribeEvent
    public void onKill(LivingDeathEvent e) {
        if (e.getEntity().level().isClientSide() || !(e.getSource().getEntity() instanceof ServerPlayer p) || e.getEntity() == p) return;
        LivingEntity v = e.getEntity();
        int gain = 0;
        if (v instanceof EnderDragon) gain = 5000;
        else if (v instanceof WitherBoss) gain = 3000;
        else if (v instanceof Monster) gain = Math.max(1, (int) (v.getMaxHealth() / 2.0F));
        else return;
        PowerSystem.addPower(p, gain);
        if (p.getRandom().nextFloat() < 0.05F) {
            int newMul = PowerSystem.getMultiplier(p) + 1;
            p.getPersistentData().putInt(NBT_MULTI, newMul);
            p.sendSystemMessage(Component.literal("§6【倍率提升】当前倍率: x" + newMul));
        }
    }

    @SubscribeEvent
    public void onDrops(LivingDropsEvent e) {
        if (e.getEntity().level().isClientSide() || !(e.getEntity() instanceof Monster m) || !(e.getSource().getEntity() instanceof ServerPlayer p)) return;
        if (p.getRandom().nextFloat() >= 0.20F) return;
        e.getDrops().add(new ItemEntity(m.level(), m.getX(), m.getY() + 0.5, m.getZ(), new ItemStack(JUQI.get())));
    }

    @SubscribeEvent
    public void onHurt(LivingHurtEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            int pow = PowerSystem.getPower(p);
            if (pow > 0) {
                float reduction = Math.min(0.8F, pow / 1000.0F * 0.01F);
                e.setAmount(e.getAmount() * (1.0F - reduction));
            }
        }
    }

    @SubscribeEvent
    public void onCommands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("power")
            .then(Commands.literal("get").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                int pow = PowerSystem.getPower(p);
                c.getSource().sendSuccess(() -> Component.literal("§e战力: §c" + PowerSystem.formatPower(pow) + " §b(倍率: x" + PowerSystem.getMultiplier(p) + ")"), false);
                return 1;
            })).then(Commands.literal("add").requires(s -> s.hasPermission(2)).then(Commands.argument("amt", IntegerArgumentType.integer()).executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                int amt = IntegerArgumentType.getInteger(c, "amt");
                PowerSystem.addPower(p, amt);
                c.getSource().sendSuccess(() -> Component.literal("战力 +" + amt), true);
                return 1;
            }))));
    }

    public static class ModNetwork {
        private static final SimpleChannel CH = NetworkRegistry.newSimpleChannel(new ResourceLocation(MODID, "main"), () -> "1", "1"::equals, "1"::equals);
        public static void register() { CH.registerMessage(0, SyncPowerPacket.class, SyncPowerPacket::encode, SyncPowerPacket::decode, SyncPowerPacket::handle); }
        public static void syncPower(ServerPlayer p) { CH.send(PacketDistributor.PLAYER.with(() -> p), new SyncPowerPacket(PowerSystem.getPower(p))); }
    }
    public static class SyncPowerPacket {
        private final int power;
        public SyncPowerPacket(int power) { this.power = power; }
        public static void encode(SyncPowerPacket msg, FriendlyByteBuf buf) { buf.writeVarInt(msg.power); }
        public static SyncPowerPacket decode(FriendlyByteBuf buf) { return new SyncPowerPacket(buf.readVarInt()); }
        public static void handle(SyncPowerPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context c = ctx.get();
            c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHud.setPower(msg.power)));
            c.setPacketHandled(true);
        }
    }

    @Mod.EventBusSubscriber(modid = MODID, value = Dist.CLIENT)
    public static class ClientHud {
        private static int power = 0;
        public static void setPower(int val) { power = val; }
        @SubscribeEvent
        public static void onRender(RenderGuiEvent.Post e) {
            var mc = net.minecraft.client.Minecraft.getInstance();
            if (mc.player == null || mc.options.hideGui) return;
            String text = "§6⚡ " + PowerSystem.formatPower(power) + " §e[" + PowerSystem.getRealmName(power) + "]";
            e.getGuiGraphics().drawString(mc.font, text, e.getWindow().getGuiScaledWidth() - mc.font.width(text) - 6, 6, 0xFFFFFF, true);
        }
    }
                            }

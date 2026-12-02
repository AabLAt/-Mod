package com.example.rpgpower;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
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
    public static final String NBT_KEY = "RpgPower";
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MODID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    public static final RegistryObject<Item> JUQI = ITEMS.register("juqi", () -> new PowerPillItem(10));
    public static final RegistryObject<Item> POJING = ITEMS.register("pojing", () -> new PowerPillItem(50));
    public static final RegistryObject<Item> XISUI = ITEMS.register("xisui", () -> new PowerPillItem(250));
    public static final RegistryObject<Item> XIAN = ITEMS.register("xian", () -> new PowerPillItem(1000));
    public static final RegistryObject<Item> SHEN = ITEMS.register("shen", () -> new PowerPillItem(5000));

    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("tab", () -> CreativeModeTab.builder()
            .title(Component.literal("战力 RPG"))
            .icon(() -> new ItemStack(XIAN.get()))
            .displayItems((params, output) -> {
                output.accept(JUQI.get()); output.accept(POJING.get());
                output.accept(XISUI.get()); output.accept(XIAN.get()); output.accept(SHEN.get());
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
                player.displayClientMessage(Component.literal("服下丹药，战力 +" + powerAmount + "（当前战力：" + PowerSystem.getPower(player) + "）"), true);
                level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6F, 1.4F);
                player.getCooldowns().addCooldown(this, 15);
                if (!player.getAbilities().instabuild) stack.shrink(1);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        @Override
        public boolean isFoil(ItemStack stack) { return true; }
    }

    public static class PowerSystem {
        private static final UUID ATK = UUID.fromString("8f0f1a10-0000-4000-8000-000000000001");
        private static final UUID HP  = UUID.fromString("8f0f1a10-0000-4000-8000-000000000002");
        private static final UUID SPD = UUID.fromString("8f0f1a10-0000-4000-8000-000000000003");
        public static int getPower(Player p) { return p.getPersistentData().getInt(NBT_KEY); }
        public static void setPower(Player p, int val) {
            int old = getPower(p);
            int valMax = Math.max(0, val);
            p.getPersistentData().putInt(NBT_KEY, valMax);
            applyModifiers(p);
            if (p instanceof ServerPlayer sp) {
                ModNetwork.syncPower(sp);
                if (getRealmIndex(valMax) > getRealmIndex(old)) {
                    sp.displayClientMessage(Component.literal("✦ 境界突破！当前境界：" + getRealmName(valMax) + " ✦"), false);
                    sp.level().playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1.0F, 0.7F);
                }
            }
        }
        public static void addPower(Player p, int amt) { setPower(p, getPower(p) + amt); }
        public static void applyModifiers(Player p) {
            int pow = getPower(p);
            setMod(p.getAttribute(Attributes.ATTACK_DAMAGE), ATK, "rpg_atk", pow / 100.0, AttributeModifier.Operation.ADDITION);
            setMod(p.getAttribute(Attributes.MAX_HEALTH), HP, "rpg_hp", (pow / 500.0) * 2.0, AttributeModifier.Operation.ADDITION);
            setMod(p.getAttribute(Attributes.MOVEMENT_SPEED), SPD, "rpg_spd", (pow / 1000.0) * 0.02, AttributeModifier.Operation.MULTIPLY_TOTAL);
        }
        private static void setMod(AttributeInstance inst, UUID id, String name, double amt, AttributeModifier.Operation op) {
            if (inst == null) return;
            inst.removeModifier(id);
            if (amt > 0) inst.addTransientModifier(new AttributeModifier(id, name, amt, op));
        }
        public static int getRealmIndex(int p) {
            int[] t = {0, 100, 300, 700, 1500, 3000, 6000, 12000, 24000, 50000};
            int idx = 0;
            for (int i = 0; i < t.length; i++) if (p >= t[i]) idx = i;
            return idx;
        }
        public static String getRealmName(int p) {
            String[] names = {"凡人", "练气期", "筑基期", "金丹期", "元婴期", "化神期", "炼虚期", "合体期", "大乘期", "渡劫期"};
            return names[getRealmIndex(p)];
        }
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            PowerSystem.applyModifiers(p);
            ModNetwork.syncPower(p);
        }
    }
    @SubscribeEvent
    public void onClone(PlayerEvent.Clone e) {
        int pow = e.getOriginal().getPersistentData().getInt(NBT_KEY);
        e.getEntity().getPersistentData().putInt(NBT_KEY, pow);
        PowerSystem.applyModifiers(e.getEntity());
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
        p.displayClientMessage(Component.literal("击杀 " + v.getDisplayName().getString() + "，战力 +" + gain), true);
    }
    @SubscribeEvent
    public void onDrops(LivingDropsEvent e) {
        if (e.getEntity().level().isClientSide() || !(e.getEntity() instanceof Monster m) || !(e.getSource().getEntity() instanceof ServerPlayer p)) return;
        if (p.getRandom().nextFloat() >= 0.20F) return;
        int pow = PowerSystem.getPower(p);
        float r = p.getRandom().nextFloat();
        ItemStack drop = new ItemStack(JUQI.get());
        if (pow < 100) drop = new ItemStack(r < 0.9F ? JUQI.get() : POJING.get());
        else if (pow < 500) drop = new ItemStack(r < 0.6F ? JUQI.get() : (r < 0.95F ? POJING.get() : XISUI.get()));
        else if (pow < 2000) drop = new ItemStack(r < 0.5F ? POJING.get() : (r < 0.9F ? XISUI.get() : XIAN.get()));
        else drop = new ItemStack(r < 0.5F ? XISUI.get() : (r < 0.85F ? XIAN.get() : SHEN.get()));
        e.getDrops().add(new ItemEntity(m.level(), m.getX(), m.getY() + 0.5, m.getZ(), drop));
    }
    @SubscribeEvent
    public void onHurt(LivingHurtEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            int pow = PowerSystem.getPower(p);
            if (pow > 0) {
                float reduction = Math.min(0.5F, pow / 100.0F * 0.005F);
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
                c.getSource().sendSuccess(() -> Component.literal("战力: " + pow + " [" + PowerSystem.getRealmName(pow) + "]"), false);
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
            String text = "⚡ " + power + " [" + PowerSystem.getRealmName(power) + "]";
            e.getGuiGraphics().drawString(mc.font, text, e.getWindow().getGuiScaledWidth() - mc.font.width(text) - 6, 6, 0xFFD700, true);
        }
    }
                  }

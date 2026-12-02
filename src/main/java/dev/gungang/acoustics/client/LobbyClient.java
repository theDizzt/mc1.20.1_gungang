package dev.gungang.acoustics.client;

import com.google.gson.JsonParser;
import dev.gungang.acoustics.GungangAcoustics;
import dev.gungang.acoustics.server.*;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.event.TickEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = GungangAcoustics.ID, value = Dist.CLIENT)
public final class LobbyClient {
    public static final KeyMapping LOADOUT = new KeyMapping("key.gungang.loadout", GLFW.GLFW_KEY_E, "key.categories.gungang");
    public static final KeyMapping LOBBY = new KeyMapping("key.gungang.lobby", GLFW.GLFW_KEY_L, "key.categories.gungang");
    public static EquipmentSnapshot equipment;
    public static TeamOptions options=TeamOptions.defaults();
    private static long requestedUntil;
    private static boolean hintVisible;
    public static void acoustics(String json) { AcousticPolicy.receive(JsonParser.parseString(json).getAsJsonObject()); }
    public static void receive(String json) {
        final LobbySnapshot state;
        try {
            state=ServerFiles.GSON.fromJson(json,LobbySnapshot.class);
            if(state==null)throw new IllegalArgumentException("Empty lobby snapshot");
        }catch(RuntimeException failure){
            com.mojang.logging.LogUtils.getLogger().warn("Rejected invalid lobby snapshot; keeping the previous screen",failure);
            var mc=Minecraft.getInstance();
            if(mc.screen instanceof GameOptionsScreen screen)screen.receiveError(Lang.tr("서버의 게임 옵션을 읽지 못했습니다. 로그를 확인해 주세요."));
            return;
        }
        var previousOptions=options;
        options=state.options()==null?TeamOptions.defaults():state.options();
        Minecraft mc = Minecraft.getInstance();
        if(mc.level!=null&&(previousOptions.color("ALPHA")!=options.color("ALPHA")||previousOptions.color("BRAVO")!=options.color("BRAVO")))mc.levelRenderer.allChanged();
        if (!state.enabled() || !state.phase().equals("LOBBY")) {
            if (mc.screen instanceof LobbyScreen||mc.screen instanceof GameOptionsScreen||mc.screen instanceof BotProfileScreen) mc.setScreen(null);
            return;
        }
        if (mc.screen instanceof GameOptionsScreen screen) screen.update(state);
        else if (mc.screen instanceof BotProfileScreen screen) screen.update(state);
        else if (mc.screen instanceof LobbyScreen screen) screen.update(state);
        else if (state.show()) mc.setScreen(new LobbyScreen(state));
    }
    public static void equipment(String json) {
        var next = ServerFiles.GSON.fromJson(json, EquipmentSnapshot.class);
        if (next.catalog() == null && equipment != null) next = next.withCatalog(equipment.catalog());
        equipment = next;
        Minecraft mc = Minecraft.getInstance();
        if (!next.allowed()) { requestedUntil = 0; if (mc.screen instanceof LoadoutScreen) mc.setScreen(null); }
        else if (mc.screen instanceof LoadoutScreen screen) screen.update(next);
        else if (next.show() && next.catalog() != null) { requestedUntil = 0; mc.setScreen(new LoadoutScreen(next)); }
    }
    public static void action(String action, String value, String target) { GungangNetwork.CHANNEL.sendToServer(new GungangNetwork.Action(action, value, target)); }
    static boolean connected(){
        var connection=Minecraft.getInstance().getConnection();
        return connection!=null&&connection.getConnection().isConnected()
                &&GungangNetwork.CHANNEL.isRemotePresent(connection.getConnection());
    }
    /** Reserve the configured key before vanilla opens advancements; let the server decide lobby availability. */
    public static boolean lobbyKey(int key,int scan,int action){return lobbyInput(LOBBY.isActiveAndMatches(com.mojang.blaze3d.platform.InputConstants.getKey(key,scan)),action);}
    public static boolean lobbyMouse(int button,int action){return lobbyInput(LOBBY.isActiveAndMatches(com.mojang.blaze3d.platform.InputConstants.Type.MOUSE.getOrCreate(button)),action);}
    private static boolean lobbyInput(boolean matches,int input){
        var mc=Minecraft.getInstance();
        if(!matches||mc.player==null||mc.screen!=null||mc.getConnection()==null
                ||!GungangNetwork.CHANNEL.isRemotePresent(mc.getConnection().getConnection()))return false;
        if(input==GLFW.GLFW_PRESS)action("lobby","","");
        return true;
    }
    @SubscribeEvent public static void key(InputEvent.Key event) {
        var mc = Minecraft.getInstance();
        // 기지방어: the loadout key opens the defense shop instead (weapons are bought there).
        if (event.getAction() == GLFW.GLFW_PRESS && LOADOUT.matches(event.getKey(), event.getScanCode())
                && BaseDefensePlacement.active() && mc.screen == null) {
            if (BombWorldHud.claimsShopKey()) return; // E is interacting with what the crosshair is on
            requestedUntil = System.nanoTime() + 1_000_000_000L;
            if (mc.options.keyInventory.matches(event.getKey(), event.getScanCode()))
                while (mc.options.keyInventory.consumeClick()) { /* Reserve this press for the shop. */ }
            BaseDefensePlacement.request("open", "", "");
            return;
        }
        if (event.getAction() == GLFW.GLFW_PRESS && LOADOUT.matches(event.getKey(), event.getScanCode())
                && equipment != null && equipment.allowed() && mc.screen == null) {
            requestedUntil = System.nanoTime() + 1_000_000_000L;
            if (mc.options.keyInventory.matches(event.getKey(), event.getScanCode()))
                while (mc.options.keyInventory.consumeClick()) { /* Reserve this press for loadout selection. */ }
            action("equipment", "", "");
        }
    }
    @SubscribeEvent public static void opening(ScreenEvent.Opening event) {
        if (event.getNewScreen() instanceof InventoryScreen && (equipment != null && equipment.allowed() || BaseDefensePlacement.active())
                && requestedUntil > System.nanoTime()) event.setCanceled(true);
    }
    @SubscribeEvent public static void hint(TickEvent.ClientTickEvent event) {
        if(event.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        boolean safe=SafeZones.contains(mc.player);
        boolean show=safe||mc.player!=null&&mc.screen==null&&equipment!=null&&equipment.spawnHint();
        if(safe)mc.gui.setOverlayMessage(Component.literal(Lang.tr("비무장 지대")),false);
        else if(show)mc.gui.setOverlayMessage(Component.translatable("gungang.loadout.hint",LOADOUT.getTranslatedKeyMessage()),false);
        else if(hintVisible)mc.gui.setOverlayMessage(Component.empty(),false);
        hintVisible=show;
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { SafeZones.clearClient(); PreviewCache.clear(); AcousticPolicy.clear(); equipment = null; requestedUntil = 0; hintVisible=false; options=TeamOptions.defaults(); }
    @SubscribeEvent public static void login(ClientPlayerNetworkEvent.LoggingIn event) { AcousticPolicy.clear(); equipment = null; }
    private LobbyClient() { }
}

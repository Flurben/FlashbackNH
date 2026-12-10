package com.flurben.flashbacknh.dev;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.RandomAccessFile;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

import javax.imageio.ImageIO;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;

import org.lwjgl.BufferUtils;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import com.flurben.flashbacknh.FlashbackNH;
import com.flurben.flashbacknh.editor.CameraRig;
import com.flurben.flashbacknh.editor.Interpolation;
import com.flurben.flashbacknh.editor.TrackType;
import com.flurben.flashbacknh.editor.TrackingMarker;
import com.flurben.flashbacknh.editor.Visuals;
import com.flurben.flashbacknh.export.ChunkWaiter;
import com.flurben.flashbacknh.export.ExportSettings;
import com.flurben.flashbacknh.export.Exporter;
import com.flurben.flashbacknh.export.FFmpegEncoder;
import com.flurben.flashbacknh.recording.Recorder;
import com.flurben.flashbacknh.recording.RecordingManager;
import com.flurben.flashbacknh.replay.CameraEntity;
import com.flurben.flashbacknh.replay.ReplayHandler;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.ReflectionHelper;

/**
 * Test harness for driving the game without a human, used to verify the mod end to end. Only active when the game is
 * started with {@code -Dflashbacknh.dev=true}. Commands are read line by line from
 * {@code <game dir>/fbnh-dev/commands.txt} (append to it while the game runs) and results go to {@code results.log} in
 * the same folder; screenshots are written as PNG next to them.
 */
public final class DevDriver {

    public static boolean enabled() {
        return Boolean.getBoolean("flashbacknh.dev");
    }

    private final Minecraft mc = Minecraft.getMinecraft();
    private final File dir = new File(mc.mcDataDir, "fbnh-dev");
    private final File commands = new File(dir, "commands.txt");
    private final File results = new File(dir, "results.log");
    private final Deque<String> pending = new ArrayDeque<>();
    private long readOffset;
    private long nextPoll;
    private long waitUntil;
    private long clockBase;
    private String waitCondition;
    private long waitDeadline;
    private long lastFrame;

    public DevDriver() {
        dir.mkdirs();
        // commands left over from an earlier run must not execute again
        readOffset = commands.exists() ? commands.length() : 0;
        log("driver ready");
    }

    /**
     * Writes the state of every tile entity without a description packet, sorted, to compare a replay with the game.
     */
    private void dumpTiles(String name, int blockX, int blockZ) throws IOException {
        List<String> lines = new ArrayList<>();
        for (int cx = (blockX >> 4) - 40; cx <= (blockX >> 4) + 40; cx++) {
            for (int cz = (blockZ >> 4) - 40; cz <= (blockZ >> 4) + 40; cz++) {
                net.minecraft.world.chunk.Chunk chunk = mc.theWorld.getChunkProvider()
                    .provideChunk(cx, cz);
                if (chunk == null || chunk instanceof net.minecraft.world.chunk.EmptyChunk) continue;
                for (Object o : new ArrayList<Object>(chunk.chunkTileEntityMap.values())) {
                    net.minecraft.tileentity.TileEntity te = (net.minecraft.tileentity.TileEntity) o;
                    if (te.isInvalid() || te.getDescriptionPacket() != null) continue;
                    net.minecraft.nbt.NBTTagCompound tag = new net.minecraft.nbt.NBTTagCompound();
                    te.writeToNBT(tag);
                    lines.add(te.xCoord + " " + te.yCoord + " " + te.zCoord + " " + tag);
                }
            }
        }
        java.util.Collections.sort(lines);
        try (PrintWriter w = new PrintWriter(new File(dir, "tiles_" + name + ".txt"))) {
            for (String line : lines) w.println(line);
        }
        log("tiledump " + name + " " + lines.size());
    }

    /**
     * wear <baubles|backhand|galacticraft|adventurebackpack> <slot> <modid:item> <meta>: puts an item where that mod
     * keeps worn items, on the integrated server, so the mod syncs it the way it would in play.
     */
    private void wear(final String[] a) {
        final String name = mc.thePlayer.getCommandSenderName();
        final int slot = Integer.parseInt(a[2]);
        final net.minecraft.item.ItemStack stack;
        if (a[3].equals("none")) stack = null;
        else {
            String[] id = a[3].split(":", 2);
            net.minecraft.item.Item item = cpw.mods.fml.common.registry.GameRegistry.findItem(id[0], id[1]);
            if (item == null) {
                log("wear: no item " + a[3]);
                return;
            }
            stack = new net.minecraft.item.ItemStack(item, 1, Integer.parseInt(a[4]));
        }
        com.flurben.flashbacknh.util.ServerTasks.schedule(() -> {
            try {
                net.minecraft.entity.player.EntityPlayerMP p = net.minecraft.server.MinecraftServer.getServer()
                    .getConfigurationManager()
                    .func_152612_a(name);
                switch (a[1]) {
                    case "baubles": {
                        Object inv = Class.forName("baubles.common.lib.PlayerHandler")
                            .getMethod("getPlayerBaubles", net.minecraft.entity.player.EntityPlayer.class)
                            .invoke(null, p);
                        ((net.minecraft.inventory.IInventory) inv).setInventorySlotContents(slot, stack);
                        inv.getClass()
                            .getMethod("syncSlotToClients", int.class)
                            .invoke(inv, slot);
                        break;
                    }
                    case "backhand":
                        Class.forName("xonin.backhand.api.core.BackhandUtils")
                            .getMethod(
                                "setPlayerOffhandItem",
                                net.minecraft.entity.player.EntityPlayer.class,
                                net.minecraft.item.ItemStack.class)
                            .invoke(null, p, stack);
                        break;
                    case "galacticraft": {
                        Object stats = Class.forName("micdoodle8.mods.galacticraft.core.entities.player.GCPlayerStats")
                            .getMethod("get", net.minecraft.entity.player.EntityPlayerMP.class)
                            .invoke(null, p);
                        Object inv = stats.getClass()
                            .getField("extendedInventory")
                            .get(stats);
                        ((net.minecraft.inventory.IInventory) inv).setInventorySlotContents(slot, stack);
                        break;
                    }
                    case "adventurebackpack": {
                        Class<?> prop = Class
                            .forName("com.darkona.adventurebackpack.playerProperties.BackpackProperty");
                        Object bp = prop.getMethod("get", net.minecraft.entity.player.EntityPlayer.class)
                            .invoke(null, p);
                        prop.getMethod("setWearable", net.minecraft.item.ItemStack.class)
                            .invoke(bp, stack);
                        prop.getMethod("sync", net.minecraft.entity.player.EntityPlayer.class)
                            .invoke(null, p);
                        break;
                    }
                    case "cosmetic":
                    case "hidearmor": {
                        // cosmetic <slot> <item> <meta>: over the real armor; hidearmor <slot> <item|none>: none shows
                        // it
                        Object man = Class.forName("lain.mods.cos.CosmeticArmorReworked")
                            .getField("invMan")
                            .get(null);
                        Object inv = man.getClass()
                            .getMethod("getCosArmorInventory", java.util.UUID.class)
                            .invoke(man, p.getUniqueID());
                        if (a[1].equals("cosmetic"))
                            ((net.minecraft.inventory.IInventory) inv).setInventorySlotContents(slot, stack);
                        else inv.getClass()
                            .getMethod("setSkinArmor", int.class, boolean.class)
                            .invoke(inv, slot, stack != null);
                        ((net.minecraft.inventory.IInventory) inv).markDirty();
                        break;
                    }
                    case "armor":
                        p.inventory.armorInventory[slot] = stack;
                        break;
                    case "backpack": {
                        // the worn (personal) backpack of the Backpacks mod
                        Class<?> save = Class.forName("de.eydamos.backpack.saves.PlayerSave");
                        Object ps = save.getConstructor(net.minecraft.entity.player.EntityPlayer.class)
                            .newInstance(p);
                        save.getMethod("setPersonalBackpack", net.minecraft.item.ItemStack.class)
                            .invoke(ps, stack);
                        save.getMethod("save")
                            .invoke(ps);
                        break;
                    }
                    default:
                        log("wear: unknown " + a[1]);
                        return;
                }
                log("wear " + a[1] + " " + slot + " " + stack);
            } catch (Throwable t) {
                log("wear failed: " + t);
            }
        });
    }

    /** Writes a summary of every chunk and entity, to compare two ways of arriving at the same tick. */
    private void dumpWorld(String name, int blockX, int blockZ) throws IOException {
        long start = System.nanoTime();
        List<String> lines = new ArrayList<>();
        for (int cx = (blockX >> 4) - 40; cx <= (blockX >> 4) + 40; cx++) {
            for (int cz = (blockZ >> 4) - 40; cz <= (blockZ >> 4) + 40; cz++) {
                net.minecraft.world.chunk.Chunk chunk = mc.theWorld.getChunkProvider()
                    .provideChunk(cx, cz);
                if (chunk == null || chunk instanceof net.minecraft.world.chunk.EmptyChunk) continue;
                long blocks = 17, sky = 17, block = 17;
                for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 0; y < 256; y++) {
                    blocks = blocks * 31 + net.minecraft.block.Block.getIdFromBlock(chunk.getBlock(x, y, z)) * 16
                        + chunk.getBlockMetadata(x, y, z);
                    sky = sky * 31 + chunk.getSavedLightValue(net.minecraft.world.EnumSkyBlock.Sky, x, y, z);
                    block = block * 31 + chunk.getSavedLightValue(net.minecraft.world.EnumSkyBlock.Block, x, y, z);
                }
                List<String> tiles = new ArrayList<>();
                for (Object o : new ArrayList<Object>(chunk.chunkTileEntityMap.values())) {
                    net.minecraft.tileentity.TileEntity te = (net.minecraft.tileentity.TileEntity) o;
                    if (te.isInvalid()) continue;
                    net.minecraft.nbt.NBTTagCompound tag = new net.minecraft.nbt.NBTTagCompound();
                    te.writeToNBT(tag);
                    tiles.add(te.xCoord + " " + te.yCoord + " " + te.zCoord + " " + tag);
                }
                java.util.Collections.sort(tiles);
                lines.add(
                    "C " + cx
                        + " "
                        + cz
                        + " blocks="
                        + blocks
                        + " tiles="
                        + tiles.size()
                        + " sky="
                        + sky
                        + " block="
                        + block);
                for (String tile : tiles) lines.add("T " + cx + " " + cz + " " + tile);
            }
        }
        for (Object o : mc.theWorld.loadedEntityList) {
            Entity e = (Entity) o;
            if (e instanceof CameraEntity) continue;
            lines.add(
                String.format(
                    "E %d %s %.3f %.3f %.3f %.1f dead=%s",
                    e.getEntityId(),
                    e.getClass()
                        .getSimpleName(),
                    e.posX,
                    e.posY,
                    e.posZ,
                    e.rotationYaw,
                    e.isDead));
        }
        lines.add(
            String.format(
                "W time=%d rain=%.2f thunder=%.2f raining=%s objectives=%d teams=%d",
                mc.theWorld.getWorldTime(),
                mc.theWorld.getRainStrength(1f),
                mc.theWorld.getWeightedThunderStrength(1f),
                mc.theWorld.getWorldInfo()
                    .isRaining(),
                mc.theWorld.getScoreboard()
                    .getScoreObjectives()
                    .size(),
                mc.theWorld.getScoreboard()
                    .getTeams()
                    .size()));
        java.util.Collections.sort(lines);
        try (PrintWriter w = new PrintWriter(new File(dir, "world_" + name + ".txt"))) {
            for (String line : lines) w.println(line);
        }
        log("worlddump " + name + " " + lines.size() + " in " + (System.nanoTime() - start) / 1_000_000L + " ms");
    }

    private void log(String line) {
        FlashbackNH.LOG.info("[dev] {}", line);
        try (PrintWriter w = new PrintWriter(new FileWriter(results, true))) {
            w.println(System.currentTimeMillis() + " " + line);
        } catch (IOException ignored) {}
    }

    @SubscribeEvent
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        long frameNow = System.nanoTime();
        if (lastFrame != 0 && mc.theWorld != null && frameNow - lastFrame > 100_000_000L) {
            log("long frame " + (frameNow - lastFrame) / 1_000_000L + " ms");
        }
        lastFrame = frameNow;
        try {
            poll();
            step();
        } catch (Throwable t) {
            FlashbackNH.LOG.error("[dev] command failed", t);
            log("ERROR " + t);
        }
    }

    private int walkTicks;
    private net.minecraft.util.MovementInput savedInput;
    private int digX, digY, digZ, digTicks;

    /**
     * Walking and digging through the player's own movement and block breaking, every tick, as a held key would. Keys
     * pressed by the harness do not stay down while the window is not focused.
     */
    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START || mc.thePlayer == null || mc.playerController == null) return;
        if (walkTicks > 0 && --walkTicks == 0 && savedInput != null) {
            mc.thePlayer.movementInput = savedInput;
            savedInput = null;
            log(
                "walked to "
                    + String.format("%.2f %.2f %.2f", mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ));
        }
        if (digTicks > 0) {
            // the game's own digging, which runs only while the attack key is held in a focused window
            int attack = mc.gameSettings.keyBindAttack.getKeyCode();
            digTicks--;
            if (mc.theWorld.isAirBlock(digX, digY, digZ) || digTicks == 0) {
                log(
                    mc.theWorld.isAirBlock(digX, digY, digZ) ? "dug " + digX + " " + digY + " " + digZ
                        : "dig stopped before the block broke");
                digTicks = 0;
                KeyBinding.setKeyBindState(attack, false);
                mc.inGameHasFocus = false;
                return;
            }
            mc.inGameHasFocus = true;
            KeyBinding.setKeyBindState(attack, true);
        }
    }

    @SubscribeEvent
    public void onGuiOpen(net.minecraftforge.client.event.GuiOpenEvent event) {
        FlashbackNH.LOG.info(
            "[dev] gui -> {}",
            event.gui == null ? "null"
                : event.gui.getClass()
                    .getName());
    }

    private void poll() throws IOException {
        long now = System.currentTimeMillis();
        if (now < nextPoll) return;
        nextPoll = now + 100;
        if (!commands.exists() || commands.length() <= readOffset) return;
        try (RandomAccessFile f = new RandomAccessFile(commands, "r")) {
            f.seek(readOffset);
            String line;
            while ((line = f.readLine()) != null) {
                String s = line.trim();
                if (!s.isEmpty() && !s.startsWith("#")) pending.add(s);
            }
            readOffset = f.getFilePointer();
        }
    }

    private void step() throws Exception {
        long now = System.currentTimeMillis();
        if (now < waitUntil) return;
        if (waitCondition != null) {
            if (!check(waitCondition)) {
                if (now < waitDeadline) return;
                log("TIMEOUT waiting for " + waitCondition + " | " + state());
            } else {
                log("reached " + waitCondition);
            }
            waitCondition = null;
        }
        // one command per frame, except pure waits
        String cmd = pending.poll();
        if (cmd == null) return;
        log("> " + cmd);
        run(cmd);
    }

    private boolean check(String c) {
        switch (c) {
            case "world":
                return mc.theWorld != null && mc.thePlayer != null && mc.currentScreen == null;
            case "noworld":
                return mc.theWorld == null;
            case "replay":
                return ReplayHandler.isReplaying() && mc.theWorld != null;
            case "noreplay":
                return !ReplayHandler.isReplaying();
            case "noexport":
                return !Exporter.isExporting();
            case "chunks":
                return ChunkWaiter.isComplete();
            case "finishedsaving":
                return true;
            default:
                if (c.startsWith("gui:")) {
                    String name = c.substring(4);
                    GuiScreen s = mc.currentScreen;
                    return s == null ? name.equals("none")
                        : s.getClass()
                            .getSimpleName()
                            .equals(name);
                }
                if (c.startsWith("tick:")) {
                    ReplayHandler h = ReplayHandler.get();
                    return h != null && h.getCurrentTick() >= Integer.parseInt(c.substring(5));
                }
                if (c.startsWith("rec:")) {
                    Recorder r = RecordingManager.INSTANCE.getCurrent();
                    return r != null && r.getTicks() >= Integer.parseInt(c.substring(4));
                }
                if (c.startsWith("file:")) {
                    return new File(mc.mcDataDir, c.substring(5)).exists();
                }
                throw new IllegalArgumentException("Unknown condition " + c);
        }
    }

    private void run(String line) throws Exception {
        String[] a = line.split("\\s+");
        ReplayHandler h = ReplayHandler.get();
        switch (a[0]) {
            case "wait":
                waitUntil = System.currentTimeMillis() + Long.parseLong(a[1]);
                break;
            case "until":
                waitCondition = a[1];
                waitDeadline = System.currentTimeMillis() + (a.length > 2 ? Long.parseLong(a[2]) : 120000);
                break;
            case "clock":
                clockBase = System.currentTimeMillis();
                break;
            case "at":
                waitUntil = clockBase + Long.parseLong(a[1]);
                break;
            case "state":
                log(state());
                break;
            case "shot":
                screenshot(a[1]);
                break;
            case "world": {
                // world <folder> [flat|default] [creative|survival]
                WorldType type = a.length > 2 && a[2].equals("default") ? WorldType.DEFAULT : WorldType.FLAT;
                WorldSettings.GameType mode = a.length > 3 && a[3].equals("survival") ? WorldSettings.GameType.SURVIVAL
                    : WorldSettings.GameType.CREATIVE;
                WorldSettings settings = new WorldSettings(12345L, mode, true, false, type);
                settings.func_82750_a("");
                settings.enableCommands();
                mc.launchIntegratedServer(a[1], a[1], settings);
                break;
            }
            case "leave":
                if (mc.theWorld != null) mc.theWorld.sendQuittingDisconnectingPacket();
                mc.loadWorld(null);
                mc.displayGuiScreen(new GuiMainMenu());
                break;
            case "connect":
                cpw.mods.fml.client.FMLClientHandler.instance()
                    .setupServerList();
                cpw.mods.fml.client.FMLClientHandler.instance()
                    .connectToServer(
                        new net.minecraft.client.gui.GuiMainMenu(),
                        new net.minecraft.client.multiplayer.ServerData("test", a[1] + ":" + a[2]));
                break;
            case "chat":
                mc.thePlayer.sendChatMessage(line.substring(5));
                break;
            case "look":
                mc.thePlayer.rotationYaw = Float.parseFloat(a[1]);
                mc.thePlayer.rotationPitch = Float.parseFloat(a[2]);
                break;
            case "key":
                key(a[1], a[2].equals("down"));
                break;
            case "view":
                mc.gameSettings.thirdPersonView = Integer.parseInt(a[1]);
                break;
            case "wear":
                wear(a);
                break;
            case "clone": {
                // clone <dx> <dz>: a remote player like the local one, the way other players look in multiplayer
                net.minecraft.client.entity.EntityOtherPlayerMP c = new net.minecraft.client.entity.EntityOtherPlayerMP(
                    mc.theWorld,
                    mc.thePlayer.getGameProfile());
                c.setPositionAndRotation(
                    mc.thePlayer.posX + Double.parseDouble(a[1]),
                    mc.thePlayer.boundingBox.minY,
                    mc.thePlayer.posZ + Double.parseDouble(a[2]),
                    mc.thePlayer.rotationYaw,
                    0);
                c.rotationYawHead = mc.thePlayer.rotationYaw;
                for (int s = 0; s < 5; s++) c.setCurrentItemOrArmor(s, mc.thePlayer.getEquipmentInSlot(s));
                mc.theWorld.addEntityToWorld(-777, c);
                break;
            }
            case "select":
                // select <track> <tick>: the editor's keyframe, shown in the inspector
                log(
                    "select " + ((com.flurben.flashbacknh.gui.GuiReplayEditor) mc.currentScreen)
                        .selectKeyframe(TrackType.valueOf(a[1].toUpperCase()), Integer.parseInt(a[2])));
                break;
            case "ease": {
                // ease <track> <tick> <in> <out>, as fractions
                com.flurben.flashbacknh.editor.Keyframe k = ReplayHandler.get().editor
                    .track(TrackType.valueOf(a[1].toUpperCase()))
                    .at(Integer.parseInt(a[2]));
                k.easeIn = Double.parseDouble(a[3]);
                k.easeOut = Double.parseDouble(a[4]);
                ReplayHandler.get()
                    .markEditorDirty();
                break;
            }
            case "history":
                log("history " + ReplayHandler.get().history.describe());
                break;
            case "kfcount":
                log(
                    "kfcount "
                        + ReplayHandler.get().editor.track(TrackType.valueOf(a[1].toUpperCase())).keyframes.size());
                break;
            case "worn":
                for (Object o : mc.theWorld.playerEntities) {
                    net.minecraft.entity.player.EntityPlayer p = (net.minecraft.entity.player.EntityPlayer) o;
                    log(
                        "worn " + p.getCommandSenderName()
                            + " "
                            + p.getEntityId()
                            + " "
                            + com.flurben.flashbacknh.compat.WornItems.save(p));
                }
                break;
            case "place": {
                // place <x> <y> <z> <side>: uses the held item on that face of the block, as a right click would
                int x = Integer.parseInt(a[1]), y = Integer.parseInt(a[2]), z = Integer.parseInt(a[3]);
                // some mods find the face again from where the player looks, so look at it
                net.minecraftforge.common.util.ForgeDirection face = net.minecraftforge.common.util.ForgeDirection
                    .getOrientation(Integer.parseInt(a[4]));
                double dx = x + 0.5 + face.offsetX * 0.5 - mc.thePlayer.posX;
                double dy = y + 0.5 + face.offsetY * 0.5 - mc.thePlayer.posY;
                double dz = z + 0.5 + face.offsetZ * 0.5 - mc.thePlayer.posZ;
                mc.thePlayer.rotationYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
                mc.thePlayer.rotationPitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
                boolean done = mc.playerController.onPlayerRightClick(
                    mc.thePlayer,
                    mc.theWorld,
                    mc.thePlayer.getHeldItem(),
                    x,
                    y,
                    z,
                    Integer.parseInt(a[4]),
                    net.minecraft.util.Vec3.createVectorHelper(x + 0.5, y + 0.5, z + 0.5));
                log("place " + line.substring(6) + " " + done);
                break;
            }
            case "walk": {
                // walk <ticks>: forward, through the player's movement input
                walkTicks = Integer.parseInt(a[1]);
                if (savedInput == null) savedInput = mc.thePlayer.movementInput;
                mc.thePlayer.movementInput = new net.minecraft.util.MovementInput() {

                    @Override
                    public void updatePlayerMoveState() {
                        moveForward = 1f;
                        moveStrafe = 0f;
                        jump = false;
                        sneak = false;
                    }
                };
                break;
            }
            case "dig": {
                // dig <x> <y> <z> [ticks]: looks at the block and breaks it the way holding the attack key does
                digX = Integer.parseInt(a[1]);
                digY = Integer.parseInt(a[2]);
                digZ = Integer.parseInt(a[3]);
                digTicks = a.length > 4 ? Integer.parseInt(a[4]) : 200;
                double dx = digX + 0.5 - mc.thePlayer.posX;
                double dy = digY + 0.5 - mc.thePlayer.posY;
                double dz = digZ + 0.5 - mc.thePlayer.posZ;
                mc.thePlayer.rotationYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
                mc.thePlayer.rotationPitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
                break;
            }
            case "rec":
                record(a);
                break;
            case "gui":
                gui(a, line);
                break;
            case "open":
                ReplayHandler.open(replayFile(a[1]));
                break;
            case "tiledump":
                dumpTiles(a[1], Integer.parseInt(a[2]), Integer.parseInt(a[3]));
                break;
            case "listreplays":
                log(
                    Arrays.toString(
                        RecordingManager.replaysDir()
                            .list()));
                break;
            case "exit":
                h.exit();
                break;
            case "play":
                h.setPaused(false);
                break;
            case "pause":
                h.setPaused(true);
                break;
            case "speed":
                h.setSpeed(Float.parseFloat(a[1]));
                break;
            case "seek":
                h.seek(Integer.parseInt(a[1]));
                break;
            case "seekreload":
                h.seekReloading(Integer.parseInt(a[1]));
                break;
            case "worlddump":
                dumpWorld(a[1], Integer.parseInt(a[2]), Integer.parseInt(a[3]));
                break;
            case "camera":
                h.getCamera()
                    .setCameraPosition(
                        Double.parseDouble(a[1]),
                        Double.parseDouble(a[2]),
                        Double.parseDouble(a[3]),
                        Float.parseFloat(a[4]),
                        Float.parseFloat(a[5]));
                break;
            case "spectate":
                spectate(h, a);
                break;
            case "kf":
                keyframe(h, a);
                break;
            case "visual":
                visual(h, a);
                break;
            case "armorhide":
                armorHide(h, a);
                break;
            case "export":
                export(h, a);
                break;
            case "pausemenu":
                mc.displayInGameMenu();
                break;
            case "dim": {
                // moves the player to another dimension through the integrated server
                final int target = Integer.parseInt(a[1]);
                final String name = mc.thePlayer.getCommandSenderName();
                com.flurben.flashbacknh.util.ServerTasks.schedule(() -> {
                    net.minecraft.entity.player.EntityPlayerMP player = net.minecraft.server.MinecraftServer.getServer()
                        .getConfigurationManager()
                        .func_152612_a(name);
                    if (player != null) player.travelToDimension(target);
                });
                break;
            }
            case "srv": {
                // srv <command>: runs a command on the integrated server as the player and logs its replies
                final String name = mc.thePlayer.getCommandSenderName();
                final String command = line.substring(4)
                    .replace("@me", name);
                com.flurben.flashbacknh.util.ServerTasks.schedule(() -> {
                    net.minecraft.entity.player.EntityPlayerMP player = net.minecraft.server.MinecraftServer.getServer()
                        .getConfigurationManager()
                        .func_152612_a(name);
                    if (player == null) {
                        log("srv: no player");
                        return;
                    }
                    net.minecraft.command.ICommandSender sender = new net.minecraft.command.ICommandSender() {

                        public String getCommandSenderName() {
                            return player.getCommandSenderName();
                        }

                        public net.minecraft.util.IChatComponent func_145748_c_() {
                            return player.func_145748_c_();
                        }

                        public void addChatMessage(net.minecraft.util.IChatComponent c) {
                            log("srv reply: " + c.getUnformattedText());
                        }

                        public boolean canCommandSenderUseCommand(int level, String cmd) {
                            return true;
                        }

                        public net.minecraft.util.ChunkCoordinates getPlayerCoordinates() {
                            return player.getPlayerCoordinates();
                        }

                        public net.minecraft.world.World getEntityWorld() {
                            return player.getEntityWorld();
                        }
                    };
                    int r = net.minecraft.server.MinecraftServer.getServer()
                        .getCommandManager()
                        .executeCommand(sender, command);
                    log("srv " + command + " -> " + r);
                });
                break;
            }
            case "hidegui":
                mc.gameSettings.hideGUI = a[1].equals("on");
                break;
            case "resize":
                ((com.flurben.flashbacknh.mixins.early.AccessorMinecraft) mc)
                    .flashbacknh$resize(Integer.parseInt(a[1]), Integer.parseInt(a[2]));
                break;
            case "shaderreload":
                try {
                    Class.forName("net.coderbot.iris.Iris")
                        .getMethod("reload")
                        .invoke(null);
                } catch (ReflectiveOperationException e) {
                    log("shader reload failed: " + e);
                }
                break;
            case "fmp":
                multipart(a);
                break;
            case "sunotify": {
                // a Server Utilities notification the way its packet hands it over, then how many are queued
                Class<?> handler = Class.forName("serverutils.client.NotificationHandler");
                handler.getMethod("onNotify", net.minecraft.util.IChatComponent.class)
                    .invoke(null, new net.minecraft.util.ChatComponentText("FBNH test notification"));
                java.lang.reflect.Field queue = handler.getDeclaredField("NOTIFICATIONS");
                queue.setAccessible(true);
                java.lang.reflect.Field current = handler.getDeclaredField("currentNotification");
                current.setAccessible(true);
                log(
                    "sunotify queued=" + ((java.util.Collection<?>) queue.get(null)).size()
                        + " showing="
                        + (current.get(null) != null));
                break;
            }
            case "devcape":
                devCape(a[1]);
                break;
            case "capes":
                logCapes();
                break;
            case "rig":
                rig(h, a);
                break;
            case "track":
                track(h, a);
                break;
            case "rigstate":
                rigState(h);
                break;
            case "editorinfo":
                log(
                    String.format(
                        "editorinfo tick=%d speed=%.3f rain=%.3f thunder=%.3f fovkeys=%s screen=%dx%d",
                        h.getCurrentTick(),
                        h.getSpeed(),
                        mc.theWorld.getRainStrength(1.0F),
                        mc.theWorld.getWeightedThunderStrength(1.0F),
                        h.editor.track(TrackType.FOV).keyframes.isEmpty() ? "-"
                            : String.valueOf(h.editor.track(TrackType.FOV).keyframes.get(0).values[0]),
                        mc.currentScreen == null ? 0 : mc.currentScreen.width,
                        mc.currentScreen == null ? 0 : mc.currentScreen.height));
                break;
            case "halt":
                log("halting the JVM to simulate a crash");
                Runtime.getRuntime()
                    .halt(137);
                break;
            case "config":
                for (java.lang.reflect.Field f : com.flurben.flashbacknh.Config.class.getFields())
                    if (f.getType() != net.minecraftforge.common.config.Configuration.class)
                        log("config " + f.getName() + " = " + f.get(null));
                break;
            case "flyspeed":
                h.cameraController.setSpeed(Float.parseFloat(a[1]));
                break;
            case "saveoptions":
                mc.gameSettings.saveOptions();
                break;
            case "cfgedit": {
                // cfgedit <key> <value>: changes the config file on disk, as a text editor would
                java.nio.file.Path f = new File(mc.mcDataDir, "config/flashbacknh.cfg").toPath();
                String text = new String(java.nio.file.Files.readAllBytes(f), java.nio.charset.StandardCharsets.UTF_8);
                String value = line.substring(line.indexOf(a[1]) + a[1].length() + 1);
                String edited = text.replaceAll(
                    "(?m):" + a[1] + "=.*?$",
                    ":" + a[1] + "=" + java.util.regex.Matcher.quoteReplacement(value));
                java.nio.file.Files.write(f, edited.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                log("cfgedit changed " + !edited.equals(text));
                break;
            }
            case "cfgline":
                // cfgline <key>: that setting in the file on disk
                for (String l : java.nio.file.Files
                    .readAllLines(new File(mc.mcDataDir, "config/flashbacknh.cfg").toPath()))
                    if (l.contains(":" + a[1] + "=")) log("cfgline " + l.trim());
                break;
            case "quit":
                mc.shutdown();
                break;
            default:
                log("unknown command: " + line);
        }
    }

    /**
     * fmp place <x> <y> <z> <face|post> <size> <slot> | fmp remove <x> <y> <z> | fmp check <x> <y> <z> | fmp oldformat
     * <true|false>. Place and remove run on the integrated server through Forge Multipart, the way a player does it.
     */
    private void multipart(String[] a) throws Exception {
        if (a[1].equals("oldformat")) {
            com.flurben.flashbacknh.recording.WorldSnapshot.skipMultiparts = Boolean.parseBoolean(a[2]);
            return;
        }
        final int x = Integer.parseInt(a[2]), y = Integer.parseInt(a[3]), z = Integer.parseInt(a[4]);
        final Class<?> coordClass = Class.forName("codechicken.lib.vec.BlockCoord");
        final Object coord = coordClass.getConstructor(int.class, int.class, int.class)
            .newInstance(x, y, z);
        final Class<?> tileCompanion = Class.forName("codechicken.multipart.TileMultipart$");
        final Object tiles = tileCompanion.getField("MODULE$")
            .get(null);
        if (a[1].equals("check")) {
            net.minecraft.tileentity.TileEntity te = mc.theWorld.getTileEntity(x, y, z);
            String parts = "-";
            if (te != null) {
                try {
                    parts = String.valueOf(
                        te.getClass()
                            .getMethod("partList")
                            .invoke(te));
                } catch (NoSuchMethodException ignored) {}
            }
            log(
                "fmp check " + x
                    + ","
                    + y
                    + ","
                    + z
                    + " block="
                    + mc.theWorld.getBlock(x, y, z)
                        .getUnlocalizedName()
                    + " tile="
                    + (te == null ? "none"
                        : te.getClass()
                            .getSimpleName())
                    + " parts="
                    + parts);
            return;
        }
        final String kind = a[1].equals("place") ? a[5] : "";
        final int size = a[1].equals("place") ? Integer.parseInt(a[6]) : 0;
        final int slot = a[1].equals("place") ? Integer.parseInt(a[7]) : 0;
        final boolean place = a[1].equals("place");
        final net.minecraft.world.World world = mc.getIntegratedServer()
            .worldServerForDimension(mc.thePlayer.dimension);
        com.flurben.flashbacknh.util.ServerTasks.schedule(() -> {
            try {
                if (place) {
                    Class<?> materials = Class.forName("codechicken.microblock.BlockMicroMaterial$");
                    String key = (String) materials.getMethod("materialKey", net.minecraft.block.Block.class)
                        .invoke(
                            materials.getField("MODULE$")
                                .get(null),
                            net.minecraft.init.Blocks.stone);
                    Class<?> registry = Class.forName("codechicken.microblock.MicroMaterialRegistry$");
                    int material = (Integer) registry.getMethod("materialID", String.class)
                        .invoke(
                            registry.getField("MODULE$")
                                .get(null),
                            key);
                    Class<?> microClass = Class.forName(
                        "codechicken.microblock." + (kind.equals("post") ? "PostMicroClass$" : "FaceMicroClass$"));
                    Object part = microClass.getMethod("create", boolean.class, int.class)
                        .invoke(
                            microClass.getField("MODULE$")
                                .get(null),
                            false,
                            material);
                    part.getClass()
                        .getMethod("setShape", int.class, int.class)
                        .invoke(part, size, slot);
                    tileCompanion
                        .getMethod(
                            "addPart",
                            net.minecraft.world.World.class,
                            coordClass,
                            Class.forName("codechicken.multipart.TMultiPart"))
                        .invoke(tiles, world, coord, part);
                    log("fmp placed " + kind + " at " + x + "," + y + "," + z);
                } else {
                    Object tile = tileCompanion.getMethod("getTile", net.minecraft.world.World.class, coordClass)
                        .invoke(tiles, world, coord);
                    if (tile == null) {
                        log("fmp no tile at " + x + "," + y + "," + z);
                        return;
                    }
                    Object list = tile.getClass()
                        .getMethod("partList")
                        .invoke(tile);
                    Object first = list.getClass()
                        .getMethod("head")
                        .invoke(list);
                    tile.getClass()
                        .getMethod("remPart", Class.forName("codechicken.multipart.TMultiPart"))
                        .invoke(tile, first);
                    log("fmp removed a part at " + x + "," + y + "," + z);
                }
            } catch (Throwable t) {
                log("fmp failed: " + t);
                FlashbackNH.LOG.warn("fmp dev command failed", t);
            }
        });
    }

    /**
     * Gives the local player a cape the way GregTech or Galacticraft do, through their mixin's setter. "dynamic" makes
     * a texture that only exists on the graphics card, like a downloaded cape.
     */
    private void devCape(String name) throws Exception {
        net.minecraft.util.ResourceLocation location;
        if (name.equals("dynamic")) {
            location = new net.minecraft.util.ResourceLocation("fbnhdev", "dynamic_cape");
            BufferedImage image = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 32; y++) for (int x = 0; x < 64; x++) image.setRGB(x, y, 0xFFFF00FF);
            mc.getTextureManager()
                .loadTexture(location, new net.minecraft.client.renderer.texture.DynamicTexture(image));
        } else {
            location = new net.minecraft.util.ResourceLocation(name);
        }
        for (String setter : new String[] { "gt5u$setCape", "gc$setCape" }) {
            try {
                Method m = mc.thePlayer.getClass()
                    .getMethod(setter, net.minecraft.util.ResourceLocation.class);
                m.invoke(mc.thePlayer, location);
                log("cape set with " + setter + ": " + location);
                return;
            } catch (NoSuchMethodException ignored) {}
        }
        log("no mod cape setter found");
    }

    private void logCapes() {
        for (Object o : mc.theWorld.playerEntities) {
            if (!(o instanceof net.minecraft.client.entity.AbstractClientPlayer) || o instanceof CameraEntity) continue;
            net.minecraft.client.entity.AbstractClientPlayer p = (net.minecraft.client.entity.AbstractClientPlayer) o;
            log(
                "cape " + p.getCommandSenderName()
                    + " "
                    + p.getUniqueID()
                    + " has="
                    + p.func_152122_n()
                    + " location="
                    + p.getLocationCape());
        }
    }

    private Entity firstPlayer() {
        for (Object o : mc.theWorld.loadedEntityList) {
            Entity e = (Entity) o;
            if (e instanceof EntityPlayer && !(e instanceof CameraEntity)) return e;
        }
        return null;
    }

    /** rig <orbit|follow|look_at> <start> <end> [radius or offset] */
    private void rig(ReplayHandler h, String[] a) {
        if (a[1].equals("clear")) {
            h.editor.rigs.clear();
            return;
        }
        Entity target = firstPlayer();
        if (target == null) {
            log("no player for a rig");
            return;
        }
        CameraRig r = new CameraRig();
        r.type = CameraRig.Type.valueOf(a[1].toUpperCase());
        r.target = ReplayHandler.entityKey(target);
        r.targetName = target.getCommandSenderName();
        r.start = Integer.parseInt(a[2]);
        r.end = Integer.parseInt(a[3]);
        boolean fitted = h.fitRigToCamera(r);
        if (a.length > 4) {
            r.radius = Double.parseDouble(a[4]);
            r.offsetForward = -Double.parseDouble(a[4]);
            r.offsetRight = 0;
            r.offsetUp = 2;
        }
        r.smoothing = 0;
        h.editor.rigs.add(r);
        log("rig " + r.type + " on " + r.targetName + " fitted=" + fitted + " radius=" + r.radius);
    }

    /**
     * track add <x> <y> <z> | aim [shape] [color] | hide (the last one in exports) | depth (shrink and hide all) |
     * list: tracking markers
     */
    private void track(ReplayHandler h, String[] a) {
        List<TrackingMarker> all = h.editor.trackingMarkers;
        if (a[1].equals("list")) {
            for (TrackingMarker m : all) log("track " + new com.google.gson.Gson().toJson(m));
            return;
        }
        if (a[1].equals("hide")) {
            all.get(all.size() - 1).visible = false;
            return;
        }
        if (a[1].equals("depth")) {
            for (TrackingMarker m : all) m.shrink = m.hide = true;
            return;
        }
        TrackingMarker m = new TrackingMarker();
        m.name = "T" + (all.size() + 1);
        if (a[1].equals("add")) {
            m.dimension = mc.theWorld.provider.dimensionId;
            m.x = Double.parseDouble(a[2]);
            m.y = Double.parseDouble(a[3]);
            m.z = Double.parseDouble(a[4]);
        } else if (h.aimTrackingMarker(m)) {
            if (a.length > 2) m.shape = TrackingMarker.Shape.valueOf(a[2].toUpperCase());
            if (a.length > 3) m.color = TrackingMarker.Color.valueOf(a[3].toUpperCase());
        } else {
            throw new IllegalStateException("Nothing to aim at");
        }
        all.add(m);
        h.markEditorDirty();
    }

    private void rigState(ReplayHandler h) {
        CameraEntity cam = h.getCamera();
        Entity target = firstPlayer();
        CameraRig rig = h.rigAt(h.getReplayTime());
        if (cam == null || target == null) {
            log("rigstate: no camera or target");
            return;
        }
        double feetY = target.posY - target.yOffset;
        double dx = cam.posX - target.posX, dz = cam.posZ - target.posZ;
        double[] look = CameraRig
            .lookAt(cam.posX, cam.posY, cam.posZ, target.posX, feetY + target.height * 0.85, target.posZ);
        log(
            String.format(
                "rigstate tick=%d rig=%s cam=%.2f,%.2f,%.2f yaw=%.1f pitch=%.1f target=%.2f,%.2f,%.2f horiz=%.2f up=%.2f lookErr=%.2f,%.2f",
                h.getCurrentTick(),
                rig == null ? "none" : rig.type,
                cam.posX,
                cam.posY,
                cam.posZ,
                cam.rotationYaw,
                cam.rotationPitch,
                target.posX,
                feetY,
                target.posZ,
                Math.sqrt(dx * dx + dz * dz),
                cam.posY - feetY,
                net.minecraft.util.MathHelper.wrapAngleTo180_double(cam.rotationYaw - look[0]),
                cam.rotationPitch - look[1]));
    }

    private File replayFile(String name) {
        File[] files = RecordingManager.replaysDir()
            .listFiles();
        if (files == null || files.length == 0) throw new IllegalStateException("No replays");
        if (name.startsWith("named")) {
            // by name, newest first: names end in the time the recording was made, which saving edits does not change
            File[] sorted = files.clone();
            Arrays.sort(
                sorted,
                (x, y) -> y.getName()
                    .compareTo(x.getName()));
            return sorted[Math.min(Integer.parseInt(name.substring(5)), sorted.length - 1)];
        }
        if (name.equals("newest")) {
            File best = files[0];
            for (File f : files) if (f.lastModified() > best.lastModified()) best = f;
            return best;
        }
        for (File f : files) if (f.getName()
            .contains(name)) return f;
        throw new IllegalArgumentException("No replay matching " + name);
    }

    private void key(String name, boolean down) {
        KeyBinding binding;
        switch (name) {
            case "forward":
                binding = mc.gameSettings.keyBindForward;
                break;
            case "back":
                binding = mc.gameSettings.keyBindBack;
                break;
            case "left":
                binding = mc.gameSettings.keyBindLeft;
                break;
            case "right":
                binding = mc.gameSettings.keyBindRight;
                break;
            case "jump":
                binding = mc.gameSettings.keyBindJump;
                break;
            case "sneak":
                binding = mc.gameSettings.keyBindSneak;
                break;
            case "sprint":
                binding = mc.gameSettings.keyBindSprint;
                break;
            case "attack":
                binding = mc.gameSettings.keyBindAttack;
                break;
            case "use":
                binding = mc.gameSettings.keyBindUseItem;
                break;
            default:
                throw new IllegalArgumentException(name);
        }
        KeyBinding.setKeyBindState(binding.getKeyCode(), down);
        if (down) KeyBinding.onTick(binding.getKeyCode());
    }

    private void record(String[] a) {
        RecordingManager rm = RecordingManager.INSTANCE;
        switch (a[1]) {
            case "start":
                rm.start();
                break;
            case "pause":
                rm.togglePause();
                break;
            case "finish":
                rm.finish();
                break;
            case "cancel":
                rm.cancel();
                break;
            case "marker":
                rm.addMarker(Integer.parseInt(a[2]));
                break;
            default:
                throw new IllegalArgumentException(a[1]);
        }
    }

    private static final String[] N_MOUSE_CLICKED = { "mouseClicked", "func_73864_a" };
    private static final String[] N_MOUSE_UP = { "mouseMovedOrUp", "func_146286_b" };
    private static final String[] N_MOUSE_DRAG = { "mouseClickMove", "func_146273_a" };
    private static final String[] N_KEY_TYPED = { "keyTyped", "func_73869_a" };

    private void gui(String[] a, String line) throws Exception {
        GuiScreen s = mc.currentScreen;
        if (s == null) throw new IllegalStateException("No screen open");
        switch (a[1]) {
            case "name":
                log(
                    s.getClass()
                        .getName());
                break;
            case "buttons": {
                List<String> names = new ArrayList<>();
                for (Object o : screenButtons(s)) names.add(((GuiButton) o).displayString);
                log(names.toString());
                break;
            }
            case "press": {
                // press a vanilla style button by its label, through the normal click path
                String label = line.substring(line.indexOf("press") + 6);
                for (Object o : screenButtons(s)) {
                    GuiButton b = (GuiButton) o;
                    if (b.displayString.equals(label)) {
                        click(s, b.xPosition + b.width / 2, b.yPosition + 10, 0);
                        return;
                    }
                }
                log("no button: " + label);
                break;
            }
            case "click":
                click(s, Integer.parseInt(a[2]), Integer.parseInt(a[3]), a.length > 4 ? Integer.parseInt(a[4]) : 0);
                break;
            case "clickb": {
                // negative coordinates count from the right and bottom edges, for the editor's panels and timeline
                int cx = Integer.parseInt(a[2]), cy = Integer.parseInt(a[3]);
                click(
                    s,
                    cx < 0 ? s.width + cx : cx,
                    cy < 0 ? s.height + cy : cy,
                    a.length > 4 ? Integer.parseInt(a[4]) : 0);
                break;
            }
            case "drag": {
                // drag x y for a button that is already held
                Method m = ReflectionHelper
                    .findMethod(GuiScreen.class, s, N_MOUSE_DRAG, int.class, int.class, int.class, long.class);
                m.invoke(s, Integer.parseInt(a[2]), Integer.parseInt(a[3]), 0, 100L);
                break;
            }
            case "down": {
                Method m = ReflectionHelper
                    .findMethod(GuiScreen.class, s, N_MOUSE_CLICKED, int.class, int.class, int.class);
                m.invoke(s, Integer.parseInt(a[2]), Integer.parseInt(a[3]), 0);
                break;
            }
            case "up": {
                Method m = ReflectionHelper.findMethod(GuiScreen.class, s, N_MOUSE_UP, int.class, int.class, int.class);
                m.invoke(s, Integer.parseInt(a[2]), Integer.parseInt(a[3]), 0);
                break;
            }
            case "key": {
                // key <LWJGL key name> [char]
                int code = Keyboard.getKeyIndex(a[2]);
                char c = a.length > 3 ? a[3].charAt(0) : 0;
                Method m = ReflectionHelper.findMethod(GuiScreen.class, s, N_KEY_TYPED, char.class, int.class);
                m.invoke(s, c, code);
                break;
            }
            case "close":
                mc.displayGuiScreen(null);
                break;
            case "config":
                mc.displayGuiScreen(new com.flurben.flashbacknh.gui.ConfigGuiFactory.ConfigScreen(s));
                break;
            case "export":
                mc.displayGuiScreen(new com.flurben.flashbacknh.gui.GuiExport(s));
                break;
            case "invoke": {
                // no-argument method of the current screen, for shortcuts that read the real modifier keys
                Method m = s.getClass()
                    .getDeclaredMethod(a[2]);
                m.setAccessible(true);
                m.invoke(s);
                break;
            }
            default:
                throw new IllegalArgumentException(a[1]);
        }
    }

    private void click(GuiScreen s, int x, int y, int button) throws Exception {
        Method down = ReflectionHelper.findMethod(GuiScreen.class, s, N_MOUSE_CLICKED, int.class, int.class, int.class);
        down.invoke(s, x, y, button);
        Method up = ReflectionHelper.findMethod(GuiScreen.class, s, N_MOUSE_UP, int.class, int.class, int.class);
        // the screen may have changed
        if (mc.currentScreen == s) up.invoke(s, x, y, button);
    }

    private static List<?> screenButtons(GuiScreen s) {
        return ReflectionHelper.getPrivateValue(GuiScreen.class, s, "buttonList", "field_146292_n");
    }

    private void spectate(ReplayHandler h, String[] a) {
        if (a[1].equals("off")) {
            h.stopSpectating();
            return;
        }
        for (Object o : mc.theWorld.loadedEntityList) {
            Entity e = (Entity) o;
            if (e instanceof EntityPlayer && !(e instanceof CameraEntity)) {
                h.spectate(e);
                log("spectating " + e.getCommandSenderName());
                return;
            }
        }
        log("no player to spectate");
    }

    private void keyframe(ReplayHandler h, String[] a) {
        // kf camera <tick> x y z yaw pitch roll [interp] | kf fov <tick> v | kf time <tick> v | kf speed <tick> v
        // | kf shake <tick> v | kf clear
        if (a[1].equals("clear")) {
            for (TrackType t : TrackType.values()) h.editor.track(t).keyframes.clear();
            return;
        }
        TrackType type = TrackType.valueOf(a[1].toUpperCase());
        int tick = Integer.parseInt(a[2]);
        int n = type.channels.length;
        double[] values = new double[n];
        for (int i = 0; i < n; i++) values[i] = Double.parseDouble(a[3 + i]);
        Interpolation interp = a.length > 3 + n ? Interpolation.valueOf(a[3 + n]) : Interpolation.SMOOTH;
        h.editor.track(type)
            .put(tick, values, interp);
        h.markEditorDirty();
    }

    private void visual(ReplayHandler h, String[] a) throws Exception {
        Visuals v = h.editor.visuals;
        java.lang.reflect.Field f = Visuals.class.getField(a[1]);
        Class<?> t = f.getType();
        if (t == boolean.class) f.setBoolean(v, Boolean.parseBoolean(a[2]));
        else if (t == float.class) f.setFloat(v, Float.parseFloat(a[2]));
        else if (t == int.class) f.setInt(v, Integer.parseInt(a[2]));
        else f.set(v, Visuals.Weather.valueOf(a[2]));
    }

    /** armorhide <player|mob> <bits>: which armor slots of the nearest player or mob in armor are not drawn. */
    private void armorHide(ReplayHandler h, String[] a) {
        Entity target = null;
        for (Object o : mc.theWorld.loadedEntityList) {
            Entity e = (Entity) o;
            if (e instanceof CameraEntity || !(e instanceof net.minecraft.entity.EntityLivingBase)) continue;
            if ((e instanceof EntityPlayer) != a[1].equals("player")) continue;
            net.minecraft.entity.EntityLivingBase l = (net.minecraft.entity.EntityLivingBase) e;
            if (l.getEquipmentInSlot(4) == null && l.getEquipmentInSlot(1) == null) continue;
            if (target == null || e.getDistanceSqToEntity(h.getCamera()) < target.getDistanceSqToEntity(h.getCamera()))
                target = e;
        }
        if (target == null) {
            log("armorhide: no " + a[1]);
            return;
        }
        int bits = Integer.parseInt(a[2]);
        for (int slot = 0; slot < 4; slot++) {
            if (h.isArmorHidden(target, slot) != ((bits >> slot & 1) != 0)) h.toggleArmor(target, slot);
        }
        log("armorhide " + target.getCommandSenderName() + " " + h.editor.visuals.hiddenArmor);
    }

    private void export(ReplayHandler h, String[] a) throws Exception {
        // export <MP4|PNG|...> <name> <start> <end> <w> <h> <fps>
        ExportSettings s = new ExportSettings();
        s.format = FFmpegEncoder.Format.parse(a[1]);
        s.startTick = Integer.parseInt(a[3]);
        s.endTick = Integer.parseInt(a[4]);
        s.width = Integer.parseInt(a[5]);
        s.height = Integer.parseInt(a[6]);
        s.fps = Integer.parseInt(a[7]);
        s.preset = a.length > 8 ? a[8] : "veryfast";
        File outDir = new File(RecordingManager.rootDir(), "exports");
        outDir.mkdirs();
        s.output = new File(outDir, a[2] + (s.format == FFmpegEncoder.Format.PNG ? "" : "." + s.format.extension));
        // further arguments set settings by name: mp4Layout=FRAGMENTED, ...
        for (int i = 9; i < a.length; i++) {
            String[] kv = a[i].split("=", 2);
            java.lang.reflect.Field f = ExportSettings.class.getField(kv[0]);
            Class<?> t = f.getType();
            if (t == int.class) f.setInt(s, Integer.parseInt(kv[1]));
            else if (t == boolean.class) f.setBoolean(s, Boolean.parseBoolean(kv[1]));
            else if (t.isEnum()) f.set(s, Enum.valueOf(t.asSubclass(Enum.class), kv[1]));
            else f.set(s, kv[1]);
        }
        Exporter.start(h, s);
    }

    private String state() {
        StringBuilder b = new StringBuilder();
        b.append("screen=")
            .append(
                mc.currentScreen == null ? "none"
                    : mc.currentScreen.getClass()
                        .getSimpleName());
        b.append(" world=")
            .append(mc.theWorld != null);
        b.append(" fps=")
            .append(mc.debug.split(" ")[0]);
        if (mc.thePlayer != null) {
            b.append(
                String.format(
                    " player=%s %.2f %.2f %.2f yaw=%.1f pitch=%.1f",
                    mc.thePlayer.getClass()
                        .getSimpleName(),
                    mc.thePlayer.posX,
                    mc.thePlayer.posY,
                    mc.thePlayer.posZ,
                    mc.thePlayer.rotationYaw,
                    mc.thePlayer.rotationPitch));
        }
        if (mc.theWorld != null) {
            b.append(" dim=")
                .append(mc.theWorld.provider.dimensionId)
                .append('/')
                .append(mc.theWorld.provider.getDimensionName());
            b.append(" entities=")
                .append(mc.theWorld.loadedEntityList.size());
            b.append(" tiles=")
                .append(mc.theWorld.loadedTileEntityList.size());
            b.append(" time=")
                .append(mc.theWorld.getWorldTime());
        }
        Recorder r = RecordingManager.INSTANCE.getCurrent();
        if (r != null) {
            b.append(" rec[ticks=")
                .append(r.getTicks())
                .append(" paused=")
                .append(r.isPaused())
                .append("]");
        }
        ReplayHandler h = ReplayHandler.get();
        if (h != null) {
            b.append(
                String.format(
                    " replay[tick=%d/%d paused=%s speed=%.2f spectating=%s]",
                    h.getCurrentTick(),
                    h.getTotalTicks(),
                    h.isPaused(),
                    h.getSpeed(),
                    h.isSpectating()));
        }
        Exporter e = Exporter.get();
        if (e != null) {
            b.append(" export[")
                .append(e.getFramesWritten())
                .append("/")
                .append(e.getTotalFrames())
                .append("]");
        }
        if (mc.theWorld != null) b.append(
            " renders=[" + mc.renderGlobal.getDebugInfoRenders()
                + "] view="
                + (mc.renderViewEntity == null ? null
                    : mc.renderViewEntity.getClass()
                        .getSimpleName()));
        if (h != null) {
            b.append(" kf=[");
            for (TrackType t : TrackType.values()) {
                StringBuilder ticks = new StringBuilder();
                for (com.flurben.flashbacknh.editor.Keyframe k : h.editor.track(t).keyframes) ticks.append(k.tick)
                    .append(',');
                if (ticks.length() > 0) b.append(t)
                    .append(':')
                    .append(ticks)
                    .append(' ');
            }
            b.append(']');
        }
        b.append(" chunksComplete=")
            .append(mc.theWorld != null && ChunkWaiter.isComplete());
        return b.toString();
    }

    private void screenshot(String name) throws IOException {
        int w = mc.displayWidth, h = mc.displayHeight;
        if (OpenGlHelper.isFramebufferEnabled()) mc.getFramebuffer()
            .bindFramebuffer(false);
        ByteBuffer buf = BufferUtils.createByteBuffer(w * h * 4);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
        GL11.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        int[] row = new int[w];
        for (int y = 0; y < h; y++) {
            int base = (h - 1 - y) * w * 4;
            for (int x = 0; x < w; x++) {
                int i = base + x * 4;
                row[x] = ((buf.get(i) & 0xFF) << 16) | ((buf.get(i + 1) & 0xFF) << 8) | (buf.get(i + 2) & 0xFF);
            }
            img.setRGB(0, y, w, 1, row, 0, w);
        }
        ImageIO.write(img, "png", new File(dir, name + ".png"));
        log("screenshot " + name + " " + w + "x" + h);
    }
}

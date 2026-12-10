package com.flurben.flashbacknh.compat;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.network.Packet;

import com.flurben.flashbacknh.FlashbackNH;

/**
 * Personal Space (personal dimensions). The server tells a client about every personal dimension once, right after it
 * joins, and the client can only enter one it has been told about. A recording that starts in the middle of a session
 * misses that, so the world snapshot makes the same message from what the client knows, with the mod's own code.
 * Optional: does nothing without the mod.
 */
public final class PersonalSpaceCompat {

    private static boolean initialised;
    private static boolean available;
    private static Class<?> packetClass;
    private static Method configs, writeVarInt, writeString, writeConfig, toPacket, deregister;
    private static int worldListType;
    private static Object mod;

    private PersonalSpaceCompat() {}

    private static boolean init() {
        if (initialised) return available;
        initialised = true;
        try {
            Class<?> modClass = Class.forName("me.eigenraven.personalspace.PersonalSpaceMod");
            Class<?> ids = Class.forName("me.eigenraven.personalspace.net.Packets$PacketIds");
            Class<?> config = Class.forName("me.eigenraven.personalspace.world.DimensionConfig");
            Class<?> output = Class.forName("codechicken.lib.data.MCDataOutput");
            packetClass = Class.forName("codechicken.lib.packet.PacketCustom");
            configs = Class.forName("me.eigenraven.personalspace.CommonProxy")
                .getMethod("getDimensionConfigObjects", boolean.class);
            writeVarInt = packetClass.getMethod("writeVarInt", int.class);
            writeString = packetClass.getMethod("writeString", String.class);
            writeConfig = config.getMethod("writeToPacket", output);
            toPacket = packetClass.getMethod("toPacket");
            deregister = modClass.getDeclaredMethod("deregisterDimensions", boolean.class);
            deregister.setAccessible(true);
            mod = modClass.getField("INSTANCE")
                .get(null);
            worldListType = ((Enum<?>) ids.getMethod("valueOf", String.class)
                .invoke(null, "UPDATE_WORLDLIST")).ordinal();
            available = true;
        } catch (ClassNotFoundException e) {
            available = false;
        } catch (Throwable t) {
            FlashbackNH.LOG.warn("Personal Space found but not supported; replays may not open its dimensions", t);
            available = false;
        }
        return available;
    }

    /** The server's list of personal dimensions as the client knows it, or null without the mod or dimensions. */
    public static Packet worldListPacket() {
        if (!init()) return null;
        try {
            // the client's list, and in singleplayer also the server's, which is the same game
            Map<Integer, Object> dims = new LinkedHashMap<>();
            add(dims, configs.invoke(null, false));
            add(dims, configs.invoke(null, true));
            if (dims.isEmpty()) return null;
            Object packet = packetClass.getConstructor(Object.class, int.class)
                .newInstance("personalspace", worldListType);
            // the allowed biomes and blocks only matter for the mod's settings screen, which replays never open
            writeStrings(packet, Collections.emptyList());
            writeStrings(packet, Collections.emptyList());
            writeVarInt.invoke(packet, dims.size());
            for (Map.Entry<Integer, Object> e : dims.entrySet()) {
                writeVarInt.invoke(packet, e.getKey());
                writeConfig.invoke(e.getValue(), packet);
            }
            return (Packet) toPacket.invoke(packet);
        } catch (Throwable t) {
            FlashbackNH.LOG.warn("Could not record Personal Space dimensions", t);
            return null;
        }
    }

    /** Forgets the dimensions a replay told the client about, as leaving a server does. */
    public static void forgetReplayDimensions() {
        if (!init()) return;
        try {
            deregister.invoke(mod, true);
        } catch (Throwable t) {
            FlashbackNH.LOG.warn("Could not remove Personal Space dimensions after the replay", t);
        }
    }

    private static void add(Map<Integer, Object> dims, Object troveMap) throws Exception {
        if (troveMap == null) return;
        Class<?> c = troveMap.getClass();
        int[] keys = (int[]) c.getMethod("keys")
            .invoke(troveMap);
        Method get = c.getMethod("get", int.class);
        for (int key : keys) {
            Object config = get.invoke(troveMap, key);
            if (config != null) dims.put(key, config);
        }
    }

    private static void writeStrings(Object packet, Collection<String> strings) throws Exception {
        writeVarInt.invoke(packet, strings.size());
        for (String s : strings) writeString.invoke(packet, s);
    }
}

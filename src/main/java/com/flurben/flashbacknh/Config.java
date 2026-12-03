package com.flurben.flashbacknh;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import net.minecraftforge.common.config.Configuration;

import org.apache.commons.io.FileUtils;

/**
 * All user-facing settings. Stored in config/flashbacknh.cfg and editable from the in-game mod options screen.
 */
public final class Config {

    public static final String CAT_RECORDING = "recording";
    public static final String CAT_REPLAY = "replay";
    public static final String CAT_EXPORT = "export";
    public static final String CAT_ADVANCED = "advanced";

    public static Configuration config;
    private static File file;
    /** The file's time and size when it was last read or written, to notice edits made outside the game. */
    private static long fileTime, fileSize;

    // Recording
    public static boolean autoStartRecording;
    public static boolean autoFinishRecording;
    public static boolean quicksave;
    public static boolean showRecordingToasts;
    public static boolean markDimensionChanges;
    public static boolean recordHotbar;
    public static boolean showRecordingIndicator;
    public static boolean pauseMenuButtons;

    // Replay
    public static float cameraBaseSpeed;
    public static boolean cameraMomentum;
    public static boolean cameraHorizontal;
    public static boolean showCameraPath;
    public static boolean showTips;
    public static String defaultInterpolation;
    public static int skipSeconds;
    public static String replaySort;
    public static boolean replaySortDescending;

    // Export
    public static String ffmpegPath;
    public static int exportWidth;
    public static int exportHeight;
    public static int exportFps;
    public static int exportCrf;
    public static int dhLodWaitSeconds;
    public static String exportFormat;
    public static String exportPreset;
    public static String exportMp4Layout;
    public static String exportEncoder;
    public static boolean exportAsyncReadback;
    public static int exportPngCompression;
    public static String exportFilename;
    public static int exportExtraFrames;
    public static boolean exportWaitForChunks;
    public static boolean exportSound;
    public static boolean exportHideNametags;
    public static int exportWarmupFrames;

    // Advanced
    public static Set<String> ignoredCustomPayloads = new HashSet<>();
    public static boolean blockReplayGuis;

    private Config() {}

    public static void load(File file) {
        Config.file = file;
        config = new Configuration(file);
        remember();
        sync();
    }

    /**
     * Reads the file again if it was edited while the game runs. Without this the next save would undo the edit, as it
     * writes every setting.
     */
    public static void refresh() {
        if (config == null || (file.lastModified() == fileTime && file.length() == fileSize)) return;
        try {
            config.load();
            FlashbackNH.LOG.info("Read {} again, it was edited", file.getName());
        } catch (RuntimeException e) {
            File copy = new File(file.getPath() + ".errored");
            FlashbackNH.LOG.error("Unable to read the edited {}, keeping a copy as {}", file, copy.getName(), e);
            try {
                FileUtils.copyFile(file, copy);
            } catch (IOException io) {
                FlashbackNH.LOG.error("Unable to copy {}", file, io);
            }
        }
        remember();
        sync();
    }

    private static void remember() {
        fileTime = file.lastModified();
        fileSize = file.length();
    }

    private static void write() {
        config.save();
        remember();
    }

    /** Windows' "Copy as path" puts quotes around a path. */
    private static String unquote(String path) {
        String s = path.trim();
        if (s.length() > 1 && s.startsWith("\"") && s.endsWith("\"")) s = s.substring(1, s.length() - 1)
            .trim();
        return s.isEmpty() ? "ffmpeg" : s;
    }

    public static void sync() {
        Configuration c = config;
        c.setCategoryComment(CAT_RECORDING, "Replay recording settings");
        autoStartRecording = c.getBoolean(
            "autoStart",
            CAT_RECORDING,
            false,
            "Automatically start a recording when joining a world/server. Recordings that start on join are the most accurate, especially on servers.");
        autoFinishRecording = c.getBoolean(
            "autoFinish",
            CAT_RECORDING,
            true,
            "Automatically finish (save) the recording when leaving the world/server.");
        quicksave = c.getBoolean(
            "quicksave",
            CAT_RECORDING,
            false,
            "Save recordings with default values instead of opening the Save Replay screen.");
        showRecordingToasts = c.getBoolean(
            "showRecordingToasts",
            CAT_RECORDING,
            true,
            "Show a notification when starting/stopping a recording.");
        markDimensionChanges = c.getBoolean(
            "markDimensionChanges",
            CAT_RECORDING,
            true,
            "Automatically add a marker when the recording player changes dimension.");
        recordHotbar = c.getBoolean(
            "recordHotbar",
            CAT_RECORDING,
            true,
            "Record first-person hotbar/health information so it can be shown while spectating the recording player.");
        showRecordingIndicator = c.getBoolean(
            "showRecordingIndicator",
            CAT_RECORDING,
            true,
            "Show a small REC indicator in the top-left corner while recording.");
        pauseMenuButtons = c
            .getBoolean("pauseMenuButtons", CAT_RECORDING, true, "Add recording controls to the pause menu.");

        c.setCategoryComment(CAT_REPLAY, "Replay viewer / editor settings");
        cameraBaseSpeed = c.getFloat(
            "cameraBaseSpeed",
            CAT_REPLAY,
            10.0f,
            0.1f,
            500f,
            "Default free camera speed in blocks per second.");
        cameraMomentum = c
            .getBoolean("cameraMomentum", CAT_REPLAY, true, "Smoothly accelerate/decelerate the free camera.");
        cameraHorizontal = c.getBoolean(
            "cameraHorizontal",
            CAT_REPLAY,
            true,
            "Moving forwards keeps the free camera at its height. Off: it moves in the direction it looks.");
        showCameraPath = c.getBoolean(
            "showCameraPath",
            CAT_REPLAY,
            true,
            "Render the camera keyframe path in the world while editing (never visible in exports).");
        showTips = c.getBoolean("showTips", CAT_REPLAY, true, "Show a usage tip when opening a replay.");
        defaultInterpolation = c.getString(
            "defaultInterpolation",
            CAT_REPLAY,
            "SMOOTH",
            "Interpolation used for new keyframes.",
            new String[] { "SMOOTH", "LINEAR", "EASE_IN_OUT", "HOLD" });
        skipSeconds = c
            .getInt("skipSeconds", CAT_REPLAY, 5, 1, 600, "Seconds skipped by the skip forwards/backwards buttons.");

        replaySort = c.getString(
            "replaySort",
            CAT_REPLAY,
            "Date",
            "What the replay list is sorted by, set by its Sort button.",
            new String[] { "Date", "Name", "World", "Duration", "Size" });
        replaySortDescending = c.getBoolean(
            "replaySortDescending",
            CAT_REPLAY,
            true,
            "Sort the replay list from newest, largest or Z. Set by Shift-clicking its Sort button.");

        c.setCategoryComment(CAT_EXPORT, "Video export settings");
        ffmpegPath = c.getString(
            "ffmpegPath",
            CAT_EXPORT,
            "ffmpeg",
            "Path to the ffmpeg executable used for video export. 'ffmpeg' uses the one on your PATH. PNG sequence export does not need ffmpeg.");
        ffmpegPath = unquote(ffmpegPath);
        dhLodWaitSeconds = c.getInt(
            "dhLodWaitSeconds",
            CAT_EXPORT,
            6,
            0,
            300,
            "With Distant Horizons: seconds an export waits for LODs to load after the replay world loads. Raise this if exports start with distant terrain missing.");
        exportWidth = c.getInt("width", CAT_EXPORT, 1920, 16, 16384, "Default export width.");
        exportHeight = c.getInt("height", CAT_EXPORT, 1080, 16, 16384, "Default export height.");
        exportFps = c.getInt("fps", CAT_EXPORT, 60, 1, 1000, "Default export framerate.");
        exportCrf = c.getInt("crf", CAT_EXPORT, 18, 0, 63, "Default constant rate factor (quality, lower is better).");
        exportFormat = c.getString(
            "format",
            CAT_EXPORT,
            "MP4",
            "Default export format.",
            new String[] { "MP4", "MKV", "WEBM", "MOV_PRORES", "GIF", "PNG" });
        exportPreset = c.getString("preset", CAT_EXPORT, "medium", "x264 preset (ultrafast..veryslow).");
        exportEncoder = c.getString(
            "encoder",
            CAT_EXPORT,
            "AUTO",
            "Video encoder for MP4 and MKV. AUTO uses the graphics card's or processor's encoder when ffmpeg can use one (much faster), else LIBX264 on the CPU. If a hardware encoder fails its test at the start of an export, the export uses LIBX264.",
            new String[] { "AUTO", "LIBX264", "H264_NVENC", "HEVC_NVENC", "H264_QSV", "H264_AMF",
                "H264_VIDEOTOOLBOX" });
        exportAsyncReadback = c.getBoolean(
            "asyncReadback",
            CAT_EXPORT,
            true,
            "Read exported frames from the graphics card without waiting for it (pixel buffer objects), so the next frame renders while the last one is copied. Turn off if exports show wrong or repeated frames with your driver.");
        exportPngCompression = c.getInt(
            "pngCompression",
            CAT_EXPORT,
            4,
            -1,
            9,
            "Compression of PNG sequence exports: 0 (fastest, largest files) to 9 (smallest, slowest). -1 uses Java's default. The images are the same at every level.");
        exportMp4Layout = c.getString(
            "mp4Layout",
            CAT_EXPORT,
            "STANDARD",
            "Where MP4 exports keep their index. STANDARD: at the end, works everywhere and finishes at once. FRAGMENTED: in pieces, finishes at once and survives a crash mid-export, but some older editors read it badly. FASTSTART: at the start, for web playback, but the whole file is rewritten when the export ends.",
            new String[] { "STANDARD", "FRAGMENTED", "FASTSTART" });
        exportFilename = c.getString(
            "filename",
            CAT_EXPORT,
            "%replay%-%date%-%time%",
            "Default export filename. Variables: %date%, %time%, %replay%, %seq%");
        exportExtraFrames = c.getInt(
            "extraFrames",
            CAT_EXPORT,
            0,
            0,
            64,
            "Dummy frames rendered before each saved frame. Helps shaders that rely on temporal accumulation (TAA) settle.");
        exportWaitForChunks = c.getBoolean(
            "waitForChunks",
            CAT_EXPORT,
            true,
            "Before saving a frame, keep rendering until all visible chunks are built (works with vanilla rendering and Angelica).");
        exportSound = c.getBoolean("sound", CAT_EXPORT, true, "Export the replay's sound by default.");
        exportHideNametags = c.getBoolean("hideNametags", CAT_EXPORT, false, "Hide nametags in exports by default.");
        exportWarmupFrames = c.getInt(
            "warmupFrames",
            CAT_EXPORT,
            30,
            0,
            1000,
            "Frames rendered (and discarded) before the first exported frame, to let chunks, shaders and particles settle.");

        c.setCategoryComment(CAT_ADVANCED, "Only change these if you know what you are doing");
        ignoredCustomPayloads = new HashSet<>(
            Arrays.asList(
                c.getStringList(
                    "ignoredCustomPayloads",
                    CAT_ADVANCED,
                    new String[0],
                    "Custom payload (mod network) channels that are ignored during playback. Use this to work around mods that misbehave in replays.")));
        com.flurben.flashbacknh.replay.net.PacketFilter.ignoredChannels = ignoredCustomPayloads;
        blockReplayGuis = c.getBoolean(
            "blockReplayGuis",
            CAT_ADVANCED,
            true,
            "Prevent recorded server packets from opening container/sign/book GUIs during playback.");

        if (c.hasChanged()) write();
    }

    public static void setAndSave(String category, String key, Object value) {
        set(category, key, value);
        save();
    }

    /** Writes the file after {@link #set}. */
    public static void save() {
        if (config == null) return;
        write();
        sync();
    }

    /** Changes a setting; {@link #save} has to follow. */
    public static void set(String category, String key, Object value) {
        if (config == null) return;
        refresh();
        net.minecraftforge.common.config.Property p = config.getCategory(category)
            .get(key);
        if (p == null) return;
        if (value instanceof Boolean) p.set((Boolean) value);
        else if (value instanceof Integer) p.set((Integer) value);
        else if (value instanceof Double) p.set((Double) value);
        else if (value instanceof Float) p.set(((Float) value).doubleValue());
        else p.set(String.valueOf(value));
    }
}

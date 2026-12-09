package com.flurben.flashbacknh.export;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.entity.Entity;
import net.minecraft.event.ClickEvent;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatStyle;
import net.minecraft.util.EnumChatFormatting;

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;

import com.flurben.flashbacknh.FlashbackNH;
import com.flurben.flashbacknh.client.TrackingMarkerRenderer;
import com.flurben.flashbacknh.compat.DistantHorizonsCompat;
import com.flurben.flashbacknh.editor.KeyframeTrack;
import com.flurben.flashbacknh.editor.TrackType;
import com.flurben.flashbacknh.export.audio.AudioExport;
import com.flurben.flashbacknh.gui.GuiReplayEditor;
import com.flurben.flashbacknh.mixins.early.AccessorMinecraft;
import com.flurben.flashbacknh.replay.ReplayHandler;
import com.flurben.flashbacknh.util.Notifications;

/**
 * Renders the replay frame by frame and feeds the frames to an encoder.
 *
 * <p>
 * Frames are produced by the game's normal render loop: the replay clock is driven by the exporter (one step per saved
 * frame) and every frame is read back from the main framebuffer after the complete frame, including shader
 * composite passes, has been rendered. The main framebuffer is resized to the export resolution the same way a window
 * resize would do it, which keeps shader packs and post-processing consistent.
 */
public final class Exporter implements ReplayHandler.ClockDriver {

    private static Exporter active;

    public static boolean isExporting() {
        return active != null;
    }

    public static Exporter get() {
        return active;
    }

    private final Minecraft mc = Minecraft.getMinecraft();
    private final ReplayHandler handler;
    private final ExportSettings settings;
    private final FrameEncoder encoder;
    private final int totalFrames;
    private final long startedAt = System.currentTimeMillis();

    private double time;
    private boolean advance;
    private int framesWritten;
    private int warmupLeft;
    private int extraLeft;
    private int waited;
    private long waitStartNanos;
    private static final long FIRST_FRAME_WAIT_NANOS = 60_000_000_000L;
    private FrameReader reader;
    private long handOffNanos;
    private boolean finished;
    private final ExportStats stats = new ExportStats();
    private final AudioExport audio;
    /** Null without tracking markers. */
    private final TrackingData tracking;

    // saved state
    private boolean savedHideGui;
    private boolean savedNametags;
    private boolean savedPaused;
    private int savedWidth, savedHeight;
    private boolean savedVsync;
    private int savedFrameLimit;
    private boolean renderSettingsChanged;

    private Exporter(ReplayHandler handler, ExportSettings settings, FrameEncoder encoder, AudioExport audio) {
        this.handler = handler;
        this.settings = settings;
        this.encoder = encoder;
        this.audio = audio;
        this.totalFrames = countFrames(handler, settings);
        this.tracking = handler.editor.trackingMarkers.isEmpty() ? null
            : new TrackingData(handler.editor.trackingMarkers);
    }

    public static void start(ReplayHandler handler, ExportSettings settings) throws IOException {
        if (active != null) throw new IllegalStateException("Already exporting");
        settings.width = Math.max(16, settings.width & ~1);
        settings.height = Math.max(16, settings.height & ~1);
        if (!OpenGlHelper.isFramebufferEnabled()) {
            settings.width = Math.min(settings.width, Display.getWidth() & ~1);
            settings.height = Math.min(settings.height, Display.getHeight() & ~1);
            Notifications.show("FlashbackNH", "Framebuffers are disabled: exporting at window size", 6000);
        }
        if (settings.endTick <= settings.startTick) throw new IOException("The export range is empty");
        FrameEncoder encoder;
        File wav = null;
        settings.videoFile = null;
        if (settings.format == FFmpegEncoder.Format.PNG) {
            encoder = new PngSequenceEncoder(settings.output, settings.pngCompression);
            if (settings.exportsAudio()) wav = new File(settings.output, "audio.wav");
        } else {
            if (settings.format == FFmpegEncoder.Format.MP4 || settings.format == FFmpegEncoder.Format.MKV) {
                settings.resolvedEncoder = resolveEncoder(settings);
            }
            if (settings.exportsAudio()) {
                // the video is written first, then the sound goes in with it as the final file
                String name = settings.output.getName();
                String ext = "." + settings.format.extension;
                String base = name.endsWith(ext) ? name.substring(0, name.length() - ext.length()) : name;
                File dir = settings.output.getAbsoluteFile()
                    .getParentFile();
                settings.videoFile = new File(dir, base + ".video" + ext);
                wav = new File(dir, base + ".audio.wav");
            }
            encoder = new FFmpegEncoder(settings);
        }
        AudioExport audio = null;
        if (wav != null) {
            try {
                audio = AudioExport.start(wav, settings.fps);
            } catch (IOException | RuntimeException ex) {
                encoder.abort();
                throw new IOException("Unable to write the sound to " + wav + ": " + ex.getMessage(), ex);
            }
        }
        Exporter e = new Exporter(handler, settings, encoder, audio);
        active = e;
        e.begin();
    }

    /**
     * The encoder to use: Auto's pick, or the chosen one. A hardware encoder first encodes a test frame of the export's
     * size; if it fails the export uses libx264 and says so.
     */
    private static VideoEncoders.Choice resolveEncoder(ExportSettings s) {
        VideoEncoders.Choice c = s.encoder == null ? VideoEncoders.Choice.LIBX264 : s.encoder;
        if (c == VideoEncoders.Choice.AUTO) c = VideoEncoders.auto(s.ffmpegPath);
        if (c == VideoEncoders.Choice.LIBX264) return c;
        if (VideoEncoders.test(s.ffmpegPath, c, s.width, s.height, s.crf)) {
            FlashbackNH.LOG.info("Exporting with the hardware encoder {}", c.codec);
            return c;
        }
        FlashbackNH.LOG.warn("Hardware encoder {} failed its test, exporting with libx264", c.codec);
        Notifications.show("FlashbackNH", c.displayName + " did not work: exporting with x264", 8000);
        return VideoEncoders.Choice.LIBX264;
    }

    /** How many frames an export of these settings saves, speed keyframes included. */
    public static int countFrames(ReplayHandler handler, ExportSettings settings) {
        double t = settings.startTick;
        int n = 0;
        while (t <= settings.endTick && n < 10_000_000) {
            n++;
            t = step(handler, settings, t);
        }
        return n;
    }

    private double step(double t) {
        return step(handler, settings, t);
    }

    private static double step(ReplayHandler handler, ExportSettings settings, double t) {
        double speed = 1.0;
        KeyframeTrack track = handler.editor.track(TrackType.SPEED);
        if (settings.useSpeedTrack && track.isActive()) speed = Math.max(0.01, track.evaluate(t)[0]);
        return t + speed * 20.0 / settings.fps;
    }

    private void begin() {
        savedHideGui = mc.gameSettings.hideGUI;
        savedNametags = handler.editor.visuals.renderNametags;
        savedPaused = handler.isPaused();
        savedWidth = mc.displayWidth;
        savedHeight = mc.displayHeight;

        mc.displayGuiScreen(null);
        mc.setIngameNotInFocus();
        mc.gameSettings.hideGUI = true;
        if (settings.hideNametags) handler.editor.visuals.renderNametags = false;
        mc.getSoundHandler()
            .pauseSounds();
        unlockFramerate();

        // even a resize to the same size rebuilds the framebuffer, which disturbs active shaders
        if (savedWidth != settings.width || savedHeight != settings.height) {
            ((AccessorMinecraft) mc).flashbacknh$resize(settings.width, settings.height);
            DistantHorizonsCompat.reloadShadersAfterResize();
        }
        reader = settings.asyncReadback ? FrameReader.create(settings.width, settings.height)
            : new FrameReader.Direct(settings.width, settings.height);

        handler.seekReloading(settings.startTick);
        time = settings.startTick;
        advance = false;
        warmupLeft = Math.max(1, settings.warmupFrames);
        extraLeft = settings.extraFrames;
        handler.setClockDriver(this);
        FlashbackNH.LOG.info(
            "Export started: {}x{} @ {} fps, ticks {}-{}, {} frames -> {}",
            settings.width,
            settings.height,
            settings.fps,
            settings.startTick,
            settings.endTick,
            totalFrames,
            settings.output);
    }

    /**
     * Turns vsync and the frame limit off for the export, which would otherwise hold it to the screen's refresh rate.
     * The user's values stay what options.txt gets, see {@link #beforeOptionsSave}.
     */
    private void unlockFramerate() {
        savedVsync = mc.gameSettings.enableVsync;
        savedFrameLimit = mc.gameSettings.limitFramerate;
        renderSettingsChanged = true;
        mc.gameSettings.enableVsync = false;
        mc.gameSettings.limitFramerate = UNLIMITED;
        try {
            Display.setVSyncEnabled(false);
        } catch (Throwable t) {
            FlashbackNH.LOG.warn("Unable to turn vsync off for the export", t);
        }
    }

    private static final int UNLIMITED = (int) GameSettings.Options.FRAMERATE_LIMIT.getValueMax();

    private void restoreFramerate() {
        if (!renderSettingsChanged) return;
        renderSettingsChanged = false;
        mc.gameSettings.enableVsync = savedVsync;
        mc.gameSettings.limitFramerate = savedFrameLimit;
        try {
            Display.setVSyncEnabled(savedVsync);
        } catch (Throwable t) {
            FlashbackNH.LOG.warn("Unable to restore vsync after the export", t);
        }
    }

    /** Before options.txt is written: puts the user's vsync and frame limit back for the write. */
    public static void beforeOptionsSave() {
        Exporter e = active;
        if (e == null || !e.renderSettingsChanged) return;
        e.mc.gameSettings.enableVsync = e.savedVsync;
        e.mc.gameSettings.limitFramerate = e.savedFrameLimit;
    }

    /** After options.txt is written: the export's values again. */
    public static void afterOptionsSave() {
        Exporter e = active;
        if (e == null || !e.renderSettingsChanged) return;
        e.mc.gameSettings.enableVsync = false;
        e.mc.gameSettings.limitFramerate = UNLIMITED;
    }

    /** Called at the start of every rendered frame. */
    public void onFrameStart() {
        if (!finished) stats.frameStart();
    }

    @Override
    public double nextFrameTime() {
        if (advance) {
            advance = false;
            time = step(time);
        }
        return time;
    }

    /** Called at the end of every rendered frame. */
    public void onFrameRendered() {
        if (finished) return;
        if (Keyboard.isKeyDown(Keyboard.KEY_ESCAPE)) {
            cancel("Export cancelled");
            return;
        }
        if (mc.displayWidth != settings.width || mc.displayHeight != settings.height) {
            // window was resized by the user: force our size back
            ((AccessorMinecraft) mc).flashbacknh$resize(settings.width, settings.height);
            DistantHorizonsCompat.reloadShadersAfterResize();
            warmupLeft = Math.max(warmupLeft, 5);
        }
        if (mc.currentScreen != null) mc.displayGuiScreen(null);
        long renderedAt = stats.frameRendered();
        int skipped = -1;
        try {
            if (warmupLeft > 0) {
                warmupLeft--;
                skipped = 0;
                return;
            }
            if (settings.waitForChunks && DistantHorizonsCompat.isLoadingLods()) {
                skipped = 1;
                return;
            }
            if (settings.waitForChunks && !ChunkWaiter.isComplete()) {
                if (waited++ == 0) waitStartNanos = System.nanoTime();
                // the first frame starts from few or no built chunks, so it may wait much longer than later ones
                boolean keepWaiting = framesWritten == 0 ? System.nanoTime() - waitStartNanos < FIRST_FRAME_WAIT_NANOS
                    : waited <= 240;
                if (keepWaiting) {
                    skipped = 1;
                    return;
                }
                if (framesWritten == 0) FlashbackNH.LOG.warn("Chunks still building after 60 s, exporting anyway");
            }
            if (extraLeft > 0) {
                extraLeft--;
                skipped = 2;
                return;
            }
            handOffNanos = 0;
            readback();
            long done = System.nanoTime();
            stats.saved(renderedAt, done - handOffNanos, done);
            framesWritten++;
            if (tracking != null) tracking.addFrame(TrackingMarkerRenderer.exportPositions());
            if (audio != null) mixFrame();
            waited = 0;
            extraLeft = settings.extraFrames;
            if (framesWritten >= totalFrames) {
                reader.flush(sink);
                finish();
                return;
            }
            advance = true;
        } catch (Throwable t) {
            FlashbackNH.LOG.error("Export failed", t);
            cancel("Export failed: " + t.getMessage());
        } finally {
            if (!finished) {
                long p = System.nanoTime();
                drawProgress();
                stats.progress += System.nanoTime() - p;
                if (skipped >= 0) stats.skipped(renderedAt, skipped);
            }
        }
    }

    /** Reads the frame just rendered; the reader hands it, or an earlier one, to the encoder. */
    private void readback() throws IOException {
        int w = settings.width, h = settings.height;
        Framebuffer fb = mc.getFramebuffer();
        if (OpenGlHelper.isFramebufferEnabled()) {
            fb.bindFramebuffer(false);
            if (fb.framebufferWidth != w || fb.framebufferHeight != h) {
                throw new IOException(
                    "Framebuffer is " + fb.framebufferWidth + "x" + fb.framebufferHeight + ", expected " + w + "x" + h);
            }
        } else {
            GL11.glReadBuffer(GL11.GL_BACK);
        }
        reader.read(w, h, sink);
    }

    /** The sound of the frame just saved, as heard where the view is. */
    private void mixFrame() {
        Entity view = mc.renderViewEntity != null ? mc.renderViewEntity : mc.thePlayer;
        float partial = ((AccessorMinecraft) mc).flashbacknh$getTimer().renderPartialTicks;
        // the client's own player is at eye height already, other entities at their feet
        double eyes = view == null || view == mc.thePlayer ? 0 : view.getEyeHeight();
        audio.frameSaved(view, partial, eyes);
    }

    /** Hands frames to the encoder and keeps the time it took apart from the readback's. */
    private final FrameReader.Sink sink = this::handOff;

    private void handOff(ByteBuffer rgb, int w, int h) throws IOException {
        long t = System.nanoTime();
        encoder.encode(rgb, w, h);
        handOffNanos += System.nanoTime() - t;
    }

    private void drawProgress() {
        int winW = Display.getWidth(), winH = Display.getHeight();
        int vw = Math.min(winW, mc.displayWidth), vh = Math.min(winH, mc.displayHeight);
        if (vw <= 0 || vh <= 0) return;
        ScaledResolution res = new ScaledResolution(mc, vw, vh);
        GL11.glViewport(0, 0, vw, vh);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glOrtho(0, res.getScaledWidth_double(), res.getScaledHeight_double(), 0, 1000, 3000);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glTranslatef(0, 0, -2000);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_FOG);

        int sw = res.getScaledWidth();
        String line1 = String.format(
            "Exporting %d / %d frames (%.1f%%)",
            framesWritten,
            totalFrames,
            framesWritten * 100.0 / Math.max(1, totalFrames));
        long elapsed = System.currentTimeMillis() - startedAt;
        String eta = framesWritten > 0
            ? formatMs((long) ((double) elapsed / framesWritten * (totalFrames - framesWritten)))
            : "...";
        String line2 = "Elapsed " + formatMs(elapsed) + "  |  remaining " + eta + "  |  ESC to cancel";
        int boxW = Math.max(mc.fontRenderer.getStringWidth(line1), mc.fontRenderer.getStringWidth(line2)) + 16;
        int x = (sw - boxW) / 2, y = 6;
        Gui.drawRect(x, y, x + boxW, y + 36, 0xD0101014);
        int barW = boxW - 16;
        Gui.drawRect(x + 8, y + 26, x + 8 + barW, y + 30, 0xFF303040);
        Gui.drawRect(
            x + 8,
            y + 26,
            x + 8 + (int) (barW * framesWritten / (double) Math.max(1, totalFrames)),
            y + 30,
            0xFF4F8FE0);
        mc.fontRenderer.drawStringWithShadow(line1, x + 8, y + 4, 0xFFFFFF);
        mc.fontRenderer.drawStringWithShadow(line2, x + 8, y + 15, 0xAAAAAA);

        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPopMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPopMatrix();
        GL11.glViewport(0, 0, mc.displayWidth, mc.displayHeight);
    }

    private static String formatMs(long ms) {
        long s = ms / 1000;
        return String.format("%d:%02d", s / 60, s % 60);
    }

    private void restore() {
        handler.setClockDriver(null);
        restoreFramerate();
        if (reader != null) reader.dispose();
        mc.gameSettings.hideGUI = savedHideGui;
        handler.editor.visuals.renderNametags = savedNametags;
        handler.setPaused(true);
        int w = Display.getWidth(), h = Display.getHeight();
        if (w <= 0 || h <= 0) {
            w = savedWidth;
            h = savedHeight;
        }
        if (w != mc.displayWidth || h != mc.displayHeight) {
            ((AccessorMinecraft) mc).flashbacknh$resize(w, h);
            DistantHorizonsCompat.reloadShadersAfterResize();
        }
        mc.getSoundHandler()
            .resumeSounds();
        active = null;
        if (!savedPaused) handler.setPaused(false);
        mc.displayGuiScreen(new GuiReplayEditor());
    }

    private void finish() {
        finished = true;
        String audioError = null;
        if (audio != null) {
            try {
                audio.finish();
            } catch (Throwable ex) {
                audioError = String.valueOf(ex.getMessage());
            }
        }
        restore();
        final File out = settings.output;
        final String soundError = audioError;
        Notifications.show("FlashbackNH", "Finishing export...");
        Thread t = new Thread(() -> {
            try {
                long closing = System.nanoTime();
                encoder.close();
                if (settings.videoFile != null) addAudio(soundError);
                if (tracking != null) writeTracking(out);
                stats.finish = System.nanoTime() - closing;
                stats.log("finished", encoder.stats());
                ExportEstimator.record(settings, stats.msPerFrame(), outputSize(out), stats.savedFrames);
                Notifications.show("Export finished", out.getName(), 8000);
                ChatComponentText msg = new ChatComponentText("[FlashbackNH] Export saved: ");
                ChatComponentText link = new ChatComponentText(out.getName());
                link.setChatStyle(
                    new ChatStyle().setColor(EnumChatFormatting.AQUA)
                        .setUnderlined(true)
                        .setChatClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE, out.getAbsolutePath())));
                msg.appendSibling(link);
                mc.func_152344_a(
                    () -> {
                        if (mc.ingameGUI != null) mc.ingameGUI.getChatGUI()
                            .printChatMessage(msg);
                    });
            } catch (Throwable e) {
                FlashbackNH.LOG.error("Export failed while finishing", e);
                Notifications.show("Export failed", String.valueOf(e.getMessage()), 10000);
            }
        }, "FlashbackNH export finish");
        t.start();
    }

    private void writeTracking(File out) {
        File file = TrackingData.fileFor(out);
        try {
            tracking.write(file);
        } catch (IOException e) {
            FlashbackNH.LOG.error("Unable to write the tracking data to {}", file, e);
            Notifications.show("Exported without tracking data", String.valueOf(e.getMessage()), 12000);
        }
    }

    /** Bytes written: the video file, or all images of a PNG sequence. */
    private static long outputSize(File out) {
        if (out.isFile()) return out.length();
        long sum = 0;
        File[] files = out.listFiles();
        if (files != null) for (File f : files) sum += f.length();
        return sum;
    }

    /**
     * Makes the final file from the video and its sound. When that fails the video is kept without sound, and the sound
     * next to it, so the two can still be put together in a video editor.
     */
    private void addAudio(String soundError) throws IOException {
        File video = settings.videoFile, wav = audio.getFile();
        String problem = soundError;
        if (problem == null) {
            try {
                FFmpegEncoder.addAudio(settings, video, wav);
                delete(video);
                delete(wav);
                return;
            } catch (IOException ex) {
                FlashbackNH.LOG.error("Unable to add the sound to the export", ex);
                problem = ex.getMessage();
                delete(settings.output);
            }
        } else {
            delete(wav);
        }
        if (!video.renameTo(settings.output)) {
            throw new IOException("Unable to rename " + video.getName() + " to " + settings.output.getName());
        }
        Notifications.show("Exported without sound", firstLine(problem), 12000);
    }

    private static String firstLine(String s) {
        if (s == null) return "";
        int nl = s.indexOf('\n');
        return nl < 0 ? s : s.substring(0, nl);
    }

    private static void delete(File f) {
        if (f != null && f.exists() && !f.delete()) f.deleteOnExit();
    }

    public void cancel(String message) {
        if (finished) return;
        finished = true;
        if (audio != null) audio.abort();
        stats.log("stopped (" + message + ")", encoder.stats());
        encoder.abort();
        restore();
        Notifications.show("FlashbackNH", message, 6000);
    }

    public int getFramesWritten() {
        return framesWritten;
    }

    public int getTotalFrames() {
        return totalFrames;
    }
}

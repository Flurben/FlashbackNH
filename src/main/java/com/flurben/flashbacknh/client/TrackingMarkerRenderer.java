package com.flurben.flashbacknh.client;

import java.nio.FloatBuffer;
import java.util.Arrays;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.RenderManager;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;

import com.flurben.flashbacknh.editor.TrackingMarker;
import com.flurben.flashbacknh.export.Exporter;
import com.flurben.flashbacknh.export.TrackingData;
import com.flurben.flashbacknh.replay.ReplayHandler;

/** Draws the tracking markers of a replay, in the editor and in exports, and notes where they are in the picture. */
public final class TrackingMarkerRenderer {

    private static final int CIRCLE = 24;

    private static final FloatBuffer BUFFER = BufferUtils.createFloatBuffer(16);
    private static double[][] screen = new double[0][];

    /** Two OpenGL queries per marker: how many pixels of it can be seen, and how many there are. */
    private static int[] queries = new int[0];
    /** Which markers were measured in the frame rendered last. */
    private static boolean[] measured = new boolean[0];

    private TrackingMarkerRenderer() {}

    /**
     * Where each marker of the replay is in the frame rendered last, see {@link TrackingData#project}. Null for one
     * that
     * is behind the camera or not there. A new array every frame.
     */
    public static double[][] screenPositions() {
        return screen;
    }

    /** {@link #screenPositions} with how much of each marker can be seen. Waits for the graphics card if it has to. */
    public static double[][] exportPositions() {
        for (int i = 0; i < screen.length; i++) {
            if (screen[i] == null || !measured[i]) continue;
            double seen = GL15.glGetQueryObjecti(queries[2 * i], GL15.GL_QUERY_RESULT);
            // none at all, and so NaN, outside the picture
            screen[i][3] = seen / GL15.glGetQueryObjecti(queries[2 * i + 1], GL15.GL_QUERY_RESULT);
        }
        return screen;
    }

    public static void render(float partialTicks) {
        ReplayHandler h = ReplayHandler.get();
        if (h == null) return;
        List<TrackingMarker> markers = h.editor.trackingMarkers;
        screen = new double[markers.size()][];
        measured = new boolean[screen.length];
        if (markers.isEmpty()) return;
        // the matrices in use, so that FOV, roll, shake and the export's shape are in them
        float[] view = matrix(GL11.GL_MODELVIEW_MATRIX), projection = matrix(GL11.GL_PROJECTION_MATRIX);

        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_FOG);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        for (int i = 0; i < screen.length; i++) {
            TrackingMarker m = markers.get(i);
            double[] p = h.trackingPosition(m, partialTicks);
            if (p == null) continue;
            double x = p[0] - RenderManager.renderPosX, y = p[1] - RenderManager.renderPosY,
                z = p[2] - RenderManager.renderPosZ;
            screen[i] = TrackingData.project(view, projection, x, y, z);
            if (screen[i] == null) continue;
            if (m.hide && Exporter.isExporting()) measure(i, m, view, x, y, z);
            if (m.visible) draw(m, view, x, y, z);
        }
        GL11.glDepthMask(true);
        GL11.glPopAttrib();
        GL11.glColor4f(1, 1, 1, 1);
    }

    /** Asks the graphics card how much of the middle of a marker is behind something. Draws nothing. */
    private static void measure(int i, TrackingMarker m, float[] view, double x, double y, double z) {
        if (queries.length < 2 * screen.length) {
            int from = queries.length;
            queries = Arrays.copyOf(queries, 2 * screen.length);
            for (int q = from; q < queries.length; q++) queries[q] = GL15.glGenQueries();
        }
        // not all of a large one, which would stand out far from what it is on; at least 3 pixels of one far away
        double pixel = 2 / (screen[i][2] * Minecraft.getMinecraft().displayHeight);
        Plane q = new Plane(view, x, y, z, Math.max(Math.min(m.size, 0.4), 3 * pixel));
        if (q.r == 0) return;
        GL11.glColorMask(false, false, false, false);
        for (int all = 0; all < 2; all++) {
            GL11.glDepthFunc(all == 0 ? GL11.GL_LEQUAL : GL11.GL_ALWAYS);
            GL15.glBeginQuery(GL15.GL_SAMPLES_PASSED, queries[2 * i + all]);
            q.rect(0xFFFFFF, -q.r, -q.r, q.r, q.r);
            GL15.glEndQuery(GL15.GL_SAMPLES_PASSED);
        }
        GL11.glDepthFunc(GL11.GL_LEQUAL);
        GL11.glColorMask(true, true, true, true);
        measured[i] = true;
    }

    private static float[] matrix(int name) {
        BUFFER.clear();
        GL11.glGetFloat(name, BUFFER);
        float[] m = new float[16];
        BUFFER.get(m);
        return m;
    }

    /** Facing the camera, so that its middle is where the marker is from every side. */
    private static void draw(TrackingMarker m, float[] view, double x, double y, double z) {
        Plane q = new Plane(view, x, y, z, m.size);
        double r = q.r;
        if (r == 0) return;
        double edge = r * 0.2;
        switch (m.shape) {
            case CROSS: {
                double arm = r * 0.18;
                q.rect(0x000000, -r, -arm - edge, r, arm + edge);
                q.rect(0x000000, -arm - edge, -r, arm + edge, r);
                q.rect(m.color.rgb, -r + edge, -arm, r - edge, arm);
                q.rect(m.color.rgb, -arm, -r + edge, arm, r - edge);
                break;
            }
            case DOT:
                q.circle(0x000000, r);
                q.circle(m.color.rgb, r - edge);
                break;
            default:
                q.rect(0x000000, -r, -r, r, r);
                q.rect(m.color.rgb, -r, 0, 0, r);
                q.rect(m.color.rgb, 0, -r, r, 0);
                break;
        }
    }

    /** Draws shapes around a point, parallel to the screen. */
    private static final class Plane {

        private final float[] view;
        private final double x, y, z;
        /** Half the size to draw with, 0 for one too close to the camera. */
        final double r;

        Plane(float[] view, double x, double y, double z, double size) {
            this.view = view;
            // the eye, from the rotation and translation of the view matrix
            double dx = -(view[0] * view[12] + view[1] * view[13] + view[2] * view[14]) - x;
            double dy = -(view[4] * view[12] + view[5] * view[13] + view[6] * view[14]) - y;
            double dz = -(view[8] * view[12] + view[9] * view[13] + view[10] * view[14]) - z;
            double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
            // nearer along the line of sight and as much smaller, which looks the same but is not inside the wall it is
            // on
            double nearer = distance < 0.1 ? 1 : Math.min(size, distance / 2) / distance;
            this.x = x + dx * nearer;
            this.y = y + dy * nearer;
            this.z = z + dz * nearer;
            r = size / 2 * (1 - nearer);
        }

        private void vertex(double right, double up) {
            Tessellator.instance.addVertex(
                x + view[0] * right + view[1] * up,
                y + view[4] * right + view[5] * up,
                z + view[8] * right + view[9] * up);
        }

        void rect(int rgb, double x0, double y0, double x1, double y1) {
            Tessellator t = Tessellator.instance;
            t.startDrawingQuads();
            t.setColorOpaque_I(rgb);
            vertex(x0, y0);
            vertex(x1, y0);
            vertex(x1, y1);
            vertex(x0, y1);
            t.draw();
        }

        void circle(int rgb, double r) {
            Tessellator t = Tessellator.instance;
            t.startDrawing(GL11.GL_TRIANGLE_FAN);
            t.setColorOpaque_I(rgb);
            for (int i = 0; i < CIRCLE; i++) {
                double a = 2 * Math.PI * i / CIRCLE;
                vertex(Math.cos(a) * r, Math.sin(a) * r);
            }
            t.draw();
        }
    }
}

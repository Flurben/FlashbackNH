package com.flurben.flashbacknh.export;

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.flurben.flashbacknh.editor.TrackingMarker;

/**
 * Where the tracking markers are in each frame of an export, written as nodes for DaVinci Resolve's Fusion page: one
 * Transform per marker whose center follows it, and whose size does if wanted.
 */
public final class TrackingData {

    /** For a marker that is behind the camera, covered or not there. */
    private static final double[] AWAY = { -10, -10, 1 };

    /** How much larger than at its closest something may get while its marker is outside the picture. */
    private static final double MAX_SIZE = 5;

    private static final String[] AXES = { "X", "Y", "Size" };

    private final List<TrackingMarker> markers = new ArrayList<>();
    /** Per frame, each marker as in {@link #project}. */
    private final List<double[][]> frames = new ArrayList<>();

    TrackingData(List<TrackingMarker> markers) {
        this.markers.addAll(markers);
    }

    /**
     * Where a point is in the picture as Fusion counts: 0 to 1 from the bottom left corner, beyond that outside of it.
     * Null behind the camera. After that how large things are there, and how much of the marker can be seen (0 to 1, or
     * NaN if not known), which is all of it as far as this method knows.
     *
     * @param modelview  OpenGL's matrices, by column
     * @param projection the same
     */
    public static double[] project(float[] modelview, float[] projection, double x, double y, double z) {
        double[] eye = multiply(modelview, x, y, z, 1);
        double[] clip = multiply(projection, eye[0], eye[1], eye[2], eye[3]);
        if (!(clip[3] > 1e-4)) return null;
        return new double[] { clip[0] / clip[3] / 2 + 0.5, clip[1] / clip[3] / 2 + 0.5, projection[5] / clip[3], 1 };
    }

    private static double[] multiply(float[] m, double x, double y, double z, double w) {
        double[] out = new double[4];
        for (int i = 0; i < 4; i++) out[i] = m[i] * x + m[i + 4] * y + m[i + 8] * z + m[i + 12] * w;
        return out;
    }

    /** Takes the positions in the frame just saved, null for a marker that is not there. */
    void addFrame(double[][] positions) {
        frames.add(positions);
    }

    /** The file for an export: next to a video, inside a folder of images. */
    static File fileFor(File output) {
        if (output.isDirectory()) return new File(output, "tracking.setting");
        String name = output.getName();
        int dot = name.lastIndexOf('.');
        return new File(output.getParentFile(), (dot < 0 ? name : name.substring(0, dot)) + ".setting");
    }

    /**
     * A node name for a marker. The number keeps it unique. Fusion reads the file as code and the marker may be from
     * somebody else's replay, so only letters and digits of its name go in.
     */
    private static String nodeName(int index, String name) {
        String safe = name.replaceAll("[^A-Za-z0-9]+", "_")
            .replaceAll("^_|_$", "");
        return "Track" + (index + 1) + (safe.isEmpty() ? "" : "_" + safe);
    }

    /** The x, y and size of what is attached to a marker, per frame. */
    private double[][] track(int marker) {
        TrackingMarker m = markers.get(marker);
        double[][] out = new double[frames.size()][];
        double closest = 0;
        boolean covered = false;
        for (int i = 0; i < out.length; i++) {
            double[] at = frames.get(i)[marker];
            // not known outside the picture: stay as it was, since a part of what is attached may still be in it
            if (at != null && !Double.isNaN(at[3])) covered = m.hide && at[3] < 0.5;
            out[i] = at == null || covered ? AWAY.clone() : new double[] { at[0], at[1], at[2] };
            if (at != null && !covered && at[0] >= 0 && at[0] <= 1 && at[1] >= 0 && at[1] <= 1)
                closest = Math.max(closest, at[2]);
        }
        for (double[] o : out) o[2] = o[0] == AWAY[0] || closest == 0 ? 1 : Math.min(MAX_SIZE, o[2] / closest);
        return out;
    }

    void write(File file) throws IOException {
        try (BufferedWriter w = Files.newBufferedWriter(file.toPath(), StandardCharsets.UTF_8)) {
            w.write("{\n\tTools = ordered() {\n");
            for (int i = 0; i < markers.size(); i++) {
                String path = "TrackPath" + (i + 1);
                boolean shrink = markers.get(i).shrink;
                double[][] track = track(i);
                w.write("\t\t" + nodeName(i, markers.get(i).name) + " = Transform {\n\t\t\tInputs = {\n");
                w.write("\t\t\t\tCenter = Input { SourceOp = \"" + path + "\", Source = \"Value\", },\n");
                if (shrink) w.write("\t\t\t\tSize = Input { SourceOp = \"" + path + "Size\", Source = \"Value\", },\n");
                w.write("\t\t\t},\n\t\t\tViewInfo = OperatorInfo { Pos = { " + i * 110 + ", 0, }, },\n\t\t},\n");
                w.write("\t\t" + path + " = XYPath {\n\t\t\tShowKeyPoints = false,\n\t\t\tInputs = {\n");
                w.write("\t\t\t\tX = Input { SourceOp = \"" + path + "X\", Source = \"Value\", },\n");
                w.write("\t\t\t\tY = Input { SourceOp = \"" + path + "Y\", Source = \"Value\", },\n\t\t\t},\n\t\t},\n");
                for (int axis = 0; axis < (shrink ? 3 : 2); axis++) {
                    w.write("\t\t" + path + AXES[axis] + " = BezierSpline {\n\t\t\tKeyFrames = {\n");
                    for (int frame = 0; frame < track.length; frame++) {
                        w.write(
                            String.format(
                                Locale.ROOT,
                                "\t\t\t\t[%d] = { %.6f, Flags = { Linear = true, }, },\n",
                                frame,
                                track[frame][axis]));
                    }
                    w.write("\t\t\t},\n\t\t},\n");
                }
            }
            w.write("\t},\n}\n");
        }
    }
}

package com.flurben.flashbacknh.export;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.flurben.flashbacknh.editor.TrackingMarker;

class TrackingDataTest {

    @TempDir
    File tmp;

    private static final float[] IDENTITY = { 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1 };
    /** 90 degrees high, twice as wide, looking along -z. */
    private static final float[] PERSPECTIVE = { 0.5f, 0, 0, 0, 0, 1, 0, 0, 0, 0, -1, -1, 0, 0, -0.1f, 0 };

    @Test
    void projectsToTheCornersOfThePicture() {
        assertArrayEquals(
            new double[] { 0.5, 0.5, 0.2, 1 },
            TrackingData.project(IDENTITY, PERSPECTIVE, 0, 0, -5),
            1e-9);
        assertArrayEquals(new double[] { 1, 1, 0.2, 1 }, TrackingData.project(IDENTITY, PERSPECTIVE, 10, 5, -5), 1e-9);
        assertArrayEquals(
            new double[] { 0, 0, 0.2, 1 },
            TrackingData.project(IDENTITY, PERSPECTIVE, -10, -5, -5),
            1e-9);
        float[] moved = IDENTITY.clone();
        moved[12] = 5; // the camera 5 to the left
        assertArrayEquals(new double[] { 0.75, 0.5, 0.2, 1 }, TrackingData.project(moved, PERSPECTIVE, 0, 0, -5), 1e-9);
        assertNull(TrackingData.project(IDENTITY, PERSPECTIVE, 0, 0, 5));
        assertNull(TrackingData.project(IDENTITY, PERSPECTIVE, 1, 1, 0));
    }

    private static TrackingMarker named(String name) {
        TrackingMarker m = new TrackingMarker();
        m.name = name;
        return m;
    }

    @Test
    void namesCannotAddCode() throws IOException {
        TrackingData data = new TrackingData(
            Arrays.asList(named("Sign"), named("Sign"), named("end"), named("} x = os.execute(\"a\") {"), named("?")));
        double[] at = { 0.25, 0.75, 0.2, 1 };
        data.addFrame(new double[][] { at, null, at, at, at });
        data.addFrame(new double[][] { at, at, at, at, at });
        File f = new File(tmp, "x.setting");
        data.write(f);
        String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        for (String node : new String[] { "Track1_Sign", "Track2_Sign", "Track3_end", "Track4_x_os_execute_a",
            "Track5" }) assertTrue(s.contains("\t" + node + " = Transform {"), node);
        assertFalse(s.contains("os.execute"));
        assertTrue(s.contains("[0] = { 0.250000, Flags"));
        assertTrue(s.contains("[0] = { -10.000000, Flags"));
        assertEquals(20, s.split("Linear = true", -1).length - 1);
    }

    private static double[] values(String setting, String spline) {
        String s = setting.substring(setting.indexOf("\t" + spline + " = BezierSpline"));
        return Arrays.stream(
            s.substring(0, s.indexOf("\n\t\t},"))
                .split("\n"))
            .filter(l -> l.contains("Linear"))
            .mapToDouble(l -> Double.parseDouble(l.split("[{,]")[1]))
            .toArray();
    }

    @Test
    void shrinksAndHidesOnlyWhereWanted() throws IOException {
        TrackingMarker both = named("a"), plain = named("b");
        both.shrink = both.hide = true;
        TrackingData data = new TrackingData(Arrays.asList(both, plain));
        double[][] frames = { { 0.5, 0.5, 0.1, 1 }, { 0.5, 0.5, 0.2, 0.8 }, // closest
            { 0.5, 0.5, 0.4, 0.1 }, // covered, so it does not count as the closest
            { 1.1, 0.5, 0.4, Double.NaN }, // left the picture covered
            { 0.5, 0.5, 0.1, 1 }, { 1.1, 0.5, 0.3, Double.NaN }, // left it uncovered
            { 9, 0.5, 90, Double.NaN }, null };
        for (double[] f : frames) data.addFrame(new double[][] { f, f });
        File f = new File(tmp, "y.setting");
        data.write(f);
        String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        assertArrayEquals(new double[] { 0.5, 1, 1, 1, 0.5, 1.5, 5, 1 }, values(s, "TrackPath1Size"), 1e-6);
        assertArrayEquals(new double[] { 0.5, 0.5, -10, -10, 0.5, 1.1, 9, -10 }, values(s, "TrackPath1X"), 1e-6);
        assertArrayEquals(new double[] { 0.5, 0.5, 0.5, 1.1, 0.5, 1.1, 9, -10 }, values(s, "TrackPath2X"), 1e-6);
        assertTrue(s.contains("Size = Input { SourceOp = \"TrackPath1Size\""));
        assertFalse(s.contains("TrackPath2Size"));
    }

    @Test
    void fileNextToTheVideoOrInTheFolder() {
        assertEquals(new File(tmp, "a.b.setting"), TrackingData.fileFor(new File(tmp, "a.b.mp4")));
        assertEquals(new File(tmp, "tracking.setting"), TrackingData.fileFor(tmp));
    }
}

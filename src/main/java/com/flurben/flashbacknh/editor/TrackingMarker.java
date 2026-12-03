package com.flurben.flashbacknh.editor;

/**
 * A mark pinned to a block, player or mob, for attaching things to it in a video editor. Not to be confused with the
 * markers on the timeline.
 */
public final class TrackingMarker {

    public enum Shape {

        CROSS("Cross"),
        DOT("Dot"),
        CHECKER("Checker");

        public final String displayName;

        Shape(String displayName) {
            this.displayName = displayName;
        }
    }

    public enum Color {

        GREEN("Green", 0x20FF20),
        MAGENTA("Magenta", 0xFF20E0),
        WHITE("White", 0xFFFFFF);

        public final String displayName;
        public final int rgb;

        Color(String displayName, int rgb) {
            this.displayName = displayName;
            this.rgb = rgb;
        }
    }

    public static final double MIN_SIZE = 0.05, MAX_SIZE = 4;

    public String name = "";
    /** What it is attached to, as {@code ReplayHandler.entityKey}. Empty for a fixed place in the world. */
    public String target = "";
    /** The target's name when it was attached. */
    public String targetName = "";
    /** The dimension of a fixed place. */
    public int dimension;
    /** The place, or with a target the offset from its feet: right, up and forward of its heading. */
    public double x, y, z;
    public Shape shape = Shape.CROSS;
    public Color color = Color.GREEN;
    /** Width in blocks. */
    public double size = 0.4;
    /** Whether the video shows it. Its position is exported either way. */
    public boolean visible = true;
    /** Whether what is attached in the video editor gets smaller with distance. */
    public boolean shrink;
    /** Whether what is attached in the video editor disappears while something covers the marker. */
    public boolean hide;

    /**
     * Where a marker with a target is in the world.
     *
     * @param pose the target's feet and heading: x, y, z, yaw
     */
    public double[] attachedPosition(double[] pose) {
        double h = Math.toRadians(pose[3]);
        // a heading of 0 faces +z; its right is -x
        double fx = -Math.sin(h), fz = Math.cos(h);
        return new double[] { pose[0] + fx * z - fz * x, pose[1] + y, pose[2] + fz * z + fx * x };
    }

    /** Sets the offset that puts it at this place in the world. The reverse of {@link #attachedPosition}. */
    public void attachAt(double[] pose, double px, double py, double pz) {
        double h = Math.toRadians(pose[3]);
        double fx = -Math.sin(h), fz = Math.cos(h);
        double dx = px - pose[0], dz = pz - pose[2];
        x = -dx * fz + dz * fx;
        y = py - pose[1];
        z = dx * fx + dz * fz;
    }

    /** Makes one read from a file safe to use. False when it has no usable position. */
    boolean repair() {
        if (name == null) name = "";
        if (target == null) target = "";
        if (targetName == null) targetName = "";
        if (shape == null) shape = Shape.CROSS;
        if (color == null) color = Color.GREEN;
        if (Double.isNaN(size)) size = 0.4;
        size = Math.max(MIN_SIZE, Math.min(MAX_SIZE, size));
        return Math.abs(x) <= 3.0e7 && Math.abs(y) <= 3.0e7 && Math.abs(z) <= 3.0e7;
    }
}

package com.flurben.flashbacknh.editor;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TrackingMarkerTest {

    @Test
    void turnsWithItsTarget() {
        TrackingMarker m = new TrackingMarker();
        // the target faces +z, the marker is in front of it and to its right
        m.attachAt(new double[] { 10, 64, 20, 0 }, 9, 65.5, 22);
        assertArrayEquals(new double[] { 1, 1.5, 2 }, new double[] { m.x, m.y, m.z }, 1e-9);
        assertArrayEquals(new double[] { 9, 65.5, 22 }, m.attachedPosition(new double[] { 10, 64, 20, 0 }), 1e-9);
        // a yaw of 90 faces -x and has -z to its right
        assertArrayEquals(new double[] { -2, 1.5, -1 }, m.attachedPosition(new double[] { 0, 0, 0, 90 }), 1e-9);
        m.attachAt(new double[] { 3, 4, 5, 37 }, 1, 2, 3);
        assertArrayEquals(new double[] { 1, 2, 3 }, m.attachedPosition(new double[] { 3, 4, 5, 37 }), 1e-9);
    }

    @Test
    void savedAndUndone() {
        EditorState s = EditorState.createDefault();
        EditHistory history = new EditHistory();
        history.reset(s);
        TrackingMarker m = new TrackingMarker();
        m.name = "Door";
        m.shape = TrackingMarker.Shape.DOT;
        m.visible = false;
        s.trackingMarkers.add(m);
        history.changed();
        history.settle(s);
        TrackingMarker read = EditorState.fromJson(s.toJson()).trackingMarkers.get(0);
        assertEquals("Door", read.name);
        assertEquals(TrackingMarker.Shape.DOT, read.shape);
        assertFalse(read.visible);
        assertTrue(history.undo(s));
        assertEquals(0, s.trackingMarkers.size());
        assertTrue(history.redo(s));
        assertEquals("Door", s.trackingMarkers.get(0).name);
    }

    @Test
    void badOnesAreRepairedOrDropped() {
        assertEquals(0, EditorState.fromJson("{}").trackingMarkers.size());
        EditorState s = EditorState.fromJson(
            "{\"trackingMarkers\":[null,{\"x\":NaN},{\"y\":1e300},"
                + "{\"name\":null,\"target\":null,\"shape\":\"NOPE\",\"size\":1e9}]}");
        assertEquals(1, s.trackingMarkers.size());
        TrackingMarker m = s.trackingMarkers.get(0);
        assertEquals("", m.name + m.target);
        assertEquals(TrackingMarker.Shape.CROSS, m.shape);
        assertEquals(TrackingMarker.MAX_SIZE, m.size);
    }
}

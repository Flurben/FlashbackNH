package com.flurben.flashbacknh.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;

import org.junit.jupiter.api.Test;

class HiddenArmorTest {

    @Test
    void savedAndUndone() {
        EditorState s = EditorState.createDefault();
        EditHistory history = new EditHistory();
        history.reset(s);
        s.visuals.toggleArmor("#5", 3);
        s.visuals.toggleArmor("#5", 0);
        history.changed();
        history.settle(s);
        Visuals read = EditorState.fromJson(s.toJson()).visuals;
        assertTrue(read.isArmorHidden("#5", 3));
        assertTrue(read.isArmorHidden("#5", 0));
        assertFalse(read.isArmorHidden("#5", 1));
        assertFalse(read.isArmorHidden("#6", 3));
        assertTrue(history.undo(s));
        assertTrue(s.visuals.hiddenArmor.isEmpty());
        assertTrue(history.redo(s));
        assertEquals(9, (int) s.visuals.hiddenArmor.get("#5"));
        s.visuals.toggleArmor("#5", 0);
        s.visuals.toggleArmor("#5", 3);
        assertTrue(s.visuals.hiddenArmor.isEmpty());
    }

    @Test
    void oldAndBadOnesLoad() {
        assertEquals(Collections.emptyMap(), EditorState.fromJson("{\"visuals\":{}}").visuals.hiddenArmor);
        assertEquals(
            Collections.emptyMap(),
            EditorState.fromJson("{\"visuals\":{\"hiddenArmor\":null}}").visuals.hiddenArmor);
        Visuals v = EditorState
            .fromJson("{\"visuals\":{\"hiddenArmor\":{\"a\":null,\"b\":16,\"c\":-1,\"d\":0}}}").visuals;
        assertEquals(Collections.singletonMap("c", 15), v.hiddenArmor);
    }
}

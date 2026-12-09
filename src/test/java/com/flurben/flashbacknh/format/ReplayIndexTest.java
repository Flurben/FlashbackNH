package com.flurben.flashbacknh.format;

import static com.flurben.flashbacknh.format.ReplayIndex.chunkKey;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;

import org.junit.jupiter.api.Test;

class ReplayIndexTest {

    private static final long A = chunkKey(0, 0), C = chunkKey(10, 10), E = chunkKey(20, 20), F = chunkKey(-5, 3);

    /** A world joined at tick 0: a bulk packet for C and E at tick 2, F unloaded at tick 1, A loaded at tick 5. */
    private static ReplayIndex world() {
        ReplayIndex index = new ReplayIndex();
        index.addBoundary(0, 8, true);
        index.addChunkData(1, new long[] { F });
        index.addChunkUnload(1, F);
        index.addChunkData(2, new long[] { C, E });
        index.addChunkData(5, new long[] { A });
        return index;
    }

    @Test
    void rewindRestoresEveryChunkThatDiffers() {
        ReplayIndex.Rewind plan = world().planRewind(10, 3, Collections.singletonList(C));
        assertNotNull(plan);
        assertEquals(0, plan.boundary.tick);
        // a block changed in C, which changes the light of its neighbours
        assertTrue(plan.chunks.contains(C));
        assertTrue(plan.chunks.contains(chunkKey(11, 9)));
        // E came in the same packet as C, so restoring C restores E as well
        assertTrue(plan.chunks.contains(E));
        // A was loaded after the target tick
        assertTrue(plan.chunks.contains(A));
        // F was unloaded before the target, with its entities
        assertTrue(plan.chunks.contains(F));
        assertFalse(plan.chunks.contains(chunkKey(50, 50)));
    }

    @Test
    void anUnreadableRecordMeansReloading() {
        ReplayIndex index = world();
        index.addChunkData(4, null);
        assertNull(index.planRewind(10, 3, Collections.emptyList()));
    }

    @Test
    void aReplacedWorldInBetweenMeansReloading() {
        ReplayIndex index = world();
        index.addBoundary(6, 1000, true);
        assertNull(index.planRewind(10, 3, Collections.emptyList()));
        assertNotNull(index.planRewind(10, 7, Collections.emptyList()));
    }

    @Test
    void weatherChangeAfterADimensionChangeMeansReloading() {
        ReplayIndex index = world();
        index.addBoundary(6, 1000, false);
        index.addGlobalChange(8);
        assertNull(index.planRewind(10, 7, Collections.emptyList()));
        assertNotNull(index.planRewind(7, 6, Collections.emptyList()));
    }
}

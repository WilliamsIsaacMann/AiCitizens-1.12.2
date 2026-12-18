package com.itamio.aicitizens;

import com.itamio.aicitizens.recording.RecordedEvent;
import com.itamio.aicitizens.recording.RecordingData;
import com.itamio.aicitizens.recording.RecordingSummarizer;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RecordingSummarizerTest {
    private static RecordedEvent event(String type, int x, int y, int z) {
        return RecordedEvent.at(type, 20, 0, x + 0.5D, y + 0.5D, z + 0.5D);
    }

    @Test
    public void summarizesActionsAndWorkArea() {
        RecordingData data = new RecordingData();
        data.id = "r1";
        data.owner = "Steve";
        data.description = "mined stone";
        data.startX = 0;
        data.startY = 64;
        data.startZ = 0;

        RecordedEvent break1 = event("break", 5, 64, 5);
        break1.block = "minecraft:stone";
        data.events.add(break1);
        RecordedEvent break2 = event("break", 6, 64, 5);
        break2.block = "minecraft:stone";
        data.events.add(break2);
        RecordedEvent break3 = event("break", 7, 65, 6);
        break3.block = "minecraft:coal_ore";
        data.events.add(break3);

        RecordedEvent place = event("place", 1, 64, 1);
        place.block = "minecraft:torch";
        data.events.add(place);

        RecordedEvent pickup = event("pickup", 5, 64, 5);
        pickup.item = "minecraft:cobblestone";
        pickup.count = 3;
        data.events.add(pickup);

        data.events.add(event("move", 40, 64, 40));
        data.events.add(event("move", 41, 64, 41));

        RecordingSummarizer.Summary summary = RecordingSummarizer.summarize(data);
        assertEquals(2, (int) summary.blocksMined.get("minecraft:stone"));
        assertEquals(1, (int) summary.blocksMined.get("minecraft:coal_ore"));
        assertEquals(3, (int) summary.itemsPicked.get("minecraft:cobblestone"));
        assertEquals(1, (int) summary.blocksPlaced.get("minecraft:torch"));
        assertTrue(summary.targetBlocks.contains("minecraft:stone"));
        // work area is the break bounding box expanded by 3
        assertEquals(5 - 3, summary.workArea[0]);
        assertEquals(7 + 3, summary.workArea[3]);
        assertFalse(summary.path.isEmpty());
        assertTrue(summary.timeline.toString(), summary.timeline.size() > 0);
    }

    @Test
    public void emptyRecordingStillProducesUsableDefaults() {
        RecordingData data = new RecordingData();
        data.startX = 10;
        data.startY = 70;
        data.startZ = -4;
        RecordingSummarizer.Summary summary = RecordingSummarizer.summarize(data);
        assertEquals("minecraft:stone", summary.targetBlocks.get(0));
        assertTrue(summary.workArea[0] <= 10 && summary.workArea[3] >= 10);
        assertTrue(summary.workArea[1] >= 0 && summary.workArea[4] <= 255);
        assertFalse(summary.notes.isEmpty());
    }

    @Test
    public void handlesNull() {
        RecordingSummarizer.Summary summary = RecordingSummarizer.summarize(null);
        assertEquals(0, summary.totalEvents);
    }
}

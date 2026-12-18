package com.itamio.aicitizens.recording;

import java.util.ArrayList;
import java.util.List;

/** Everything persisted for one demonstration: metadata, events and world snapshot. */
public final class RecordingData {
    public String id = "";
    public String owner = "";
    public String description = "";
    public long startedAt;
    public long endedAt;
    public int dim;
    public double startX;
    public double startY;
    public double startZ;
    public List<RecordedEvent> events = new ArrayList<RecordedEvent>();
    public WorldSnapshot snapshot;

    public long durationTicks() {
        long last = 0;
        for (RecordedEvent event : events) {
            last = Math.max(last, event.tick);
        }
        return last;
    }
}

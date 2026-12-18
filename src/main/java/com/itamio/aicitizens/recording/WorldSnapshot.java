package com.itamio.aicitizens.recording;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Bounded description of the world around the recording, captured on stop. */
public final class WorldSnapshot {
    public int dim;
    public int originX;
    public int originY;
    public int originZ;
    public int radius;
    public int minY;
    public int maxY;
    public Map<String, Integer> blockCounts = new LinkedHashMap<String, Integer>();
    /** Notable blocks as "registry@x,y,z", capped. */
    public List<String> notable = new ArrayList<String>();
    /** Living entity class names with counts. */
    public Map<String, Integer> entities = new LinkedHashMap<String, Integer>();

    public boolean isEmpty() {
        return blockCounts.isEmpty() && notable.isEmpty();
    }
}

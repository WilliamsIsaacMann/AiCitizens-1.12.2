package com.itamio.aicitizens.recording;

import com.itamio.aicitizens.util.JsonFiles;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Turns a raw recording into the compact observation the LLM (or the local
 * fallback) generalizes from. Pure Java: no Minecraft classes, fully testable.
 */
public final class RecordingSummarizer {
    private RecordingSummarizer() {
    }

    public static final class Summary {
        public String recordingId = "";
        public String owner = "";
        public String description = "";
        public int durationSeconds;
        public int totalEvents;
        public int[] start = new int[3];
        /** [minX,minY,minZ,maxX,maxY,maxZ] derived from actual block breaks. */
        public int[] workArea = new int[6];
        public Map<String, Integer> eventCounts = new LinkedHashMap<String, Integer>();
        public Map<String, Integer> blocksMined = new LinkedHashMap<String, Integer>();
        public Map<String, Integer> blocksPlaced = new LinkedHashMap<String, Integer>();
        public Map<String, Integer> itemsPicked = new LinkedHashMap<String, Integer>();
        public List<String> targetBlocks = new ArrayList<String>();
        public List<String> path = new ArrayList<String>();
        public List<String> timeline = new ArrayList<String>();
        public List<String> notes = new ArrayList<String>();

        public String toJson() {
            return JsonFiles.GSON.toJson(this);
        }
    }

    public static Summary summarize(RecordingData data) {
        Summary summary = new Summary();
        if (data == null) {
            return summary;
        }
        summary.recordingId = data.id;
        summary.owner = data.owner;
        summary.description = data.description;
        summary.durationSeconds = (int) Math.max(1, data.durationTicks() / 20);
        summary.totalEvents = data.events == null ? 0 : data.events.size();
        summary.start = new int[] {(int) Math.floor(data.startX), (int) Math.floor(data.startY), (int) Math.floor(data.startZ)};

        List<int[]> breakPositions = new ArrayList<int[]>();
        List<double[]> path = new ArrayList<double[]>();
        double lastPathX = data.startX;
        double lastPathY = data.startY;
        double lastPathZ = data.startZ;

        if (data.events != null) {
            for (RecordedEvent event : data.events) {
                if (event == null || event.type == null) {
                    continue;
                }
                summary.eventCounts.merge(event.type, 1, Integer::sum);
                switch (event.type) {
                    case "break":
                        if (event.block != null && !event.block.isEmpty()) {
                            summary.blocksMined.merge(event.block, 1, Integer::sum);
                        }
                        breakPositions.add(new int[] {(int) Math.floor(event.x), (int) Math.floor(event.y), (int) Math.floor(event.z)});
                        break;
                    case "place":
                        if (event.block != null && !event.block.isEmpty()) {
                            summary.blocksPlaced.merge(event.block, 1, Integer::sum);
                        }
                        break;
                    case "pickup":
                        if (event.item != null && !event.item.isEmpty()) {
                            summary.itemsPicked.merge(event.item, Math.max(1, event.count), Integer::sum);
                        }
                        break;
                    case "move":
                        double dx = event.x - lastPathX;
                        double dy = event.y - lastPathY;
                        double dz = event.z - lastPathZ;
                        if (dx * dx + dy * dy + dz * dz >= 64.0D) {
                            path.add(new double[] {event.x, event.y, event.z});
                            lastPathX = event.x;
                            lastPathY = event.y;
                            lastPathZ = event.z;
                        }
                        break;
                    default:
                        break;
                }
            }
        }
        summary.path.addAll(simplifyPath(path, 150));

        int minX = (int) data.startX, maxX = (int) data.startX;
        int minY = (int) data.startY, maxY = (int) data.startY;
        int minZ = (int) data.startZ, maxZ = (int) data.startZ;
        if (!breakPositions.isEmpty()) {
            minX = Integer.MAX_VALUE; minY = Integer.MAX_VALUE; minZ = Integer.MAX_VALUE;
            maxX = Integer.MIN_VALUE; maxY = Integer.MIN_VALUE; maxZ = Integer.MIN_VALUE;
            for (int[] pos : breakPositions) {
                minX = Math.min(minX, pos[0]); maxX = Math.max(maxX, pos[0]);
                minY = Math.min(minY, pos[1]); maxY = Math.max(maxY, pos[1]);
                minZ = Math.min(minZ, pos[2]); maxZ = Math.max(maxZ, pos[2]);
            }
        }
        // A little padding so the generalized work area is not a degenerate point.
        summary.workArea = new int[] {
                clamp(minX - 3, -30000000, 30000000), clamp(minY - 3, 0, 255), clamp(minZ - 3, -30000000, 30000000),
                clamp(maxX + 3, -30000000, 30000000), clamp(maxY + 3, 0, 255), clamp(maxZ + 3, -30000000, 30000000)
        };

        List<Map.Entry<String, Integer>> ranked = new ArrayList<Map.Entry<String, Integer>>(summary.blocksMined.entrySet());
        ranked.sort(Comparator.<Map.Entry<String, Integer>>comparingInt(Map.Entry::getValue).reversed());
        for (Map.Entry<String, Integer> entry : ranked) {
            if (summary.targetBlocks.size() >= 10) {
                break;
            }
            if (isMineable(entry.getKey())) {
                summary.targetBlocks.add(entry.getKey());
            }
        }
        if (summary.targetBlocks.isEmpty()) {
            summary.targetBlocks.add("minecraft:stone");
            summary.notes.add("No mineable block breaks were recorded; defaulting the target to stone.");
        }

        summary.timeline = compressTimeline(data.events);
        summary.notes.add(breakPositions.size() + " block break(s) recorded at " + distinctPositions(breakPositions) + " distinct position(s).");
        if (!summary.blocksMined.isEmpty()) {
            summary.notes.add("Mining is concentrated around y=" + medianY(breakPositions) + ".");
        }
        if (summary.path.size() <= 1) {
            summary.notes.add("The recording contains little movement; the work area is close to the start point.");
        }
        return summary;
    }

    /** Short human-readable timeline, compressed so repeated mining does not flood the prompt. */
    private static List<String> compressTimeline(List<RecordedEvent> events) {
        List<String> lines = new ArrayList<String>();
        if (events == null) {
            return lines;
        }
        int index = 0;
        while (index < events.size() && lines.size() < 160) {
            RecordedEvent event = events.get(index);
            if (event == null) {
                index++;
                continue;
            }
            if ("move".equals(event.type)) {
                index++;
                continue;
            }
            if ("break".equals(event.type)) {
                String block = event.block == null ? "?" : event.block;
                int count = 1;
                int j = index + 1;
                double sumX = event.x, sumY = event.y, sumZ = event.z;
                while (j < events.size()) {
                    RecordedEvent next = events.get(j);
                    if (next == null || !"break".equals(next.type) || !block.equals(next.block)) {
                        break;
                    }
                    if (Math.abs(next.x - event.x) > 16 || Math.abs(next.z - event.z) > 16) {
                        break;
                    }
                    count++;
                    sumX += next.x; sumY += next.y; sumZ += next.z;
                    j++;
                }
                lines.add("mined " + block + " x" + count + " around ("
                        + (int) (sumX / count) + "," + (int) (sumY / count) + "," + (int) (sumZ / count) + ")");
                index = j;
                continue;
            }
            if ("pickup".equals(event.type)) {
                lines.add("picked up " + event.item + " x" + Math.max(1, event.count));
            } else if ("place".equals(event.type)) {
                lines.add("placed " + event.block + " at (" + (int) event.x + "," + (int) event.y + "," + (int) event.z + ")");
            } else if ("attack".equals(event.type)) {
                lines.add("attacked " + event.detail);
            } else if ("interact".equals(event.type)) {
                lines.add("interacted " + event.detail + " at (" + (int) event.x + "," + (int) event.y + "," + (int) event.z + ")");
            } else {
                lines.add(event.type + " " + event.detail);
            }
            index++;
        }
        if (index < events.size()) {
            lines.add("... timeline truncated ...");
        }
        return lines;
    }

    private static List<String> simplifyPath(List<double[]> path, int cap) {
        List<String> out = new ArrayList<String>();
        if (path.isEmpty()) {
            return out;
        }
        int step = Math.max(1, (int) Math.ceil(path.size() / (double) cap));
        for (int i = 0; i < path.size(); i += step) {
            double[] point = path.get(i);
            out.add((int) point[0] + "," + (int) point[1] + "," + (int) point[2]);
        }
        if (!out.isEmpty() && step > 1) {
            double[] last = path.get(path.size() - 1);
            String lastLine = (int) last[0] + "," + (int) last[1] + "," + (int) last[2];
            if (!out.get(out.size() - 1).equals(lastLine)) {
                out.add(lastLine);
            }
        }
        return out;
    }

    private static int distinctPositions(List<int[]> positions) {
        List<String> keys = new ArrayList<String>();
        for (int[] pos : positions) {
            String key = pos[0] + "," + pos[1] + "," + pos[2];
            if (!keys.contains(key)) {
                keys.add(key);
            }
        }
        return keys.size();
    }

    private static int medianY(List<int[]> positions) {
        if (positions.isEmpty()) {
            return 64;
        }
        List<Integer> ys = new ArrayList<Integer>();
        for (int[] pos : positions) {
            ys.add(pos[1]);
        }
        Collections.sort(ys);
        return ys.get(ys.size() / 2);
    }

    private static boolean isMineable(String block) {
        if (block == null) {
            return false;
        }
        String lower = block.toLowerCase(Locale.ROOT);
        return !(lower.contains("air") || lower.contains("bedrock") || lower.contains("barrier")
                || lower.contains("command_block") || lower.contains("end_portal")
                || lower.contains("structure_block") || lower.contains("portal"));
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}

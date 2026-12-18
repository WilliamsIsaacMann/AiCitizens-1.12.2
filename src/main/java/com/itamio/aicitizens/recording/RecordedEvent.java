package com.itamio.aicitizens.recording;

/** One observed player action or movement sample. Plain Gson data. */
public final class RecordedEvent {
    public String type = "";
    public long tick;
    public int dim;
    public double x;
    public double y;
    public double z;
    public float yaw;
    public float pitch;
    public String block = "";
    public String item = "";
    public String detail = "";
    public int count;

    public RecordedEvent() {
    }

    public static RecordedEvent at(String type, long tick, int dim, double x, double y, double z) {
        RecordedEvent event = new RecordedEvent();
        event.type = type;
        event.tick = tick;
        event.dim = dim;
        event.x = x;
        event.y = y;
        event.z = z;
        return event;
    }

    @Override
    public String toString() {
        StringBuilder out = new StringBuilder(type).append("@").append((int) x).append(',').append((int) y).append(',').append((int) z);
        if (!block.isEmpty()) {
            out.append(' ').append(block);
        }
        if (!item.isEmpty()) {
            out.append(' ').append(item);
            if (count > 1) {
                out.append(" x").append(count);
            }
        }
        if (!detail.isEmpty()) {
            out.append(" (").append(detail).append(')');
        }
        return out.toString();
    }
}

package com.itamio.aicitizens.util;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** Small, dependency-free JSON helpers shared by the recorder, profiles and the roster. */
public final class JsonFiles {
    public static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    private JsonFiles() {
    }

    public static <T> T read(File file, Class<T> type) throws IOException {
        try (FileReader reader = new FileReader(file)) {
            return GSON.fromJson(reader, type);
        }
    }

    public static JsonObject readObject(File file) throws IOException {
        return new JsonParser().parse(readString(file)).getAsJsonObject();
    }

    public static String readString(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    /** Writes atomically (temp file + rename) so a crash cannot truncate a roster or profile. */
    public static void write(File file, Object value) throws IOException {
        File parent = file.getParentFile();
        if (parent != null) {
            parent.mkdirs();
        }
        File temp = new File(file.getPath() + ".tmp");
        try (FileWriter writer = new FileWriter(temp)) {
            GSON.toJson(value, writer);
        }
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    public static void writeString(File file, String value) throws IOException {
        File parent = file.getParentFile();
        if (parent != null) {
            parent.mkdirs();
        }
        Files.write(file.toPath(), value.getBytes(StandardCharsets.UTF_8));
    }
}

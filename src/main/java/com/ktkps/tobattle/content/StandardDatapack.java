package com.ktkps.tobattle.content;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.ktkps.tobattle.ToBattleMod;
import com.mojang.logging.LogUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import org.slf4j.Logger;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/** Installs one versioned external pack; gameplay reads it only through Minecraft's ResourceManager. */
public final class StandardDatapack {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String ID = "tobattle:standard";
    private static final String TEMPLATE = "/tobattle/standard-datapack.zip";
    private StandardDatapack() {}

    public static void register(AddPackFindersEvent event) {
        // Trusted repositories only advertise unmodified built-in packs during the registry handshake.
        // This pack is editable on disk, so it must not be advertised as a known built-in pack.
        if (event.getPackType() != PackType.SERVER_DATA || event.isTrusted()) return;
        Path installed;
        try { installed = install(); }
        catch (IOException failure) { throw new UncheckedIOException("Cannot install ToBattle standard datapack", failure); }
        event.addRepositorySource(consumer -> {
            Pack pack = Pack.readMetaAndCreate(
                    new PackLocationInfo(ID, Component.literal("ToBattle — стандартный набор"), PackSource.DEFAULT, Optional.empty()),
                    new FilePackResources.FileResourcesSupplier(installed), PackType.SERVER_DATA,
                    new PackSelectionConfig(false, Pack.Position.BOTTOM, false));
            if (pack == null) throw new IllegalStateException("Invalid ToBattle datapack: " + installed);
            consumer.accept(pack);
        });
    }

    private static Path install() throws IOException {
        byte[] template;
        try (InputStream input = ToBattleMod.class.getResourceAsStream(TEMPLATE)) {
            if (input == null) throw new IOException("Missing bundled datapack " + TEMPLATE);
            template = input.readAllBytes();
        }
        return install(FMLPaths.GAMEDIR.get().resolve("tobattle_addons"), template);
    }

    static synchronized Path install(Path directory, byte[] template) throws IOException {
        int required;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(template))) {
            required = -1;
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (entry.getName().equals("pack.mcmeta")) { required = version(zip); break; }
            }
            if (required < 0) throw new IOException("Bundled datapack has no pack.mcmeta");
        }
        Files.createDirectories(directory);
        Path target = directory.resolve("tobattle-standard.zip");
        boolean exists = Files.exists(target, LinkOption.NOFOLLOW_LINKS);
        if (exists && !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Expected regular datapack file: " + target);
        int current = exists ? version(target) : 0;
        if (exists && current >= required) {
            LOGGER.info("Keeping ToBattle datapack version {} (shipped {}): {}", current, required, target);
            return target;
        }
        // Keep the active archive in place until both the new ZIP and the backup are ready.
        Path staged = Files.createTempFile(directory, ".tobattle-standard-", ".tmp");
        try {
            Files.write(staged, template);
            if (version(staged) != required) throw new IOException("Staged datapack version mismatch");
            if (exists) archive(target, directory.resolve("backups"), current);
            Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(staged); }
        LOGGER.info("Installed ToBattle datapack version {} (previous {}): {}", required, current, target);
        return target;
    }

    private static void archive(Path target, Path directory, int version) throws IOException {
        Files.createDirectories(directory);
        Path staged = Files.createTempFile(directory, "tobattle-standard-v" + version + "-", ".tmp");
        String name = staged.getFileName().toString();
        Path backup = staged.resolveSibling(name.substring(0, name.length() - 4) + ".zip.disabled");
        try {
            Files.copy(target, staged, StandardCopyOption.REPLACE_EXISTING);
            Files.move(staged, backup, StandardCopyOption.ATOMIC_MOVE);
        } finally { Files.deleteIfExists(staged); }
        LOGGER.info("Saved inactive backup of ToBattle datapack version {}: {}", version, backup);
    }

    private static int version(Path archive) throws IOException {
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            var metadata = zip.getEntry("pack.mcmeta");
            if (metadata == null) throw new IOException("Missing pack.mcmeta in " + archive);
            try (InputStream input = zip.getInputStream(metadata)) { return version(input); }
        }
    }

    private static int version(InputStream input) throws IOException {
        byte[] bytes = input.readNBytes(16_385);
        if (bytes.length > 16_384) throw new IOException("Datapack metadata exceeds size limit");
        try {
            JsonObject metadata = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject own = metadata.getAsJsonObject("tobattle");
            if (own == null || !ID.equals(own.get("id").getAsString())) throw new IllegalArgumentException("Unexpected pack ID");
            var number = own.get("version").getAsJsonPrimitive();
            if (!number.isNumber()) throw new IllegalArgumentException("Expected integer version");
            int version = number.getAsBigDecimal().intValueExact();
            if (version < 0) throw new IllegalArgumentException("Negative version");
            return version;
        } catch (RuntimeException failure) { throw new IOException("Invalid ToBattle datapack metadata", failure); }
    }
}

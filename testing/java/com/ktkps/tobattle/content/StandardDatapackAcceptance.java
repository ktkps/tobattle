package com.ktkps.tobattle.content;

import com.ktkps.tobattle.acceptance.Checks;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import static com.ktkps.tobattle.acceptance.Checks.check;
import static com.ktkps.tobattle.acceptance.Checks.equal;

public final class StandardDatapackAcceptance {
    private StandardDatapackAcceptance() {}

    public static void run(Checks checks) {
        checks.run("standard pack upgrades keep previous ZIPs inactive, including local edits", () -> {
            var directory = Files.createTempDirectory("tobattle-pack-upgrade-");
            try {
                var initial = pack(1, "initial");
                var edited = pack(1, "local edit");
                var upgraded = pack(2, "upgraded");
                var latest = pack(3, "latest");
                var installed = StandardDatapack.install(directory, initial);
                var backups = directory.resolve("backups");
                check(!Files.exists(backups), "First install created a backup");
                Files.write(installed, edited);
                StandardDatapack.install(directory, initial);
                check(Arrays.equals(edited, Files.readAllBytes(installed)), "Same version replaced local edits");

                StandardDatapack.install(directory, upgraded);
                StandardDatapack.install(directory, latest);
                StandardDatapack.install(directory, upgraded);
                check(Arrays.equals(latest, Files.readAllBytes(installed)), "Older bundled version replaced the installed ZIP");
                try (var files = Files.list(backups)) {
                    var copies = files.sorted().toList();
                    equal(2, copies.size());
                    check(copies.get(0).getFileName().toString().matches("tobattle-standard-v1-.*\\.zip\\.disabled"), "Version 1 backup is not disabled");
                    check(copies.get(1).getFileName().toString().matches("tobattle-standard-v2-.*\\.zip\\.disabled"), "Version 2 backup is not disabled");
                    check(Arrays.equals(edited, Files.readAllBytes(copies.get(0))), "Backup lost local edits");
                    check(Arrays.equals(upgraded, Files.readAllBytes(copies.get(1))), "Later upgrade lost the previous ZIP");
                }
            } finally { deleteFixture(directory); }
        });
        checks.run("standard pack upgrade leaves the active ZIP in place if the backup fails", () -> {
            var directory = Files.createTempDirectory("tobattle-pack-backup-failure-");
            try {
                var initial = pack(1, "local edit");
                var installed = StandardDatapack.install(directory, initial);
                Files.createFile(directory.resolve("backups"));
                try {
                    StandardDatapack.install(directory, pack(2, "new"));
                    throw new AssertionError("Upgrade succeeded without a backup directory");
                } catch (IOException expected) {
                    check(Arrays.equals(initial, Files.readAllBytes(installed)), "Failed upgrade changed the active ZIP");
                }
            } finally { deleteFixture(directory); }
        });
    }

    private static byte[] pack(int version, String content) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("pack.mcmeta"));
            var metadata = """
                    {"pack":{"pack_format":48,"description":"Fixture"},"tobattle":{"id":"tobattle:standard","version":%d}}
                    """.formatted(version);
            zip.write(metadata.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("fixture.txt"));
            zip.write(content.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return bytes.toByteArray();
    }

    private static void deleteFixture(Path directory) throws IOException {
        try (var paths = Files.walk(directory)) {
            for (var path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
        }
    }
}

package com.ktkps.tobattle.acceptance;

import net.neoforged.fml.common.Mod;

/** Loaded only by runAcceptanceServer; no production hooks or test branches in the mod. */
@Mod("tobattle_acceptance")
public final class ServerAcceptanceMod {
    public ServerAcceptanceMod() throws Exception {
        var report = java.nio.file.Path.of(System.getProperty("tobattle.acceptance.report"));
        java.nio.file.Files.createDirectories(report.getParent());
        net.minecraft.gametest.framework.GlobalTestReporter.replaceWith(new net.minecraft.gametest.framework.JUnitLikeTestReporter(report.toFile()));
    }
}

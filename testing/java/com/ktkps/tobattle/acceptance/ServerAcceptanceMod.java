package com.ktkps.tobattle.acceptance;

import net.neoforged.fml.common.Mod;

/** Loaded only by runAcceptanceServer; no production hooks or test branches in the mod. */
@Mod("tobattle_acceptance")
public final class ServerAcceptanceMod {
    static final java.util.concurrent.atomic.AtomicBoolean FAIL_NEXT_RELOAD=new java.util.concurrent.atomic.AtomicBoolean();
    public ServerAcceptanceMod() throws Exception {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.AddReloadListenerEvent event)->
            event.addListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener)manager->{
                if(FAIL_NEXT_RELOAD.getAndSet(false))throw new IllegalArgumentException("Deliberate verification reload failure");
            }));
        var report = java.nio.file.Path.of(System.getProperty("tobattle.acceptance.report"));
        java.nio.file.Files.createDirectories(report.getParent());
        net.minecraft.gametest.framework.GlobalTestReporter.replaceWith(new net.minecraft.gametest.framework.JUnitLikeTestReporter(report.toFile()));
    }
}

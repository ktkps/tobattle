package com.ktkps.tobattle.server;

import com.ktkps.tobattle.content.ContentCatalog;
import com.ktkps.tobattle.verification.ContentVerification;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;

/** One bounded background job per server; all Minecraft access and replies stay on its thread. */
public final class VerificationCommands {
    private static final Map<MinecraftServer, Job> JOBS = new IdentityHashMap<>();
    private static final class Job {
        final AtomicBoolean cancelled = new AtomicBoolean();
        final ExecutorService worker = Executors.newSingleThreadExecutor(r -> { var t=new Thread(r,"ToBattle verification");t.setDaemon(true);return t; });
        volatile int completed, limited;
        volatile String status="running";
    }
    private VerificationCommands() {}
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("tobattle")
            .then(Commands.literal("validate").requires(s->s.hasPermission(2)).executes(c->validate(c.getSource())))
            .then(Commands.literal("test").requires(s->s.hasPermission(2))
            .then(Commands.literal("status").executes(c->{var j=JOBS.get(c.getSource().getServer());c.getSource().sendSuccess(()->Component.literal(j==null?"No verification job":j.status+"; cases="+j.completed+"; limited="+j.limited),false);return 1;}))
            .then(Commands.literal("stop").executes(c->{var j=JOBS.get(c.getSource().getServer());if(j!=null)j.cancelled.set(true);return 1;}))
            .then(Commands.literal("server").executes(c->{
                try{var lines=ServerVerification.run(c.getSource().getServer());lines.forEach(line->c.getSource().sendSuccess(()->Component.literal(line),false));return 1;}
                catch(RuntimeException e){c.getSource().sendFailure(Component.literal("Server verification failed: "+e.getMessage()));return 0;}
            }))
            .then(Commands.literal("scenarios").executes(c->start(c.getSource(),0,0)))
            .then(Commands.literal("bots").then(Commands.argument("games",IntegerArgumentType.integer(1,10000))
                .executes(c->start(c.getSource(),IntegerArgumentType.getInteger(c,"games"),0))
                .then(Commands.argument("seed",LongArgumentType.longArg()).executes(c->start(c.getSource(),IntegerArgumentType.getInteger(c,"games"),LongArgumentType.getLong(c,"seed"))))))));
    }
    private static int validate(CommandSourceStack source) {
        try {
            var catalog = ContentCatalog.load(source.getServer().getResourceManager());
            var battle = catalog.collection().battle();
            source.sendSuccess(() -> Component.literal("Valid ToBattle content: cards=" + battle.cards().size()
                    + ", decks=" + catalog.collection().decks().size()
                    + ", boosters=" + catalog.boosters().definitions().size()
                    + ", Lua programs=" + battle.programs().size()), false);
            return 1;
        } catch (IOException | RuntimeException failure) {
            source.sendFailure(Component.literal("Invalid ToBattle content: " + failure.getMessage()));
            return 0;
        }
    }
    private static int start(CommandSourceStack source,int games,long seed) {
        var server=source.getServer();var old=JOBS.get(server);
        if(old!=null&&old.status.equals("running")){source.sendFailure(Component.literal("Verification already running; /tobattle test stop"));return 0;}
        final com.ktkps.tobattle.content.ContentCatalog snapshot;
        try{snapshot=ServerContent.current(server);}
        catch(Exception e){source.sendFailure(Component.literal("Invalid content: "+e.getMessage()));return 0;}
        if(games==0&&snapshot.scenarios().isEmpty()){source.sendFailure(Component.literal("No tobattle/tests scenarios in active datapacks"));return 0;}
        if(games>0&&snapshot.collection().decks().isEmpty()){source.sendFailure(Component.literal("No tobattle/decks definitions for bot games"));return 0;}
        var job=new Job();JOBS.put(server,job);
        Path report=server.getServerDirectory().resolve("logs/tobattle-tests/"+UUID.randomUUID()+".txt");
        source.sendSuccess(()->Component.literal("Testing "+(games==0?"content scenarios":games+" games")+"; seed="+seed+"; report="+report),false);
        job.worker.submit(()->{
            long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(10);
            try{
                Files.createDirectories(report.getParent());
                String archive=com.ktkps.tobattle.verification.VerificationReport.archive(snapshot);
                Files.writeString(report.resolveSibling(report.getFileName()+".content.json"),archive);
                try(var writer=Files.newBufferedWriter(report)){
                    writer.write("content_sha256="+com.ktkps.tobattle.verification.VerificationReport.fingerprint(archive)+"\n");
                    writer.write("seed="+seed+" cards="+snapshot.collection().battle().cards().keySet().stream().sorted().toList()+"\n");
                    if(games==0)for(var scenario:snapshot.scenarios()){
                        if(cancelled(job,deadline))break;
                        com.ktkps.tobattle.verification.ContentScenarios.run(snapshot,scenario,()->cancelled(job,deadline));
                        writer.write("PASS "+scenario.id()+"\n");writer.flush();job.completed++;
                    }
                    for(int i=0;i<games&&!job.cancelled.get();i++){
                        if(System.nanoTime()>deadline){job.cancelled.set(true);break;}
                        var result=ContentVerification.simulate(snapshot,seed+i,job.cancelled::get,line->{LockSupport.parkNanos(1_000_000);if(System.nanoTime()>deadline)job.cancelled.set(true);try{writer.write(line+"\n");}catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}});
                        writer.write(result+"\n");writer.flush();
                        if(result.outcome().equals("CANCELLED"))break;
                        if(result.outcome().equals("LIMIT"))job.limited++;
                        job.completed++;
                        LockSupport.parkNanos(5_000_000); // Yield between games; never parallelize on a live server.
                    }
                }
                job.status=job.cancelled.get()?"cancelled":"completed";
            }catch(Exception e){job.status=job.cancelled.get()?"cancelled":"FAILED: "+e;try{Files.writeString(report,"\n"+job.status+"; seed="+(seed+job.completed),StandardOpenOption.APPEND);}catch(Exception ignored){}}
            finally{job.worker.shutdown();server.execute(()->source.sendSuccess(()->Component.literal("ToBattle tests: "+job.status+"; cases="+job.completed+"; limited="+job.limited+"; "+report),false));}
        });return 1;
    }
    private static boolean cancelled(Job job,long deadline){if(System.nanoTime()>deadline)job.cancelled.set(true);return job.cancelled.get();}
    public static void stopping(ServerStoppingEvent event){var job=JOBS.remove(event.getServer());if(job!=null){job.cancelled.set(true);job.worker.shutdownNow();}}
}

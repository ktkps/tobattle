package com.ktkps.tobattle.acceptance;

import com.ktkps.tobattle.verification.ContentVerification;
import java.nio.file.*;

/** Tests the actual release archive's resource selection, without assertions about card balance or IDs. */
public final class ContentAcceptance {
    public static void main(String[] args) throws Exception {
        Path root=Path.of(args[0]);
        var resources=new PackResources(root);
        var snapshot=com.ktkps.tobattle.content.ContentCatalog.load(resources);
        Path report=Path.of(args[1]);Files.createDirectories(report);
        Files.writeString(report.resolve("content.json"),com.ktkps.tobattle.verification.VerificationReport.archive(snapshot));
        var checks=new Checks();
        checks.run("content: validated Lua, deck and booster references",()->{});
        com.ktkps.tobattle.core.BerserkAcceptance.run(checks,snapshot.collection());
        com.ktkps.tobattle.core.BloodMageAcceptance.run(checks,snapshot.collection());
        com.ktkps.tobattle.core.StandardLifecycleAcceptance.run(checks,snapshot.collection());
        com.ktkps.tobattle.core.CardDisplayAcceptance.live(checks,snapshot.collection());
        for(var scenario:snapshot.scenarios()) checks.run("scenario: "+scenario.id(),()->com.ktkps.tobattle.verification.ContentScenarios.run(snapshot,scenario,()->false));
        for(int i=0;i<20;i++){
            final long seed=i;
            checks.run("content: simulated game seed="+seed,()->{
                var trace=new java.util.ArrayList<String>();
                com.ktkps.tobattle.verification.ContentVerification.Result result;
                try{result=ContentVerification.simulate(snapshot,seed,()->false,trace::add);}
                finally{Files.write(report.resolve("seed-"+seed+".txt"),trace); }
                Checks.check(!result.outcome().equals("CANCELLED"),"Unexpected cancellation");
                System.out.println(result);
            });
        }
        checks.finish(Path.of(args[1]));
    }
}

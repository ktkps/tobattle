package com.ktkps.tobattle.acceptance;

import java.nio.file.*;
import java.util.*;

/** Small dependency-free runner; failures remain failures and always produce a reviewable report. */
public final class Checks {
    @FunctionalInterface public interface Case { void run() throws Exception; }
    private record Result(String name, String error) {}
    private final List<Result> results = new ArrayList<>();
    public void run(String name, Case test) {
        try { test.run(); results.add(new Result(name, null)); System.out.println("PASS " + name); }
        catch (Exception | AssertionError failure) {
            results.add(new Result(name, failure.toString())); System.out.println("FAIL " + name + ": " + failure);
            failure.printStackTrace(System.out);
        }
    }
    public static void check(boolean value, String reason) { if (!value) throw new AssertionError(reason); }
    public static void equal(Object expected, Object actual) {
        check(Objects.equals(expected, actual), "expected=" + expected + ", actual=" + actual);
    }
    public static void rejects(Case action, String contains) throws Exception {
        try { action.run(); } catch (RuntimeException failure) {
            check(failure.toString().contains(contains), "Wrong diagnostic: " + failure); return;
        }
        throw new AssertionError("Expected refusal containing " + contains);
    }
    public void finish(Path directory) throws Exception {
        Files.createDirectories(directory);
        long failures = results.stream().filter(result -> result.error != null).count();
        var report = new StringBuilder("# Platform acceptance\n\nProduction src/main + shipped datapack; deterministic seed=12345.\n\n")
                .append("Cases: ").append(results.size()).append(", failures: ").append(failures).append("\n\n")
                .append("Live Minecraft windows, input/rendering and socket/session integration are separate from this process.\n\n");
        var xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?><testsuite name=\"platformAcceptance\" tests=\"")
                .append(results.size()).append("\" failures=\"").append(failures).append("\">");
        for (var result : results) {
            report.append("- ").append(result.error == null ? "PASS " : "FAIL ").append(result.name);
            if (result.error != null) report.append(": ").append(result.error.replace('\n', ' '));
            report.append('\n');
            xml.append("<testcase name=\"").append(escape(result.name)).append("\">");
            if (result.error != null) xml.append("<failure message=\"").append(escape(result.error)).append("\"/>");
            xml.append("</testcase>");
        }
        xml.append("</testsuite>");
        Files.writeString(directory.resolve("results.md"), report);
        Files.writeString(directory.resolve("TEST-platformAcceptance.xml"), xml);
        System.out.println("Acceptance cases=" + results.size() + " failures=" + failures);
        check(failures == 0, "Platform acceptance failed; see " + directory);
    }
    private static String escape(String value) { return value.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;").replace("\n", "&#10;"); }
}

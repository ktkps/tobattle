package com.ktkps.tobattle.acceptance;

import java.nio.file.*;
import java.io.IOException;
import java.util.regex.Pattern;

/** Reads shipped shader sources and their namespaced includes for standalone GL verification. */
public final class ShaderSource {
    private ShaderSource(){}
    public static String read(Path core,String name)throws IOException{
        String source=Files.readString(core.resolve(name));
        var matcher=Pattern.compile("#moj_import\\s+<([a-z0-9_]+):([^>]+)>").matcher(source);
        var expanded=new StringBuilder();
        while(matcher.find()){
            Path file=core.getParent().getParent().getParent().resolve(matcher.group(1)).resolve("shaders/include").resolve(matcher.group(2));
            matcher.appendReplacement(expanded,java.util.regex.Matcher.quoteReplacement(Files.readString(file)));
        }
        matcher.appendTail(expanded);return expanded.toString();
    }
}

package com.ktkps.tobattle.acceptance;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import java.nio.file.*;
import java.io.*;
import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Stream;

/** Filesystem transport only: parsing/validation is deliberately delegated to the production loaders. */
public final class PackResources implements ResourceManager {
    private final Map<ResourceLocation, Resource> resources = new TreeMap<>();
    private final net.minecraft.server.packs.PackResources source;
    public PackResources(Path root) throws IOException {
        source=new net.minecraft.server.packs.PathPackResources(new net.minecraft.server.packs.PackLocationInfo("acceptance-pack",net.minecraft.network.chat.Component.literal("Acceptance"),net.minecraft.server.packs.repository.PackSource.DEFAULT,Optional.empty()),root);
        try (var paths = Files.walk(root.resolve("data"))) {
            for (var path : paths.filter(Files::isRegularFile).sorted().toList()) {
                var relative = root.resolve("data").relativize(path);
                var id = ResourceLocation.fromNamespaceAndPath(relative.getName(0).toString(), relative.subpath(1, relative.getNameCount()).toString().replace('\\', '/'));
                resources.put(id, new Resource(source, () -> Files.newInputStream(path)));
            }
        }
    }
    public void put(String file, String text) {
        var bytes = text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        resources.put(ResourceLocation.parse(file), new Resource(source, () -> new ByteArrayInputStream(bytes)));
    }
    public void remove(String file) { resources.remove(ResourceLocation.parse(file)); }
    @Override public Set<String> getNamespaces() { var result = new HashSet<String>(); resources.keySet().forEach(id -> result.add(id.getNamespace())); return Set.copyOf(result); }
    @Override public Optional<Resource> getResource(ResourceLocation id) { return Optional.ofNullable(resources.get(id)); }
    @Override public List<Resource> getResourceStack(ResourceLocation id) { return getResource(id).map(List::of).orElse(List.of()); }
    @Override public Map<ResourceLocation, Resource> listResources(String path, Predicate<ResourceLocation> filter) {
        var result = new TreeMap<ResourceLocation, Resource>();
        resources.forEach((id, resource) -> { if (id.getPath().startsWith(path + "/") && filter.test(id)) result.put(id, resource); });
        return result;
    }
    @Override public Map<ResourceLocation, List<Resource>> listResourceStacks(String path, Predicate<ResourceLocation> filter) {
        var result = new TreeMap<ResourceLocation, List<Resource>>(); listResources(path, filter).forEach((id, resource) -> result.put(id, List.of(resource))); return result;
    }
    @Override public Stream<net.minecraft.server.packs.PackResources> listPacks() { return Stream.empty(); }
}

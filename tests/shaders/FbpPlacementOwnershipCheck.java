import java.nio.file.Files;
import java.nio.file.Path;
import java.net.URLClassLoader;
import javax.tools.ToolProvider;

public final class FbpPlacementOwnershipCheck {
    public static void main(String[] args) throws Exception {
        String source = Files.readString(Path.of(args.length == 0
                ? "forge122/src/shaders/java/org/taumc/celeritas/impl/shaders/FbpPlacementRenderer.java" : args[0]));
        StringBuilder fixture = new StringBuilder("""
                import java.util.concurrent.ConcurrentHashMap;
                public final class PlacementFixture {
                    static final int MAX_PLACEMENTS = 256;
                    static final ConcurrentHashMap<BlockPos, Placement> PLACEMENTS = new ConcurrentHashMap<>();
                    static WorldClient world;
                    static int frame = -1, terrainUploadFrame = -1;
                    static boolean logged, active = true;
                    static boolean enabled() { return active; }
                    static class Block {}
                    record BlockPos(int x) { BlockPos toImmutable() { return this; } }
                    record IBlockState(Block block) { Block getBlock() { return block; } }
                    static class WorldClient { long getTotalWorldTime() { return 0; } }
                    static class Minecraft {
                        static final Minecraft INSTANCE = new Minecraft();
                        WorldClient world = new WorldClient();
                        static Minecraft getMinecraft() { return INSTANCE; }
                    }
                    static class RenderSection { int getLastSubmittedFrame() { return 17; } }
                    static class Snapshot {}
                    static RenderSection section(BlockPos pos) { return new RenderSection(); }
                    static Snapshot settledSnapshot(Placement placement) { return new Snapshot(); }
                """);
        for (String signature : new String[]{
                "public static void register(", "private static Placement ownedPlacement(",
                "public static void beforeRestore(", "private static void beforeRestore(",
                "public static void afterRestore(", "private static void afterRestore(",
                "public static void clear(", "private static final class Placement {"}) {
            fixture.append(extract(source, signature));
        }
        fixture.append("""
                    static void require(boolean condition, String message) {
                        if (!condition) throw new AssertionError(message);
                    }
                    public static void run() {
                        Block dummy = new Block();
                        IBlockState stone = new IBlockState(new Block());
                        IBlockState wood = new IBlockState(new Block());
                        BlockPos pos = new BlockPos(0);
                        Object oldParticle = new Object(), newParticle = new Object();
                        register(dummy, pos, stone, oldParticle);
                        Placement old = PLACEMENTS.get(pos);
                        old.pending = new Snapshot();
                        old.visible = new Snapshot();
                        old.restored = old.dummyInstalled = old.fallback = true;
                        old.mainTerrainReady = old.shadowTerrainReady = old.shadowSeen = true;
                        register(dummy, pos, stone, oldParticle);
                        require(PLACEMENTS.get(pos) == old, "Repeated registration lost active animation");
                        register(dummy, pos, wood, newParticle);
                        Placement replacement = PLACEMENTS.get(pos);
                        require(replacement != old && replacement.state == wood, "Replacement retained broken block state");
                        require(replacement.owner == newParticle && replacement.pending == null && replacement.visible == null,
                                "Replacement retained broken block mesh");
                        require(!replacement.restored && !replacement.dummyInstalled && !replacement.fallback
                                && !replacement.mainTerrainReady && !replacement.shadowTerrainReady && !replacement.shadowSeen,
                                "Replacement inherited old handoff flags");
                        beforeRestore(oldParticle, pos, wood);
                        afterRestore(oldParticle, pos, new IBlockState(dummy), true);
                        afterRestore(oldParticle, pos, wood, true);
                        require(replacement.section == null && !replacement.dummyInstalled && !replacement.restored,
                                "Old particle modified replacement handoff");
                        require(ownedPlacement(oldParticle, pos) == null && ownedPlacement(newParticle, pos) == replacement,
                                "Capture ownership did not follow replacement");
                        beforeRestore(newParticle, pos, wood);
                        afterRestore(newParticle, pos, wood, false);
                        require(replacement.section != null && !replacement.restored, "Failed world update completed handoff");
                        afterRestore(newParticle, pos, wood, true);
                        require(replacement.restored && replacement.pending != null, "Current owner could not complete handoff");
                        Object sameStateParticle = new Object();
                        register(dummy, pos, wood, sameStateParticle);
                        require(PLACEMENTS.get(pos) != replacement && PLACEMENTS.get(pos).visible == null,
                                "Same-state replacement reused previous animation");
                        for (int i = 1; i < MAX_PLACEMENTS; i++) register(dummy, new BlockPos(i), stone, new Object());
                        register(dummy, new BlockPos(MAX_PLACEMENTS), stone, new Object());
                        require(PLACEMENTS.size() == MAX_PLACEMENTS, "Capacity bound exceeded");
                        Object atCapacity = new Object();
                        register(dummy, pos, stone, atCapacity);
                        require(PLACEMENTS.get(pos).owner == atCapacity && PLACEMENTS.get(pos).state == stone,
                                "Full registry refused replacement");
                        active = false;
                        register(dummy, pos, wood, newParticle);
                        require(PLACEMENTS.get(pos).owner == atCapacity, "Disabled adapter changed registry");
                        active = true;
                        Minecraft.INSTANCE.world = new WorldClient();
                        require(ownedPlacement(atCapacity, pos) == null, "Previous world retained capture ownership");
                        register(dummy, pos, wood, newParticle);
                        require(PLACEMENTS.size() == 1 && PLACEMENTS.get(pos).owner == newParticle,
                                "World change retained old placements");
                        clear();
                        require(PLACEMENTS.isEmpty() && world == null, "Reload failed to clear registry");
                        System.out.println("PASS: actual placement registry methods cover different/same-state replacement, stale callbacks, idempotence, capacity, disabled mode, world change and clear");
                    }
                }
                """);
        Path output = Files.createTempDirectory("voxtavium-fbp-ownership-");
        Path java = output.resolve("PlacementFixture.java");
        Files.writeString(java, fixture);
        int result = ToolProvider.getSystemJavaCompiler().run(null, null, null, "-d", output.toString(), java.toString());
        if (result != 0) throw new AssertionError("Fixture compilation failed");
        try (var loader = new URLClassLoader(new java.net.URL[]{output.toUri().toURL()})) {
            loader.loadClass("PlacementFixture").getMethod("run").invoke(null);
        }
    }

    private static String extract(String source, String signature) {
        int start = source.indexOf(signature);
        if (start < 0) throw new AssertionError("Missing source method: " + signature);
        int opening = source.indexOf('{', start);
        int depth = 1;
        for (int end = opening + 1; end < source.length(); end++) {
            char c = source.charAt(end);
            if (c == '{') depth++;
            if (c == '}' && --depth == 0) return source.substring(start, end + 1) + "\n";
        }
        throw new AssertionError("Unclosed source method: " + signature);
    }
}

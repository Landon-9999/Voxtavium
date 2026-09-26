import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.tools.ToolProvider;

public final class HandProjectionCheck {
    public static void main(String[] args) throws Exception {
        String source = Files.readString(Path.of("forge122/src/shaders/java/org/taumc/celeritas/mixin/shaders/MixinEntityRenderer_Shaders.java"));
        String push = extract(source, "private void iris$pushHandProjection()");
        if (args.length > 0 && args[0].equals("--original")) {
            push = push.replace("iris$getCurrentGlMatrix(2983,", "iris$getFloatMatrix(2983,");
        }
        String fixture = """
                import java.nio.FloatBuffer;
                import org.joml.Matrix4f;
                public final class HandProjectionFixture {
                    private static java.lang.reflect.Method iris$glGetFloat;
                    private final FloatBuffer iris$handProjectionBuffer = buffer();
                    private final Matrix4f iris$handProjectionMatrix = new Matrix4f();
                    private final Matrix4f iris$handDepthScaleMatrix = new Matrix4f().scaling(1, 1, 0.125f);
                    static FloatBuffer buffer() {
                        return java.nio.ByteBuffer.allocateDirect(64).order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer();
                    }
                    static final class CameraMatrixTracker {
                        static final Matrix4f WORLD = new Matrix4f();
                        static boolean active;
                        static int hits;
                        static boolean copyMatrix(int name, FloatBuffer destination) {
                            if (!active) return false;
                            require(name == 2983, "Unexpected cached matrix");
                            WORLD.get(destination);
                            hits++;
                            return true;
                        }
                    }
                    public static final class GlStateManager {
                        static final Matrix4f PROJECTION = new Matrix4f();
                        static final Matrix4f MODELVIEW = new Matrix4f().translation(1, 2, 3);
                        static final java.util.Deque<Matrix4f> STACK = new java.util.ArrayDeque<>();
                        static int mode = 5888;
                        static int reads;
                        public static void getFloat(int name, FloatBuffer destination) {
                            require(name == 2983, "Unexpected live matrix");
                            PROJECTION.get(destination);
                            reads++;
                        }
                        static void matrixMode(int value) { mode = value; }
                        static void pushMatrix() {
                            require(mode == 5889, "Pushed wrong matrix stack");
                            STACK.push(new Matrix4f(PROJECTION));
                        }
                        static void loadIdentity() {
                            require(mode == 5889, "Reset wrong matrix");
                            PROJECTION.identity();
                        }
                        static void multMatrix(FloatBuffer value) {
                            require(mode == 5889, "Multiplied wrong matrix");
                            PROJECTION.mul(new Matrix4f(value));
                        }
                        static void popMatrix() {
                            require(mode == 5889, "Popped wrong matrix stack");
                            PROJECTION.set(STACK.pop());
                        }
                    }
                """
                + extract(source, "private static void iris$getFloatMatrix(")
                + extract(source, "private static void iris$getCurrentGlMatrix(")
                + push
                + extract(source, "private void iris$popHandProjection()")
                + """
                    static void require(boolean condition, String message) {
                        if (!condition) throw new AssertionError(message);
                    }
                    static void same(Matrix4f expected, Matrix4f actual, String message) {
                        require(expected.equals(actual, 0.00001f), message);
                    }
                    public static void run() throws Exception {
                        iris$glGetFloat = GlStateManager.class.getMethod("getFloat", int.class, FloatBuffer.class);
                        HandProjectionFixture fixture = new HandProjectionFixture();
                        int checks = 0;
                        for (float worldFov : new float[]{30, 70, 90, 110}) {
                            for (float handFov : new float[]{55, 70, 95}) {
                                for (float aspect : new float[]{4f / 3f, 16f / 9f}) {
                                    Matrix4f world = new Matrix4f().perspective((float)Math.toRadians(worldFov), aspect, 0.05f, 384);
                                    Matrix4f hand = new Matrix4f().translate(0.03f, -0.02f, 0)
                                            .perspective((float)Math.toRadians(handFov), aspect, 0.05f, 384);
                                    for (boolean cached : new boolean[]{false, true}) {
                                        CameraMatrixTracker.active = cached;
                                        CameraMatrixTracker.WORLD.set(world);
                                        float[] values = hand.get(new float[16]);
                                        for (int column = 0; column < 4; column++) values[column * 4 + 2] *= 0.125f;
                                        Matrix4f expected = new Matrix4f().set(values);
                                        for (int phase = 0; phase < 2; phase++) {
                                            GlStateManager.PROJECTION.set(hand);
                                            GlStateManager.reads = CameraMatrixTracker.hits = 0;
                                            fixture.iris$pushHandProjection();
                                            same(expected, GlStateManager.PROJECTION, "Hand inherited world FOV or lost projection offsets");
                                            require(GlStateManager.mode == 5888, "Modelview mode not restored");
                                            require(GlStateManager.reads == 1, "Wrong live-read count");
                                            fixture.iris$popHandProjection();
                                            same(hand, GlStateManager.PROJECTION, "Hand projection not restored");
                                            same(world, CameraMatrixTracker.WORLD, "World snapshot changed");
                                            same(new Matrix4f().translation(1, 2, 3), GlStateManager.MODELVIEW, "Modelview changed");
                                            require(GlStateManager.STACK.isEmpty(), "Projection stack leaked");
                                            checks++;
                                        }
                                    }
                                }
                            }
                        }
                        FloatBuffer worldCopy = buffer();
                        GlStateManager.reads = 0;
                        CameraMatrixTracker.active = true;
                        iris$getFloatMatrix(2983, worldCopy);
                        same(CameraMatrixTracker.WORLD, new Matrix4f(worldCopy), "World capture lost cached projection");
                        require(GlStateManager.reads == 0, "World capture added a live query");
                        System.out.println("PASS: " + checks + " hand projection cases; FOV, aspect, offsets, depth, cache modes and stack restoration");
                    }
                }
                """;
        Path output = Files.createTempDirectory("voxtavium-hand-projection-");
        Path java = output.resolve("HandProjectionFixture.java");
        Files.writeString(java, fixture);
        int result = ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "-classpath", System.getProperty("java.class.path"), "-d", output.toString(), java.toString());
        if (result != 0) throw new AssertionError("Fixture compilation failed");
        try (var loader = new URLClassLoader(new java.net.URL[]{output.toUri().toURL()}, HandProjectionCheck.class.getClassLoader())) {
            loader.loadClass("HandProjectionFixture").getMethod("run").invoke(null);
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
            if (c == '}') {
                depth--;
                if (depth == 0) return source.substring(start, end + 1) + "\n";
            }
        }
        throw new AssertionError("Unclosed method: " + signature);
    }
}

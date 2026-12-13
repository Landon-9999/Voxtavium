import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.*;
import org.taumc.celeritas.impl.shaders.EntityMaterialProgramAttributes;

public final class EntityMaterialProgramAttributesCheck {
    public static void main(String[] args) {
        GLFW.glfwInitHint(GLFW.GLFW_PLATFORM, GLFW.GLFW_PLATFORM_NULL);
        check(GLFW.glfwInit(), "GLFW initialization");
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_CREATION_API, GLFW.GLFW_EGL_CONTEXT_API);
        long window = GLFW.glfwCreateWindow(16, 16, "material attributes", 0, 0);
        long other = GLFW.glfwCreateWindow(16, 16, "other context", 0, 0);
        check(window != 0 && other != 0, "EGL contexts");
        GLFW.glfwMakeContextCurrent(window);
        GLCapabilities original = GL.createCapabilities();
        try {
            for (int mask = 0; mask < 4; mask++) {
                int program = program(mask, false);
                GL20.glUseProgram(program);
                check(EntityMaterialProgramAttributes.current() == 3, "unknown program fallback");
                check(EntityMaterialProgramAttributes.forProgram(program) == 3, "unknown program id fallback");
                EntityMaterialProgramAttributes.register(program);
                for (int repeat = 0; repeat < 1000; repeat++) {
                    check(EntityMaterialProgramAttributes.current() == mask, "active attributes " + mask);
                }
                GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
                check(EntityMaterialProgramAttributes.current() == mask, "attribute stack");
                GL11.glPopAttrib();
                int foreign = program(3 - mask, true);
                GL20.glUseProgram(foreign);
                check(EntityMaterialProgramAttributes.current() == 3, "foreign program fallback");
                EntityMaterialProgramAttributes.register(foreign);
                check(EntityMaterialProgramAttributes.current() == 3 - mask, "attribute aliases");
                check(EntityMaterialProgramAttributes.forProgram(program) == mask, "lookup by verified id");
                GL20.glUseProgram(program);
                check(EntityMaterialProgramAttributes.current() == mask, "parent program restoration");
                EntityMaterialProgramAttributes.forget(program);
                check(EntityMaterialProgramAttributes.current() == 3, "removed metadata fallback");
                check(EntityMaterialProgramAttributes.forProgram(program) == 3, "removed program id fallback");
                EntityMaterialProgramAttributes.register(program);
                check(EntityMaterialProgramAttributes.current() == mask, "metadata rebuilt");
                GLFW.glfwMakeContextCurrent(other);
                GL.createCapabilities();
                check(EntityMaterialProgramAttributes.current() == 3, "other context fallback");
                check(EntityMaterialProgramAttributes.forProgram(program) == 3, "program id context isolation");
                GLFW.glfwMakeContextCurrent(window);
                GL.setCapabilities(original);
                check(EntityMaterialProgramAttributes.current() == mask, "original context restoration");
                GL20.glUseProgram(0);
                EntityMaterialProgramAttributes.forget(program);
                EntityMaterialProgramAttributes.forget(foreign);
                GL20.glDeleteProgram(program);
                GL20.glDeleteProgram(foreign);
            }
            check(GL11.glGetError() == GL11.GL_NO_ERROR, "OpenGL errors");
            System.out.println("PASS: inactive, midpoint-only, tangent-only, both, aliases, 4000 lookups, foreign programs, restoration, deletion and context isolation");
        } finally {
            GLFW.glfwDestroyWindow(other);
            GLFW.glfwDestroyWindow(window);
            GLFW.glfwTerminate();
        }
    }

    private static int program(int mask, boolean aliases) {
        String mid = aliases ? "customMid" : "mc_midTexCoord";
        String tangent = aliases ? "customTangent" : "at_tangent";
        int vertex = shader(GL20.GL_VERTEX_SHADER, "#version 120\nattribute vec2 " + mid
                + "; attribute vec4 " + tangent + "; varying vec4 value; void main() { gl_Position = gl_Vertex; value = vec4(0.25)"
                + ((mask & 1) != 0 ? " + vec4(" + mid + ", 0.0, 0.0)" : "")
                + ((mask & 2) != 0 ? " + " + tangent : "") + "; }");
        int fragment = shader(GL20.GL_FRAGMENT_SHADER,
                "#version 120\nvarying vec4 value; void main() { gl_FragColor = value; }");
        int program = GL20.glCreateProgram();
        GL20.glAttachShader(program, vertex);
        GL20.glAttachShader(program, fragment);
        GL20.glBindAttribLocation(program, 12, mid);
        GL20.glBindAttribLocation(program, 13, tangent);
        GL20.glLinkProgram(program);
        check(GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == GL11.GL_TRUE, GL20.glGetProgramInfoLog(program));
        GL20.glDetachShader(program, vertex);
        GL20.glDetachShader(program, fragment);
        GL20.glDeleteShader(vertex);
        GL20.glDeleteShader(fragment);
        return program;
    }

    private static int shader(int type, String source) {
        int shader = GL20.glCreateShader(type);
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        check(GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == GL11.GL_TRUE, GL20.glGetShaderInfoLog(shader));
        return shader;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}

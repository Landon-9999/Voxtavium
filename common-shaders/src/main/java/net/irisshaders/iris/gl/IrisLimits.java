package net.irisshaders.iris.gl;

public class IrisLimits {
	/**
	 * The maximum number of color textures that a shader pack can write to and read from in gbuffer and composite
	 * programs.
	 * <p>
	 * Render targets are created lazily when a shader pack references them.
	 */
	public static final int MAX_COLOR_BUFFERS = 32;
	public static final boolean VK_CONFORMANCE = false;
}

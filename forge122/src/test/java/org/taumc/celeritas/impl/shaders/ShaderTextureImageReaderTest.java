// SPDX-License-Identifier: LGPL-3.0-or-later

package org.taumc.celeritas.impl.shaders;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

public final class ShaderTextureImageReaderTest {
    public static void main(String[] args) throws Exception {
        BufferedImage image = new BufferedImage(256, 256, BufferedImage.TYPE_4BYTE_ABGR);
        for (int alpha = 0; alpha < 256; alpha++) {
            for (int value = 0; value < 256; value++) {
                image.setRGB(value, alpha, alpha << 24 | value << 16 | (255 - value) << 8 | (value ^ 0x55));
            }
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        verify(output.toByteArray(), true);

        BufferedImage opaque = new BufferedImage(4, 1, BufferedImage.TYPE_3BYTE_BGR);
        opaque.setRGB(0, 0, 4, 1, new int[]{0xFF123456, 0xFF00FFAA, 0xFF000000, 0xFFFFFFFF}, 0, 4);
        output.reset();
        ImageIO.write(opaque, "png", output);
        verify(output.toByteArray(), false);

        try {
            ShaderTextureImageReader.read(new ByteArrayInputStream(new byte[]{1, 2, 3}), true);
            throw new AssertionError("Invalid image accepted");
        } catch (IOException expected) {
        }

        for (String arg : args) {
            verify(Files.readAllBytes(Path.of(arg)), true);
        }
        System.out.println("Shader texture channel checks passed");
    }

    private static void verify(byte[] png, boolean expectLegacyCorruption) throws IOException {
        BufferedImage original = ImageIO.read(new ByteArrayInputStream(png));
        BufferedImage fixed = ShaderTextureImageReader.read(new ByteArrayInputStream(png), true);
        BufferedImage legacy = ShaderTextureImageReader.read(new ByteArrayInputStream(png), false);
        int width = original.getWidth(), height = original.getHeight();
        int[] expected = original.getRGB(0, 0, width, height, null, 0, width);
        int[] actual = fixed.getRGB(0, 0, width, height, null, 0, width);
        if (!Arrays.equals(expected, actual)) {
            throw new AssertionError("Decoded shader channels differ from PNG data");
        }
        int[] previous = legacy.getRGB(0, 0, width, height, null, 0, width);
        long differences = java.util.stream.IntStream.range(0, expected.length)
                .filter(i -> expected[i] != previous[i]).count();
        if (expectLegacyCorruption && differences == 0) {
            throw new AssertionError("Fixture does not reproduce the previous conversion bug");
        }
        if (!expectLegacyCorruption && differences != 0) {
            throw new AssertionError("Opaque image changed");
        }
        System.out.println(width + "x" + height + ": previous mismatches=" + differences + ", corrected mismatches=0");
    }
}

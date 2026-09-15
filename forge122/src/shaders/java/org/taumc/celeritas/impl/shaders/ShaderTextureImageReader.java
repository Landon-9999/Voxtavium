// SPDX-License-Identifier: LGPL-3.0-or-later

package org.taumc.celeritas.impl.shaders;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

public final class ShaderTextureImageReader {
    private ShaderTextureImageReader() {
    }

    public static BufferedImage read(InputStream stream, boolean preserveChannels) throws IOException {
        BufferedImage image = ImageIO.read(stream);
        if (image == null) {
            throw new IOException("Unable to decode image data");
        }
        if (image.getType() == BufferedImage.TYPE_INT_ARGB) {
            return image;
        }

        int width = image.getWidth();
        int height = image.getHeight();
        BufferedImage converted = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        if (preserveChannels) {
            int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
            converted.setRGB(0, 0, width, height, pixels, 0, width);
        } else {
            Graphics2D graphics = converted.createGraphics();
            try {
                graphics.drawImage(image, 0, 0, null);
            } finally {
                graphics.dispose();
            }
        }
        return converted;
    }
}

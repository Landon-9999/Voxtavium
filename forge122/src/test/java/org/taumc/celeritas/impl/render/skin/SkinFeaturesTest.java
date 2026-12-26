package org.taumc.celeritas.impl.render.skin;

import java.awt.image.BufferedImage;
import java.util.Arrays;

public final class SkinFeaturesTest {
    private static final int PINK = 0xffff00ff;
    private static final int CYAN = 0xff00ffff;
    private static final int BASE = 0xff123456;
    private static final int EYE = 0x80876543;
    private static final int LID = 0xff876543;

    public static void main(String[] args) {
        requiresMarker();
        exactPalettes();
        wholeFace();
        eyeRows();
        opacityFloor();
        explicitOpacity();
        slimOpacityFloor();
    }

    private static void requiresMarker() {
        check(SkinFeatures.decode(new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB)) == null, "legacy skin");
        BufferedImage raw = skin(BASE);
        raw.setRGB(3, 19, 0x807f7f7f);
        raw.setRGB(53, 18, PINK);
        check(!SkinFeatures.marked(raw) && SkinFeatures.decode(raw) == null, "partial marker");
    }

    private static void exactPalettes() {
        BufferedImage raw = skin(BASE);
        raw.setRGB(1, 18, PINK);
        raw.setRGB(2, 17, CYAN);
        raw.setRGB(63, 31, EYE);
        raw.setRGB(56, 32, LID);
        raw.setRGB(0, 20, EYE);
        raw.setRGB(63, 63, LID);
        SkinFeatures skin = SkinFeatures.decode(raw);
        SkinFeatures.Frame frame = skin.open();
        check(frame.emissive()[at(0, 20)] == EYE && frame.emissive()[at(63, 63)] == 0, "exact emissive alpha");
        check(frame.glint()[at(63, 63)] == LID && frame.glint()[at(0, 20)] == 0, "exact glint alpha");
        check(skin.closed() == null && skin.half() == null, "no blink choice");
        raw.setRGB(2, 18, PINK);
        check(SkinFeatures.decode(raw).open().emissive() == null, "ambiguous palette");
    }

    private static void wholeFace() {
        BufferedImage raw = skin(BASE);
        raw.setRGB(1, 17, PINK);
        raw.setRGB(2, 18, CYAN);
        raw.setRGB(56, 16, EYE);
        raw.setRGB(63, 47, LID);
        raw.setRGB(15, 15, EYE);
        raw.setRGB(7, 7, LID);
        raw.setRGB(39, 7, 0);
        raw.setRGB(31, 7, EYE);
        raw.setRGB(63, 7, LID);
        raw.setRGB(52, 16, PINK);
        SkinFeatures skin = SkinFeatures.decode(raw);
        int eye = at(15, 15);
        int hat = at(47, 15);
        check(skin.open().emissive()[eye] == EYE && skin.open().glint() == null, "open face ignores spare UVs");
        check(skin.closed().pixels()[eye] == LID && skin.closed().pixels()[hat] == 0, "closed face and hat");
        check(skin.closed().emissive() == null && skin.closed().glint()[eye] == LID, "closed masks");
        check(skin.half() == null, "one-frame blink");
        raw.setRGB(52, 16, CYAN);
        skin = SkinFeatures.decode(raw);
        check(skin.half().emissive()[eye] == EYE && skin.half().glint()[hat] == LID, "half face and hat masks");
        check(raw.getRGB(15, 15) == EYE && skin.open().pixels()[eye] == EYE, "blink leaves source intact");
    }

    private static void eyeRows() {
        BufferedImage raw = skin(BASE);
        raw.setRGB(52, 16, 0xffff0000);
        raw.setRGB(52, 19, 0xffffff22);
        raw.setRGB(12, 16, LID);
        SkinFeatures skin = SkinFeatures.decode(raw);
        check(skin.closed().pixels()[at(8, 15)] == LID && skin.half() == null, "last eye row");
        raw.setRGB(52, 16, 0xff00ff00);
        check(SkinFeatures.decode(raw).closed() == null, "eyes must fit the face");
        raw.setRGB(52, 19, 0xffff7f00);
        raw.setRGB(19, 17, EYE);
        raw.setRGB(19, 19, LID);
        skin = SkinFeatures.decode(raw);
        check(skin.closed().pixels()[at(15, 15)] == EYE && skin.half().pixels()[at(15, 15)] == LID, "two rows");
        raw.setRGB(52, 16, 0xff7f4000);
        raw.setRGB(52, 19, 0xff7f4000);
        raw.setRGB(43, 19, EYE);
        skin = SkinFeatures.decode(raw);
        check(skin.closed().pixels()[at(15, 15)] == LID && skin.half().pixels()[at(15, 15)] == EYE, "four rows");
        check(skin.half().pixels()[at(47, 15)] == BASE, "strip leaves hat alone");
    }

    private static void opacityFloor() {
        BufferedImage raw = skin(0x66123456);
        raw.setRGB(52, 16, CYAN);
        raw.setRGB(0, 0, 0);
        raw.setRGB(24, 0, 0xffabcdef);
        raw.setRGB(40, 8, 0xffffffff);
        SkinFeatures skin = SkinFeatures.decode(raw);
        check(skin.open().pixels()[at(8, 8)] == 0x66123456, "exactly 40 percent");
        check(skin.closed().pixels()[at(8, 8)] == 0xff000000, "blink below minimum");
        check(skin.half().pixels()[at(8, 9)] == 0x66123456, "half above minimum");
        raw.setRGB(47, 63, 0x65123456);
        raw.setRGB(1, 17, PINK);
        raw.setRGB(56, 16, 0x65123456);
        skin = SkinFeatures.decode(raw);
        check(skin.open().pixels()[at(47, 63)] == BASE && skin.half().pixels()[at(8, 9)] == BASE, "base fallback");
        check(skin.open().emissive()[at(47, 63)] == 0x65123456, "mask keeps authored alpha");
        check(skin.open().pixels()[at(48, 63)] == 0x66123456, "fallback excludes overlay");
    }

    private static void explicitOpacity() {
        BufferedImage raw = skin(BASE);
        raw.setRGB(52, 16, CYAN);
        raw.setRGB(53, 18, PINK);
        raw.setRGB(1, 17, PINK);
        raw.setRGB(56, 16, EYE);
        raw.setRGB(8, 8, EYE);
        raw.setRGB(0, 0, 0);
        raw.setRGB(24, 0, EYE);
        raw.setRGB(40, 8, 0);
        raw.setRGB(32, 0, EYE);
        raw.setRGB(56, 0, 0);
        SkinFeatures skin = SkinFeatures.decode(raw);
        int eye = at(8, 8);
        int hat = at(40, 8);
        check(skin.open().pixels()[eye] == LID && skin.closed().pixels()[eye] == 0xff000000
                && skin.half().pixels()[eye] == LID, "explicit opacity on every base frame");
        check(skin.open().pixels()[hat] == 0 && skin.closed().pixels()[hat] == EYE
                && skin.half().pixels()[hat] == 0, "explicit opacity excludes hats");
        check(skin.open().emissive()[eye] == EYE && skin.half().emissive()[eye] == EYE,
                "explicit opacity keeps authored masks");
        raw.setRGB(53, 18, 0x80ff00ff);
        check(SkinFeatures.decode(raw).open().pixels()[eye] == EYE, "opacity marker requires exact magenta");
    }

    private static void slimOpacityFloor() {
        int threshold = 0x66123456;
        BufferedImage raw = skin(threshold);
        raw.setRGB(52, 16, CYAN);
        raw.setRGB(0, 0, 0);
        raw.setRGB(24, 0, BASE);
        armPadding(raw, 0);
        SkinFeatures skin = SkinFeatures.decode(raw);
        int face = at(8, 9);
        check(skin.open().pixels()[face] == BASE && skin.open().slim().pixels()[face] == threshold,
                "transparent padding counts only for classic arms");
        check(skin.closed().pixels()[face] == BASE && skin.closed().slim() == null,
                "closed face falls below both floors");
        check(skin.half().pixels()[face] == BASE && skin.half().slim().pixels()[face] == threshold,
                "slim blink ignores classic base fallback");

        armPadding(raw, BASE);
        raw.setRGB(53, 31, 0x65123456);
        skin = SkinFeatures.decode(raw);
        check(skin.open().pixels()[face] == threshold && skin.open().slim().pixels()[face] == BASE,
                "opaque padding cannot hide a slim arm deficit");
        check(skin.half().pixels()[face] == threshold && skin.half().slim().pixels()[face] == BASE,
                "slim base fallback also affects brighter blinks");
        check(skin.open().slim().pixels()[at(48, 63)] == threshold, "slim fallback excludes sleeves");
    }

    private static void armPadding(BufferedImage raw, int color) {
        for (int y = 0; y < 16; y++) {
            int x = y < 4 ? 50 : 54;
            for (int i = 0; i < 2; i++) {
                raw.setRGB(x + i, 16 + y, color);
                raw.setRGB(x - 8 + i, 48 + y, color);
            }
        }
    }

    private static BufferedImage skin(int color) {
        BufferedImage raw = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        int[] pixels = new int[64 * 64];
        Arrays.fill(pixels, color);
        raw.setRGB(0, 0, 64, 64, pixels, 0, 64);
        raw.setRGB(0, 16, 4, 4, new int[]{
                0xff7f0000, 0xffff0000, 0xff00ff00, 0xff007f00,
                0xffff0000, 0xff000000, 0xff000000, 0xff00ff00,
                0xff0000ff, 0xff000000, 0xff000000, 0xffffffff,
                0xff00007f, 0xff0000ff, 0xffffffff, 0xff7f7f7f
        }, 0, 4);
        for (int y = 16; y < 48; y++) {
            for (int x = 56; x < 64; x++) raw.setRGB(x, y, 0);
        }
        return raw;
    }

    private static int at(int x, int y) {
        return y * 64 + x;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}

package org.taumc.celeritas.impl.render.sky.custom;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class CustomSkyLayer {
    public enum Blend { ADD, SUBTRACT, MULTIPLY, DODGE, BURN, SCREEN, REPLACE, OVERLAY, ALPHA }

    private static final long DAY = 24000;
    private static final String NUMBER = "(?:\\(-?\\d+\\)|\\d+)";
    private static final Pattern RANGE = Pattern.compile("(" + NUMBER + ")?(?:-(" + NUMBER + ")?)?");
    private static final Pattern TIME = Pattern.compile("\\d{1,2}:\\d{2}");

    public final String source;
    public final Blend blend;
    public final boolean rotate;
    public final float speed;
    public final float axisX;
    public final float axisY;
    public final float axisZ;
    public final float transition;

    private final boolean fades;
    private final double startFadeIn;
    private final double fadeInDuration;
    private final double fadeOutStart;
    private final double fadeOutEnd;
    private final int daysLoop;
    private final int[] days;
    private final boolean clear;
    private final boolean rain;
    private final boolean thunder;
    private final BiomeMatch[] biomes;
    private final boolean invertBiomes;
    private final int[] heights;

    private CustomSkyLayer(Properties properties) {
        this.source = property(properties, "source");
        if (this.source != null && this.source.isEmpty()) throw invalid("source", this.source);
        String blend = properties.getProperty("blend", "add").trim();
        this.blend = switch (blend) {
            case "add" -> Blend.ADD;
            case "subtract" -> Blend.SUBTRACT;
            case "multiply" -> Blend.MULTIPLY;
            case "dodge" -> Blend.DODGE;
            case "burn" -> Blend.BURN;
            case "screen" -> Blend.SCREEN;
            case "replace" -> Blend.REPLACE;
            case "overlay" -> Blend.OVERLAY;
            case "alpha" -> Blend.ALPHA;
            default -> throw invalid("blend", blend);
        };
        String rotate = properties.getProperty("rotate", "true").trim();
        this.rotate = switch (rotate) {
            case "true" -> true;
            case "false" -> false;
            default -> throw invalid("rotate", rotate);
        };
        this.speed = decimal(properties, "speed", 1);
        if (this.speed < 0) throw new IllegalArgumentException("speed must not be negative");
        this.transition = decimal(properties, "transition", 1);
        if (this.transition < 0) throw new IllegalArgumentException("transition must not be negative");
        String[] axis = properties.getProperty("axis", "0 0 1").trim().split("\\s+");
        if (axis.length != 3) throw invalid("axis", properties.getProperty("axis"));
        this.axisX = decimal("axis", axis[0]);
        this.axisY = decimal("axis", axis[1]);
        this.axisZ = decimal("axis", axis[2]);
        if (this.axisX == 0 && this.axisY == 0 && this.axisZ == 0) {
            throw new IllegalArgumentException("axis must be a non-zero vector");
        }

        String startFadeIn = property(properties, "startFadeIn");
        String endFadeIn = property(properties, "endFadeIn");
        String startFadeOut = property(properties, "startFadeOut");
        String endFadeOut = property(properties, "endFadeOut");
        this.fades = startFadeIn != null || endFadeIn != null || startFadeOut != null || endFadeOut != null;
        if (this.fades) {
            if (startFadeIn == null || endFadeIn == null || endFadeOut == null) {
                throw new IllegalArgumentException("Fade times require startFadeIn, endFadeIn and endFadeOut");
            }
            this.startFadeIn = time("startFadeIn", startFadeIn);
            double endIn = time("endFadeIn", endFadeIn);
            double endOut = time("endFadeOut", endFadeOut);
            this.fadeInDuration = wrap(endIn - this.startFadeIn, DAY);
            double startOut = startFadeOut == null ? wrap(endOut - this.fadeInDuration, DAY) : time("startFadeOut", startFadeOut);
            double plateau = wrap(startOut - endIn, DAY);
            double fadeOut = wrap(endOut - startOut, DAY);
            double dark = wrap(this.startFadeIn - endOut, DAY);
            double total = this.fadeInDuration + plateau + fadeOut + dark;
            if (Math.abs(total - DAY) > 0.000001) {
                throw new IllegalArgumentException("Fade times must form one ordered 24-hour cycle");
            }
            this.fadeOutStart = this.fadeInDuration + plateau;
            this.fadeOutEnd = this.fadeOutStart + fadeOut;
        } else {
            this.startFadeIn = 0;
            this.fadeInDuration = 0;
            this.fadeOutStart = 0;
            this.fadeOutEnd = 0;
        }

        this.daysLoop = integer(properties, "daysLoop", 8);
        if (this.daysLoop <= 0) throw new IllegalArgumentException("daysLoop must be positive");
        String days = property(properties, "days");
        this.days = days == null ? null : ranges("days", days, 0, this.daysLoop - 1);
        String weather = properties.getProperty("weather", "clear").trim();
        boolean clear = false;
        boolean rain = false;
        boolean thunder = false;
        for (String token : weather.split("\\s+")) {
            switch (token) {
                case "clear" -> clear = true;
                case "rain" -> rain = true;
                case "thunder" -> thunder = true;
                default -> throw invalid("weather", weather);
            }
        }
        this.clear = clear;
        this.rain = rain;
        this.thunder = thunder;

        String biomes = property(properties, "biomes");
        this.invertBiomes = biomes != null && biomes.startsWith("!");
        if (this.invertBiomes) biomes = biomes.substring(1).trim();
        if (biomes == null) {
            this.biomes = null;
        } else {
            String[] tokens = biomes.split("\\s+");
            this.biomes = new BiomeMatch[tokens.length];
            for (int index = 0; index < tokens.length; index++) {
                this.biomes[index] = biome(tokens[index]);
            }
        }
        String heights = property(properties, "heights");
        this.heights = heights == null ? null : ranges("heights", heights, Integer.MIN_VALUE, Integer.MAX_VALUE);
    }

    public static CustomSkyLayer parse(Properties properties) {
        if (properties == null) throw new IllegalArgumentException("Sky properties must not be null");
        return new CustomSkyLayer(properties);
    }

    public float brightness(long worldTime, float partialTicks, float rain, float thunder) {
        long day = Math.floorDiv(worldTime, DAY);
        double time = Math.floorMod(worldTime, DAY) + (double) partialTicks;
        long carry = (long) Math.floor(time / DAY);
        day += carry;
        time -= carry * DAY;
        if (this.days != null) {
            if (this.fades && time < this.startFadeIn) day--;
            int loopDay = (int) Math.floorMod(day, (long) this.daysLoop);
            if (!contains(this.days, loopDay)) return 0;
        }
        double fade = 1;
        if (this.fades) {
            double elapsed = wrap(time - this.startFadeIn, DAY);
            if (elapsed < this.fadeInDuration) {
                fade = elapsed / this.fadeInDuration;
            } else if (elapsed < this.fadeOutStart) {
                fade = 1;
            } else if (elapsed < this.fadeOutEnd) {
                fade = (this.fadeOutEnd - elapsed) / (this.fadeOutEnd - this.fadeOutStart);
            } else {
                return 0;
            }
        }
        float rainWeight = clamp(rain);
        float thunderWeight = Math.min(clamp(thunder), rainWeight);
        float weather = (this.clear ? 1 - rainWeight : 0)
                + (this.rain ? rainWeight - thunderWeight : 0)
                + (this.thunder ? thunderWeight : 0);
        return (float) (fade * Math.min(weather, 1));
    }

    public boolean matches(int biomeId, String biomeResourceId, String biomeName, double height) {
        if (this.heights != null && !contains(this.heights, Math.floor(height))) return false;
        if (this.biomes == null) return true;
        boolean matched = false;
        for (BiomeMatch biome : this.biomes) {
            if (biome.matches(biomeId, biomeResourceId, biomeName)) {
                matched = true;
                break;
            }
        }
        return matched != this.invertBiomes;
    }

    public float rotation(long worldTime, float partialTicks) {
        if (!this.rotate || this.speed == 0) return 0;
        double phase = wrap((Math.floorMod(worldTime, DAY) + (double) partialTicks) / DAY - 0.25, 1);
        double smoothed = (1 - Math.cos(phase * Math.PI)) * 0.5;
        return this.rotation(worldTime, partialTicks, (float) (phase + (smoothed - phase) / 3));
    }

    public float rotation(long worldTime, float partialTicks, float celestialAngle) {
        if (!this.rotate || this.speed == 0) return 0;
        long day = Math.floorDiv(worldTime, DAY);
        double time = Math.floorMod(worldTime, DAY) + (double) partialTicks;
        long carry = (long) Math.floor(time / DAY);
        day += carry;
        time -= carry * DAY;
        double phase = celestialAngle + (time < 6000 ? -1 : 0);
        double dayRotation = wrap(day * (double) this.speed, 1);
        return (float) (wrap(dayRotation + phase * this.speed, 1) * 360);
    }

    private static float clamp(float value) {
        return Math.max(0, Math.min(value, 1));
    }

    private static double wrap(double value, double period) {
        double result = value % period;
        return result < 0 ? result + period : result;
    }

    private static String property(Properties properties, String key) {
        String value = properties.getProperty(key);
        return value == null ? null : value.trim();
    }

    private static int integer(Properties properties, String key, int fallback) {
        String value = property(properties, key);
        if (value == null) return fallback;
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw invalid(key, value);
        }
    }

    private static float decimal(Properties properties, String key, float fallback) {
        String value = property(properties, key);
        return value == null ? fallback : decimal(key, value);
    }

    private static float decimal(String key, String value) {
        try {
            float number = Float.parseFloat(value);
            if (!Float.isFinite(number)) throw invalid(key, value);
            return number;
        } catch (NumberFormatException exception) {
            throw invalid(key, value);
        }
    }

    private static double time(String key, String value) {
        if (!TIME.matcher(value).matches()) throw invalid(key, value);
        int separator = value.indexOf(':');
        int hour = Integer.parseInt(value.substring(0, separator));
        int minute = Integer.parseInt(value.substring(separator + 1));
        if (hour > 23 || minute > 59) throw invalid(key, value);
        return wrap((hour - 6) * 1000 + minute * (1000.0 / 60), DAY);
    }

    private static int[] ranges(String key, String value, int minimum, int maximum) {
        List<int[]> ranges = new ArrayList<>();
        for (String token : value.split("\\s+")) {
            Matcher matcher = RANGE.matcher(token);
            if (token.isEmpty() || token.equals("-") || !matcher.matches()) throw invalid(key, value);
            String first = matcher.group(1);
            String second = matcher.group(2);
            int separator = token.indexOf('-', token.startsWith("(") ? token.indexOf(')') + 1 : 0);
            try {
                if (key.equals("heights") && token.matches("-\\d+")) {
                    int height = Integer.parseInt(token);
                    ranges.add(new int[]{height, height});
                    continue;
                }
                int low = first == null ? minimum : number(first);
                int high = separator < 0 ? low : second == null ? maximum : number(second);
                if (low < minimum || high > maximum || low > high) throw invalid(key, value);
                ranges.add(new int[]{low, high});
            } catch (NumberFormatException exception) {
                throw invalid(key, value);
            }
        }
        ranges.sort(Comparator.comparingInt(range -> range[0]));
        List<int[]> merged = new ArrayList<>();
        for (int[] range : ranges) {
            if (!merged.isEmpty() && range[0] <= (long) merged.get(merged.size() - 1)[1] + 1) {
                int[] previous = merged.get(merged.size() - 1);
                previous[1] = Math.max(previous[1], range[1]);
            } else {
                merged.add(range);
            }
        }
        int[] bounds = new int[merged.size() * 2];
        for (int index = 0; index < merged.size(); index++) {
            bounds[index * 2] = merged.get(index)[0];
            bounds[index * 2 + 1] = merged.get(index)[1];
        }
        return bounds;
    }

    private static int number(String value) {
        return Integer.parseInt(value.startsWith("(") ? value.substring(1, value.length() - 1) : value);
    }

    private static boolean contains(int[] bounds, double value) {
        if (!Double.isFinite(value)) return false;
        for (int index = 0; index < bounds.length; index += 2) {
            if (value < bounds[index]) return false;
            if (value <= bounds[index + 1]) return true;
        }
        return false;
    }

    private static BiomeMatch biome(String token) {
        if (token.matches("\\d+")) {
            try {
                return new BiomeMatch(Integer.parseInt(token), null, null);
            } catch (NumberFormatException exception) {
                throw invalid("biomes", token);
            }
        }
        if (token.isEmpty() || token.indexOf('!') >= 0 || token.matches("-\\d+")) throw invalid("biomes", token);
        String name = token.toLowerCase(Locale.ROOT);
        int separator = name.indexOf(':');
        if (separator >= 0) {
            if (!name.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) throw invalid("biomes", token);
            return new BiomeMatch(-1, name, null);
        }
        if (!name.matches("[a-z0-9_+.'/-]+")) throw invalid("biomes", token);
        return new BiomeMatch(-1, "minecraft:" + name, name.replace("_", ""));
    }

    private static IllegalArgumentException invalid(String key, String value) {
        return new IllegalArgumentException("Invalid " + key + " '" + value + "'");
    }

    private record BiomeMatch(int id, String resource, String name) {
        private boolean matches(int biomeId, String biomeResourceId, String biomeName) {
            if (this.id >= 0) return this.id == biomeId;
            if (this.resource.equalsIgnoreCase(biomeResourceId)) return true;
            if (this.name == null || biomeName == null) return false;
            int index = 0;
            for (int position = 0; position < biomeName.length(); position++) {
                char character = biomeName.charAt(position);
                if (Character.isWhitespace(character) || character == '_') continue;
                if (index >= this.name.length() || Character.toLowerCase(character) != this.name.charAt(index++)) return false;
            }
            return index == this.name.length();
        }
    }
}

package net.irisshaders.iris.texture.pbr;

import org.apache.commons.io.FilenameUtils;
import org.jetbrains.annotations.Nullable;
import java.util.function.Predicate;

public enum PBRType {
	NORMAL("_n", 0x7F7FFFFF),
	SPECULAR("_s", 0x00000000);

	private static final PBRType[] VALUES = values();

	private final String suffix;
	private final int defaultValue;

	PBRType(String suffix, int defaultValue) {
		this.suffix = suffix;
		this.defaultValue = defaultValue;
	}

	@Nullable
	public static String removeSuffix(String path) {
		int extensionIndex = FilenameUtils.indexOfExtension(path);
		int end = extensionIndex < 0 ? path.length() : extensionIndex;
		String pathNoExtension = path.substring(0, end);
		PBRType type = fromFileLocation(pathNoExtension);
		if (type != null) {
			String suffix = type.getSuffix();
			String basePathNoExtension = pathNoExtension.substring(0, pathNoExtension.length() - suffix.length());
			return basePathNoExtension + path.substring(end);
		}
		return null;
	}

	/**
	 * Returns the PBR type corresponding to the suffix of the given file location.
	 *
	 * @param location The file location without an extension
	 * @return the PBR type
	 */
	@Nullable
	public static PBRType fromFileLocation(String location) {
		for (PBRType type : VALUES) {
			if (location.endsWith(type.getSuffix())) {
				return type;
			}
		}
		return null;
	}

	public String getSuffix() {
		return suffix;
	}

	public static boolean hasDirectionalSiblings(String path, @Nullable String emissiveSuffix, Predicate<String> exists) {
		int extensionIndex = FilenameUtils.indexOfExtension(path);
		int end = extensionIndex < 0 ? path.length() : extensionIndex;
		String withoutExtension = path.substring(0, end);
		PBRType type = fromFileLocation(withoutExtension);
		if (type == null) {
			return false;
		}
		String base = withoutExtension.substring(0, withoutExtension.length() - type.suffix.length());
		String extension = path.substring(end);
		return (!"_e".equals(emissiveSuffix) && exists.test(base + "_e" + extension))
			|| (!"_w".equals(emissiveSuffix) && exists.test(base + "_w" + extension));
	}

	public int getDefaultValue() {
		return defaultValue;
	}

	public static boolean useDirectResource(String path, @Nullable String emissiveSuffix, Predicate<String> exists) {
		String base = removeSuffix(path);
		return base == null || (!exists.test(base) && exists.test(path))
			|| hasDirectionalSiblings(path, emissiveSuffix, exists);
	}

	public boolean canUseEmission(@Nullable String suffix, boolean directional) {
		if (this != SPECULAR || suffix == null) return false;
		return !directional || switch (suffix) {
			case "_n", "_s", "_e", "_w" -> false;
			default -> true;
		};
	}

	public String appendSuffix(String path) {
		int extensionIndex = FilenameUtils.indexOfExtension(path);
		if (extensionIndex != -1) {
			return path.substring(0, extensionIndex) + suffix + path.substring(extensionIndex);
		} else {
			return path + suffix;
		}
	}
}

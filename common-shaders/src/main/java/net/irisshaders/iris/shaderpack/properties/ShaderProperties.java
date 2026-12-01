package net.irisshaders.iris.shaderpack.properties;

import it.unimi.dsi.fastutil.ints.Int2ObjectArrayMap;
import it.unimi.dsi.fastutil.objects.Object2BooleanMap;
import it.unimi.dsi.fastutil.objects.Object2BooleanOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.irisshaders.iris.gl.IrisLimits;
import net.irisshaders.iris.gl.IrisRenderSystem;
import net.irisshaders.iris.gl.blending.AlphaTest;
import net.irisshaders.iris.gl.blending.AlphaTestFunction;
import net.irisshaders.iris.gl.blending.BlendMode;
import net.irisshaders.iris.gl.blending.BlendModeFunction;
import net.irisshaders.iris.gl.blending.BlendModeOverride;
import net.irisshaders.iris.gl.blending.BufferBlendInformation;
import net.irisshaders.iris.gl.buffer.ShaderStorageInfo;
import net.irisshaders.iris.gl.framebuffer.ViewportData;
import net.irisshaders.iris.gl.texture.InternalTextureFormat;
import net.irisshaders.iris.gl.texture.PixelFormat;
import net.irisshaders.iris.gl.texture.PixelType;
import net.irisshaders.iris.gl.texture.TextureDefinition;
import net.irisshaders.iris.gl.texture.TextureScaleOverride;
import net.irisshaders.iris.gl.texture.TextureType;
import net.irisshaders.iris.helpers.OptionalBoolean;
import net.irisshaders.iris.helpers.BooleanConsumer;
import net.irisshaders.iris.helpers.StringPair;
import net.irisshaders.iris.helpers.Tri;
import net.irisshaders.iris.shaderpack.ImageInformation;
import net.irisshaders.iris.shaderpack.option.OrderBackedProperties;
import net.irisshaders.iris.shaderpack.option.ShaderPackOptions;
import net.irisshaders.iris.shaderpack.preprocessor.PropertiesPreprocessor;
import net.irisshaders.iris.shaderpack.texture.TextureStage;
import net.irisshaders.iris.uniforms.custom.CustomUniforms;
import org.taumc.celeritas.api.v0.CeleritasShadersApi;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;
import static net.irisshaders.iris.helpers.MapCompat.getOrCreate;
import static org.embeddedt.embeddium.compat.mc.PlatformUtilService.PLATFORM_UTIL;

/**
 * The parsed representation of the shaders.properties file. This class is not meant to be stored permanently, rather
 * it merely exists as an intermediate step until we build up PackDirectives and ProgramDirectives objects from the
 * values in here & the values parsed from shader source code.
 */
public class ShaderProperties {
	private static final int MAX_RAW_TEXTURE_DIMENSION = 16384;
	private static final long MAX_RAW_TEXTURE_TEXELS = 268435456L;
	private final Map<String, List<String>> profiles = new LinkedHashMap<>();
	private final Map<String, List<String>> subScreenOptions = new HashMap<>();
	private final Map<String, Integer> subScreenColumnCount = new HashMap<>();
	// TODO: private Map<String, String> optifineVersionRequirements;
	// TODO: Parse custom uniforms / variables
	private final Object2ObjectMap<String, AlphaTest> alphaTestOverrides = new Object2ObjectOpenHashMap<>();
	private final Object2ObjectMap<String, ViewportData> viewportScaleOverrides = new Object2ObjectOpenHashMap<>();
	private final Object2ObjectMap<String, TextureScaleOverride> textureScaleOverrides = new Object2ObjectOpenHashMap<>();
	private final Object2ObjectMap<String, BlendModeOverride> blendModeOverrides = new Object2ObjectOpenHashMap<>();
	private final Object2ObjectMap<String, IndirectPointer> indirectPointers = new Object2ObjectOpenHashMap<>();
	private final Object2ObjectMap<String, ArrayList<BufferBlendInformation>> bufferBlendOverrides = new Object2ObjectOpenHashMap<>();
	private final EnumMap<TextureStage, Object2ObjectMap<String, TextureDefinition>> customTextures = new EnumMap<>(TextureStage.class);
	private final Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> customTexturePatching = new Object2ObjectOpenHashMap<>();
	private final Object2ObjectMap<String, TextureDefinition> irisCustomTextures = new Object2ObjectOpenHashMap<>();
	private final List<ImageInformation> irisCustomImages = new ArrayList<>();
	private final Int2ObjectArrayMap<ShaderStorageInfo> bufferObjects = new Int2ObjectArrayMap<>();
	private final Object2ObjectMap<String, Object2BooleanMap<String>> explicitFlips = new Object2ObjectOpenHashMap<>();
	private final Object2ObjectMap<String, String> conditionallyEnabledPrograms = new Object2ObjectOpenHashMap<>();
	CustomUniforms.Builder customUniforms = new CustomUniforms.Builder();
	private int customTexAmount;
	private CloudSetting cloudSetting = CloudSetting.DEFAULT;
	private CloudSetting dhCloudSetting = CloudSetting.DEFAULT;
	private OptionalBoolean oldHandLight = OptionalBoolean.DEFAULT;
	private OptionalBoolean dynamicHandLight = OptionalBoolean.DEFAULT;
	private OptionalBoolean supportsColorCorrection = OptionalBoolean.DEFAULT;
	private OptionalBoolean oldLighting = OptionalBoolean.DEFAULT;
	private OptionalBoolean shadowTerrain = OptionalBoolean.DEFAULT;
	private OptionalBoolean shadowTranslucent = OptionalBoolean.DEFAULT;
	private OptionalBoolean shadowEntities = OptionalBoolean.DEFAULT;
	private OptionalBoolean shadowPlayer = OptionalBoolean.DEFAULT;
	private OptionalBoolean shadowBlockEntities = OptionalBoolean.DEFAULT;
	private OptionalBoolean shadowLightBlockEntities = OptionalBoolean.DEFAULT;
	private OptionalBoolean underwaterOverlay = OptionalBoolean.DEFAULT;
	private OptionalBoolean sky = OptionalBoolean.DEFAULT;
	private OptionalBoolean stars = OptionalBoolean.DEFAULT;
	private OptionalBoolean sun = OptionalBoolean.DEFAULT;
	private OptionalBoolean weather = OptionalBoolean.DEFAULT;
	private OptionalBoolean weatherParticles = OptionalBoolean.DEFAULT;
	private OptionalBoolean moon = OptionalBoolean.DEFAULT;
	private OptionalBoolean vignette = OptionalBoolean.DEFAULT;
	private OptionalBoolean backFaceSolid = OptionalBoolean.DEFAULT;
	private OptionalBoolean backFaceCutout = OptionalBoolean.DEFAULT;
	private OptionalBoolean backFaceCutoutMipped = OptionalBoolean.DEFAULT;
	private OptionalBoolean backFaceTranslucent = OptionalBoolean.DEFAULT;
	private OptionalBoolean rainDepth = OptionalBoolean.DEFAULT;
	private OptionalBoolean concurrentCompute = OptionalBoolean.DEFAULT;
	private OptionalBoolean beaconBeamDepth = OptionalBoolean.DEFAULT;
	private OptionalBoolean separateAo = OptionalBoolean.DEFAULT;
	private OptionalBoolean voxelizeLightBlocks = OptionalBoolean.DEFAULT;
	private OptionalBoolean separateEntityDraws = OptionalBoolean.DEFAULT;
	private OptionalBoolean frustumCulling = OptionalBoolean.DEFAULT;
	private OptionalBoolean occlusionCulling = OptionalBoolean.DEFAULT;
	private ShadowCullState shadowCulling = ShadowCullState.DEFAULT;
	private OptionalBoolean shadowEnabled = OptionalBoolean.DEFAULT;
	private OptionalBoolean dhShadowEnabled = OptionalBoolean.DEFAULT;
	private Optional<ParticleRenderingSettings> particleRenderingSettings = Optional.empty();
	private OptionalBoolean prepareBeforeShadow = OptionalBoolean.DEFAULT;
	private List<String> sliderOptions = new ArrayList<>();
	private List<String> mainScreenOptions = null;
	private Integer mainScreenColumnCount = null;
    private int fallbackTex = 0;
	private String noiseTexturePath = null;
	private final List<String> requiredFeatureFlags;
	private final List<String> optionalFeatureFlags;

	private ShaderProperties() {
		requiredFeatureFlags = List.of();
		optionalFeatureFlags = List.of();
	}

	// TODO: Is there a better solution than having ShaderPack pass a root path to ShaderProperties to be able to read textures?
	public ShaderProperties(String contents, ShaderPackOptions shaderPackOptions, Iterable<StringPair> environmentDefines) {
		String preprocessedContents = PropertiesPreprocessor.preprocessSource(contents, shaderPackOptions, environmentDefines);

		if (CeleritasShadersApi.getInstance().areDebugOptionsEnabled()) {
			try {
				Files.writeString(PLATFORM_UTIL.getGameDir().resolve("preprocessed.properties"), preprocessedContents);
				Files.writeString(PLATFORM_UTIL.getGameDir().resolve("original.properties"), contents);
			} catch (IOException e) {
				throw new RuntimeException(e);
			}
		}
		Properties preprocessed = new OrderBackedProperties();
		Properties original = new OrderBackedProperties();
		try {
			preprocessed.load(new StringReader(preprocessedContents));
			original.load(new StringReader(contents));
		} catch (IOException e) {
			IRIS_LOGGER.error("Error loading shaders.properties!", e);
		}

		requiredFeatureFlags = featureList(preprocessed, "iris.features.required");
		optionalFeatureFlags = featureList(preprocessed, "iris.features.optional");

		preprocessed.forEach((keyObject, valueObject) -> {
			String key = (String) keyObject;
			String value = (String) valueObject;

			if ("texture.noise".equals(key)) {
				noiseTexturePath = value;
				return;
			}

			if ("clouds".equals(key)) {
				if ("off".equals(value)) {
					cloudSetting = CloudSetting.OFF;
				} else if ("fast".equals(value)) {
					cloudSetting = CloudSetting.FAST;
				} else if ("fancy".equals(value)) {
					cloudSetting = CloudSetting.FANCY;
				} else {
					IRIS_LOGGER.error("Unrecognized clouds setting: " + value);
				}

				if (dhCloudSetting == CloudSetting.DEFAULT) {
					dhCloudSetting = cloudSetting;
				}
			}

			if ("dhClouds".equals(key)) {
				if ("off".equals(value)) {
					dhCloudSetting = CloudSetting.OFF;
				} else if ("on".equals(value) || "fancy".equals(value)) {
					dhCloudSetting = CloudSetting.FANCY;
				} else {
					IRIS_LOGGER.error("Unrecognized DH clouds setting (need off, on): " + value);
				}
			}

			if ("shadow.culling".equals(key)) {
				if ("false".equals(value)) {
					shadowCulling = ShadowCullState.DISTANCE;
				} else if ("true".equals(value)) {
					shadowCulling = ShadowCullState.ADVANCED;
				} else if ("reversed".equals(value)) {
					shadowCulling = ShadowCullState.REVERSED;
				} else {
					IRIS_LOGGER.error("Unrecognized shadow culling setting: " + value);
				}
			}

			handleBooleanDirective(key, value, "oldHandLight", bool -> oldHandLight = bool);
			handleBooleanDirective(key, value, "dynamicHandLight", bool -> dynamicHandLight = bool);
			handleBooleanDirective(key, value, "oldLighting", bool -> oldLighting = bool);
			handleBooleanDirective(key, value, "shadowTerrain", bool -> shadowTerrain = bool);
			handleBooleanDirective(key, value, "shadowTranslucent", bool -> shadowTranslucent = bool);
			handleBooleanDirective(key, value, "shadowEntities", bool -> shadowEntities = bool);
			handleBooleanDirective(key, value, "shadowPlayer", bool -> shadowPlayer = bool);
			handleBooleanDirective(key, value, "shadowBlockEntities", bool -> shadowBlockEntities = bool);
			handleBooleanDirective(key, value, "shadowLightBlockEntities", bool -> shadowLightBlockEntities = bool);
			handleBooleanDirective(key, value, "underwaterOverlay", bool -> underwaterOverlay = bool);
			handleBooleanDirective(key, value, "sky", bool -> sky = bool);
			handleBooleanDirective(key, value, "stars", bool -> stars = bool);
			handleBooleanDirective(key, value, "sun", bool -> sun = bool);
			handleBooleanDirective(key, value, "moon", bool -> moon = bool);
			if ("weather".equals(key)) {
				String[] parts = value.split(" ");
				weather = parts[0].equals("true") ? OptionalBoolean.TRUE : OptionalBoolean.FALSE;
				if (parts.length > 1) {
					weatherParticles = parts[1].equals("true") ? OptionalBoolean.TRUE : OptionalBoolean.FALSE;
				}
			}
			handleBooleanDirective(key, value, "vignette", bool -> vignette = bool);
			handleBooleanDirective(key, value, "backFace.solid", bool -> backFaceSolid = bool);
			handleBooleanDirective(key, value, "backFace.cutout", bool -> backFaceCutout = bool);
			handleBooleanDirective(key, value, "backFace.cutoutMipped", bool -> backFaceCutoutMipped = bool);
			handleBooleanDirective(key, value, "backFace.translucent", bool -> backFaceTranslucent = bool);
			handleBooleanDirective(key, value, "rain.depth", bool -> rainDepth = bool);
			handleBooleanDirective(key, value, "allowConcurrentCompute", bool -> concurrentCompute = bool);
			handleBooleanDirective(key, value, "beacon.beam.depth", bool -> beaconBeamDepth = bool);
			handleBooleanDirective(key, value, "separateAo", bool -> separateAo = bool);
			handleBooleanDirective(key, value, "voxelizeLightBlocks", bool -> voxelizeLightBlocks = bool);
			handleBooleanDirective(key, value, "separateEntityDraws", bool -> separateEntityDraws = bool);
			handleBooleanDirective(key, value, "frustum.culling", bool -> frustumCulling = bool);
			handleBooleanDirective(key, value, "occlusion.culling", bool -> occlusionCulling = bool);
			handleBooleanDirective(key, value, "shadow.enabled", bool -> shadowEnabled = bool);
			handleBooleanDirective(key, value, "dhShadow.enabled", bool -> dhShadowEnabled = bool);
			handleBooleanDirective(key, value, "particles.before.deferred", bool -> {
				if (bool.orElse(false) && particleRenderingSettings.isEmpty()) {
					particleRenderingSettings = Optional.of(ParticleRenderingSettings.BEFORE);
				}
			});
			handleBooleanDirective(key, value, "prepareBeforeShadow", bool -> prepareBeforeShadow = bool);
			handleBooleanDirective(key, value, "supportsColorCorrection", bool -> supportsColorCorrection = bool);
            handleIntDirective(key, value, "fallbackTex", bool -> fallbackTex = bool);

			if (key.startsWith("particles.ordering")) {
				Optional<ParticleRenderingSettings> settings = ParticleRenderingSettings.fromString(value.trim().toUpperCase(Locale.US));
				if (settings.isPresent()) {
					particleRenderingSettings = settings;
				} else {
					throw new RuntimeException("Failed to parse particle rendering order! " + value);
				}
			}

			// TODO: Min optifine versions, shader options layout / appearance / profiles
			// TODO: Custom uniforms

			handlePassDirective("scale.", key, value, pass -> {
				float scale, offsetX = 0.0f, offsetY = 0.0f;
				String[] parts = value.split(" ");

				try {
					scale = Float.parseFloat(parts[0]);

					if (parts.length > 1) {
						offsetX = Float.parseFloat(parts[1]);
						offsetY = Float.parseFloat(parts[2]);
					}
				} catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
					IRIS_LOGGER.error("Unable to parse scale directive for " + pass + ": " + value, e);
					return;
				}

				viewportScaleOverrides.put(pass, new ViewportData(scale, offsetX, offsetY));
			});

			handlePassDirective("size.buffer.", key, value, pass -> {
				String[] parts = value.split(" ");

				if (parts.length != 2) {
					IRIS_LOGGER.error("Unable to parse size.buffer directive for " + pass + ": " + value);
					return;
				}

				textureScaleOverrides.put(pass, new TextureScaleOverride(parts[0], parts[1]));
			});

			handlePassDirective("alphaTest.", key, value, pass -> {
				if ("off".equals(value) || "false".equals(value)) {
					alphaTestOverrides.put(pass, AlphaTest.ALWAYS);
					return;
				}

				String[] parts = value.split(" ");

				if (parts.length > 2) {
					IRIS_LOGGER.warn("Weird alpha test directive for " + pass + " contains more parts than we expected: " + value);
				} else if (parts.length < 2) {
					IRIS_LOGGER.error("Invalid alpha test directive for " + pass + ": " + value);
					return;
				}

				Optional<AlphaTestFunction> function = AlphaTestFunction.fromString(parts[0]);

				if (!function.isPresent()) {
					IRIS_LOGGER.error("Unable to parse alpha test directive for " + pass + ", unknown alpha test function " + parts[0] + ": " + value);
					return;
				}

				float reference;

				try {
					reference = Float.parseFloat(parts[1]);
				} catch (NumberFormatException e) {
					IRIS_LOGGER.error("Unable to parse alpha test directive for " + pass + ": " + value, e);
					return;
				}

				alphaTestOverrides.put(pass, new AlphaTest(function.get(), reference));
			});

			handlePassDirective("blend.", key, value, pass -> {
				if (pass.contains(".")) {
					if (!IrisRenderSystem.supportsBufferBlending()) {
						warnInvalidDirective(key, value, "per-buffer blending is not supported on this platform");
						return;
					}

					Integer index = parseBufferBlendIndex(key, pass, value);
					if (index == null) {
						return;
					}
					String program = pass.substring(0, pass.indexOf('.'));

					if ("off".equals(value)) {
						getOrCreate(bufferBlendOverrides, program, ArrayList::new).add(new BufferBlendInformation(index, null));
						return;
					}

					BlendMode blendMode = parseBlendMode(key, value);
					if (blendMode == null) {
						return;
					}

					getOrCreate(bufferBlendOverrides, program, ArrayList::new).add(new BufferBlendInformation(index, blendMode));

					return;
				}

				if ("off".equals(value)) {
					blendModeOverrides.put(pass, BlendModeOverride.OFF);
					return;
				}

				BlendMode blendMode = parseBlendMode(key, value);
				if (blendMode == null) {
					return;
				}

				blendModeOverrides.put(pass, new BlendModeOverride(blendMode));
			});

			handlePassDirective("indirect.", key, value, pass -> {
				try {
					String[] locations = value.split(" ");

					indirectPointers.put(pass, new IndirectPointer(Integer.parseInt(locations[0]), Long.parseLong(locations[1])));
				} catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
					IRIS_LOGGER.fatal("Failed to parse indirect command for " + pass + "! " + value);
				}
			});

			handleProgramEnabledDirective("program.", key, value, program -> {
				conditionallyEnabledPrograms.put(program, value);
			});

			handlePassDirective("bufferObject.", key, value, index -> {
				int trueIndex;
				int trueSize;
				boolean isRelative;
				float scaleX, scaleY;
				String[] parts = value.split(" ");
				if (parts.length == 1) {
					try {
						trueIndex = Integer.parseInt(index);
						trueSize = Integer.parseInt(value);
					} catch (NumberFormatException e) {
						IRIS_LOGGER.error("Number format exception parsing SSBO index/size!", e);
						return;
					}

					if (trueIndex > 8) {
						IRIS_LOGGER.fatal("SSBO's cannot use buffer numbers higher than 8, they're reserved!");
						return;
					}

					if (trueSize < 1) {
						// Assume the shader dev intended to disable the buffer
						return;
					}

					bufferObjects.put(trueIndex, new ShaderStorageInfo(trueSize, false, 0, 0));
				} else {
					// Assume it's a long one
					try {
						trueIndex = Integer.parseInt(index);
						trueSize = Integer.parseInt(parts[0]);
						isRelative = Boolean.parseBoolean(parts[1]);
						scaleX = Float.parseFloat(parts[2]);
						scaleY = Float.parseFloat(parts[3]);
					} catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
						IRIS_LOGGER.error("Number format exception parsing SSBO index/size, or not correct format!", e);
						return;
					}

					if (trueIndex > 8) {
						IRIS_LOGGER.fatal("SSBO's cannot use buffer numbers higher than 8, they're reserved!");
						return;
					}

					if (trueSize < 1) {
						// Assume the shader dev intended to disable the buffer
						return;
					}

					bufferObjects.put(trueIndex, new ShaderStorageInfo(trueSize, isRelative, scaleX, scaleY));
				}
			});

			handleTwoArgDirective("texture.", key, value, (stageName, samplerName) -> {
				String[] parts = splitDirectiveValue(value);
				// TODO: Is there a better way to achieve this?
				samplerName = samplerName.split("\\.")[0];

				Optional<TextureStage> optionalTextureStage = TextureStage.parse(stageName);

				if (!optionalTextureStage.isPresent()) {
					IRIS_LOGGER.warn("Unknown texture stage " + "\"" + stageName + "\"," + " ignoring custom texture directive for " + key);
					return;
				}

				TextureStage stage = optionalTextureStage.get();

				if (parts.length > 1) {
					TextureDefinition.RawDefinition definition = parseRawTexture(key, value);
					if (definition == null) {
						return;
					}

					String newSamplerName = "customtex" + customTexAmount++;
					irisCustomTextures.put(newSamplerName, definition);
					customTexturePatching.put(new Tri<>(samplerName, definition.getTarget(), stage), newSamplerName);

					return;
				}

				customTextures.computeIfAbsent(stage, _stage -> new Object2ObjectOpenHashMap<>())
					.put(samplerName, new TextureDefinition.PNGDefinition(value));
			});

			handlePassDirective("customTexture.", key, value, (samplerName) -> {
				String[] parts = splitDirectiveValue(value);

				// TODO: Support raw textures
				if (parts.length > 1) {
					TextureDefinition.RawDefinition definition = parseRawTexture(key, value);
					if (definition != null) {
						irisCustomTextures.put(samplerName, definition);
					}

					return;
				}

				irisCustomTextures.put(samplerName, new TextureDefinition.PNGDefinition(value));
			});

			handlePassDirective("image.", key, value, (imageName) -> {
				String[] parts = value.split(" ");
				String key2 = key.substring(6);

				if (irisCustomImages.size() > 15) {
					IRIS_LOGGER.error("Only up to 16 images are allowed, but tried to add another image! " + key);
					return;
				}

				ImageInformation image;

				String samplerName = parts[0];
				if (samplerName.equals("none")) {
					samplerName = null;
				}
				PixelFormat format = PixelFormat.fromString(parts[1]).orElse(null);
				InternalTextureFormat internalFormat = InternalTextureFormat.fromString(parts[2]).orElse(null);
				PixelType pixelType = PixelType.fromString(parts[3]).orElse(null);

				if (format == null || internalFormat == null || pixelType == null) {
					IRIS_LOGGER.error("Image " + key2 + " is invalid! Format: " + format + " Internal format: " + internalFormat + " Pixel type: " + pixelType);
				}

				boolean clear = Boolean.parseBoolean(parts[4]);

				boolean relative = Boolean.parseBoolean(parts[5]);

				if (relative) { // Is relative?
					float relativeWidth = Float.parseFloat(parts[6]);
					float relativeHeight = Float.parseFloat(parts[7]);
					image = new ImageInformation(key2, samplerName, TextureType.TEXTURE_2D, format, internalFormat, pixelType, 0, 0, 0, clear, true, relativeWidth, relativeHeight);
				} else {
					TextureType type;
					int width, height, depth;
					if (parts.length == 7) {
						type = TextureType.TEXTURE_1D;
						width = Integer.parseInt(parts[6]);
						height = 0;
						depth = 0;
					} else if (parts.length == 8) {
						type = TextureType.TEXTURE_2D;
						width = Integer.parseInt(parts[6]);
						height = Integer.parseInt(parts[7]);
						depth = 0;
					} else if (parts.length == 9) {
						type = TextureType.TEXTURE_3D;
						width = Integer.parseInt(parts[6]);
						height = Integer.parseInt(parts[7]);
						depth = Integer.parseInt(parts[8]);
					} else {
						IRIS_LOGGER.error("Unknown image type! " + key2 + " = " + value);
						return;
					}
					image = new ImageInformation(key2, samplerName, type, format, internalFormat, pixelType, width, height, depth, clear, false, 0, 0);
				}

				irisCustomImages.add(image);
			});

			handleTwoArgDirective("flip.", key, value, (pass, buffer) -> {
				handleBooleanValue(key, value, shouldFlip -> {
					getOrCreate(explicitFlips, pass, Object2BooleanOpenHashMap::new)
						.put(buffer, shouldFlip);
				});
			});

			handlePassDirective("variable.", key, value, pass -> {
				String[] parts = pass.split("\\.");
				if (parts.length != 2) {
					IRIS_LOGGER.warn("Custom variables should take the form of `variable.<type>.<name> = <expression>. Ignoring " + key);
					return;
				}

				customUniforms.addVariable(parts[0], parts[1], value, false);
			});

			handlePassDirective("uniform.", key, value, pass -> {
				String[] parts = pass.split("\\.");
				if (parts.length != 2) {
					IRIS_LOGGER.warn("Custom uniforms should take the form of `uniform.<type>.<name> = <expression>. Ignoring " + key);
					return;
				}

				customUniforms.addVariable(parts[0], parts[1], value, true);
			});

			// TODO: Buffer size directives
			// TODO: Conditional program enabling directives
		});

		// We need to use a non-preprocessed property file here since we don't want any weird preprocessor changes to be applied to the screen/value layout.
		original.forEach((keyObject, valueObject) -> {
			String key = (String) keyObject;
			String value = (String) valueObject;

			// Defining "sliders" multiple times in the properties file will only result in
			// the last definition being used, should be tested if behavior matches OptiFine
			handleWhitespacedListDirective(key, value, "sliders", sliders -> sliderOptions = sliders);
			handlePrefixedWhitespacedListDirective("profile.", key, value, profiles::put);

			if (handleIntDirective(key, value, "screen.columns", columns -> mainScreenColumnCount = columns)) {
				return;
			}

			if (handleAffixedIntDirective("screen.", ".columns", key, value, subScreenColumnCount::put)) {
				return;
			}

			handleWhitespacedListDirective(key, value, "screen", options -> mainScreenOptions = options);
			handlePrefixedWhitespacedListDirective("screen.", key, value, subScreenOptions::put);
		});
	}

	private static List<String> featureList(Properties properties, String key) {
		String value = properties.getProperty(key, "").trim();
		return value.isEmpty() ? List.of() : Arrays.asList(value.split("\\s+"));
	}

	private static void handleBooleanValue(String key, String value, BooleanConsumer handler) {
		if ("true".equals(value)) {
			handler.accept(true);
		} else if ("false".equals(value)) {
			handler.accept(false);
		} else {
			IRIS_LOGGER.warn("Unexpected value for boolean key " + key + " in shaders.properties: got " + value + ", but expected either true or false");
		}
	}

	private static void handleBooleanDirective(String key, String value, String expectedKey, Consumer<OptionalBoolean> handler) {
		if (!expectedKey.equals(key)) {
			return;
		}

		if ("true".equals(value)) {
			handler.accept(OptionalBoolean.TRUE);
		} else if ("false".equals(value)) {
			handler.accept(OptionalBoolean.FALSE);
		} else {
			IRIS_LOGGER.warn("Unexpected value for boolean key " + key + " in shaders.properties: got " + value + ", but expected either true or false");
		}
	}

	private static boolean handleIntDirective(String key, String value, String expectedKey, Consumer<Integer> handler) {
		if (!expectedKey.equals(key)) {
			return false;
		}

		try {
			int result = Integer.parseInt(value);

			handler.accept(result);
		} catch (NumberFormatException nex) {
			IRIS_LOGGER.warn("Unexpected value for integer key " + key + " in shaders.properties: got " + value + ", but expected an integer");
		}

		return true;
	}

	private static boolean handleAffixedIntDirective(String prefix, String suffix, String key, String value, BiConsumer<String, Integer> handler) {
		if (key.startsWith(prefix) && key.endsWith(suffix)) {
			int substrBegin = prefix.length();
			int substrEnd = key.length() - suffix.length();

			if (substrEnd <= substrBegin) {
				return false;
			}

			String affixStrippedKey = key.substring(substrBegin, substrEnd);

			try {
				int result = Integer.parseInt(value);

				handler.accept(affixStrippedKey, result);
			} catch (NumberFormatException nex) {
				IRIS_LOGGER.warn("Unexpected value for integer key " + key + " in shaders.properties: got " + value + ", but expected an integer");
			}

			return true;
		}

		return false;
	}

	private static void handlePassDirective(String prefix, String key, String value, Consumer<String> handler) {
		if (key.startsWith(prefix)) {
			String pass = key.substring(prefix.length());
			if (pass.isEmpty()) {
				warnInvalidDirective(key, value, "missing directive target");
				return;
			}

			handler.accept(pass);
		}
	}

	private static void handleProgramEnabledDirective(String prefix, String key, String value, Consumer<String> handler) {
		if (key.startsWith(prefix)) {
			int separator = key.indexOf(".", prefix.length());
			if (separator <= prefix.length()) {
				warnInvalidDirective(key, value, "missing program name or property suffix");
				return;
			}
			String program = key.substring(prefix.length(), separator);

			handler.accept(program);
		}
	}

	private static void handleWhitespacedListDirective(String key, String value, String expectedKey, Consumer<List<String>> handler) {
		if (!expectedKey.equals(key)) {
			return;
		}

		String[] elements = value.split(" +");

		handler.accept(Arrays.asList(elements));
	}

	private static void handlePrefixedWhitespacedListDirective(String prefix, String key, String value, BiConsumer<String, List<String>> handler) {
		if (key.startsWith(prefix)) {
			String prefixStrippedKey = key.substring(prefix.length());
			String[] elements = value.split(" +");

			handler.accept(prefixStrippedKey, Arrays.asList(elements));
		}
	}

	private static void handleTwoArgDirective(String prefix, String key, String value, BiConsumer<String, String> handler) {
		if (key.startsWith(prefix)) {
			int endOfPassIndex = key.indexOf(".", prefix.length());
			if (endOfPassIndex <= prefix.length() || endOfPassIndex == key.length() - 1) {
				warnInvalidDirective(key, value, "expected two non-empty dotted targets");
				return;
			}
			String stage = key.substring(prefix.length(), endOfPassIndex);
			String sampler = key.substring(endOfPassIndex + 1);

			handler.accept(stage, sampler);
		}
	}

	static BlendMode parseBlendMode(String key, String value) {
		String[] modeNames = splitDirectiveValue(value);
		if (modeNames.length != 4) {
			warnInvalidDirective(key, value, "expected exactly four blend functions");
			return null;
		}

		int[] modes = new int[4];
		for (int i = 0; i < modeNames.length; i++) {
			try {
				modes[i] = BlendModeFunction.valueOf(modeNames[i]).getGlId();
			} catch (IllegalArgumentException e) {
				warnInvalidDirective(key, value, "unknown blend function " + modeNames[i]);
				return null;
			}
		}

		return new BlendMode(modes[0], modes[1], modes[2], modes[3]);
	}

	static Integer parseBufferBlendIndex(String key, String pass, String value) {
		String[] parts = pass.split("\\.", -1);
		if (parts.length != 2 || parts[0].isEmpty() || parts[1].isEmpty()) {
			warnInvalidDirective(key, value, "expected blend.<program>.<buffer>");
			return null;
		}

		int index = PackRenderTargetDirectives.LEGACY_RENDER_TARGETS.indexOf(parts[1]);
		if (index == -1 && parts[1].startsWith("colortex")) {
			try {
				index = Integer.parseInt(parts[1].substring("colortex".length()));
			} catch (NumberFormatException e) {
				warnInvalidDirective(key, value, "invalid render target " + parts[1]);
				return null;
			}
		}

		if (index < 0 || index >= IrisLimits.MAX_COLOR_BUFFERS) {
			warnInvalidDirective(key, value, "unsupported render target " + parts[1]);
			return null;
		}

		return index;
	}

	static TextureDefinition.RawDefinition parseRawTexture(String key, String value) {
		String[] parts = splitDirectiveValue(value);
		if (parts.length < 2) {
			warnInvalidDirective(key, value, "missing raw texture fields");
			return null;
		}

		Optional<TextureType> optionalTarget = TextureType.fromString(parts[1].toUpperCase(Locale.ROOT));
		if (!optionalTarget.isPresent()) {
			warnInvalidDirective(key, value, "unknown texture type " + parts[1]);
			return null;
		}

		TextureType target = optionalTarget.get();
		int expectedParts = switch (target) {
			case TEXTURE_1D -> 6;
			case TEXTURE_2D, TEXTURE_RECTANGLE -> 7;
			case TEXTURE_3D -> 8;
		};
		if (parts.length != expectedParts) {
			warnInvalidDirective(key, value, "wrong field count for " + target);
			return null;
		}

		Optional<InternalTextureFormat> internalFormat = InternalTextureFormat.fromString(parts[2]);
		int formatIndex = expectedParts - 2;
		Optional<PixelFormat> pixelFormat = PixelFormat.fromString(parts[formatIndex]);
		Optional<PixelType> pixelType = PixelType.fromString(parts[formatIndex + 1]);
		if (!internalFormat.isPresent() || !pixelFormat.isPresent() || !pixelType.isPresent()) {
			warnInvalidDirective(key, value, "unknown texture format or pixel type");
			return null;
		}

		int sizeX;
		int sizeY = 0;
		int sizeZ = 0;
		try {
			sizeX = Integer.parseInt(parts[3]);
			if (target != TextureType.TEXTURE_1D) {
				sizeY = Integer.parseInt(parts[4]);
			}
			if (target == TextureType.TEXTURE_3D) {
				sizeZ = Integer.parseInt(parts[5]);
			}
		} catch (NumberFormatException e) {
			warnInvalidDirective(key, value, "invalid texture dimension");
			return null;
		}

		if (!isValidRawTextureSize(sizeX, sizeY, sizeZ, target)) {
			warnInvalidDirective(key, value, "texture dimensions are non-positive or too large");
			return null;
		}

		return new TextureDefinition.RawDefinition(parts[0], target, internalFormat.get(), sizeX, sizeY, sizeZ, pixelFormat.get(), pixelType.get());
	}

	private static boolean isValidRawTextureSize(int sizeX, int sizeY, int sizeZ, TextureType target) {
		if (sizeX <= 0 || sizeX > MAX_RAW_TEXTURE_DIMENSION) {
			return false;
		}
		if (target != TextureType.TEXTURE_1D && (sizeY <= 0 || sizeY > MAX_RAW_TEXTURE_DIMENSION)) {
			return false;
		}
		if (target == TextureType.TEXTURE_3D && (sizeZ <= 0 || sizeZ > MAX_RAW_TEXTURE_DIMENSION)) {
			return false;
		}

		long texels = sizeX;
		if (target != TextureType.TEXTURE_1D) {
			texels *= sizeY;
		}
		if (target == TextureType.TEXTURE_3D) {
			texels *= sizeZ;
		}

		return texels <= MAX_RAW_TEXTURE_TEXELS;
	}

	private static String[] splitDirectiveValue(String value) {
		String trimmed = value.trim();
		return trimmed.isEmpty() ? new String[0] : trimmed.split("\\s+");
	}

	private static void warnInvalidDirective(String key, String value, String reason) {
		IRIS_LOGGER.warn("Ignoring invalid shaders.properties directive {}={}: {}", key, value, reason);
	}

	public static ShaderProperties empty() {
		return new ShaderProperties();
	}

	public OptionalBoolean getDhShadowEnabled() {
		return dhShadowEnabled;
	}

	public CloudSetting getCloudSetting() {
		return cloudSetting;
	}

	public OptionalBoolean getOldHandLight() {
		return oldHandLight;
	}

	public OptionalBoolean getDynamicHandLight() {
		return dynamicHandLight;
	}

	public OptionalBoolean getOldLighting() {
		return oldLighting;
	}

	public OptionalBoolean getShadowTerrain() {
		return shadowTerrain;
	}

	public OptionalBoolean getShadowTranslucent() {
		return shadowTranslucent;
	}

	public OptionalBoolean getShadowEntities() {
		return shadowEntities;
	}

	public OptionalBoolean getShadowPlayer() {
		return shadowPlayer;
	}

	public OptionalBoolean getShadowBlockEntities() {
		return shadowBlockEntities;
	}

	public OptionalBoolean getShadowLightBlockEntities() {
		return shadowLightBlockEntities;
	}

	public OptionalBoolean getUnderwaterOverlay() {
		return underwaterOverlay;
	}

	public OptionalBoolean getSky() {
		return sky;
	}

	public OptionalBoolean getStars() {
		return stars;
	}

	public OptionalBoolean getSun() {
		return sun;
	}

	public OptionalBoolean getWeather() {
		return weather;
	}

	public OptionalBoolean getWeatherParticles() {
		return weatherParticles;
	}

	public OptionalBoolean getMoon() {
		return moon;
	}

	public OptionalBoolean getVignette() {
		return vignette;
	}

	public OptionalBoolean getBackFaceSolid() {
		return backFaceSolid;
	}

	public OptionalBoolean getBackFaceCutout() {
		return backFaceCutout;
	}

	public OptionalBoolean getBackFaceCutoutMipped() {
		return backFaceCutoutMipped;
	}

	public OptionalBoolean getBackFaceTranslucent() {
		return backFaceTranslucent;
	}

	public OptionalBoolean getRainDepth() {
		return rainDepth;
	}

	public OptionalBoolean getBeaconBeamDepth() {
		return beaconBeamDepth;
	}

	public OptionalBoolean getSeparateAo() {
		return separateAo;
	}

	public OptionalBoolean getVoxelizeLightBlocks() {
		return voxelizeLightBlocks;
	}

	public OptionalBoolean getSeparateEntityDraws() {
		return separateEntityDraws;
	}

	public OptionalBoolean getFrustumCulling() {
		return frustumCulling;
	}

	public OptionalBoolean getOcclusionCulling() {
		return occlusionCulling;
	}

	public ShadowCullState getShadowCulling() {
		return shadowCulling;
	}

    public int getFallbackTex() {
        return fallbackTex;
    }

	public Object2ObjectMap<String, AlphaTest> getAlphaTestOverrides() {
		return alphaTestOverrides;
	}

	public OptionalBoolean getShadowEnabled() {
		return shadowEnabled;
	}

	public Optional<ParticleRenderingSettings> getParticleRenderingSettings() {
		// Before is implied if separateEntityDraws is true.
		if (separateEntityDraws == OptionalBoolean.TRUE) return Optional.of(ParticleRenderingSettings.MIXED);
		return particleRenderingSettings;
	}

	public OptionalBoolean getConcurrentCompute() {
		return concurrentCompute;
	}

	public OptionalBoolean getPrepareBeforeShadow() {
		return prepareBeforeShadow;
	}

	public Object2ObjectMap<String, ViewportData> getViewportScaleOverrides() {
		return viewportScaleOverrides;
	}

	public Object2ObjectMap<String, TextureScaleOverride> getTextureScaleOverrides() {
		return textureScaleOverrides;
	}

	public Object2ObjectMap<String, BlendModeOverride> getBlendModeOverrides() {
		return blendModeOverrides;
	}

	public Object2ObjectMap<String, IndirectPointer> getIndirectPointers() {
		return indirectPointers;
	}

	public Object2ObjectMap<String, ArrayList<BufferBlendInformation>> getBufferBlendOverrides() {
		return bufferBlendOverrides;
	}

	public Int2ObjectArrayMap<ShaderStorageInfo> getBufferObjects() {
		return bufferObjects;
	}

	public EnumMap<TextureStage, Object2ObjectMap<String, TextureDefinition>> getCustomTextures() {
		return customTextures;
	}

	public Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> getCustomTexturePatching() {

		return customTexturePatching;
	}

	public Object2ObjectMap<String, TextureDefinition> getIrisCustomTextures() {
		return irisCustomTextures;
	}

	public List<ImageInformation> getIrisCustomImages() {
		return irisCustomImages;
	}

	public Optional<String> getNoiseTexturePath() {
		return Optional.ofNullable(noiseTexturePath);
	}

	public Object2ObjectMap<String, String> getConditionallyEnabledPrograms() {
		return conditionallyEnabledPrograms;
	}

	public List<String> getSliderOptions() {
		return sliderOptions;
	}

	public Map<String, List<String>> getProfiles() {
		return profiles;
	}

	public Optional<List<String>> getMainScreenOptions() {
		return Optional.ofNullable(mainScreenOptions);
	}

	public Map<String, List<String>> getSubScreenOptions() {
		return subScreenOptions;
	}

	public Optional<Integer> getMainScreenColumnCount() {
		return Optional.ofNullable(mainScreenColumnCount);
	}

	public Map<String, Integer> getSubScreenColumnCount() {
		return subScreenColumnCount;
	}

	public Object2ObjectMap<String, Object2BooleanMap<String>> getExplicitFlips() {
		return explicitFlips;
	}

	public List<String> getRequiredFeatureFlags() {
		return requiredFeatureFlags;
	}

	public List<String> getOptionalFeatureFlags() {
		return optionalFeatureFlags;
	}

	public OptionalBoolean supportsColorCorrection() {
		return supportsColorCorrection;
	}

	public CustomUniforms.Builder getCustomUniforms() {
		return customUniforms;
	}

    public CloudSetting getDHCloudSetting() {
        return dhCloudSetting;
    }
}

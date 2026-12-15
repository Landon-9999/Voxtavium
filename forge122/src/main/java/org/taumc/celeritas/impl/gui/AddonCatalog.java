package org.taumc.celeritas.impl.gui;

import net.minecraft.util.text.ITextComponent;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.ModContainer;
import org.jetbrains.annotations.Nullable;
import org.taumc.celeritas.api.options.structure.OptionImpact;
import org.taumc.celeritas.api.options.structure.OptionPage;
import org.taumc.celeritas.impl.compat.betterbiomeblend.BetterBiomeBlendCompat;
import org.taumc.celeritas.impl.util.ComponentUtil;

import java.util.ArrayList;
import java.util.List;

public final class AddonCatalog {
    private static final String CURSEFORGE = "https://www.curseforge.com/minecraft/mc-mods/";

    private AddonCatalog() {
    }

    public static List<Entry> entries(List<OptionPage> addonPages) {
        List<Entry> entries = new ArrayList<>(9);
        boolean biomeBlendInstalled = Loader.isModLoaded("betterbiomeblend");
        boolean biomeBlendSupported = BetterBiomeBlendCompat.isLoaded();
        add(entries, "betterbiomeblend", "Betterer Biome Blender", biomeBlendInstalled,
                biomeBlendSupported, null, CURSEFORGE + "bbb-unforged", OptionImpact.VARIES);
        boolean zumeInstalled = Loader.isModLoaded("zume");
        OptionPage zumePage = zumeInstalled ? settingsPage(addonPages, "zume") : null;
        add(entries, "zume", "Zume", zumeInstalled, zumePage != null, zumePage, CURSEFORGE + "zume", OptionImpact.LOW);
        boolean citPresent = classPresent("com.sabrepotato.citnbt.CITNBT");
        add(entries, "citnbt", "CIT for NBT", Loader.isModLoaded("citnbt") || citPresent,
                citPresent, null, CURSEFORGE + "cit-for-nbt", OptionImpact.VARIES);
        boolean distantHorizonsPresent = classPresent("com.seibel.distanthorizons.api.DhApi");
        add(entries, "distanthorizons", "Distant Horizons", Loader.isModLoaded("distanthorizons") || distantHorizonsPresent,
                distantHorizonsPresent, null, CURSEFORGE + "distant-horizons", OptionImpact.HIGH);
        boolean stellarViewPresent = classPresent("net.povstalec.stellarview.client.resourcepack.ViewCenter")
                && classPresent("net.povstalec.stellarview.client.render.shader.CelestialShaderInstance");
        add(entries, "stellarview", "StellarView: Redshift", Loader.isModLoaded("stellarview") || stellarViewPresent,
                stellarViewPresent, null, CURSEFORGE + "stellarview-redshift", OptionImpact.MEDIUM);
        boolean foliagePresent = classPresent("betterfoliage.compat.OptifineCompatWrapper");
        add(entries, "betterfoliage", "RLFoliage", Loader.isModLoaded("betterfoliage") || foliagePresent,
                foliagePresent, null, CURSEFORGE + "rlfoliage", OptionImpact.HIGH);
        boolean fancierBlockParticlesPresent = classPresent("dev.redstudio.fbp.renderer.CubeBatchRenderer");
        OptionPage fbpPage = settingsPage(addonPages, "fbp");
        add(entries, "fbp", "Fancier Block Particles", Loader.isModLoaded("fbp") || fancierBlockParticlesPresent,
                fancierBlockParticlesPresent || fbpPage != null, fbpPage, CURSEFORGE + "fbp", OptionImpact.MEDIUM);
        boolean shoulderSurfingPresent = classPresent("com.teamderpy.shouldersurfing.client.ShoulderInstance");
        add(entries, "shouldersurfing", "Shoulder Surfing Reloaded", Loader.isModLoaded("shouldersurfing") || shoulderSurfingPresent,
                shoulderSurfingPresent, null, CURSEFORGE + "shoulder-surfing-reloaded", OptionImpact.LOW);
        boolean moBendsPresent = classPresent("goblinbob.mobends.core.client.model.ModelPart");
        add(entries, "mobends", "Mo' Bends", Loader.isModLoaded("mobends") || moBendsPresent,
                moBendsPresent, null, CURSEFORGE + "mo-bends", OptionImpact.MEDIUM);
        entries.sort((left, right) -> left.name().getUnformattedComponentText()
                .compareToIgnoreCase(right.name().getUnformattedComponentText()));
        return List.copyOf(entries);
    }

    @Nullable
    private static OptionPage settingsPage(List<OptionPage> pages, String modId) {
        for (OptionPage page : pages) {
            if (modId.equals(page.getId().getModId()) && "settings".equals(page.getId().getPath())) {
                return page;
            }
        }
        return null;
    }

    private static void add(List<Entry> entries, String modId, String fallbackName,
                            boolean installed, boolean supported, @Nullable OptionPage page, String url, OptionImpact impact) {
        String state = integrationState(installed, supported, page != null);
        ModContainer mod = Loader.instance().getIndexedModList().get(modId);
        ITextComponent name = ComponentUtil.literal(mod == null ? fallbackName : mod.getName());
        entries.add(new Entry(modId, name,
                ComponentUtil.translatable("celeritas.options.addons." + modId + ".description"),
                status(state), page, url, !installed, impact));
    }

    private static String integrationState(boolean installed, boolean supported, boolean hasSettings) {
        if (!installed) return "missing";
        if (!supported) return "unsupported";
        return hasSettings ? "configurable" : "automatic";
    }

    private static ITextComponent status(String state) {
        return ComponentUtil.translatable("celeritas.options.addons.status." + state);
    }

    private static boolean classPresent(String className) {
        return AddonCatalog.class.getClassLoader().getResource(className.replace('.', '/') + ".class") != null;
    }

    public record Entry(String id, ITextComponent name, ITextComponent description, ITextComponent status,
                        @Nullable OptionPage page, @Nullable String curseForgeUrl, boolean missing, OptionImpact impact) {
    }
}

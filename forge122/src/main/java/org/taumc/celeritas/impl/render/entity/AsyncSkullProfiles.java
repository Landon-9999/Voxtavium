package org.taumc.celeritas.impl.render.entity;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.google.common.util.concurrent.ThreadFactoryBuilder;
import com.mojang.authlib.Agent;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.GameProfileRepository;
import com.mojang.authlib.ProfileLookupCallback;
import com.mojang.authlib.minecraft.HttpMinecraftSessionService;
import com.mojang.authlib.minecraft.MinecraftSessionService;
import com.mojang.authlib.yggdrasil.YggdrasilAuthenticationService;
import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTUtil;
import org.apache.commons.lang3.StringUtils;
import org.taumc.celeritas.CeleritasVintage;

import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class AsyncSkullProfiles {
    private static final LoadingCache<String, CompletableFuture<GameProfile>> PROFILES = CacheBuilder.newBuilder()
            .maximumSize(256)
            .expireAfterWrite(5, TimeUnit.MINUTES)
            .build(new CacheLoader<>() {
                @Override
                public CompletableFuture<GameProfile> load(String owner) {
                    return CompletableFuture.supplyAsync(() -> resolve(owner), Resolver.EXECUTOR);
                }
            });

    private AsyncSkullProfiles() {
    }

    public static void update(ItemStack stack) {
        NBTTagCompound tag = stack.getTagCompound();
        if (tag == null) {
            return;
        }

        NBTTagCompound owner;
        String name;
        if (tag.hasKey("SkullOwner", 8)) {
            name = tag.getString("SkullOwner");
            if (StringUtils.isBlank(name)) {
                return;
            }
            owner = new NBTTagCompound();
            owner.setString("Name", name);
            tag.setTag("SkullOwner", owner);
        } else if (tag.hasKey("SkullOwner", 10)) {
            owner = tag.getCompoundTag("SkullOwner");
            if (owner.hasKey("Id", 8)
                    || (owner.hasKey("Properties", 10)
                    && owner.getCompoundTag("Properties").hasKey("textures", 9)
                    && !owner.getCompoundTag("Properties").getTagList("textures", 10).isEmpty())) {
                return;
            }
            name = owner.getString("Name");
            if (StringUtils.isBlank(name)) {
                return;
            }
        } else {
            return;
        }

        CompletableFuture<GameProfile> lookup = PROFILES.getUnchecked(name.toLowerCase(Locale.ROOT));
        GameProfile profile = lookup.getNow(null);
        if (profile != null && !profile.getProperties().get("textures").isEmpty()) {
            tag.setTag("SkullOwner", NBTUtil.writeGameProfile(new NBTTagCompound(), profile));
        }
    }

    private static GameProfile resolve(String owner) {
        try {
            GameProfile[] found = new GameProfile[1];
            Resolver.REPOSITORY.findProfilesByNames(new String[]{owner}, Agent.MINECRAFT, new ProfileLookupCallback() {
                @Override
                public void onProfileLookupSucceeded(GameProfile profile) {
                    found[0] = profile;
                }

                @Override
                public void onProfileLookupFailed(GameProfile profile, Exception exception) {
                    CeleritasVintage.logger().debug("Unable to look up equipped skull owner {}", owner, exception);
                }
            });
            return found[0] == null ? null : Resolver.SESSION_SERVICE.fillProfileProperties(found[0], true);
        } catch (RuntimeException exception) {
            CeleritasVintage.logger().warn("Unable to resolve equipped skull profile {}", owner, exception);
            return null;
        }
    }

    private static final class Resolver {
        private static final MinecraftSessionService SESSION_SERVICE = Minecraft.getMinecraft().getSessionService();
        private static final GameProfileRepository REPOSITORY = SESSION_SERVICE instanceof HttpMinecraftSessionService http
                ? http.getAuthenticationService().createProfileRepository()
                : new YggdrasilAuthenticationService(Minecraft.getMinecraft().getProxy(), "").createProfileRepository();
        private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(2, new ThreadFactoryBuilder()
                .setNameFormat("Voxtavium Skull Profile #%d")
                .setDaemon(true)
                .build());
    }
}

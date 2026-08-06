/*
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package org.taumc.celeritas.impl.shader.pbr;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;

import java.util.Map;

public interface VintagePBRAtlasAccess {
    Map<String, TextureAtlasSprite> celeritas$getUploadedSprites();

    String celeritas$getBasePath();
}

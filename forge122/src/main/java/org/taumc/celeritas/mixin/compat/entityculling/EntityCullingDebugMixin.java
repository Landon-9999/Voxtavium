package org.taumc.celeritas.mixin.compat.entityculling;

import net.minecraft.client.gui.GuiOverlayDebug;
import net.minecraftforge.fml.common.Loader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;
import java.util.List;

@Mixin(value = GuiOverlayDebug.class, priority = 500)
public abstract class EntityCullingDebugMixin {
    @Unique
    private static Method celeritas$occludedEntities;

    @Unique
    private static boolean celeritas$entityCountUnavailable;

    @Inject(method = "call", at = @At("RETURN"))
    private void celeritas$appendMissingEntityCullCount(CallbackInfoReturnable<List<String>> cir) {
        if (!Loader.isModLoaded("entityculling")) {
            return;
        }

        Integer culledEntities = this.celeritas$getOccludedEntityCount();
        if (culledEntities == null) {
            return;
        }

        List<String> lines = cir.getReturnValue();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.startsWith("Entities:") && !line.contains(", Culled:")) {
                lines.set(i, line + ", Culled: " + culledEntities);
                return;
            }
        }
    }

    @Unique
    private Integer celeritas$getOccludedEntityCount() {
        if (celeritas$entityCountUnavailable) {
            return null;
        }

        try {
            if (celeritas$occludedEntities == null) {
                Class<?> manager = Class.forName("meldexun.renderlib.renderer.EntityRenderManager");
                celeritas$occludedEntities = manager.getMethod("occludedEntities");
            }
            return (Integer) celeritas$occludedEntities.invoke(null);
        } catch (ReflectiveOperationException | LinkageError e) {
            celeritas$entityCountUnavailable = true;
            return null;
        }
    }
}

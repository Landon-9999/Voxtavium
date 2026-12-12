package org.taumc.celeritas.mixin.core.collections;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import it.unimi.dsi.fastutil.objects.ReferenceSet;
import net.minecraft.util.ClassInheritanceMultiMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.render.entity.EntityGatherer;

import java.util.AbstractSet;
import java.util.List;
import java.util.function.Consumer;

@Mixin(ClassInheritanceMultiMap.class)
public abstract class ClassInheritanceMultiMapMixin<T> extends AbstractSet<T> implements EntityGatherer.Section<T> {
    @Shadow
    @Final
    private List<T> values;

    @Unique
    private ReferenceSet<List<T>> celeritas$occupied;

    @Override
    public void celeritas$trackOccupancy(ReferenceSet<List<T>> occupied) {
        if (!this.values.isEmpty()) {
            if (this.celeritas$occupied != null) this.celeritas$occupied.remove(this.values);
            if (occupied != null) occupied.add(this.values);
        }
        this.celeritas$occupied = occupied;
    }

    @ModifyReturnValue(method = "add(Ljava/lang/Object;)Z", at = @At("RETURN"), remap = false)
    private boolean celeritas$onAdd(boolean added) {
        if (added && this.celeritas$occupied != null && this.values.size() == 1) {
            this.celeritas$occupied.add(this.values);
        }
        return added;
    }

    @ModifyReturnValue(method = "remove(Ljava/lang/Object;)Z", at = @At("RETURN"), remap = false)
    private boolean celeritas$onRemove(boolean removed) {
        if (removed && this.celeritas$occupied != null && this.values.isEmpty()) {
            this.celeritas$occupied.remove(this.values);
        }
        return removed;
    }

    /**
     * @author embeddedt
     * @reason avoid iterator allocation when forEach is called
     */
    @Override
    public void forEach(Consumer<? super T> action) {
        this.values.forEach(action);
    }
}

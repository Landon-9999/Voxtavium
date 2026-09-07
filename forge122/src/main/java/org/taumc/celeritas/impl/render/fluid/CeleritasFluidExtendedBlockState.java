package org.taumc.celeritas.impl.render.fluid;

import com.google.common.collect.ImmutableMap;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.IBlockState;
import net.minecraftforge.common.property.ExtendedBlockState;
import net.minecraftforge.common.property.IExtendedBlockState;
import net.minecraftforge.common.property.IUnlistedProperty;
import net.minecraftforge.fluids.BlockFluidBase;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public final class CeleritasFluidExtendedBlockState extends ExtendedBlockState.ExtendedStateImplementation {
    private static final int FLOW_BIT = 1;
    private static final int LEVEL_BITS = 0x1E;
    private static final int OVERLAY_BITS = 0x1E0;

    private final ImmutableMap<IUnlistedProperty<?>, Optional<?>> baseUnlistedProperties;
    private int presentProperties;
    private float flowDirection;
    private float cornerLevel0;
    private float cornerLevel1;
    private float cornerLevel2;
    private float cornerLevel3;
    private int sideOverlays;
    private boolean sealed;
    private boolean modelKeyComputed;
    private long modelKey;
    private ImmutableMap<IUnlistedProperty<?>, Optional<?>> materializedProperties;
    private Object cachedModelOwner;
    private Object cachedModel;

    public CeleritasFluidExtendedBlockState(IExtendedBlockState source) {
        super(source.getBlock(), source.getProperties(), source.getUnlistedProperties(), null, source.getClean());
        this.baseUnlistedProperties = source.getUnlistedProperties();
    }

    private CeleritasFluidExtendedBlockState(CeleritasFluidExtendedBlockState source) {
        super(source.getBlock(), source.getProperties(), source.baseUnlistedProperties, null, source.getClean());
        this.baseUnlistedProperties = source.baseUnlistedProperties;
        this.presentProperties = source.presentProperties;
        this.flowDirection = source.flowDirection;
        this.cornerLevel0 = source.cornerLevel0;
        this.cornerLevel1 = source.cornerLevel1;
        this.cornerLevel2 = source.cornerLevel2;
        this.cornerLevel3 = source.cornerLevel3;
        this.sideOverlays = source.sideOverlays;
    }

    public void seal() {
        this.sealed = true;
    }

    public long getFluidModelKey() {
        if (!this.modelKeyComputed) {
            long key = 0L;

            for (int i = 3; i >= 0; i--) {
                key <<= 1;
                key |= this.getSideOverlay(i) ? 1L : 0L;
            }

            int flow = (int)Math.round(Math.toDegrees(this.getFlowDirection()));
            flow = Math.max(-1000, Math.min(1000, flow));
            key = key << 11 | flow + 1024;

            for (int i = 3; i >= 0; i--) {
                key <<= 10;
                key |= Math.round(this.getCornerLevel(i) * 864.0F);
            }

            this.modelKey = key << 1 | 1L;
            this.modelKeyComputed = true;
        }

        return this.modelKey;
    }

    @Nullable
    public Object getCachedFluidModel(Object owner) {
        return this.cachedModelOwner == owner ? this.cachedModel : null;
    }

    public void setCachedFluidModel(Object owner, Object model) {
        this.cachedModelOwner = owner;
        this.cachedModel = model;
    }

    @Override
    public <V> IExtendedBlockState withProperty(@Nonnull IUnlistedProperty<V> property, @Nullable V value) {
        int index = getFluidPropertyIndex(property);
        if (index < 0) {
            return this.materialize().withProperty(property, value);
        }

        if (index >= 1 && index <= 4 && value instanceof Float) {
            float cornerLevel = (Float)value;
            if (Float.isNaN(cornerLevel)) {
                cornerLevel = 8.0F / 9.0F;
            } else {
                cornerLevel = Math.max(0.0F, Math.min(1.0F, cornerLevel));
            }
            value = property.getType().cast(cornerLevel);
        }

        Optional<?> oldValue = this.baseUnlistedProperties.get(property);
        if (oldValue == null) {
            throw new IllegalArgumentException("Cannot set unlisted property " + property + " as it does not exist in " + getBlock().getBlockState());
        }
        if (Objects.equals(this.getValue(property), value)) {
            return this;
        }
        if (!property.isValid(value)) {
            throw new IllegalArgumentException("Cannot set unlisted property " + property + " to " + value + " on block " + getBlock().getRegistryName() + ", it is not an allowed value");
        }

        CeleritasFluidExtendedBlockState target = this.sealed ? new CeleritasFluidExtendedBlockState(this) : this;
        target.setFluidProperty(index, value);
        target.sealed = this.sealed;
        return target;
    }

    @Override
    @Nonnull
    public <T extends Comparable<T>, V extends T> IBlockState withProperty(@Nonnull IProperty<T> property, @Nonnull V value) {
        return this.materialize().withProperty(property, value);
    }

    @Override
    @Nullable
    public <V> V getValue(IUnlistedProperty<V> property) {
        int index = getFluidPropertyIndex(property);
        if (index == 0 && (this.presentProperties & FLOW_BIT) != 0) {
            return property.getType().cast(this.flowDirection);
        }
        if (index >= 1 && index <= 4 && (this.presentProperties & 1 << index) != 0) {
            return property.getType().cast(this.getStoredCornerLevel(index - 1));
        }
        if (index >= 5 && (this.presentProperties & 1 << index) != 0) {
            return property.getType().cast((this.sideOverlays & 1 << index - 5) != 0);
        }
        return super.getValue(property);
    }

    @Override
    public ImmutableMap<IUnlistedProperty<?>, Optional<?>> getUnlistedProperties() {
        if (this.materializedProperties == null) {
            ImmutableMap.Builder<IUnlistedProperty<?>, Optional<?>> builder = ImmutableMap.builder();
            for (Map.Entry<IUnlistedProperty<?>, Optional<?>> entry : this.baseUnlistedProperties.entrySet()) {
                Object value = this.getValueUnchecked(entry.getKey());
                builder.put(entry.getKey(), Optional.ofNullable(value));
            }
            this.materializedProperties = builder.build();
        }
        return this.materializedProperties;
    }

    private void setFluidProperty(int index, Object value) {
        if (index == 0) {
            this.flowDirection = (Float)value;
        } else if (index <= 4) {
            this.setStoredCornerLevel(index - 1, (Float)value);
        } else {
            int bit = 1 << index - 5;
            this.sideOverlays = (Boolean)value ? this.sideOverlays | bit : this.sideOverlays & ~bit;
        }
        this.presentProperties |= 1 << index;
        this.modelKeyComputed = false;
        this.materializedProperties = null;
        this.cachedModelOwner = null;
        this.cachedModel = null;
    }

    private float getFlowDirection() {
        if ((this.presentProperties & FLOW_BIT) != 0) {
            return this.flowDirection;
        }
        Float value = super.getValue(BlockFluidBase.FLOW_DIRECTION);
        return value == null ? -1000.0F : value;
    }

    private float getCornerLevel(int index) {
        if ((this.presentProperties & LEVEL_BITS & (1 << index + 1)) != 0) {
            return this.getStoredCornerLevel(index);
        }
        Float value = super.getValue(BlockFluidBase.LEVEL_CORNERS[index]);
        return value == null ? 8.0F / 9.0F : value;
    }

    private boolean getSideOverlay(int index) {
        if ((this.presentProperties & OVERLAY_BITS & (1 << index + 5)) != 0) {
            return (this.sideOverlays & 1 << index) != 0;
        }
        Boolean value = super.getValue(BlockFluidBase.SIDE_OVERLAYS[index]);
        return value != null && value;
    }

    private float getStoredCornerLevel(int index) {
        switch (index) {
            case 0:
                return this.cornerLevel0;
            case 1:
                return this.cornerLevel1;
            case 2:
                return this.cornerLevel2;
            default:
                return this.cornerLevel3;
        }
    }

    private void setStoredCornerLevel(int index, float value) {
        switch (index) {
            case 0:
                this.cornerLevel0 = value;
                break;
            case 1:
                this.cornerLevel1 = value;
                break;
            case 2:
                this.cornerLevel2 = value;
                break;
            default:
                this.cornerLevel3 = value;
        }
    }

    private Object getValueUnchecked(IUnlistedProperty<?> property) {
        return this.getValue(property);
    }

    private IExtendedBlockState materialize() {
        IExtendedBlockState state = (IExtendedBlockState)this.getClean();
        for (Map.Entry<IUnlistedProperty<?>, Optional<?>> entry : this.getUnlistedProperties().entrySet()) {
            if (entry.getValue().isPresent()) {
                state = setUnchecked(state, entry.getKey(), entry.getValue().get());
            }
        }
        return state;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static IExtendedBlockState setUnchecked(IExtendedBlockState state, IUnlistedProperty property, Object value) {
        return state.withProperty(property, value);
    }

    private static int getFluidPropertyIndex(IUnlistedProperty<?> property) {
        if (property == BlockFluidBase.FLOW_DIRECTION) {
            return 0;
        }
        for (int i = 0; i < 4; i++) {
            if (property == BlockFluidBase.LEVEL_CORNERS[i]) {
                return i + 1;
            }
            if (property == BlockFluidBase.SIDE_OVERLAYS[i]) {
                return i + 5;
            }
        }
        return -1;
    }
}

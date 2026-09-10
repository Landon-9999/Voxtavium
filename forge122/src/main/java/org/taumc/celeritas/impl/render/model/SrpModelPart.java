// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.render.model;

public interface SrpModelPart {
    net.minecraft.client.model.ModelBase celeritas$getModel();
    boolean celeritas$isSrpModelPart();
    void celeritas$markChild();
    float[] celeritas$getGeometry();
    int celeritas$getGeometryRevision();
    boolean celeritas$isGeometryCompiled();
}

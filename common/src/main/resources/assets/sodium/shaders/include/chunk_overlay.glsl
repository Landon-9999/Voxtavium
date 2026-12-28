float celeritas_overlayDepthBias(float depthScale, float invW) {
    const float depthStep = 1.0 / 8388608.0;
    float projectedGap = depthScale * invW * invW;
    return clamp(projectedGap - depthStep, 0.0, 3.0 * depthStep);
}

float celeritas_overlayClipBias(float depthScale, float w) {
    if (depthScale == 0.0 || w <= 0.0) return 0.0;
    return w * celeritas_overlayDepthBias(depthScale, 1.0 / w);
}

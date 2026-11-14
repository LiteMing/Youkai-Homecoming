// Supplemental linear emission affects bloom only; native bodies keep their original composition.
uniform sampler2D yhProjectileEmission;

vec3 yhBloomRadiance(vec2 coord, float lod) {
    vec3 radiance = textureLod(colortex3, coord, lod).rgb;
    if (textureSize(yhProjectileEmission, 0) == ivec2(screenSize)) {
        // This texture is already linear and already alpha-weighted, including additive overlaps.
        vec3 emission = textureLod(yhProjectileEmission, coord, lod).rgb;
        radiance += emission * (PBR_BRIGHTNESS * PI * 0.5);
    }
    return radiance;
}

// YH 0.37.3: composite after glass/DOF/TAA, before colortex3 bloom mipmaps.
// Input: premultiplied sRGB color, accumulated opacity, transparent outside circles.
uniform sampler2D yhSpellCircle;

vec3 yhCompositeSpellCircle(vec3 scene, vec2 coord) {
    // Missing YH or an idle frame must never composite the missing-texture checkerboard.
    if (textureSize(yhSpellCircle, 0) != ivec2(screenSize)) return scene;
    vec4 layer = textureLod(yhSpellCircle, coord, 0.0);
    if (layer.a <= 0.0) return scene;
    vec3 linearColor = pow(max(layer.rgb / layer.a, vec3(0.0)), vec3(2.2));
    // Composite7/9 encode/decode scale: 0.005 * 100 = 0.5 of native HDR radiance.
    vec3 emission = linearColor * (PBR_BRIGHTNESS * PI * 0.5);
    return scene * (1.0 - layer.a) + emission * layer.a;
}

#version 150
uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;
void main() {
    vec4 color = texture(Sampler0, texCoord0) * vertexColor;
    if (color.a < 0.1) discard;
    color *= ColorModulator;
    fragColor = vec4(pow(max(color.rgb, vec3(0.0)), vec3(2.2)), color.a);
}

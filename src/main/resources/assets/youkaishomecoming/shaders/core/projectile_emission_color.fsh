#version 150

uniform vec4 ColorModulator;
in vec4 vertexColor;

out vec4 fragColor;
void main() {
    vec4 color = vec4(1.0) * vertexColor;
    if (color.a == 0.0) discard;
    color *= ColorModulator;
    fragColor = vec4(pow(max(color.rgb, vec3(0.0)), vec3(2.2)), color.a);
}

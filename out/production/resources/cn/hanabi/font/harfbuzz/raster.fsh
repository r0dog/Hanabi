#version 120
uniform sampler2D atlas;
varying vec3 uv;
varying vec4 tint;

void main() {
    float coverage = uv.z < 0.0 ? 1.0 : texture2D(atlas, uv.xy).a;
    if (coverage <= 0.0) discard;
    gl_FragColor = vec4(tint.rgb, tint.a * coverage);
}

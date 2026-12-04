#version 120
uniform sampler2D source;
uniform vec2 invSize, axis;
void main() {
    vec2 uv = gl_FragCoord.xy * invSize;
    vec2 stepUV = axis * invSize;
    // Nine Gaussian taps paired into five bilinear samples.
    vec3 c = texture2D(source, uv).rgb * .22702703;
    c += (texture2D(source, uv - stepUV * 1.38461538).rgb
        + texture2D(source, uv + stepUV * 1.38461538).rgb) * .31621622;
    c += (texture2D(source, uv - stepUV * 3.23076923).rgb
        + texture2D(source, uv + stepUV * 3.23076923).rgb) * .07027027;
    gl_FragColor = vec4(c, 1.);
}

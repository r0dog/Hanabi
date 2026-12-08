#version 120
varying vec2 point;
uniform vec2 size;
uniform float radius, stroke;
uniform int pattern;
uniform vec4 leftColor, rightColor, border;
uniform sampler2D image;
uniform vec4 crop;

vec3 hue(float h) {
    return clamp(abs(fract(h + vec3(0., 2./3., 1./3.)) * 6. - 3.) - 1., 0., 1.);
}
void main() {
    vec2 q = abs(point - size * .5) - (size * .5 - radius);
    float d = length(max(q, 0.)) + min(max(q.x, q.y), 0.) - radius;
    float aa = max(.0001, .5 * length(vec2(dFdx(d), dFdy(d))));
    float cover = 1. - smoothstep(-aa, aa, d);
    vec2 uv = clamp(point / size, 0., 1.);
    vec4 fill = mix(leftColor, rightColor, uv.x);
    if (pattern == 2) fill = vec4(mix(vec3(1.), leftColor.rgb, uv.x) * (1. - uv.y), 1.);
    if (pattern == 3) fill = vec4(hue(uv.y), 1.);
    if (pattern == 4) fill = vec4(mix(vec3(1.), hue(rightColor.r + uv.x * .24), .76), leftColor.a);
    if (pattern == 5) {
        vec4 texel = texture2D(image, crop.xy + uv * crop.zw);
        fill = vec4(texel.rgb, texel.a * leftColor.a);
    }
    if (pattern == 1 || pattern == 4) {
        vec2 tile = floor(point / 3.5);
        float gray = mix(.26, .41, mod(tile.x + tile.y, 2.));
        fill = vec4(mix(vec3(gray), fill.rgb, fill.a), 1.);
    }
    float inside = stroke > 0. ? 1. - smoothstep(-aa, aa, d + stroke) : 1.;
    float a = mix(border.a, fill.a, inside);
    vec3 rgb = mix(border.rgb * border.a, fill.rgb * fill.a, inside) / max(.00001, a);
    gl_FragColor = vec4(rgb, cover * a);
}

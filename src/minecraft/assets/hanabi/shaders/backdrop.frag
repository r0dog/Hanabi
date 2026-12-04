#version 120
varying vec2 point;
uniform sampler2D source;
uniform vec4 view, tint;
uniform vec2 size;
uniform float radius;
uniform int finish;
void main() {
    vec2 uv = (gl_FragCoord.xy - view.xy) * view.zw;
    vec3 scene = texture2D(source, uv).rgb;
    float grain = fract(52.9829189 * fract(dot(floor(gl_FragCoord.xy), vec2(.06711056, .00583715)))) - .5;
    float strength = tint.a;
    if (finish == 2) {
        float luma = dot(scene, vec3(.2126,.7152,.0722));
        scene = mix(vec3(luma), scene, .72);
    } else if (finish == 3) {
        // Broad, low-contrast environmental colour, with no time-varying noise.
        vec2 delta = 20. * view.zw;
        scene = .25 * scene + .125 * (texture2D(source, uv + vec2(delta.x,0.)).rgb
                     + texture2D(source, uv - vec2(delta.x,0.)).rgb
                     + texture2D(source, uv + vec2(0.,delta.y)).rgb + texture2D(source, uv - vec2(0.,delta.y)).rgb)
                     + .0625 * (texture2D(source, uv + delta).rgb + texture2D(source, uv - delta).rgb
                     + texture2D(source, uv + vec2(delta.x,-delta.y)).rgb
                     + texture2D(source, uv + vec2(-delta.x,delta.y)).rgb);
        scene = mix(vec3(dot(scene,vec3(.2126,.7152,.0722))), scene, .50);
        strength = mix(strength, 1., .40);
    }
    vec3 material = mix(scene, tint.rgb, strength);
    if (finish != 1) material += grain * (finish == 2 ? .014 : .009);
    vec2 q = abs(point - size * .5) - (size * .5 - radius);
    float d = length(max(q, 0.)) + min(max(q.x,q.y),0.) - radius;
    float aa = max(.0001, .5 * length(vec2(dFdx(d),dFdy(d))));
    gl_FragColor = vec4(material, 1. - smoothstep(-aa,aa,d));
}

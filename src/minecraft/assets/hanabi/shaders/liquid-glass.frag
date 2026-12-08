#version 120
#extension GL_ARB_shader_texture_lod : enable
// One liquid glass panel, drawn over a snapshot of whatever is already on screen.
//
// The optical model is ported from Liquid Glass UI (https://github.com/bilalgursen/liquid-glass, engine.ts):
//   MIT License, Copyright (c) 2026 Bilal Abdullah Gürşen. The full licence text is in LICENSE-liquid-glass.txt
//   next to this file and must stay with it.
// Constants marked "reference" are that project's values; the look depends on them.
//
// Output is premultiplied: blend with (ONE, ONE_MINUS_SRC_ALPHA).
varying vec2 point;        // framebuffer pixels from the panel centre, y down
uniform sampler2D scene;   // snapshot with mipmaps, display space
uniform vec4 view;         // snapshot origin x, y and 1/width, 1/height
uniform vec4 rect;         // centre x, y (framebuffer pixels, y up), half width, half height
uniform vec4 par;          // corner radius, kind (0 card, 1 lens), opacity, tint cover
uniform vec4 tint;         // tint rgb, saturation
uniform vec4 ext;          // frost sigma in pixels, rim line alpha, shadow strength, glow
uniform vec4 lens;         // card: pixels per design pixel, radial bend x, y, 0
                           // lens: pixels per design unit (height / 120), bevel, bend band (0 for a pill), bend
uniform vec2 cursor;       // framebuffer pixels, y up
uniform vec4 touch;        // lens: how far pressed (0..1), how much of a white resting knob it still is (0..1), 0, 0
uniform vec4 flash;        // light let in by a press: x, y (framebuffer pixels from the panel centre, y down), reach, amount
uniform vec4 shine;        // white under a held press: x, y, radius, how white
uniform float dpr;         // framebuffer pixels per design pixel

float dim(float k) { return pow(clamp(k, 0., 1.), 1./2.2); }
vec3 dim(vec3 k) { return pow(clamp(k, 0., 1.), vec3(1./2.2)); }
float roundRect(vec2 p, vec2 b, float r) { vec2 q = abs(p)-b+r; return length(max(q, 0.))+min(max(q.x, q.y), 0.)-r; }
float bevelHeight(float dist, float bevel) {
    float t = pow(clamp(-dist/bevel, 0., 1.), 1./1.4);
    return sqrt(1.-(1.-t)*(1.-t));
}
float luma(vec3 c) { return dot(c, vec3(.2126, .7152, .0722)); }
// p is a point in panel space (pixels, y down)
vec3 behind(vec2 p, float lod) {
    vec2 uv = (rect.xy+vec2(p.x, -p.y)-view.xy)*view.zw;
    return texture2DLod(scene, clamp(uv, vec2(.0005), vec2(.9995)), lod).rgb;
}

void main() {
    vec4 R = rect, P = par, T = tint, E = ext, L = lens;
    float op = P.z;
    vec2 l = point;
    float rad = min(P.x, min(R.z, R.w));
    float d = roundRect(l, R.zw, rad);
    float mask = 1.-smoothstep(-.75, .75, d);
    vec3 g = vec3(0.);
    float shade = 0.;

    if (P.y < .5) {
        // Card: the rim pulls the scene toward the centre, then a light frost, more saturation and a dark tint.
        float u = L.x;
        // reference: two CSS shadows, 0 16.5px 36px and 0 26.4px 55.9px
        float s1 = 1.-smoothstep(-36.*u, 36.*u, roundRect(l-vec2(0., 16.5*u), R.zw, rad));
        float s2 = 1.-smoothstep(-56.*u, 56.*u, roundRect(l-vec2(0., 26.4*u), R.zw, rad));
        shade = (s1+s2)*E.z;
        if (mask > 0.) {
            float band = min(R.z, R.w)*.7;                 // reference: only this band near the rim bends
            // each sample bends on its own: (1 - distance to rim / band)^12, toward the centre
            #define RBEND(t, dt) (-(t)/max(length(t), 1e-4)*pow(clamp(1.-abs(dt)/band, 0., 1.), 12.)*(1.-smoothstep(-.5*u, 1.5*u, dt))*L.yz)
            vec2 at = l+RBEND(l, d);
            float sigma = E.x;
            if (sigma > 0.) {
                // frost: gaussian over 32 points on a golden-angle spiral, each read from the matching blur level;
                // points outside the glass do not count
                float lod = max(log2(sigma*.8)-.5, 0.);
                vec3 sum = vec3(0.); float total = 0.;
                for (int j = 0; j < 32; j++) {
                    float f = float(j)+.5;
                    float r = sqrt(f/32.)*2.5*sigma, a = f*2.39996323;
                    vec2 t = l+r*vec2(cos(a), sin(a));
                    float dt = roundRect(t, R.zw, rad);
                    float w = exp(-.5*r*r/(sigma*sigma))*step(dt, 0.);
                    sum += behind(t+RBEND(t, dt), lod)*w;
                    total += w;
                }
                g = total > 1e-4 ? sum/total : behind(at, lod);
            } else g = behind(at, 0.);
            g = max(mix(vec3(luma(g)), g, T.a), 0.);
            g = mix(g, T.rgb, P.w);
            float gl = max(luma(g), 1e-4);
            g *= pow(gl, 1./(1.+E.w))/gl;
            // a hairline just inside the rim (reference: 0.95px)
            g = mix(g, vec3(1.), smoothstep(-.95*u-.6, -.95*u+.6, d)*E.y);
        }
    } else {
        // Lens: clear glass, strong refraction in a narrow rim, rim light.
        float unit = L.x, bevel = L.y, refr = L.w;
        vec2 q = l/unit; vec2 hf = R.zw/unit; float qr = rad/unit;
        float dist = d/unit;
        float ny = q.y/hf.y, nx = q.x/hf.x, ly = q.y;
        float devPx = 1./unit;
        // reference shadow: strength 0.12, softness 34, offset 22 once pressed; 0.55, 0.6 and 0.5 of that at rest;
        // plus a wider layer. A white knob at rest lies flat and casts none.
        float pc = touch.x, clear = 1.-touch.y;
        float soft = 34.*mix(.6, 1., pc), drop = 22.*mix(.5, 1., pc);
        float vFade = smoothstep(-.1, .9, ny)*.92+.08;
        float outside = smoothstep(-4., 14., dist);
        float near = 1.-smoothstep(-6., soft, roundRect(q-vec2(0., drop), hf, qr));
        float far = 1.-smoothstep(-10., soft*1.5, roundRect(q-vec2(0., drop*1.6), hf, qr));
        shade = 1.-dim(1.-clamp((near+far)*.12*mix(.55, 1., pc)*clear*E.z*vFade*outside, 0., .85));
        if (mask > 0.) {
            float e = 1.25;
            float h = bevelHeight(dist, bevel);
            float depth = clamp(1.-h, 0., 1.);
            float edge = 1.-smoothstep(0., bevel*.35, -dist);
            vec2 dir = normalize(vec2(roundRect(q+vec2(e, 0.), hf, qr)-dist, roundRect(q+vec2(0., e), hf, qr)-dist)+1e-6);
            float bendEdge = edge; vec2 bendDir = dir;
            if (L.z > 0.) {
                // a squarer lens bends deeper than its corner radius: take the direction from a shape whose
                // corners are at least as round as the band, or the bend breaks along the diagonals
                float fr = min(max(qr, L.z), min(hf.x, hf.y));
                float fd = roundRect(q, hf, fr);
                bendDir = normalize(vec2(roundRect(q+vec2(e, 0.), hf, fr)-fd, roundRect(q+vec2(0., e), hf, fr)-fd)+1e-6);
                bendEdge = 1.-smoothstep(0., L.z, -fd);
            }
            vec2 bend = -bendDir*refr*pow(bendEdge, 1.6);                              // reference: curve 1.6
            float split = .12*.35;                                                     // reference: dispersion
            float lod = max(mix(.35, 2.2, pow(bendEdge, 1.3))+log2(unit/2.27), 0.);    // reference: 0.35 centre, 2.2 rim
            // the light a press lets in, here (see below). Dark pixels lifted that far would show the steps of an
            // 8-bit picture as grain: the scene is read a little softer where the light is, which evens them out.
            vec2 gd = (l-flash.xy)/max(flash.z, 1.);
            float lit = flash.w > 0. ? flash.w*exp(-dot(gd, gd)) : 0.;
            lod += min(lit, 3.)*.7;
            g = vec3(behind((q+bend*(1.+split))*unit, lod).r, behind((q+bend)*unit, lod).g, behind((q+bend*(1.-split))*unit, lod).b);
            if (T.a != 1.) g = max(mix(vec3(luma(g)), g, T.a), 0.);
            // reflection of the sky along the top
            float top = (1.-smoothstep(-.05, .75, ny))*(1.-nx*.12)*.18+.02;
            g *= dim(1.-vec3(1., 1., .72)*top);
            g = mix(g, T.rgb, P.w);
            // a knob at rest is a white pill; it clears into glass as it is pressed (reference: #ffffff to #e9ebef at the rim)
            g = mix(g, mix(vec3(1.), vec3(.914, .922, .937), pow(depth, 1.6)), touch.y);
            // shading just inside the rim
            float up = clamp(-dir.y, 0., 1.), right = clamp(dir.x, 0., 1.), left = clamp(-dir.x, 0., 1.), down = clamp(dir.y, 0., 1.);
            float innerBand = smoothstep(bevel*-.19, bevel*-.024, dist);
            g *= dim(1.-innerBand*(up+left*.6+right*.3+down*.15)*.22*clear);
            float deepBand = smoothstep(bevel*-.73, bevel*-.13, dist);
            g *= dim(1.-deepBand*left*.2*clear);
            float hx = (dist+bevel*.45)/(bevel*.26);
            g *= dim(1.-exp(-hx*hx)*(right*.9+up*.5+left*.4+down*.3)*.15*clear);
            // rim light: a hairline inside the edge, brightest on the right; it leans toward the pointer
            float gm = abs(bevelHeight(dist+e, bevel)-h)/e*42.;
            float fres = pow(clamp(1.-inversesqrt(1.+gm*gm), 0., 1.), 6.);
            float rimW = max(devPx*1.1, 1.);
            float rimLine = 1.-smoothstep(0., rimW*1.6, abs(dist+rimW*1.8));
            float fall = exp(-(ly/30.)*(ly/30.));
            float studio = right*right*fall*.9+down*down*.2+left*left*.55;
            vec2 toC = vec2(cursor.x-R.x, R.y-cursor.y);
            float lc = dot(dir, toC/max(length(toC), 1.));
            float facing = clamp(lc, 0., 1.), away = clamp(-lc, 0., 1.);
            float lean = .4*smoothstep(1., 12., length(toC));
            float rimDir = mix(studio, facing*facing*.9+away*away*.55, lean);
            float front = mix(right, facing, lean), back = mix(left, away, lean);
            // the shaded side and the bottom are lit by light bouncing off the surroundings and take their colour
            vec2 rimAt = q-dir*dist;
            float reach = clamp(hf.y*1.1, 24.*devPx*dpr, 96.*devPx*dpr);
            vec3 seen = behind((rimAt+dir*reach*.7)*unit, 4.);
            float seenMax = max(seen.r, max(seen.g, seen.b));
            vec3 bounce = mix(vec3(1.), seen/max(seenMax, 1e-3), smoothstep(.08, .5, seenMax));
            vec3 rimCol = mix(vec3(1.), bounce, down*.6);
            rimCol = mix(rimCol, bounce*.6, back*.85);
            g += rimCol*(rimLine*rimDir*.55+fres*front*.02)*mix(.04, 1., clear);
            // keyboard focus: the whole lens lifts a little. A pointer that only rests on the glass lights nothing.
            float gl = max(luma(g), 1e-4);
            g *= pow(gl, 1./(1.+E.w*.3))/gl;
            g = mix(g, vec3(1.), E.w*.035);
            // a press lets light in where it lands: what is there gets brighter and keeps its colour
            // (reference GLOW: luminance L becomes L^(1/(1+amount)) at the centre)
            if (lit > 0.) {
                gl = max(luma(g), 1e-4);
                g *= pow(gl, 1./(1.+lit))/gl;
            }
            // and white lies over the glass where the press is held, falling off evenly to its radius (reference LIGHT)
            if (shine.w > 0.) g = mix(g, vec3(1.), min(shine.w*max(1.-length(l-shine.xy)/max(shine.z, 1e-3), 0.), 1.));
            // caustic: warm light gathered inside the bottom edge
            g += vec3(1., .92, .86)*smoothstep(.72, .98, depth)*down*.08*clear;
        }
    }
    float cover = mask*op;
    float dark = clamp(shade, 0., 1.)*(1.-mask)*op;
    gl_FragColor = vec4(clamp(g, 0., 1.)*cover, 1.-(1.-dark)*(1.-cover));
}

#version 120
// Afterglow of the firework trails. Blue fades fastest, so a trail cools from its colour to ember orange.
varying vec2 vUv;
uniform sampler2D uPrev; uniform vec3 uDecay;
void main(){ gl_FragColor = vec4(max(texture2D(uPrev, vUv).rgb*uDecay-.0004, 0.), 1.); }

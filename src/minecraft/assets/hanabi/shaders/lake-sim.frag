#version 120
// The lake surface: a damped wave equation. r = height, g = velocity. Unused drops have zero strength.
varying vec2 vUv;
uniform sampler2D uPrev; uniform vec2 uTexel;
uniform vec4 uDrop[8];
void main(){
  vec4 c = texture2D(uPrev, vUv);
  float avg = .25*(texture2D(uPrev, vUv+vec2(uTexel.x, 0.)).r + texture2D(uPrev, vUv-vec2(uTexel.x, 0.)).r
                 + texture2D(uPrev, vUv+vec2(0., uTexel.y)).r + texture2D(uPrev, vUv-vec2(0., uTexel.y)).r);
  float vel = (c.g+(avg-c.r)*2.)*.988;
  float h = (c.r+vel)*.9985;
  for (int i = 0; i < 8; i++) {
    vec2 d = (vUv-uDrop[i].xy)/uTexel;
    h += uDrop[i].z*exp(-dot(d, d)/(uDrop[i].w*uDrop[i].w));
  }
  vec2 m = smoothstep(0., .03, vUv)*smoothstep(1., .97, vUv);
  gl_FragColor = vec4(h*m.x*m.y, vel, 0., 1.);
}
